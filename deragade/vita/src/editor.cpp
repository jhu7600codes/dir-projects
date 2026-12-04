// port of core/editor/*.kt
#include "editor.hpp"
#include <chrono>
#include <cstdio>
#include <cstring>

namespace drg {

// ---------------------------------------------------------------- json write
static void jstr(std::string& o, const std::string& s) {
    o += '"';
    for (unsigned char c : s) {
        switch (c) {
        case '"': o += "\\\""; break;
        case '\\': o += "\\\\"; break;
        case '\n': o += "\\n"; break;
        case '\r': o += "\\r"; break;
        case '\t': o += "\\t"; break;
        default:
            if (c < 0x20) { char b[8]; snprintf(b, sizeof b, "\\u%04x", c); o += b; }
            else o += char(c);
        }
    }
    o += '"';
}

static void jnum(std::string& o, double d) {
    if (d == std::floor(d) && std::fabs(d) < 1e15) { char b[32]; snprintf(b, sizeof b, "%lld", (long long)d); o += b; return; }
    char b[48]; snprintf(b, sizeof b, "%.4f", d);
    std::string s = b;
    while (!s.empty() && s.back() == '0') s.pop_back();
    if (!s.empty() && s.back() == '.') s.pop_back();
    o += s;
}

static void jw(std::string& o, const JVal& v) {
    switch (v.t) {
    case JVal::NUL: o += "null"; break;
    case JVal::NUM: jnum(o, v.n); break;
    case JVal::STR: jstr(o, v.s); break;
    case JVal::BOOL: o += v.b ? "true" : "false"; break;
    case JVal::ARR: {
        o += '[';
        for (size_t i = 0; i < v.a.size(); i++) { if (i) o += ','; jw(o, v.a[i]); }
        o += ']';
        break;
    }
    case JVal::OBJ: {
        o += '{';
        for (size_t i = 0; i < v.o.size(); i++) { if (i) o += ','; jstr(o, v.o[i].first); o += ':'; jw(o, v.o[i].second); }
        o += '}';
        break;
    }
    }
}

std::string jsonWrite(const JVal& v) { std::string o; jw(o, v); return o; }

// ---------------------------------------------------------------- json parse
namespace {
struct Reader {
    const std::string& s; size_t i = 0; bool ok = true;
    explicit Reader(const std::string& x) : s(x) {}
    void ws() { while (i < s.size() && isspace((unsigned char)s[i])) i++; }
    bool fail() { ok = false; return false; }
    bool value(JVal& v) {
        ws();
        if (i >= s.size()) return fail();
        char c = s[i];
        if (c == '{') return obj(v);
        if (c == '[') return arr(v);
        if (c == '"') { v.t = JVal::STR; return str(v.s); }
        if (s.compare(i, 4, "true") == 0) { i += 4; v = JVal::boolean(true); return true; }
        if (s.compare(i, 5, "false") == 0) { i += 5; v = JVal::boolean(false); return true; }
        if (s.compare(i, 4, "null") == 0) { i += 4; v = JVal(); return true; }
        if (c == '-' || isdigit((unsigned char)c)) {
            size_t st = i;
            while (i < s.size() && (isdigit((unsigned char)s[i]) || strchr("+-.eE", s[i]))) i++;
            char* end = nullptr;
            std::string n = s.substr(st, i - st);
            double d = strtod(n.c_str(), &end);
            if (!end || *end) return fail();
            v = JVal::num(d);
            return true;
        }
        return fail();
    }
    bool str(std::string& out) {
        i++;
        while (true) {
            if (i >= s.size()) return fail();
            char c = s[i++];
            if (c == '"') return true;
            if (c == '\\') {
                if (i >= s.size()) return fail();
                char e = s[i++];
                switch (e) {
                case 'n': out += '\n'; break;
                case 't': out += '\t'; break;
                case 'r': out += '\r'; break;
                case 'b': out += '\b'; break;
                case 'f': out += '\f'; break;
                case 'u': {
                    if (i + 4 > s.size()) return fail();
                    unsigned cp = unsigned(strtoul(s.substr(i, 4).c_str(), nullptr, 16));
                    i += 4;
                    // utf-8 encode (bmp only, enough for names)
                    if (cp < 0x80) out += char(cp);
                    else if (cp < 0x800) { out += char(0xC0 | (cp >> 6)); out += char(0x80 | (cp & 0x3F)); }
                    else { out += char(0xE0 | (cp >> 12)); out += char(0x80 | ((cp >> 6) & 0x3F)); out += char(0x80 | (cp & 0x3F)); }
                    break;
                }
                default: out += e;
                }
            } else out += c;
        }
    }
    bool obj(JVal& v) {
        v = JVal::obj(); i++; ws();
        if (i < s.size() && s[i] == '}') { i++; return true; }
        while (true) {
            ws();
            if (i >= s.size() || s[i] != '"') return fail();
            std::string k;
            if (!str(k)) return false;
            ws();
            if (i >= s.size() || s[i] != ':') return fail();
            i++;
            JVal x;
            if (!value(x)) return false;
            v.o.emplace_back(k, std::move(x));
            ws();
            if (i >= s.size()) return fail();
            char c = s[i++];
            if (c == ',') continue;
            if (c == '}') return true;
            return fail();
        }
    }
    bool arr(JVal& v) {
        v = JVal::arr(); i++; ws();
        if (i < s.size() && s[i] == ']') { i++; return true; }
        while (true) {
            JVal x;
            if (!value(x)) return false;
            v.a.push_back(std::move(x));
            ws();
            if (i >= s.size()) return fail();
            char c = s[i++];
            if (c == ',') continue;
            if (c == ']') return true;
            return fail();
        }
    }
};
} // namespace

bool jsonParse(const std::string& text, JVal& out) {
    Reader r(text);
    if (!r.value(out)) return false;
    r.ws();
    return r.ok && r.i == text.size();
}

// ---------------------------------------------------------------- event types
static const EvInfo INFOS[] = {
    {"BEAM", "beam", 0xFFFF2E6Eu, 0}, {"BAND", "band", 0xFFFF2E6Eu, 0}, {"LASER", "laser", 0xFFFF4AD8u, 0},
    {"SLASH", "slash", 0xFFFF2E4Au, 0}, {"BLOCK", "block", 0xFFFF6E8Eu, 1}, {"BAR", "bar", 0xFFFF6E8Eu, 1},
    {"RING", "ring", 0xFFFFA0C0u, 1}, {"SPOKES", "spokes", 0xFFFFA0C0u, 1}, {"ORB", "orb", 0xFFFFA0C0u, 1},
    {"RAM", "charge", 0xFFFF7A2Eu, 1}, {"SHIELD", "shield", 0xFF22E5FFu, 2}, {"SLOWMO", "slow-mo", 0xFFB48CFFu, 2},
    {"MAGNET", "magnet", 0xFFFFF27Au, 2}, {"CHUNK", "mode", 0xFFE040FFu, 3}, {"SHAKE", "shake", 0xFFFFFFFFu, 3},
    {"FLASH", "flash", 0xFFFFFFFFu, 3},
};
const EvInfo& evInfo(EvType t) { return INFOS[int(t)]; }
bool evTelegraphed(EvType t) { return t == EvType::BEAM || t == EvType::BAND || t == EvType::LASER || t == EvType::SLASH || t == EvType::SPOKES || t == EvType::RAM; }
bool evHasLen(EvType t) {
    return t == EvType::BEAM || t == EvType::BAND || t == EvType::LASER || t == EvType::SLASH || t == EvType::SPOKES ||
           t == EvType::BLOCK || t == EvType::BAR || t == EvType::ORB || t == EvType::RAM;
}
bool evHasAngle(EvType t) { return t == EvType::LASER || t == EvType::RING || t == EvType::SPOKES; }
bool evHasDir(EvType t) { return t == EvType::BLOCK || t == EvType::RAM || t == EvType::SPOKES; }
bool evPositional(EvType t) { return t != EvType::SHAKE && t != EvType::FLASH && t != EvType::CHUNK; }

double Ev::defaultLen(EvType t) {
    switch (t) {
    case EvType::BEAM: case EvType::BAND: return 0.5;
    case EvType::LASER: case EvType::SLASH: return 0.25;
    case EvType::SPOKES: return 6.0;
    case EvType::BLOCK: case EvType::BAR: return 2.4;
    case EvType::ORB: return 8.0;
    case EvType::RAM: return 1.6;
    case EvType::CHUNK: return 4.0;
    default: return 1.0;
    }
}

Ev::Ev(EvType t, double b) : type(t), beat(b), len(defaultLen(t)), count(t == EvType::SPOKES ? 2 : t == EvType::CHUNK ? 0 : 1) {}

JVal Ev::toJson() const {
    JVal m = JVal::obj();
    m.put("t", JVal::str(evInfo(type).id)).put("b", JVal::num(beat)).put("x", JVal::num(x)).put("y", JVal::num(y))
        .put("s", JVal::num(size)).put("a", JVal::num(angle)).put("d", JVal::num(dir)).put("w", JVal::num(warn))
        .put("l", JVal::num(len)).put("c", JVal::num(count));
    return m;
}

bool Ev::fromJson(const JVal& m, Ev& out) {
    std::string t = m.st("t", "");
    for (int i = 0; i < int(EvType::COUNT); i++) {
        if (t == INFOS[i].id) {
            EvType ty = EvType(i);
            out = Ev(ty, m.d("b", 0));
            out.x = m.d("x", 0.5); out.y = m.d("y", 0.5); out.size = m.d("s", 1.0); out.angle = m.d("a", 0.0);
            out.dir = m.i("d", 0); out.warn = m.d("w", 2.0); out.len = m.d("l", defaultLen(ty));
            out.count = m.i("c", ty == EvType::SPOKES ? 2 : ty == EvType::CHUNK ? 0 : 1);
            return true;
        }
    }
    return false;
}

namespace Palette {
const uint32_t colors[8] = {0xFF22E5FFu, 0xFFFF2E6Eu, 0xFFFFC23Au, 0xFF7CFF5Au, 0xFFB48CFFu, 0xFFFF7A2Eu, 0xFF4AF2C8u, 0xFFE040FFu};
const std::vector<std::string> backgrounds = {"grid", "streaks", "rings", "stars", "dots"};
const std::vector<std::string> styles = {"crown", "slasher", "infection", "freeze", "juggernaut", "hot potato", "blackout", "mirror", "sniper", "chaos", "boss", "tutorial", "menu"};
std::string chunkName(int i) { return modeByIndex(i)->name; }
int chunkCount() { return 9; }
}

// ---------------------------------------------------------------- level
std::string CustomLevel::newId() {
    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::system_clock::now().time_since_epoch()).count();
    char b[64];
    snprintf(b, sizeof b, "%llx-%d", (unsigned long long)ms, 1000 + int(ms % 9000));
    return b;
}

CustomLevel::CustomLevel() : id(newId()) {}

std::string CustomLevel::toJson() const {
    JVal m = JVal::obj();
    m.put("v", JVal::num(1)).put("id", JVal::str(id)).put("name", JVal::str(name)).put("creator", JVal::str(creator))
        .put("bpm", JVal::num(bpm)).put("style", JVal::str(style)).put("color", JVal::num(color)).put("bg", JVal::num(background))
        .put("bars", JVal::num(bars)).put("verified", JVal::boolean(verified)).put("online", JVal::str(onlineId));
    JVal ev = JVal::arr();
    for (auto& e : events) ev.a.push_back(e.toJson());
    m.put("events", ev);
    return jsonWrite(m);
}

bool CustomLevel::fromJson(const std::string& text, CustomLevel& out) {
    JVal m;
    if (!jsonParse(text, m) || m.t != JVal::OBJ) return false;
    CustomLevel l;
    l.id = m.st("id", newId());
    l.name = m.st("name", "untitled").substr(0, 32);
    l.creator = m.st("creator", "").substr(0, 20);
    l.bpm = clampv(m.d("bpm", 130.0), 60.0, 240.0);
    l.style = m.st("style", "crown");
    l.color = m.i("color", 0); l.background = m.i("bg", 0);
    l.bars = clampv(m.i("bars", 16), 1, 256);
    l.verified = m.bo("verified", false);
    l.onlineId = m.st("online", "");
    if (auto* ev = m.get("events")) {
        for (auto& x : ev->a) {
            if (int(l.events.size()) >= MAX_EVENTS) break;
            Ev e(EvType::BEAM, 0);
            if (x.t == JVal::OBJ && Ev::fromJson(x, e)) l.events.push_back(e);
        }
    }
    out = std::move(l);
    return true;
}

// ---------------------------------------------------------------- spawner
namespace Spawner {
std::vector<HazardP> hazards(const Ev& e, double aspect, const std::function<double(double)>& abs) {
    double x = clampv(e.x, 0.0, 1.0), y = clampv(e.y, 0.0, 1.0) * aspect, hit = abs(e.beat), sz = clampv(e.size, 0.3, 4.0);
    std::vector<HazardP> v;
    switch (e.type) {
    case EvType::BEAM: v.push_back(std::make_shared<Beam>(laneOf(x), hit, hit + e.len, e.warn)); break;
    case EvType::SLASH: v.push_back(std::make_shared<Beam>(laneOf(x), hit, hit + e.len, e.warn, Kind::SLASH)); break;
    case EvType::BAND: { double h = 0.16 * sz; v.push_back(std::make_shared<Band>(clampv(y - h / 2, 0.0, aspect - h), h, hit, hit + e.len, e.warn)); break; }
    case EvType::LASER: {
        double a = e.angle * PI / 180, dx = std::cos(a), dy = std::sin(a);
        v.push_back(std::make_shared<Laser>(x - dx * 3, y - dy * 3, dx, dy, hit, hit + e.len, e.warn));
        break;
    }
    case EvType::RING: v.push_back(std::make_shared<Ring>(x, y, hit, 0.32 * sz, 0.03, e.angle * PI / 180, 1.25)); break;
    case EvType::SPOKES:
        v.push_back(std::make_shared<Spokes>(x, y, clampv(e.count, 1, 6), 0.5 * sz, e.angle * PI / 180, e.dir % 2 == 0 ? 0.5 : -0.5, hit, hit + e.len, e.warn));
        break;
    case EvType::ORB: v.push_back(std::make_shared<Orb>(x, y, hit, e.len, 0.2)); break;
    case EvType::BLOCK: {
        double s = 0.1 * sz, cross = clampv(e.len, 0.5, 8.0);
        switch (e.dir % 4) {
        case 0: v.push_back(std::make_shared<Box>(x - s / 2, -s, s, s, 0.0, (aspect + s) / cross, hit)); break;
        case 1: v.push_back(std::make_shared<Box>(1.0, y - s / 2, s, s, -(1 + s) / cross, 0.0, hit)); break;
        case 2: v.push_back(std::make_shared<Box>(x - s / 2, aspect, s, s, 0.0, -(aspect + s) / cross, hit)); break;
        default: v.push_back(std::make_shared<Box>(-s, y - s / 2, s, s, (1 + s) / cross, 0.0, hit)); break;
        }
        break;
    }
    case EvType::BAR: {
        double h = 0.035, speed = (aspect + h) / clampv(e.len, 0.5, 8.0);
        double g0 = clampv(laneOf(x), 0, LANES - 2) * LANE_W, g1 = g0 + 2 * LANE_W;
        if (g0 > 0) v.push_back(std::make_shared<Box>(0.0, -h, g0, h, 0.0, speed, hit));
        if (g1 < 1.0) v.push_back(std::make_shared<Box>(g1, -h, 1.0 - g1, h, 0.0, speed, hit));
        break;
    }
    case EvType::RAM: {
        double cross = clampv(e.len, 0.6, 6.0);
        if (e.dir % 2 == 0) {
            int lane = clampv(laneOf(x), 0, LANES - 2);
            double h = 0.42;
            v.push_back(std::make_shared<Box>(lane * LANE_W, -h, 2 * LANE_W, h, 0.0, (aspect + h) / cross, hit, Kind::RAM));
        } else {
            double w = 0.45; bool left = e.dir % 4 == 3;
            double band = clampv(y - 0.15, 0.0, aspect - 0.3);
            v.push_back(std::make_shared<Box>(left ? -w : 1.0, band, w, 0.3, left ? (1 + w) / cross : -(1 + w) / cross, 0.0, hit, Kind::RAM));
        }
        break;
    }
    default: break;
    }
    return v;
}

bool power(const Ev& e, Power& out) {
    switch (e.type) {
    case EvType::SHIELD: out = Power::SHIELD; return true;
    case EvType::SLOWMO: out = Power::SLOWMO; return true;
    case EvType::MAGNET: out = Power::MAGNET; return true;
    default: return false;
    }
}
} // namespace Spawner

// ---------------------------------------------------------------- playback
namespace {
struct CustomMode : Mode {
    CustomLevel level; double from;
    std::vector<Ev> queue; size_t next = 0;
    struct Running { ModeP mode; int startBeat, endBeat; };
    std::vector<Running> chunks;
    static int chunkBars(const Ev& e) { return clampv(int(e.len), 1, 64); }
    CustomMode(const CustomLevel& l, double f) : Mode(l.name, l.creator.empty() ? "custom level" : "by " + l.creator, l.accent()), level(l), from(f) {
        for (auto& e : level.events)
            if (e.beat >= from - 0.001 || (e.type == EvType::CHUNK && e.beat + chunkBars(e) * 4 > from)) queue.push_back(e);
        std::stable_sort(queue.begin(), queue.end(), [](const Ev& a, const Ev& b) { return a.appears() < b.appears(); });
    }
    std::string musicStyle() const override { return level.style; }
    double now(Game& g) { return g.modeBeat() - Game::CARD_BEATS + from; }
    double absb(Game& g, double lb) { return g.modeStart + Game::CARD_BEATS + lb - from; }
    void update(Game& g, double dt) override {
        double t = now(g);
        while (next < queue.size() && queue[next].appears() <= t + 1e-6) fire(g, queue[next++]);
        for (auto& c : chunks) c.mode->update(g, dt);
    }
    void fire(Game& g, const Ev& e) {
        Power pw;
        switch (e.type) {
        case EvType::CHUNK: {
            ModeP m = modeByIndex(e.count);
            int start = int(e.beat);
            chunks.push_back({m, start, start + chunkBars(e) * 4});
            m->start(g);
            break;
        }
        case EvType::SHAKE: g.shake += 10.0 * e.size; break;
        case EvType::FLASH: g.flashT = 0.35 * e.size; g.flashColor = level.accent(); break;
        default:
            if (Spawner::power(e, pw)) g.spawnPickup(pw, e.x, e.y * g.aspect(), 8.0);
            else for (auto& h : Spawner::hazards(e, g.aspect(), [&](double b) { return absb(g, b); })) g.hazards.push_back(h);
        }
    }
    void onBeat(Game& g, int mb) override {
        int lb = int(mb - Game::CARD_BEATS + from);
        for (size_t i = 0; i < chunks.size();) {
            auto& c = chunks[i];
            if (lb >= c.endBeat) { c.mode->end(g); chunks.erase(chunks.begin() + i); continue; }
            c.mode->onBeat(g, Game::CARD_BEATS + (lb - c.startBeat));
            i++;
        }
    }
    void end(Game& g) override { for (auto& c : chunks) c.mode->end(g); chunks.clear(); }
};
} // namespace

ModeP makeCustomMode(const CustomLevel& level, double from) { return std::make_shared<CustomMode>(level, from); }

// ---------------------------------------------------------------- fairness
namespace Fairness {
bool noSafeSpot(Game& g, const std::vector<HazardP>& hazards) {
    double bps = g.bpm() / 60.0;
    std::vector<Hazard*> hz;
    for (auto& h : hazards) if (!dynamic_cast<Orb*>(h.get())) hz.push_back(h.get());
    if (hz.empty()) return false;
    double b0 = g.beat();
    for (int i = 0; i <= 10; i++) for (int j = 0; j <= 15; j++) {
        double x = 0.04 + i * 0.092, y = 0.04 + j * (g.aspect() - 0.08) / 15;
        bool ok = true;
        for (int k = 0; k <= 4 && ok; k++) {
            double b = b0 + k * 0.35 / 4 * bps;
            for (auto* h : hz) if (h->hits(x, y, g.player.r, b)) { ok = false; break; }
        }
        if (ok) return false;
    }
    return true;
}

namespace {
struct StepClock : BeatClock {
    double b = 0, tempo = 120;
    std::vector<std::pair<double, double>> pending;
    double beat() override { return b; }
    double bpm() override { return tempo; }
    void setTempo(double bpm, double at, bool) override {
        pending.emplace_back(at, bpm);
        std::sort(pending.begin(), pending.end());
    }
    void advance(double dt) {
        b += dt * tempo / 60;
        while (!pending.empty() && b >= pending[0].first) { tempo = pending[0].second; pending.erase(pending.begin()); }
    }
};
} // namespace

std::vector<double> check(const CustomLevel& level, double aspect) {
    StepClock clock;
    Game g(clock, [](Fx) {}, 1);
    g.setAspect(aspect);
    g.cheats.invincible = true;
    g.startCustom(level, 0, true);
    std::vector<double> out;
    double dt = 1.0 / 30, checkT = 0, lastBad = -99;
    int guard = 0;
    while (g.state != State::WON && g.state != State::DEAD && guard++ < 200000) {
        clock.advance(dt);
        g.update(dt);
        checkT -= dt;
        if (checkT <= 0 && g.state == State::PLAY) {
            checkT = 0.1;
            if (noSafeSpot(g, g.hazards)) {
                double lb = g.modeBeat() - Game::CARD_BEATS;
                if (lb - lastBad > 1.0) out.push_back(lb);
                lastBad = lb;
            }
        }
    }
    return out;
}
} // namespace Fairness

// ---------------------------------------------------------------- local levels
std::vector<CustomLevel> LocalLevels::all() {
    std::vector<CustomLevel> v;
    for (auto& n : files_.list("levels")) {
        if (n.size() < 5 || n.substr(n.size() - 5) != ".json") continue;
        std::string t;
        CustomLevel l;
        if (files_.read("levels", n, t) && CustomLevel::fromJson(t, l)) v.push_back(std::move(l));
    }
    std::sort(v.begin(), v.end(), [](const CustomLevel& a, const CustomLevel& b) { return a.id > b.id; });
    return v;
}
bool LocalLevels::load(const std::string& id, CustomLevel& out) {
    std::string t;
    return files_.read("levels", id + ".json", t) && CustomLevel::fromJson(t, out);
}
void LocalLevels::save(const CustomLevel& l) { files_.write("levels", l.id + ".json", l.toJson()); }
void LocalLevels::remove(const std::string& id) { files_.remove("levels", id + ".json"); }
bool LocalLevels::sameContent(const CustomLevel& a, const CustomLevel& b) {
    CustomLevel x = a, y = b;
    x.verified = y.verified = false;
    x.onlineId.clear(); y.onlineId.clear();
    return x.toJson() == y.toJson();
}

} // namespace drg
