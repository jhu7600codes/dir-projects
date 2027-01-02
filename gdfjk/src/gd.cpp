#include "gd.hpp"
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <curl/curl.h>
#include <filesystem>
#include <fstream>
#include <nlohmann/json.hpp>
#include <set>
#include <string_view>
#include <unistd.h>
#include <zlib.h>

namespace fs = std::filesystem;
using json = nlohmann::json;

const std::vector<OfficialLevel>& officialLevels() {
    static const std::vector<OfficialLevel> v{
        {1, "Stereo Madness", "ForeverBound", "StereoMadness"}, {2, "Back On Track", "DJVI", "BackOnTrack"},
        {3, "Polargeist", "Step", "Polargeist"}, {4, "Dry Out", "DJVI", "DryOut"},
        {5, "Base After Base", "DJVI", "BaseAfterBase"}, {6, "Cant Let Go", "DJVI", "CantLetGo"},
        {7, "Jumper", "Waterflame", "Jumper"}, {8, "Time Machine", "Waterflame", "TimeMachine"},
        {9, "Cycles", "DJVI", "Cycles"}, {10, "xStep", "DJVI", "xStep"},
        {11, "Clutterfunk", "Waterflame", "Clutterfunk"}, {12, "Theory of Everything", "DJ-Nate", "TheoryOfEverything"},
        {13, "Electroman Adventures", "Waterflame", "ElectromanAdventures"}, {14, "Clubstep", "DJ-Nate", "Clubstep"},
        {15, "Electrodynamix", "DJ-Nate", "Electrodynamix"}, {16, "Hexagon Force", "Waterflame", "HexagonForce"},
        {17, "Blast Processing", "Waterflame", "BlastProcessing"}, {18, "Theory of Everything 2", "DJ-Nate", "TheoryOfEverything2"},
        {19, "Geometrical Dominator", "Waterflame", "GeometricalDominator"}, {20, "Deadlocked", "F-777", "Deadlocked"},
        {21, "Fingerdash", "MDK", "Fingerdash"}, {22, "Dash", "MDK", "Dash"}};
    return v;
}

namespace gd {
namespace {
std::string env(const char* k, const std::string& def) { auto v = getenv(k); return v && *v ? v : def; }
std::string gdUrl() { return env("GDFJK_GD_URL", "https://www.boomlings.com/database"); }
std::string sfhUrl() { return env("GDFJK_SFH_URL", "https://api.songfilehub.com"); }
std::string lower(std::string s) {
    for (size_t i = 0; i < s.size(); i++) {
        unsigned char c = s[i], n = i + 1 < s.size() ? s[i + 1] : 0;
        if (c < 128) s[i] = char(tolower(c));
        else if (c == 0xD0 && n >= 0x90 && n <= 0x9F) s[++i] = char(n + 0x20);                     // А-П
        else if (c == 0xD0 && n >= 0xA0 && n <= 0xAF) { s[i] = char(0xD1); s[++i] = char(n - 0x20); }  // Р-Я
    }
    return s;
}
std::string squash(const std::string& s) {  // "Can't Let Go" == "cant let go"
    std::string o;
    for (char c : lower(s)) if ((unsigned char)c >= 128 || isalnum((unsigned char)c)) o += c;
    return o;
}
int toInt(const std::string& s) { return int(strtol(s.c_str(), nullptr, 10)); }

struct Sink { std::string* mem; std::ofstream* file; size_t got, max; const Status* st; std::string what; };
size_t onData(char* p, size_t, size_t n, void* u) {
    auto& s = *static_cast<Sink*>(u);
    if ((s.got += n) > s.max) return 0;
    if (s.mem) s.mem->append(p, n);
    else if (!s.file->write(p, std::streamsize(n))) return 0;
    return n;
}
int onProgress(void* u, curl_off_t total, curl_off_t now, curl_off_t, curl_off_t) {
    auto& s = *static_cast<Sink*>(u);
    if (s.st && total > 0) (*s.st)(s.what + " " + std::to_string(now * 100 / total) + "%");
    return 0;
}
bool http(const std::string& url, const std::string* post, Sink sink, std::string& err) {
    CURL* c = curl_easy_init();
    if (!c) { err = "network is broken"; return false; }
    curl_easy_setopt(c, CURLOPT_URL, url.c_str());
    curl_easy_setopt(c, CURLOPT_PROTOCOLS_STR, "http,https");
    curl_easy_setopt(c, CURLOPT_REDIR_PROTOCOLS_STR, "http,https");
    curl_easy_setopt(c, CURLOPT_FOLLOWLOCATION, 1L);
    curl_easy_setopt(c, CURLOPT_MAXREDIRS, 5L);
    curl_easy_setopt(c, CURLOPT_CONNECTTIMEOUT, 10L);
    curl_easy_setopt(c, CURLOPT_LOW_SPEED_LIMIT, 200L);
    curl_easy_setopt(c, CURLOPT_LOW_SPEED_TIME, 20L);
    curl_easy_setopt(c, CURLOPT_NOSIGNAL, 1L);
    curl_easy_setopt(c, CURLOPT_FAILONERROR, 1L);
    curl_easy_setopt(c, CURLOPT_ACCEPT_ENCODING, "");
    curl_easy_setopt(c, CURLOPT_USERAGENT, post ? "" : "gdfjk");  // the gd servers want it empty, like the game sends it
    if (post) curl_easy_setopt(c, CURLOPT_POSTFIELDS, post->c_str());
    curl_easy_setopt(c, CURLOPT_WRITEFUNCTION, onData);
    curl_easy_setopt(c, CURLOPT_WRITEDATA, &sink);
    curl_easy_setopt(c, CURLOPT_XFERINFOFUNCTION, onProgress);
    curl_easy_setopt(c, CURLOPT_XFERINFODATA, &sink);
    curl_easy_setopt(c, CURLOPT_NOPROGRESS, 0L);
    CURLcode r = curl_easy_perform(c);
    long code = 0;
    curl_easy_getinfo(c, CURLINFO_RESPONSE_CODE, &code);
    curl_easy_cleanup(c);
    if (r == CURLE_OK) return true;
    err = code >= 400 ? "error " + std::to_string(code) : r == CURLE_COULDNT_RESOLVE_HOST ? "no internet?" : curl_easy_strerror(r);
    return false;
}
std::string escape(const std::string& s) {
    char* e = curl_easy_escape(nullptr, s.c_str(), int(s.size()));
    std::string o = e ? e : "";
    curl_free(e);
    return o;
}
std::string unescape(const std::string& s) {
    int n = 0;
    char* e = curl_easy_unescape(nullptr, s.c_str(), int(s.size()), &n);
    std::string o = e ? std::string(e, size_t(n)) : "";
    curl_free(e);
    return o;
}
// "-1" or a cloudflare page is never a real answer
bool gdPost(const std::string& page, const std::string& body, std::string& out, std::string& err) {
    std::string b = "gameVersion=22&binaryVersion=42&secret=Wmfd2893gb7&" + body;
    if (!http(gdUrl() + "/" + page, &b, {&out, nullptr, 0, 64u << 20, nullptr, ""}, err)) { err = "gd servers: " + err; return false; }
    if (out.empty() || out[0] == '-' || out[0] == '<') { err = "gd servers don't know it"; return false; }
    return true;
}
bool isAudio(const fs::path& p) {
    char b[12] = {};
    std::ifstream(p, std::ios::binary).read(b, 12);
    std::string s(b, 12);
    auto at = [&](size_t i) { return (unsigned char)s[i]; };
    return s.starts_with("ID3") || s.starts_with("OggS") || s.starts_with("RIFF") || s.starts_with("fLaC") || (at(0) == 0xFF && (at(1) & 0xE0) == 0xE0);
}
std::string findFile(const std::string& stem) {
    std::vector<std::string> dirs{dataDir() + "/songs"};
    for (auto& d : gameDirs()) { dirs.push_back(d); dirs.push_back(d + "/Resources"); }
    for (auto& d : dirs)
        for (auto e : {".mp3", ".ogg"}) {
            fs::path p = d + "/" + stem + e;
            std::error_code ec;
            if (fs::is_regular_file(p, ec) && isAudio(p)) return p;
        }
    return "";
}
Song official(size_t i) {
    auto& o = officialLevels()[i];
    Song s;
    s.title = o.name; s.artist = o.artist; s.id = -o.id; s.key = o.file;
    s.source = "official";
    s.path = findFile(o.file);
    return s;
}
bool songInfo(int id, Song& s, std::string& err) {
    std::string r;
    if (!gdPost("getGJSongInfo.php", "songID=" + std::to_string(id), r, err)) return false;
    s = parseSong(r);
    if (!s.id) { err = "gd servers don't know song " + std::to_string(id); return false; }
    return true;
}
struct Entry { std::string name, song, url, id, state, hay; int downloads; bool mashup; };
// the whole song file hub list, kept on disk for 3 days
bool sfhList(std::vector<Entry>& out, std::string& err, const Status& st) {
    fs::path f = dataDir() + "/songfilehub.json";
    std::error_code ec;
    auto age = fs::file_time_type::clock::now() - fs::last_write_time(f, ec);
    bool have = !ec;
    if (!have || age > std::chrono::hours(72)) {
        st("getting the song file hub list");
        std::string body, e;
        if (http(sfhUrl() + "/v2/songs", nullptr, {&body, nullptr, 0, 200u << 20, &st, "getting the song file hub list"}, e)) {
            json j = json::parse(body, nullptr, false), slim = json::array();
            if (j.is_array() && !j.empty()) {
                auto str = [](const json& o, const char* k) { auto i = o.find(k); return i != o.end() && i->is_string() ? i->get<std::string>() : std::string(); };
                for (auto& x : j) if (x.is_object())
                    slim.push_back({str(x, "name"), str(x, "songName"), str(x, "downloadUrl"), str(x, "_id"), str(x, "state"), x.contains("downloads") && x["downloads"].is_number() ? x["downloads"].get<int>() : 0});
                auto tmp = f.string() + ".part" + std::to_string(getpid());
                std::ofstream(tmp) << slim.dump(-1, ' ', false, json::error_handler_t::replace);
                fs::rename(tmp, f, ec);
                have = !ec;
            }
        } else if (!have) { err = "song file hub: " + e; return false; }
    }
    std::ifstream in(f);
    json j = json::parse(in, nullptr, false);
    if (!j.is_array()) { fs::remove(f, ec); err = "song file hub sent something weird"; return false; }
    for (auto& x : j) {
        if (!x.is_array() || x.size() != 6) continue;
        Entry e{x[0], x[1], x[2], x[3], x[4], "", x[5], x[4] == "mashup"};
        e.hay = lower(e.name + " " + e.song);
        out.push_back(std::move(e));
    }
    return true;
}
bool safeKey(const std::string& k) { return !k.empty() && std::all_of(k.begin(), k.end(), [](unsigned char c) { return isalnum(c) || c == '-' || c == '_'; }); }
}  // namespace

std::string dataDir() {
    static const std::string d = [] {
        std::string p = env("XDG_DATA_HOME", env("HOME", "/tmp") + "/.local/share") + "/gdfjk";
        std::error_code ec;
        fs::create_directories(p + "/songs", ec);
        return p;
    }();
    return d;
}

std::vector<std::string> gameDirs() {
    std::string h = env("HOME", "");
    std::vector<std::string> out, steam{h + "/.local/share/Steam", h + "/.steam/steam", h + "/.steam/debian-installation",
        h + "/.var/app/com.valvesoftware.Steam/.local/share/Steam", h + "/snap/steam/common/.local/share/Steam"};
    // other drives are listed in libraryfolders.vdf
    for (size_t i = 0, n = steam.size(); i < n; i++) {
        std::ifstream f(steam[i] + "/steamapps/libraryfolders.vdf");
        for (std::string l; std::getline(f, l);)
            if (auto q = split(l, "\""); q.size() >= 4 && q[1] == "path") steam.push_back(q[3]);
    }
    std::set<std::string> seen;
    auto add = [&](const std::string& p) {
        std::error_code ec;
        auto c = fs::canonical(p, ec);
        if (!ec && fs::is_directory(c, ec) && seen.insert(c).second) out.push_back(c);
    };
    if (auto e = env("GDFJK_GAME_DIR", ""); !e.empty()) add(e);
    for (auto& s : steam) {
        add(s + "/steamapps/common/Geometry Dash");
        add(s + "/steamapps/compatdata/322170/pfx/drive_c/users/steamuser/AppData/Local/GeometryDash");
        add(s + "/steamapps/compatdata/322170/pfx/drive_c/users/steamuser/Local Settings/Application Data/GeometryDash");
    }
    add(h + "/.wine/drive_c/users/" + env("USER", "user") + "/AppData/Local/GeometryDash");
    return out;
}

std::vector<std::string> findMacros(const std::vector<std::string>& extra) {
    std::vector<std::pair<fs::file_time_type, std::string>> found;
    std::set<std::string> seen;
    auto scan = [&](const std::string& root, int depth) {
        std::error_code ec;
        fs::recursive_directory_iterator it(root, fs::directory_options::skip_permission_denied, ec), end;
        for (; !ec && it != end; it.increment(ec)) {
            auto n = it->path().filename().string();
            std::error_code e2;
            if (it->is_directory(e2)) {
                if (it.depth() >= depth || n == "Resources" || n == "unzipped") it.disable_recursion_pending();
                continue;
            }
            auto l = lower(n);
            if (!(l.ends_with(".gdr") || l.ends_with(".gdr2") || l.ends_with(".gdr.json"))) continue;
            auto c = fs::canonical(it->path(), e2);
            if (!e2 && seen.insert(c).second) found.emplace_back(fs::last_write_time(c, e2), c);
        }
    };
    for (auto& d : gameDirs()) scan(d, 7);
    for (auto& d : extra) scan(d, 4);
    scan(env("HOME", "/nonexistent") + "/Downloads", 1);
    std::sort(found.rbegin(), found.rend());
    std::vector<std::string> out;
    for (auto& f : found) out.push_back(f.second);
    return out;
}

std::vector<std::string> split(const std::string& s, const std::string& sep) {
    std::vector<std::string> o;
    size_t a = 0, b;
    while ((b = s.find(sep, a)) != std::string::npos) { o.push_back(s.substr(a, b - a)); a = b + sep.size(); }
    o.push_back(s.substr(a));
    return o;
}
std::string field(const std::string& s, const std::string& key, const std::string& sep) {
    auto v = split(s, sep);
    for (size_t i = 0; i + 1 < v.size(); i += 2) if (v[i] == key) return v[i + 1];
    return "";
}
Song parseSong(const std::string& r) {
    Song s;
    s.id = toInt(field(r, "1", "~|~"));
    s.title = field(r, "2", "~|~");
    s.artist = field(r, "4", "~|~");
    s.url = unescape(field(r, "10", "~|~"));
    if (s.url.empty() && s.id >= 10000000) s.url = "https://geometrydashfiles.b-cdn.net/music/" + std::to_string(s.id) + ".ogg";
    s.key = std::to_string(s.id);
    s.source = s.id >= 10000000 ? "gd music library" : "newgrounds";
    return s;
}

static std::string unbase64(const std::string& enc) {
    std::string raw;
    uint32_t acc = 0;
    int bits = 0;
    for (char c : enc) {
        int v = c >= 'A' && c <= 'Z' ? c - 'A' : c >= 'a' && c <= 'z' ? c - 'a' + 26 : c >= '0' && c <= '9' ? c - '0' + 52 : c == '-' || c == '+' ? 62 : c == '_' || c == '/' ? 63 : -1;
        if (v < 0) break;
        acc = (acc << 6) | uint32_t(v);
        if ((bits += 6) >= 8) raw += char((acc >> (bits -= 8)) & 0xff);
    }
    return raw;
}
// stops early once `until` shows up (0 = read it all)
static std::string gunzip(std::string raw, size_t max, char until) {
    z_stream z{};
    if (inflateInit2(&z, 15 + 32) != Z_OK) return "";
    z.next_in = reinterpret_cast<Bytef*>(raw.data());
    z.avail_in = uInt(raw.size());
    std::string out, buf(1 << 16, 0);
    for (int r = Z_OK; r == Z_OK && out.size() < max;) {
        z.next_out = reinterpret_cast<Bytef*>(buf.data());
        z.avail_out = uInt(buf.size());
        r = inflate(&z, Z_NO_FLUSH);
        size_t n = buf.size() - z.avail_out;
        if ((r != Z_OK && r != Z_STREAM_END) || !n) break;
        out.append(buf, 0, n);
        if (until && std::find(buf.begin(), buf.begin() + long(n), until) != buf.begin() + long(n)) break;
    }
    inflateEnd(&z);
    return out;
}
double levelOffset(const std::string& enc) {
    std::string head = enc.find(',') != std::string::npos ? enc : gunzip(unbase64(enc), 1u << 20, ';');
    double o = strtod(field(head.substr(0, head.find(';')), "kA13", ",").c_str(), nullptr);
    return std::isfinite(o) && o >= 0 && o < 3600 ? o : 0;
}

std::string decodeSave(std::string d) {
    if (d.starts_with("<?xml")) return d;
    for (char& c : d) c ^= 11;
    return gunzip(unbase64(d), 1u << 30, 0);
}
// gd saves are one huge plist. every level in it starts with this, songs are the same with a 6
static std::string plistValue(std::string_view s, const std::string& key) {
    std::string k = "<k>" + key + "</k><";
    auto a = s.find(k);
    if (a == s.npos || (a = s.find('>', a + k.size())) == s.npos) return "";
    auto b = s.find('<', a);
    std::string v(s.substr(a + 1, b == s.npos ? 0 : b - a - 1));
    for (auto [from, to] : {std::pair("&apos;", "'"), {"&quot;", "\""}, {"&lt;", "<"}, {"&gt;", ">"}, {"&amp;", "&"}})
        for (size_t p = 0; (p = v.find(from, p)) != v.npos; p++) v.replace(p, strlen(from), to);
    return v;
}
template <class F> static void eachObject(const std::string& save, const char* kind, F f) {
    std::string mark = std::string("<k>kCEK</k><i>") + kind + "</i>", any = "<k>kCEK</k>";
    for (size_t a = save.find(mark); a != save.npos;) {
        size_t b = save.find(any, a + 1);
        if (f(std::string_view(save).substr(a, b == save.npos ? b : b - a))) return;
        a = save.find(mark, a + 1);
    }
}
bool findInSave(const std::string& save, uint32_t id, const std::string& name, SavedLevel& out) {
    bool found = false;
    eachObject(save, "4", [&](std::string_view s) {
        if (id ? plistValue(s, "k1") != std::to_string(id) : name.empty() || squash(plistValue(s, "k2")) != squash(name) || squash(name).empty()) return false;
        out.custom = toInt(plistValue(s, "k45"));
        out.track = toInt(plistValue(s, "k8"));
        out.offset = levelOffset(plistValue(s, "k4"));
        return found = true;
    });
    return found;
}
static std::vector<std::string> readSaves() {
    std::vector<std::string> out;
    for (auto& d : gameDirs())
        for (auto n : {"/CCLocalLevels.dat", "/CCGameManager.dat"}) {
            std::ifstream f(d + n, std::ios::binary);
            if (!f) continue;
            std::string raw((std::istreambuf_iterator<char>(f)), {});
            if (auto s = decodeSave(std::move(raw)); !s.empty()) out.push_back(std::move(s));
        }
    return out;
}

bool fetch(Song& s, std::string& why, const Status& st) {
    if (!s.path.empty()) return true;
    if (!safeKey(s.key)) { why = "that song has a weird id"; return false; }
    if (s.path = findFile(s.key); !s.path.empty()) return true;
    if (s.id < 0) { why = s.title + " isn't in a gd folder i can find"; return false; }
    if (s.url.empty()) {
        Song i;
        if (!s.id || !songInfo(s.id, i, why)) return false;
        i.offset = s.offset;
        s = i;
        if (s.url.empty()) { why = "gd servers have no download for this song"; return false; }
    }
    static std::atomic<int> n{0};
    fs::path tmp = dataDir() + "/songs/" + s.key + ".part" + std::to_string(getpid()) + "-" + std::to_string(n++);
    std::ofstream f(tmp, std::ios::binary);
    std::string e;
    bool ok = http(s.url, nullptr, {nullptr, &f, 0, 150u << 20, &st, "downloading " + s.title}, e);
    f.close();
    std::error_code ec;
    if (ok && !isAudio(tmp)) { ok = false; e = "that wasn't a song file"; }
    if (!ok) { fs::remove(tmp, ec); why = "couldn't download it: " + e; return false; }
    std::ifstream chk(tmp, std::ios::binary);
    char m[4] = {};
    chk.read(m, 4);
    s.path = dataDir() + "/songs/" + s.key + (std::string(m, 4) == "OggS" ? ".ogg" : ".mp3");
    fs::rename(tmp, s.path, ec);
    if (ec) { why = "couldn't save the song"; s.path.clear(); return false; }
    return true;
}

Song autoSong(uint32_t id, const std::string& name, std::string& why, const Status& st) {
    auto& off = officialLevels();
    for (size_t i = 0; i < off.size(); i++)
        if (uint32_t(off[i].id) == id || (!id && squash(off[i].name) == squash(name))) {
            Song s = official(i);
            if (s.path.empty()) why = "this is " + s.title + ", but i can't find your gd folder to get the song from";
            return s;
        }
    auto use = [&](int custom, int track, double offset, const std::vector<std::string>& saves) {
        Song s;
        if (custom > 0) {
            s.id = custom; s.key = std::to_string(custom); s.title = "song " + s.key;
            st("found song " + s.key);
            for (auto& save : saves) eachObject(save, "6", [&](std::string_view o) {
                if (plistValue(o, "1") != s.key) return false;
                s.title = plistValue(o, "2"); s.artist = plistValue(o, "4");
                return true;
            });
            s.path = findFile(s.key);
            s.source = s.path.empty() ? "" : "your gd folder";
            Song i;
            std::string ie;
            if ((s.path.empty() || s.artist.empty()) && songInfo(custom, i, ie)) {
                if (!s.path.empty()) { i.path = s.path; i.source = s.source; }
                s = i;
            }
        } else if (track >= 0 && size_t(track) < off.size()) s = official(size_t(track));
        else { why = "don't know which song this level uses"; return s; }
        s.offset = offset;
        fetch(s, why, st);
        return s;
    };
    st("looking in your gd save");
    auto saves = readSaves();
    SavedLevel l;
    for (auto& save : saves) if (findInSave(save, id, name, l)) return use(l.custom, l.track, l.offset, saves);
    if (!id) { why = "no level id in this macro, so pick the song"; return {}; }
    st("asking the gd servers about level " + std::to_string(id));
    std::string r, e;
    if (!gdPost("downloadGJLevel22.php", "levelID=" + std::to_string(id), r, e)) { why = e + ", so pick the song"; return {}; }
    std::string lvl = split(r, "#")[0];
    return use(toInt(field(lvl, "35", ":")), toInt(field(lvl, "12", ":")), levelOffset(field(lvl, "4", ":")), saves);
}

std::vector<Song> search(const std::string& query, std::string& why, const Status& st) {
    std::vector<Song> out;
    std::string q = lower(query), e;
    bool num = !q.empty() && q.size() < 10 && std::all_of(q.begin(), q.end(), [](unsigned char c) { return isdigit(c); });
    auto& off = officialLevels();
    for (size_t i = 0; i < off.size(); i++)
        if (squash(std::string(off[i].artist) + off[i].name).find(squash(q)) != std::string::npos && !squash(q).empty()) out.push_back(official(i));
    if (num) {
        st("looking up song " + q);
        Song s;
        if (songInfo(toInt(q), s, e)) out.push_back(s);
        else if (auto p = findFile(q); !p.empty()) { s = {}; s.path = p; s.title = "song " + q; s.id = toInt(q); s.key = q; s.source = "your gd folder"; out.push_back(s); }
    }
    {
        st("searching gd levels");
        std::string r, e2;
        if (gdPost("getGJLevels21.php", "type=0&page=0&str=" + escape(query), r, e2)) {
            auto parts = split(r, "#");
            std::set<int> seen;
            for (auto& x : out) seen.insert(x.id);
            if (parts.size() > 2)
                for (auto& x : split(parts[2], "~:~")) {
                    Song s = parseSong(x);
                    if (s.id && !s.url.empty() && seen.insert(s.id).second) out.push_back(s);
                }
        } else if (e.empty()) e = e2;
    }
    std::vector<Entry> list;
    std::string e3;
    if (sfhList(list, e3, st)) {
        std::vector<std::string> words;
        for (auto& w : split(q, " ")) if (!w.empty()) words.push_back(w);
        std::vector<const Entry*> hit;
        for (auto& x : list)
            if (!words.empty() && std::all_of(words.begin(), words.end(), [&](auto& w) { return x.hay.find(w) != std::string::npos; })) hit.push_back(&x);
        // the real song first, mashups last
        std::stable_sort(hit.begin(), hit.end(), [](auto a, auto b) { return std::pair(a->mashup, -a->downloads) < std::pair(b->mashup, -b->downloads); });
        for (auto h : hit) {
            if (out.size() >= 80) break;
            Song s;
            s.title = h->song; s.url = h->url; s.key = "sfh-" + h->id;
            s.source = "song file hub, " + h->name + (h->mashup ? ", mashup" : "");
            out.push_back(s);
        }
    } else e = e3;
    if (out.empty()) why = e.empty() ? "nothing found" : e;
    return out;
}
}  // namespace gd
