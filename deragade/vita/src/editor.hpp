// port of core/editor/*.kt: json, the custom level format, spawner, playback, fairness, local storage
#pragma once
#include "logic.hpp"
#include <map>

namespace drg {

// ---------------------------------------------------------------- json
struct JVal {
    enum T { NUL, NUM, STR, BOOL, ARR, OBJ } t = NUL;
    double n = 0; std::string s; bool b = false;
    std::vector<JVal> a;
    std::vector<std::pair<std::string, JVal>> o;
    static JVal num(double v) { JVal j; j.t = NUM; j.n = v; return j; }
    static JVal str(std::string v) { JVal j; j.t = STR; j.s = std::move(v); return j; }
    static JVal boolean(bool v) { JVal j; j.t = BOOL; j.b = v; return j; }
    static JVal arr() { JVal j; j.t = ARR; return j; }
    static JVal obj() { JVal j; j.t = OBJ; return j; }
    const JVal* get(const std::string& k) const { for (auto& kv : o) if (kv.first == k) return &kv.second; return nullptr; }
    JVal& put(const std::string& k, JVal v) { o.emplace_back(k, std::move(v)); return *this; }
    double d(const std::string& k, double def) const { auto* v = get(k); return v && v->t == NUM ? v->n : def; }
    int i(const std::string& k, int def) const { auto* v = get(k); return v && v->t == NUM ? int(v->n) : def; }
    std::string st(const std::string& k, const std::string& def) const { auto* v = get(k); return v && v->t == STR ? v->s : def; }
    bool bo(const std::string& k, bool def) const { auto* v = get(k); return v && v->t == BOOL ? v->b : def; }
};
std::string jsonWrite(const JVal& v);
bool jsonParse(const std::string& text, JVal& out);

// ---------------------------------------------------------------- events
enum class EvType { BEAM, BAND, LASER, SLASH, BLOCK, BAR, RING, SPOKES, ORB, RAM, SHIELD, SLOWMO, MAGNET, CHUNK, SHAKE, FLASH, COUNT };
struct EvInfo { const char* id; const char* label; uint32_t color; int row; };
const EvInfo& evInfo(EvType t);
bool evTelegraphed(EvType t);
bool evHasLen(EvType t);
bool evHasAngle(EvType t);
bool evHasDir(EvType t);
bool evPositional(EvType t);

struct Ev {
    EvType type; double beat;
    double x = 0.5, y = 0.5, size = 1.0, angle = 0.0; int dir = 0; double warn = 2.0, len; int count;
    Ev(EvType t, double b);
    double appears() const { return evTelegraphed(type) ? beat - warn : beat; }
    JVal toJson() const;
    static bool fromJson(const JVal& m, Ev& out);
    static double defaultLen(EvType t);
};

namespace Palette {
extern const uint32_t colors[8];
extern const std::vector<std::string> backgrounds;
extern const std::vector<std::string> styles;
std::string chunkName(int i);
int chunkCount();
}

struct CustomLevel {
    std::string id, name = "untitled", creator;
    double bpm = 130; std::string style = "crown";
    int color = 0, background = 0, bars = 16;
    bool verified = false;
    std::string onlineId;
    std::vector<Ev> events;
    CustomLevel();
    uint32_t accent() const { return Palette::colors[clampv(color, 0, 7)]; }
    int beats() const { return bars * 4; }
    std::string toJson() const;
    static bool fromJson(const std::string& text, CustomLevel& out);
    static std::string newId();
    static constexpr int MAX_EVENTS = 3000;
};

namespace Spawner {
std::vector<HazardP> hazards(const Ev& e, double aspect, const std::function<double(double)>& abs);
bool power(const Ev& e, Power& out);
}

ModeP makeCustomMode(const CustomLevel& level, double from);

namespace Fairness {
bool noSafeSpot(Game& g, const std::vector<HazardP>& hazards);
std::vector<double> check(const CustomLevel& level, double aspect = 1.9);
}

struct Files {
    virtual ~Files() = default;
    virtual std::vector<std::string> list(const std::string& dir) = 0;
    virtual bool read(const std::string& dir, const std::string& name, std::string& out) = 0;
    virtual void write(const std::string& dir, const std::string& name, const std::string& text) = 0;
    virtual void remove(const std::string& dir, const std::string& name) = 0;
};

class LocalLevels {
public:
    explicit LocalLevels(Files& f) : files_(f) {}
    std::vector<CustomLevel> all();
    bool load(const std::string& id, CustomLevel& out);
    void save(const CustomLevel& l);
    void remove(const std::string& id);
    static bool sameContent(const CustomLevel& a, const CustomLevel& b);
private:
    Files& files_;
};

} // namespace drg
