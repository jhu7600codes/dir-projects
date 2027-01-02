#include "macro.hpp"
#include <algorithm>
#include <bit>
#include <cmath>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <nlohmann/json.hpp>
#include <stdexcept>

using json = nlohmann::json;
namespace {
struct Reader {
    const uint8_t *p, *end;
    size_t left() const { return end - p; }
    uint8_t byte() {
        if (p == end) throw std::runtime_error("this macro is cut off, try exporting it again");
        return *p++;
    }
    // negative ints are written sign extended to 64 bits, so always read up to 10 bytes
    uint64_t varint() {
        uint64_t v = 0;
        for (int shift = 0; shift < 70; shift += 7) {
            uint8_t b = byte();
            if (shift < 64) v |= uint64_t(b & 0x7f) << shift;
            if (!(b & 0x80)) return v;
        }
        throw std::runtime_error("this macro has a broken number in it");
    }
    void skip(uint64_t n) {
        if (n > left()) throw std::runtime_error("this macro is cut off, try exporting it again");
        p += n;
    }
    std::string str() {
        uint64_t n = varint();
        auto s = p;
        skip(n);
        return std::string(s, p);
    }
    template <class T, class U> T flt() {  // big endian
        U u = 0;
        for (size_t i = 0; i < sizeof(T); i++) u = (u << 8) | byte();
        return std::bit_cast<T>(u);
    }
};

Macro parseV2(Reader r) {
    Macro m;
    m.format = 2;
    r.skip(3);
    if (r.varint() != 2) throw std::runtime_error("this macro uses a newer gdr version than i know");
    bool inputExt = !r.str().empty();
    m.author = r.str();
    r.str();                     // description
    r.flt<float, uint32_t>();    // duration
    r.varint();                  // game version
    m.fps = r.flt<double, uint64_t>();
    r.varint(); r.varint(); r.varint();  // seed, coins, ldm
    m.platformer = r.varint();
    m.bot = r.str();
    r.varint();
    m.levelId = uint32_t(r.varint());
    m.levelName = r.str();
    r.skip(r.varint());          // replay extension
    for (uint64_t n = r.varint(); n--;) r.varint();  // deaths
    uint64_t total = r.varint(), p1 = r.varint(), frame = 0;
    if (total > r.left() || p1 > total) throw std::runtime_error("this macro has a broken input count");
    m.inputs.reserve(total);
    for (uint64_t i = 0; i < total; i++) {
        if (i == p1) frame = 0;
        uint64_t v = r.varint();
        Input in;
        in.down = v & 1;
        if (m.platformer) in.button = (v >> 1) & 3;
        frame += v >> (m.platformer ? 3 : 1);
        in.frame = frame;
        in.p2 = i >= p1;
        if (inputExt) r.skip(r.varint());
        m.inputs.push_back(in);
    }
    return m;
}

template <class T> T get(const json& j, const char* key, T def) {
    auto it = j.find(key);
    if (it == j.end()) return def;
    if constexpr (std::is_same_v<T, std::string>) return it->is_string() ? it->template get<T>() : def;
    else if constexpr (std::is_same_v<T, bool>) return it->is_boolean() ? it->template get<bool>() : it->is_number() ? it->template get<double>() != 0 : def;
    else return it->is_number() ? it->template get<T>() : def;
}

Macro parseV1(const std::vector<uint8_t>& d) {
    size_t i = 0;
    while (i < d.size() && isspace(d[i])) i++;
    json j = i < d.size() && d[i] == '{' ? json::parse(d, nullptr, false) : json::from_msgpack(d, true, false);
    if (!j.is_object() || !j.contains("inputs") || !j["inputs"].is_array())
        throw std::runtime_error("this isn't a gdr macro. export it as .gdr in eclipse");
    Macro m;
    m.format = 1;
    m.author = get<std::string>(j, "author", "");
    m.fps = get<double>(j, "framerate", 240);
    if (j.contains("bot") && j["bot"].is_object()) m.bot = get<std::string>(j["bot"], "name", "");
    if (j.contains("level") && j["level"].is_object()) {
        m.levelId = uint32_t(std::clamp(get<double>(j["level"], "id", 0), 0., 4294967295.));
        m.levelName = get<std::string>(j["level"], "name", "");
    }
    for (auto& e : j["inputs"]) {
        if (!e.is_object()) continue;
        double f = get<double>(e, "frame", -1);
        if (!(f >= 0 && f < 1e12)) continue;
        Input in;
        in.frame = uint64_t(f);
        in.button = get<int>(e, "btn", 1);
        in.p2 = get<bool>(e, "2p", false);
        in.down = get<bool>(e, "down", false);
        m.platformer |= in.button > 1;
        m.inputs.push_back(in);
    }
    return m;
}
}  // namespace

Macro parseMacro(const std::vector<uint8_t>& d) {
    bool v2 = d.size() > 3 && !memcmp(d.data(), "GDR", 3);
    Macro m = v2 ? parseV2({d.data(), d.data() + d.size()}) : parseV1(d);
    if (!std::isfinite(m.fps) || m.fps < 1 || m.fps > 1e6) throw std::runtime_error("this macro has a broken framerate");
    std::stable_sort(m.inputs.begin(), m.inputs.end(), [](auto& a, auto& b) { return a.frame < b.frame; });
    if (std::none_of(m.inputs.begin(), m.inputs.end(), [](auto& i) { return i.down; }))
        throw std::runtime_error("this macro has no clicks in it");
    if (m.length() > 6 * 3600) throw std::runtime_error("this macro is way too long");
    return m;
}

Macro loadMacro(const std::string& path) {
    std::error_code ec;
    auto size = std::filesystem::file_size(path, ec);
    std::ifstream f(path, std::ios::binary);
    if (ec || !f) throw std::runtime_error("can't open that file");
    if (size > 200u << 20) throw std::runtime_error("that file is too big to be a macro");
    std::vector<uint8_t> d(size);
    f.read(reinterpret_cast<char*>(d.data()), size);
    Macro m = parseMacro(d);
    m.path = path;
    if (m.levelName.empty()) {
        m.levelName = std::filesystem::path(path).filename().string();
        if (auto p = m.levelName.find(".gdr"); p != std::string::npos && p) m.levelName.resize(p);
    }
    return m;
}
