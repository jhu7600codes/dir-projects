// port of core/online/LevelApi.kt
#include "online.hpp"
#include "log.hpp"
#include <chrono>
#include <curl/curl.h>
#include <random>

namespace drg {

const char* LevelApi::BASE = "https://xapllhxqppdaeprsyfix.supabase.co/rest/v1/rpc/";
const char* LevelApi::KEY = "sb_publishable_x4gytLbwd9aXbagPRrJT7Q_-D3B8YUI";
std::string LevelApi::caFile;

LevelApi::LevelApi(Store& store) : store_(store) {}

void LevelApi::startWorker() {
    // started on first use, not at boot: curl/openssl init and a thread are the riskiest bits on the vita
    if (started_) return;
    started_ = true;
    dlog("net: starting worker");
    curl_global_init(CURL_GLOBAL_DEFAULT);
    worker_ = std::thread([this] {
        while (true) {
            std::function<void()> job;
            {
                std::unique_lock<std::mutex> lk(m_);
                cv_.wait(lk, [this] { return stop_ || !jobs_.empty(); });
                if (stop_ && jobs_.empty()) return;
                job = std::move(jobs_.front());
                jobs_.pop_front();
            }
            job();
        }
    });
}

LevelApi::~LevelApi() {
    { std::lock_guard<std::mutex> lk(m_); stop_ = true; }
    cv_.notify_all();
    if (worker_.joinable()) worker_.join();
}

void LevelApi::async(std::function<void()> job) {
    startWorker();
    { std::lock_guard<std::mutex> lk(m_); jobs_.push_back(std::move(job)); }
    cv_.notify_one();
}

std::string LevelApi::randomHex(int n) {
    // no std::random_device: it isn't reliable on the vita
    uint64_t seed = uint64_t(std::chrono::steady_clock::now().time_since_epoch().count()) ^ (uint64_t(std::time(nullptr)) << 20) ^ uint64_t(uintptr_t(this));
    std::mt19937_64 g(seed);
    std::string s;
    for (int i = 0; i < n; i++) { char b[3]; snprintf(b, 3, "%02x", int(g() & 0xff)); s += b; }
    return s;
}

std::string LevelApi::device() {
    std::string d = store_.getString("device_id", "");
    if (d.empty()) { d = randomHex(16); store_.putString("device_id", d); }
    return d;
}

static size_t collect(char* p, size_t sz, size_t n, void* ud) { static_cast<std::string*>(ud)->append(p, sz * n); return sz * n; }

bool LevelApi::call(const std::string& fn, const JVal& args, JVal& out, std::string& err) {
    CURL* c = curl_easy_init();
    if (!c) { err = "network unavailable"; return false; }
    std::string url = std::string(BASE) + fn, body = jsonWrite(args), resp;
    curl_slist* h = nullptr;
    h = curl_slist_append(h, (std::string("apikey: ") + KEY).c_str());
    h = curl_slist_append(h, "Content-Type: application/json");
    curl_easy_setopt(c, CURLOPT_URL, url.c_str());
    curl_easy_setopt(c, CURLOPT_HTTPHEADER, h);
    curl_easy_setopt(c, CURLOPT_POSTFIELDS, body.c_str());
    curl_easy_setopt(c, CURLOPT_WRITEFUNCTION, collect);
    curl_easy_setopt(c, CURLOPT_WRITEDATA, &resp);
    curl_easy_setopt(c, CURLOPT_CONNECTTIMEOUT, 8L);
    curl_easy_setopt(c, CURLOPT_TIMEOUT, 15L);
    curl_easy_setopt(c, CURLOPT_USERAGENT, "deragade");
    if (!caFile.empty()) curl_easy_setopt(c, CURLOPT_CAINFO, caFile.c_str());
    CURLcode rc = curl_easy_perform(c);
    long code = 0;
    curl_easy_getinfo(c, CURLINFO_RESPONSE_CODE, &code);
    curl_slist_free_all(h);
    curl_easy_cleanup(c);
    if (rc != CURLE_OK) { err = curl_easy_strerror(rc); return false; }
    if (code < 200 || code > 299) {
        JVal e;
        err = jsonParse(resp, e) && e.t == JVal::OBJ ? e.st("message", "server said " + std::to_string(code)) : "server said " + std::to_string(code);
        return false;
    }
    if (resp.empty()) { out = JVal(); return true; }
    if (!jsonParse(resp, out)) { err = "bad response"; return false; }
    return true;
}

std::vector<OnlineLevel> LevelApi::rows(const JVal& v) {
    std::vector<OnlineLevel> out;
    for (auto& r : v.a) {
        if (r.t != JVal::OBJ) continue;
        OnlineLevel o;
        o.id = r.st("id", ""); o.name = r.st("name", "?"); o.creator = r.st("creator", "?"); o.style = r.st("style", "");
        o.bpm = r.d("bpm", 130); o.bars = r.i("bars", 16); o.color = r.i("color", 0); o.plays = r.i("plays", 0); o.likes = r.i("likes", 0);
        out.push_back(o);
    }
    return out;
}

void LevelApi::list(const std::string& sort, const std::string& search, int page, std::function<void(Res<std::vector<OnlineLevel>>)> done) {
    async([=] {
        JVal a = JVal::obj(), out; std::string err;
        a.put("p_sort", JVal::str(sort)).put("p_search", JVal::str(search)).put("p_page", JVal::num(page));
        Res<std::vector<OnlineLevel>> r;
        if (call("deragade_list", a, out, err)) { r.ok = true; r.value = rows(out); } else r.error = err;
        done(r);
    });
}

void LevelApi::mine(std::function<void(Res<std::vector<OnlineLevel>>)> done) {
    std::string dev = device();
    async([=] {
        JVal a = JVal::obj(), out; std::string err;
        a.put("p_device", JVal::str(dev));
        Res<std::vector<OnlineLevel>> r;
        if (call("deragade_mine", a, out, err)) { r.ok = true; r.value = rows(out); } else r.error = err;
        done(r);
    });
}

void LevelApi::get(const std::string& id, std::function<void(Res<CustomLevel>)> done) {
    async([=] {
        JVal a = JVal::obj(), out; std::string err;
        a.put("p_id", JVal::str(id));
        Res<CustomLevel> r;
        if (!call("deragade_get", a, out, err)) r.error = err;
        else if (out.a.empty()) r.error = "level not found";
        else if (!CustomLevel::fromJson(out.a[0].st("data", ""), r.value)) r.error = "level data is broken";
        else { r.ok = true; r.value.onlineId = id; r.value.verified = true; }
        done(r);
    });
}

void LevelApi::play(const std::string& id) {
    async([=] { JVal a = JVal::obj(), out; std::string err; a.put("p_id", JVal::str(id)); call("deragade_play", a, out, err); });
}

void LevelApi::like(const std::string& id, std::function<void(Res<int>)> done) {
    std::string dev = device();
    async([=] {
        JVal a = JVal::obj(), out; std::string err;
        a.put("p_id", JVal::str(id)).put("p_device", JVal::str(dev));
        Res<int> r;
        if (call("deragade_like", a, out, err)) { r.ok = true; r.value = int(out.n); } else r.error = err;
        done(r);
    });
}

void LevelApi::upload(const CustomLevel& l, std::function<void(Res<std::string>)> done) {
    std::string creator = creatorName(), dev = device(), token = randomHex(24);
    CustomLevel clean = l;
    clean.creator = creator; clean.onlineId.clear(); clean.verified = false;
    async([=] {
        Res<std::string> r;
        if (!l.verified) { r.error = "beat your level once before uploading"; done(r); return; }
        if (creator.empty()) { r.error = "pick a creator name first"; done(r); return; }
        JVal a = JVal::obj(), out; std::string err;
        a.put("p_name", JVal::str(l.name.empty() ? "untitled" : l.name.substr(0, 32))).put("p_creator", JVal::str(creator))
            .put("p_data", JVal::str(clean.toJson())).put("p_bpm", JVal::num(l.bpm)).put("p_bars", JVal::num(l.bars))
            .put("p_style", JVal::str(l.style)).put("p_color", JVal::num(l.color)).put("p_token", JVal::str(token)).put("p_device", JVal::str(dev));
        if (call("deragade_upload", a, out, err) && out.t == JVal::STR) {
            r.ok = true; r.value = out.s;
            store_.putString("tok_" + out.s, token);
        } else r.error = err.empty() ? "upload failed" : err;
        done(r);
    });
}

void LevelApi::remove(const std::string& id, std::function<void(Res<bool>)> done) {
    std::string tok = store_.getString("tok_" + id, "");
    async([=] {
        JVal a = JVal::obj(), out; std::string err;
        a.put("p_id", JVal::str(id)).put("p_token", JVal::str(tok));
        Res<bool> r;
        if (call("deragade_delete", a, out, err)) { r.ok = true; r.value = out.t == JVal::BOOL && out.b; if (r.value) store_.putString("tok_" + id, ""); }
        else r.error = err;
        done(r);
    });
}

} // namespace drg
