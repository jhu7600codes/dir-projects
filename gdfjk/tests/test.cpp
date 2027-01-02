#include <bit>
#include <cmath>
#include <iostream>
#include <nlohmann/json.hpp>
#include <zlib.h>
#include "chart.hpp"
#include "gd.hpp"
using json = nlohmann::json;
static int fails = 0;
#define CHECK(x) do { if (!(x)) { std::cerr << "line " << __LINE__ << ": " #x "\n"; fails++; } } while (0)

struct Writer {
    std::vector<uint8_t> d;
    void v(uint64_t x) { while (x > 0x7f) { d.push_back(uint8_t(x) | 0x80); x >>= 7; } d.push_back(uint8_t(x)); }
    void s(const std::string& x) { v(x.size()); d.insert(d.end(), x.begin(), x.end()); }
    template <class T, class U> void f(T x) { U u = std::bit_cast<U>(x); for (int i = int(sizeof u) - 1; i >= 0; i--) d.push_back(uint8_t(u >> (i * 8))); }
};
static std::vector<uint8_t> gdr2(bool ext, bool plat) {
    Writer w;
    w.d = {'G', 'D', 'R'};
    w.v(2); w.s(ext ? "Phys" : ""); w.s("jhu"); w.s("desc"); w.f<float, uint32_t>(12); w.v(22074); w.f<double, uint64_t>(240);
    w.v(uint64_t(int64_t(-5)));  // negative seed
    w.v(0); w.v(0); w.v(plat); w.s("Eclipse"); w.v(1); w.v(128000000); w.s("test level");
    w.v(3); w.d.insert(w.d.end(), {1, 2, 3});
    w.v(1); w.v(700);
    w.v(6); w.v(4);
    auto in = [&](uint64_t delta, int btn, bool down) { w.v(plat ? delta << 3 | uint64_t(btn) << 1 | down : delta << 1 | down); if (ext) { w.v(2); w.d.push_back(9); w.d.push_back(9); } };
    in(240, 1, 1); in(12, 1, 0); in(228, 2, 1); in(240, 2, 0);  // p1: 240 252 480 720
    in(250, 1, 1); in(10, 1, 0);                                // p2: 250 260
    return w.d;
}
template <class F> static bool throws(F f) { try { f(); } catch (const std::runtime_error&) { return true; } return false; }

int main() {
    for (bool ext : {false, true}) for (bool plat : {false, true}) {
        Macro m = parseMacro(gdr2(ext, plat));
        CHECK(m.levelId == 128000000 && m.levelName == "test level" && m.bot == "Eclipse" && m.fps == 240 && m.platformer == plat);
        CHECK(m.inputs.size() == 6 && m.inputs[1].frame == 250 && m.inputs[1].p2 && m.inputs[5].frame == 720);
        auto n = makeChart(m, {});
        CHECK(n.size() == 3 && n[0].t == 1 && !n[0].hold() && n[2].hold() && n[2].end == 3 && n[0].lane != n[1].lane);
    }
    auto whole = gdr2(true, true);
    for (size_t i = 0; i < whole.size(); i++) {  // cut off and damaged files never crash
        CHECK(throws([&] { parseMacro({whole.begin(), whole.begin() + long(i)}); }));
        for (int b = 0; b < 256; b += 15) { auto c = whole; c[i] = uint8_t(b); try { auto m = parseMacro(c); makeChart(m, {}); } catch (const std::runtime_error&) {} }
    }
    json j{{"framerate", 60.0}, {"level", {{"id", 1}, {"name", "Stereo Madness"}}}, {"bot", {{"name", "xdBot"}, {"version", "1"}}}, {"inputs", json::array()}};
    for (int i = 0; i < 5; i++) { j["inputs"].push_back({{"frame", 60 * i}, {"btn", 1}, {"2p", false}, {"down", true}}); j["inputs"].push_back({{"frame", 60 * i + 3}, {"btn", 1}, {"2p", false}, {"down", false}}); }
    auto text = j.dump();
    for (auto& d : {json::to_msgpack(j), std::vector<uint8_t>(text.begin(), text.end())}) {
        Macro m = parseMacro(d);
        CHECK(m.format == 1 && m.levelId == 1 && m.fps == 60 && m.inputs.size() == 10);
        auto n = makeChart(m, {});
        CHECK(n.size() == 5 && n[4].t == 4);
    }
    CHECK(throws([] { parseMacro({}); }));
    CHECK(throws([] { parseMacro({'h', 'i'}); }));

    // spam, both players, all modes: one finger never has to repeat too fast and holds never overlap
    Macro spam;
    for (uint64_t i = 0; i < 3000; i++) {
        uint64_t f = i * (i % 200 < 100 ? 12 : 40), len = i % 17 == 0 ? 60 : 4;
        f = (spam.inputs.empty() ? 0 : spam.inputs.back().frame) + (i % 200 < 100 ? 8 : 40);
        spam.inputs.push_back({f, 1, false, true});
        spam.inputs.push_back({f + len, 1, false, false});
        if (i % 5 == 0) { spam.inputs.push_back({f + len, 1, true, true}); spam.inputs.push_back({f + len + 2, 1, true, false}); }
    }
    for (auto mode : {Lanes::Random, Lanes::Pattern, Lanes::Mixed}) for (uint32_t seed : {1u, 2u, 77u}) {
        ChartOptions o{mode, true, false, seed};
        auto n = makeChart(spam, o), again = makeChart(spam, o);
        std::array<double, 4> end{-9, -9, -9, -9};
        std::array<int, 4> used{};
        bool ok = true, same = n.size() == again.size();
        for (size_t i = 0; i < n.size(); i++) {
            auto l = size_t(n[i].lane);
            ok &= l < 4 && n[i].end >= n[i].t && n[i].t - end[l] >= 0.1099;
            same &= n[i].lane == again[i].lane;
            end[l] = n[i].end; used[l]++;
        }
        CHECK(ok); CHECK(same);
        for (int u : used) CHECK(u > int(n.size()) / 8);
    }
    ChartOptions thin{Lanes::Random, false, true, 1};
    auto t = makeChart(spam, thin);
    for (size_t i = 1; i < t.size(); i++) CHECK(t[i].t - t[i - 1].t >= 0.0749 && !t[i].hold());

    Song s = gd::parseSong("1~|~509762~|~2~|~Some Song~|~3~|~1~|~4~|~Someone~|~5~|~9~|~10~|~http%3A%2F%2Faudio.ngfiles.com%2F1%2Fa.mp3");
    CHECK(s.id == 509762 && s.title == "Some Song" && s.artist == "Someone" && s.url == "http://audio.ngfiles.com/1/a.mp3");
    std::string head = "kS38,1_40,kA13,12.5,kA15,0;1,1,2,15,3,15;", raw(400, '\0'), enc;
    for (int i = 0; i < 20000; i++) head += "1,1,2," + std::to_string(i * 30) + ",3,15;";
    raw.resize(head.size() + 100);
    z_stream z{};
    deflateInit2(&z, 9, Z_DEFLATED, 31, 8, Z_DEFAULT_STRATEGY);
    z.next_in = reinterpret_cast<Bytef*>(head.data()); z.avail_in = uInt(head.size());
    z.next_out = reinterpret_cast<Bytef*>(raw.data()); z.avail_out = uInt(raw.size());
    deflate(&z, Z_FINISH);
    raw.resize(z.total_out);
    deflateEnd(&z);
    const char* a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    uint32_t acc = 0; int bits = 0;
    for (unsigned char c : raw) { acc = acc << 8 | c; bits += 8; while (bits >= 6) enc += a[(acc >> (bits -= 6)) & 63]; }
    if (bits) enc += a[(acc << (6 - bits)) & 63];
    CHECK(gd::levelOffset(enc + "==") == 12.5);
    CHECK(gd::levelOffset("nonsense") == 0);
    std::string save = "<?xml version=\"1.0\"?><plist><dict><k>GLM_03</k><d>"
        "<k>55</k><d><k>kCEK</k><i>4</i><k>k1</k><i>55</i><k>k2</k><s>Other</s><k>k45</k><i>111</i></d>"
        "<k>77</k><d><k>kCEK</k><i>4</i><k>k1</k><i>77</i><k>k2</k><s>It&apos;s Mine</s><k>k4</k><s>" + enc + "</s><k>k45</k><i>509762</i></d>"
        "<k>78</k><d><k>kCEK</k><i>4</i><k>k1</k><i>78</i><k>k2</k><s>Track</s><k>k8</k><i>3</i></d></d></dict></plist>";
    std::string packed(save.size() + 200, '\0'), saved;
    z = {};
    deflateInit2(&z, 9, Z_DEFLATED, 31, 8, Z_DEFAULT_STRATEGY);
    z.next_in = reinterpret_cast<Bytef*>(save.data()); z.avail_in = uInt(save.size());
    z.next_out = reinterpret_cast<Bytef*>(packed.data()); z.avail_out = uInt(packed.size());
    deflate(&z, Z_FINISH);
    packed.resize(z.total_out);
    deflateEnd(&z);
    acc = 0; bits = 0;
    for (unsigned char c : packed) { acc = acc << 8 | c; bits += 8; while (bits >= 6) saved += char(a[(acc >> (bits -= 6)) & 63] ^ 11); }
    if (bits) saved += char(a[(acc << (6 - bits)) & 63] ^ 11);
    CHECK(gd::decodeSave(saved) == save);
    gd::SavedLevel l;
    CHECK(gd::findInSave(save, 77, "", l) && l.custom == 509762 && l.offset == 12.5);
    CHECK(gd::findInSave(save, 0, "its mine", l) && l.custom == 509762);
    CHECK(gd::findInSave(save, 78, "", l) && l.custom == 0 && l.track == 3);
    CHECK(!gd::findInSave(save, 5, "Other", l) && !gd::findInSave(save, 0, "", l));
    CHECK(gd::decodeSave("garbage").empty());
    CHECK(officialLevels().size() == 22);
    std::cout << (fails ? "failed\n" : "all good\n");
    return fails != 0;
}
