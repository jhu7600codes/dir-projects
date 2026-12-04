// game logic, ported 1:1 from core/logic/*.kt (Entities, Game, Difficulty, Modes, Bosses, Levels)
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <ctime>
#include <functional>
#include <memory>
#include <random>
#include <set>
#include <string>
#include <vector>

namespace drg {

constexpr int LANES = 4;
constexpr double LANE_W = 1.0 / LANES;
inline double laneX(int lane) { return (lane + 0.5) * LANE_W; }
inline int laneOf(double x) { int l = int(x / LANE_W); return l < 0 ? 0 : l > LANES - 1 ? LANES - 1 : l; }
template <class T> T clampv(T v, T lo, T hi) { return v < lo ? lo : v > hi ? hi : v; }
constexpr double PI = 3.14159265358979323846;

/** kotlin.random-like helper on a fixed generator */
struct Rng {
    std::mt19937_64 g;
    explicit Rng(uint64_t seed = 1) : g(seed) {}
    void seed(uint64_t s) { g.seed(s); }
    double nextDouble() { return (g() >> 11) * (1.0 / 9007199254740992.0); }
    int nextInt(int n) { return n <= 0 ? 0 : int(g() % uint64_t(n)); }
    bool nextBoolean() { return (g() >> 63) != 0; }
    template <class T> void shuffle(std::vector<T>& v) { std::shuffle(v.begin(), v.end(), g); }
};

enum class Kind { NORMAL, SLASH, ICE, RAM };

struct Hazard {
    Kind kind;
    double born = NAN;
    bool touched = false, grazing = false;
    explicit Hazard(Kind k) : kind(k) {}
    virtual ~Hazard() = default;
    virtual bool hits(double px, double py, double pr, double beat) const = 0;
    virtual bool gone(double beat, double aspect) const = 0;
    virtual void step(double dt, double bps, double px, double py) {}
    virtual bool warning(double beat) const { return false; }
    virtual const char* name() const = 0;
};
using HazardP = std::shared_ptr<Hazard>;

struct Beam : Hazard {
    int lane; double start, end, warn;
    Beam(int l, double s, double e, double w = 1.0, Kind k = Kind::NORMAL) : Hazard(k), lane(l), start(s), end(e), warn(w) {}
    bool active(double b) const { return b >= start && b <= end; }
    bool warning(double b) const override { return b >= start - warn && b < start; }
    bool covers(double x, double r) const { double l = lane * LANE_W; return x + r * 0.6 > l && x - r * 0.6 < l + LANE_W; }
    bool hits(double px, double, double pr, double b) const override { return active(b) && covers(px, pr); }
    bool gone(double b, double) const override { return b > end; }
    const char* name() const override { return "Beam"; }
};

struct Band : Hazard {
    double y0, h, start, end, warn;
    Band(double y, double hh, double s, double e, double w) : Hazard(Kind::NORMAL), y0(y), h(hh), start(s), end(e), warn(w) {}
    bool active(double b) const { return b >= start && b <= end; }
    bool warning(double b) const override { return b >= start - warn && b < start; }
    bool covers(double y, double r) const { return y + r * 0.6 > y0 && y - r * 0.6 < y0 + h; }
    bool hits(double, double py, double pr, double b) const override { return active(b) && covers(py, pr); }
    bool gone(double b, double) const override { return b > end; }
    const char* name() const override { return "Band"; }
};

struct Box : Hazard {
    double x0, y0, w, h, vx, vy, spawn;
    Box(double x, double y, double ww, double hh, double vxx, double vyy, double sp, Kind k = Kind::NORMAL)
        : Hazard(k), x0(x), y0(y), w(ww), h(hh), vx(vxx), vy(vyy), spawn(sp) {}
    double x(double b) const { return x0 + (b - spawn) * vx; }
    double y(double b) const { return y0 + (b - spawn) * vy; }
    bool hits(double px, double py, double pr, double b) const override {
        double xx = x(b), yy = y(b);
        double cx = clampv(px, xx, xx + w), cy = clampv(py, yy, yy + h);
        double dx = px - cx, dy = py - cy;
        return dx * dx + dy * dy < pr * pr * 0.8;
    }
    bool gone(double b, double aspect) const override {
        double xx = x(b), yy = y(b);
        return (vy > 0 && yy > aspect + 0.05) || (vy < 0 && yy + h < -0.05) || (vx > 0 && xx > 1.05) || (vx < 0 && xx + w < -0.05);
    }
    const char* name() const override { return "Box"; }
};

struct Ring : Hazard {
    double cx, cy, spawn, speed, thick, gapAngle, gapWidth;
    Ring(double x, double y, double sp, double spd, double th, double ga, double gw)
        : Hazard(Kind::NORMAL), cx(x), cy(y), spawn(sp), speed(spd), thick(th), gapAngle(ga), gapWidth(gw) {}
    double radius(double b) const { return (b - spawn) * speed; }
    bool inGap(double px, double py) const {
        double d = std::atan2(py - cy, px - cx) - gapAngle;
        while (d > PI) d -= 2 * PI;
        while (d < -PI) d += 2 * PI;
        return std::fabs(d) < gapWidth / 2;
    }
    bool hits(double px, double py, double pr, double b) const override {
        double r = radius(b);
        if (r <= 0) return false;
        double d = std::hypot(px - cx, py - cy);
        return std::fabs(d - r) < thick / 2 + pr * 0.6 && !inGap(px, py);
    }
    bool gone(double b, double) const override { return radius(b) > 2.2; }
    const char* name() const override { return "Ring"; }
};

struct Spokes : Hazard {
    double cx, cy; int arms; double len, angle0, spin, start, end, warn;
    Spokes(double x, double y, int a, double l, double a0, double sp, double s, double e, double w)
        : Hazard(Kind::NORMAL), cx(x), cy(y), arms(a), len(l), angle0(a0), spin(sp), start(s), end(e), warn(w) {}
    bool active(double b) const { return b >= start && b <= end; }
    bool warning(double b) const override { return b >= start - warn && b < start; }
    double angle(double b) const { return angle0 + std::max(0.0, b - start) * spin; }
    bool hits(double px, double py, double pr, double b) const override {
        if (!active(b)) return false;
        double dx = px - cx, dy = py - cy, d = std::hypot(dx, dy);
        if (d > len + pr || d < 0.03) return false;
        double a = std::atan2(dy, dx);
        for (int k = 0; k < arms; k++) {
            double diff = a - (angle(b) + k * 2 * PI / arms);
            while (diff > PI) diff -= 2 * PI;
            while (diff < -PI) diff += 2 * PI;
            if (std::fabs(diff) * d < 0.014 + pr * 0.6) return true;
        }
        return false;
    }
    bool gone(double b, double) const override { return b > end; }
    const char* name() const override { return "Spokes"; }
};

struct Orb : Hazard {
    double x, y, spawn, life, speed, vx = 0, vy = 0, r = 0.026;
    Orb(double xx, double yy, double sp, double l, double spd) : Hazard(Kind::NORMAL), x(xx), y(yy), spawn(sp), life(l), speed(spd) {}
    void step(double dt, double, double px, double py) override {
        double dx = px - x, dy = py - y, d = std::max(0.001, std::hypot(dx, dy));
        vx += (dx / d * speed - vx) * std::min(1.0, dt * 1.4);
        vy += (dy / d * speed - vy) * std::min(1.0, dt * 1.4);
        x += vx * dt; y += vy * dt;
    }
    bool hits(double px, double py, double pr, double b) const override {
        if (b < spawn + 0.75) return false;
        double rr = (pr + r) * 0.85;
        return (px - x) * (px - x) + (py - y) * (py - y) < rr * rr;
    }
    bool warning(double b) const override { return b < spawn + 0.75; }
    bool gone(double b, double) const override { return b > spawn + life; }
    const char* name() const override { return "Orb"; }
};

struct Shot : Hazard {
    double x0, y0, vx, vy, spawn, r;
    Shot(double x, double y, double vxx, double vyy, double sp, double rr, Kind k = Kind::NORMAL)
        : Hazard(k), x0(x), y0(y), vx(vxx), vy(vyy), spawn(sp), r(rr) {}
    double x(double b) const { return x0 + (b - spawn) * vx; }
    double y(double b) const { return y0 + (b - spawn) * vy; }
    bool hits(double px, double py, double pr, double b) const override {
        double dx = px - x(b), dy = py - y(b), rr = (pr + r) * 0.85;
        return dx * dx + dy * dy < rr * rr;
    }
    bool gone(double b, double aspect) const override { double xx = x(b), yy = y(b); return xx < -0.2 || xx > 1.2 || yy < -0.5 || yy > aspect + 0.2; }
    const char* name() const override { return "Shot"; }
};

struct Laser : Hazard {
    double ax, ay, dx, dy, start, end, warn;
    Laser(double a, double b, double c, double d, double s, double e, double w) : Hazard(Kind::NORMAL), ax(a), ay(b), dx(c), dy(d), start(s), end(e), warn(w) {}
    bool active(double b) const { return b >= start && b <= end; }
    bool warning(double b) const override { return b >= start - warn && b < start; }
    double dist(double px, double py) const {
        double t = std::max(0.0, (px - ax) * dx + (py - ay) * dy);
        return std::hypot(px - (ax + dx * t), py - (ay + dy * t));
    }
    bool hits(double px, double py, double pr, double b) const override { return active(b) && dist(px, py) < pr * 0.8 + 0.012; }
    bool gone(double b, double) const override { return b > end; }
    const char* name() const override { return "Laser"; }
};

struct Blast : Hazard {
    double x, y, r, start, end, warn;
    Blast(double xx, double yy, double rr, double s, double e, double w) : Hazard(Kind::NORMAL), x(xx), y(yy), r(rr), start(s), end(e), warn(w) {}
    bool active(double b) const { return b >= start && b <= end; }
    bool warning(double b) const override { return b >= start - warn && b < start; }
    bool hits(double px, double py, double pr, double b) const override { return active(b) && std::hypot(px - x, py - y) < r + pr * 0.6; }
    bool gone(double b, double) const override { return b > end; }
    const char* name() const override { return "Blast"; }
};

enum class Power { SHIELD, SLOWMO, MAGNET, CURE };
struct Pickup { Power type; double x, y, spawn, life = 8.0; };

struct Player {
    double x = 0.5, y = 1.0, r = 0.028;
    double dashFrom = 0.5, dashTo = 0.5, dashFromY = 1.0, dashToY = 1.0, dashAnim = 1.0;
    double iframes = 0, invuln = 0;
    int frozenTaps = 0;
    bool frozen() const { return frozenTaps > 0; }
    bool safe() const { return iframes > 0 || invuln > 0; }
};

struct Slasher { double x, y; int targetLane = -1; };
struct Decoy { double x, y, vx, vy; };
struct SwarmBit { double x, y, vx = 0, vy = 0; };
struct Burst { double x, y; uint32_t color; int count; double power; };

struct Stats {
    int perfects = 0, phased = 0, maxCombo = 0, dashes = 0; double dragDist = 0;
    int kills = 0, thaws = 0, powerups = 0, bombPasses = 0, hitsTaken = 0, modesCleared = 0, cleanModes = 0;
    double maxBpm = 0; int nearMisses = 0;
    std::set<std::string> cleared, clearedClean;
};

struct Boss {
    std::string name; uint32_t color; int phases;
    double x = 0.5, y = 0.16; int phase = 0; double hurtT = 0, life = 1; bool dead = false;
};

// ------------------------------------------------------------------ settings-ish enums

struct Difficulty { const char* label; const char* blurb; int health; double density, bpmMul, invuln; };
extern const Difficulty DIFFICULTIES[3];
enum DiffId { CHILL = 0, NORMAL = 1, HARD = 2 };

enum class Modifier { NONE, FAST, GLASS, NO_REGEN, DENSE, SHIELDED };
const char* modifierLabel(Modifier m);
const char* modifierBlurb(Modifier m);
Modifier modifierForDay(int64_t seed);

struct Cheats {
    bool invincible = false, slowWorld = false, freeShield = false, unlockAll = false;
    int startMode = 0;
    bool any() const { return invincible || slowWorld || freeShield || unlockAll || startMode > 0; }
};

enum class Fx { DASH, PERFECT, HIT, SLASH, DEATH, FREEZE, THAW, PICKUP, KILL, MODE, SHIELD_POP, START, WIN, BOMB, UNLOCK, CLICK, NEAR, BOSS };
enum class State { MENU, COUNTDOWN, PLAY, DEAD, WON };
enum class RunKind { ENDLESS, LEVEL, TUTORIAL, DAILY, CUSTOM };

struct BeatClock {
    virtual ~BeatClock() = default;
    virtual double beat() = 0;
    virtual double bpm() = 0;
    virtual void setTempo(double bpm, double atBeat, bool slow = false) = 0;
    virtual void music(const std::string& style, int64_t seed, double atBeat) {}
};

class Game;

class Mode {
public:
    std::string name, tagline; uint32_t color;
    bool inChaos = false;
    Mode(std::string n, std::string t, uint32_t c) : name(std::move(n)), tagline(std::move(t)), color(c) {}
    virtual ~Mode() = default;
    virtual void start(Game& g) {}
    virtual void onBeat(Game& g, int mb) {}
    virtual void update(Game& g, double dt) {}
    virtual void end(Game& g) {}
    virtual std::vector<std::string> names() const { return {name}; }
    virtual std::string musicStyle() const { return name; }
protected:
    int tier(Game& g) const;
    int every(int n) const { return inChaos ? n * 2 : n; }
    static int t(int mb);
};
using ModeP = std::shared_ptr<Mode>;
using ModeFactory = std::function<ModeP()>;

struct Segment { int bars; ModeFactory make; };
struct LevelDef {
    int id; std::string name, blurb; double bpm, bpmStep; int64_t seed;
    std::vector<Segment> segments; bool boss = false;
};

struct CustomLevel; // editor.hpp

class Game {
public:
    static constexpr int MODE_BEATS = 64, CARD_BEATS = 4;
    static constexpr double START_BPM = 134.0, BPM_STEP = 5.0, MENU_BPM = 118.0;
    static constexpr int REGEN_BEATS = 24;
    static constexpr double PERFECT_WINDOW = 0.13, GRAZE = 2.4, DASH_IFRAMES = 0.24, DASH_SLIDE = 0.1, DASH_DIST = 0.3, DASH_COOLDOWN = 0.42;
    static constexpr int SCAR_HEAL_BEATS = 16, FREEZE_TAPS = 4;
    static constexpr double SLOW_FACTOR = 0.6, CHEAT_SLOW = 0.75;

    Game(BeatClock& clock, std::function<void(Fx)> sink, uint64_t seed);

    Rng rng;
    double aspect() const { return aspect_; }
    void setAspect(double v) { aspect_ = v; player.y = clampv(player.y, player.r, v - player.r); }

    State state = State::MENU;
    RunKind kind = RunKind::ENDLESS;
    std::shared_ptr<LevelDef> level;
    Cheats cheats;
    int difficulty = NORMAL;
    Modifier modifier = Modifier::NONE;
    int64_t dailySeed = 0;
    int tierBoost = 0;
    double chaosFactor = 1.0;
    int maxHealth() const { return modifier == Modifier::GLASS ? 2 : DIFFICULTIES[difficulty].health; }
    double density() const { return DIFFICULTIES[difficulty].density * chaosFactor * (modifier == Modifier::DENSE ? 1.45 : 1.0); }
    double hitInvuln() const { return DIFFICULTIES[difficulty].invuln; }
    Stats stats;

    Player player;
    std::vector<HazardP> hazards;
    std::vector<Pickup> pickups;
    std::vector<Burst> bursts;

    std::unique_ptr<Slasher> slasher;
    std::vector<SwarmBit> swarm;
    int infected[LANES] = {0, 0, 0, 0};
    bool crown = false;
    int jugWarnLane = -1; double jugWarnUntil = 0, jugWarnBand = -1;
    bool dark = false, mirrorDrag = false, flipY = false;
    double dirX = 0, dirY = -1;
    std::vector<Decoy> decoys;
    int bombHolder = -2; double bombFuse = 0;
    std::string hint;
    std::unique_ptr<Boss> boss;
    double nearT = 0;
    std::string lastHitBy;
    int modeSwaps = 0;

    int64_t score = 0, best = 0;
    int combo = 0, health = 5, slashHits = 0;
    bool shield = false; int magnet = 0;
    /** seconds until the next dash is ready, and where the shard was during it (afterimages) */
    double dashCooldown = 0;
    std::vector<std::pair<double, double>> afterimages;
    double slowUntil = -1, shake = 0, hurtT = 0, flashT = 0;
    uint32_t flashColor = 0xFFFFFFFFu;
    std::shared_ptr<CustomLevel> custom;
    bool practice = false; double customFrom = 0;
    std::string lastJudge; double judgeT = 0, deadT = 0;
    bool paused = false;

    ModeP mode;
    int modeIndex = 0;
    double modeStart = 0; int modeLen = MODE_BEATS;
    double startBeat = 0, baseBpm = START_BPM;
    double curBeat = 0;

    double beat() { return clock_.beat(); }
    double bpm() { return clock_.bpm(); }
    double modeBeat() { return beat() - modeStart; }
    bool cardShowing() { return state == State::PLAY && kind != RunKind::TUTORIAL && modeBeat() < CARD_BEATS; }
    int countdown() { return state == State::COUNTDOWN ? int(std::ceil(startBeat - beat())) : 0; }
    bool slow() { return beat() < slowUntil; }
    bool inRun() const { return state == State::COUNTDOWN || state == State::PLAY; }
    int playerLane() const { return laneOf(player.x); }
    int totalModes() const { return (kind == RunKind::LEVEL || kind == RunKind::CUSTOM) && level ? int(level->segments.size()) : 0; }
    double levelProgress();

    // input
    void tap();
    void drag(double dx, double dy);
    void dash();
    bool onBeat();
    double beatOffsetSec();

    // flow
    void startEndless();
    void startLevel(std::shared_ptr<LevelDef> l);
    void startTutorial();
    void startDaily(int64_t seed);
    void startCustom(const CustomLevel& lvl, double from = 0, bool practice = false);
    void quit();
    void win();
    void die();
    void damage(Kind k);
    void fx(Fx e) { sink_(e); }

    // spawn helpers
    bool roll(double p = 1.0) { return rng.nextDouble() < p * density(); }
    void dropBlock(int lane = -1, double beatsToCross = 2.0, double size = 0.12);
    void dropBar(int gapLane, double beatsToCross = 2.5);
    void slide(bool fromLeft, double y = -1, double beatsToCross = 2.4, double size = 0.1);
    void rise(int lane = -1, double beatsToCross = 2.4, double size = 0.1);
    void band(double y0, double h = 0.16, double inBeats = 2.0, double length = 0.5);
    void ring(double cx, double cy, double speed = 0.32);
    void spokes(double cx, double cy, int arms = 2, double len = 0.5, double inBeats = 2.0, double beats = 6.0);
    void orb(int fromTop = -1);
    void beam(int lane, double inBeats, double length = 0.5, Kind k = Kind::NORMAL);
    void spawnPickup(Power t, double x = -1, double y = -1, double life = 8.0);
    enum Debris { DROP, SIDE, RISE, BAND, RING, SPOKES, ORB, BAR };
    void debris(std::initializer_list<Debris> kinds);

    void update(double dt);

private:
    BeatClock& clock_;
    std::function<void(Fx)> sink_;
    double aspect_ = 1.5;
    int lastBeat_ = 0;
    double lastHitBeat_ = 0, lastSlashBeat_ = 0;
    int hitsThisMode_ = 0;
    std::vector<ModeP> bag_;

    double tempo(double b) const { return cheats.slowWorld ? b * CHEAT_SLOW : b; }
    void clearField();
    void startRun(RunKind k, std::shared_ptr<LevelDef> l, uint64_t seed);
    double bpmFor(int index);
    int lenFor(int index);
    ModeP nextMode();
    void beginMode(double at);
    void clearMode();
    void graze(Hazard& h);
    void mash();
    void popShield();
    void onWholeBeat(int b);
    void spawnPower();
    void collect(const Pickup& k);
    double farFromYou(double h);
};

// modes.cpp
std::vector<ModeP> basicModes();
ModeP chaosPick(Rng& rng);
bool chaosAllowed(const Mode& a, const Mode& b);
ModeP makeChaos(ModeP a, ModeP b);
ModeP makeTutorial();
const std::vector<std::shared_ptr<LevelDef>>& allLevels();
ModeP modeByIndex(int i); // chunk modes for custom levels

} // namespace drg
