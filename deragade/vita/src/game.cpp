// port of core/logic/Game.kt
#include "logic.hpp"
#include "editor.hpp"
#include <chrono>

namespace drg {

const Difficulty DIFFICULTIES[3] = {
    {"chill", "slower, fewer hazards, 7 health", 7, 0.5, 0.86, 1.8},
    {"normal", "the way it's meant to be", 5, 0.75, 1.0, 1.4},
    {"hard", "everything, all the time, 4 health", 4, 1.0, 1.06, 1.0},
};

const char* modifierLabel(Modifier m) {
    switch (m) {
    case Modifier::FAST: return "overclocked";
    case Modifier::GLASS: return "glass";
    case Modifier::NO_REGEN: return "no regen";
    case Modifier::DENSE: return "crowded";
    case Modifier::SHIELDED: return "guarded";
    default: return "";
    }
}
const char* modifierBlurb(Modifier m) {
    switch (m) {
    case Modifier::FAST: return "+20 bpm from the start";
    case Modifier::GLASS: return "2 health. good luck";
    case Modifier::NO_REGEN: return "health never comes back";
    case Modifier::DENSE: return "way more debris";
    case Modifier::SHIELDED: return "free shield every mode";
    default: return "";
    }
}
Modifier modifierForDay(int64_t seed) {
    Rng r(uint64_t(seed * 31 + 7));
    return Modifier(1 + r.nextInt(5));
}

int Mode::tier(Game& g) const { return g.modeIndex / 5 + g.tierBoost; }
int Mode::t(int mb) { return mb - Game::CARD_BEATS; }

Game::Game(BeatClock& clock, std::function<void(Fx)> sink, uint64_t seed) : rng(seed), clock_(clock), sink_(std::move(sink)) {}

double Game::levelProgress() {
    if (!level || (kind != RunKind::LEVEL && kind != RunKind::CUSTOM)) return 0;
    double total = 0, done = 0;
    for (size_t i = 0; i < level->segments.size(); i++) {
        total += level->segments[i].bars * 4;
        if (int(i) < modeIndex) done += level->segments[i].bars * 4;
    }
    done += clampv(modeBeat(), 0.0, double(modeLen));
    return total > 0 ? clampv(done / total, 0.0, 1.0) : 0;
}

// ---------------------------------------------------------------- input

void Game::tap() { if (state == State::PLAY && player.frozen()) mash(); }

void Game::drag(double dx0, double dy0) {
    if (!inRun() || paused || player.frozen()) return;
    double dx = mirrorDrag ? -dx0 : dx0, dy = flipY ? -dy0 : dy0;
    double len = std::hypot(dx, dy);
    if (len > 1e-5) {
        double nx = dirX * 0.5 + dx / len * 0.5, ny = dirY * 0.5 + dy / len * 0.5, n = std::hypot(nx, ny);
        if (n > 1e-5) { dirX = nx / n; dirY = ny / n; }
    }
    Player& p = player;
    if (p.dashAnim < 1.0) {
        p.dashFrom += dx; p.dashTo = clampv(p.dashTo + dx, p.r, 1 - p.r);
        p.dashFromY += dy; p.dashToY = clampv(p.dashToY + dy, p.r, aspect_ - p.r);
        stats.dragDist += len;
        return;
    }
    double ox = p.x, oy = p.y;
    p.x = clampv(p.x + dx, p.r, 1 - p.r);
    p.y = clampv(p.y + dy, p.r, aspect_ - p.r);
    stats.dragDist += std::hypot(p.x - ox, p.y - oy);
}

void Game::dash() {
    if (!inRun() || paused) return;
    if (player.frozen()) { mash(); return; }
    if (dashCooldown > 0 && magnet <= 0) return;
    Player& p = player;
    p.dashFrom = p.x; p.dashFromY = p.y;
    p.dashTo = clampv(p.x + dirX * DASH_DIST, p.r, 1 - p.r);
    p.dashToY = clampv(p.y + dirY * DASH_DIST, p.r, aspect_ - p.r);
    p.dashAnim = 0;
    p.iframes = DASH_IFRAMES;
    // overdrive (the "M" pickup) skips the cooldown for a few dashes
    if (magnet > 0) { magnet--; dashCooldown = 0.08; } else dashCooldown = DASH_COOLDOWN;
    afterimages.clear();
    if (state != State::PLAY) return;
    stats.dashes++;
    sink_(Fx::DASH);
}

bool Game::onBeat() { return beatOffsetSec() <= PERFECT_WINDOW; }
double Game::beatOffsetSec() { double b = beat(); return std::fabs(b - std::round(b)) * 60.0 / bpm(); }

void Game::mash() {
    player.frozenTaps--;
    bursts.push_back({player.x, player.y, 0xFFBFF6FFu, 6, 0.4});
    if (player.frozenTaps <= 0) {
        player.frozenTaps = 0; player.invuln = 0.4; stats.thaws++;
        sink_(Fx::THAW);
    }
}

// ---------------------------------------------------------------- flow

void Game::startEndless() { startRun(RunKind::ENDLESS, nullptr, uint64_t(std::chrono::steady_clock::now().time_since_epoch().count()) << 7 ^ uint64_t(std::time(nullptr))); }
void Game::startLevel(std::shared_ptr<LevelDef> l) { auto s = l->seed; startRun(RunKind::LEVEL, std::move(l), uint64_t(s)); }
void Game::startTutorial() { startRun(RunKind::TUTORIAL, nullptr, 1); }

void Game::startDaily(int64_t seed) {
    dailySeed = seed;
    startRun(RunKind::DAILY, nullptr, uint64_t(seed));
    modifier = modifierForDay(seed);
    if (modifier == Modifier::GLASS) health = maxHealth();
    baseBpm = bpmFor(modeIndex);
    clock_.setTempo(tempo(baseBpm), startBeat - 4.0);
}

void Game::startCustom(const CustomLevel& lvl, double from, bool prac) {
    auto snap = std::make_shared<CustomLevel>(lvl);
    int remaining = std::max(1, int(std::ceil((snap->beats() - from) / 4.0)));
    auto def = std::make_shared<LevelDef>();
    def->id = -1; def->name = snap->name; def->bpm = snap->bpm; def->bpmStep = 0;
    def->seed = int64_t(std::hash<std::string>{}(snap->id));
    def->segments.push_back({1 + remaining, [snap, from]() { return makeCustomMode(*snap, from); }});
    startRun(RunKind::CUSTOM, def, uint64_t(def->seed));
    custom = snap;
    practice = prac || from > 0;
    customFrom = from;
}

void Game::clearField() {
    if (mode) mode->end(*this);
    mode.reset();
    hazards.clear(); pickups.clear(); swarm.clear(); decoys.clear();
    std::fill(infected, infected + LANES, 0);
    slasher.reset(); crown = false; jugWarnLane = -1; jugWarnBand = -1;
    dark = false; mirrorDrag = false; flipY = false;
    bombHolder = -2; hint.clear(); boss.reset(); chaosFactor = 1.0; flashT = 0;
}

void Game::startRun(RunKind k, std::shared_ptr<LevelDef> l, uint64_t seed) {
    clearField();
    kind = k;
    level = std::move(l);
    rng.seed(seed);
    stats = Stats();
    modifier = Modifier::NONE;
    if (k != RunKind::CUSTOM) { custom.reset(); practice = false; customFrom = 0; }
    player.x = 0.5; player.y = aspect_ * 0.8;
    player.dashAnim = 1; dirX = 0; dirY = -1;
    player.iframes = 0; player.invuln = 0; player.frozenTaps = 0;
    score = 0; combo = 0; health = maxHealth(); slashHits = 0;
    shield = false; magnet = 0; slowUntil = -1; shake = 0; hurtT = 0; dashCooldown = 0; afterimages.clear();
    paused = false;
    bag_.clear();
    modeIndex = k == RunKind::ENDLESS ? cheats.startMode : 0;
    baseBpm = bpmFor(modeIndex);
    startBeat = std::floor(beat() / 4.0) * 4.0 + 8.0;
    clock_.setTempo(tempo(baseBpm), startBeat - 4.0);
    clock_.music("countdown", int64_t(seed), startBeat - 4.0);
    lastBeat_ = int(std::floor(beat()));
    state = State::COUNTDOWN;
    sink_(Fx::START);
}

void Game::quit() {
    clearField();
    state = State::MENU;
    paused = false;
    clock_.setTempo(MENU_BPM, std::ceil(beat()) + 1.0);
    clock_.music("menu", 0, std::ceil(beat()) + 1.0);
}

double Game::bpmFor(int index) {
    double mul = DIFFICULTIES[difficulty].bpmMul;
    switch (kind) {
    case RunKind::ENDLESS: return (START_BPM + BPM_STEP * index) * mul;
    case RunKind::DAILY: return (START_BPM + BPM_STEP * index) * mul + (modifier == Modifier::FAST ? 20.0 : 0.0);
    case RunKind::LEVEL: return ((level ? level->bpm : START_BPM) + (level ? level->bpmStep : 0.0) * index) * mul;
    case RunKind::CUSTOM: return level ? level->bpm : START_BPM;
    case RunKind::TUTORIAL: return 112.0;
    }
    return START_BPM;
}

int Game::lenFor(int index) {
    switch (kind) {
    case RunKind::ENDLESS: case RunKind::DAILY: return MODE_BEATS;
    case RunKind::LEVEL: case RunKind::CUSTOM:
        return (level && index < int(level->segments.size()) ? level->segments[index].bars : 16) * 4;
    case RunKind::TUTORIAL: return 1000000;
    }
    return MODE_BEATS;
}

ModeP Game::nextMode() {
    if (kind == RunKind::TUTORIAL) return makeTutorial();
    if (kind == RunKind::LEVEL || kind == RunKind::CUSTOM) return level->segments[modeIndex].make();
    if (modeIndex % 5 == 4) return chaosPick(rng);
    if (bag_.empty()) { bag_ = basicModes(); rng.shuffle(bag_); }
    ModeP m = bag_.front();
    bag_.erase(bag_.begin());
    return m;
}

void Game::beginMode(double at) {
    if (mode) mode->end(*this);
    ModeP m = nextMode();
    mode = m;
    modeStart = at;
    modeLen = lenFor(modeIndex);
    slashHits = 0; hitsThisMode_ = 0;
    if (cheats.freeShield || modifier == Modifier::SHIELDED) shield = true;
    stats.maxBpm = std::max(stats.maxBpm, bpm());
    m->start(*this);
    modeSwaps++;
    clock_.music(m->musicStyle(), (level ? level->seed : dailySeed) + modeIndex * 977LL, at);
    if (kind != RunKind::TUTORIAL) { shake += 6.0; sink_(Fx::MODE); }
}

void Game::clearMode() {
    if (!mode) return;
    stats.modesCleared++;
    for (auto& n : mode->names()) stats.cleared.insert(n);
    if (hitsThisMode_ == 0) { stats.cleanModes++; for (auto& n : mode->names()) stats.clearedClean.insert(n); }
    score += 500LL * (modeIndex + 1);
}

void Game::win() {
    if (state != State::PLAY) return;
    if (mode) mode->end(*this);
    mode.reset();
    state = State::WON; deadT = 0;
    hazards.clear();
    bursts.push_back({player.x, player.y, 0xFFFFF27Au, 60, 1.4});
    if (score > best && kind == RunKind::ENDLESS) best = score;
    sink_(Fx::WIN);
    clock_.setTempo(MENU_BPM, std::ceil(beat()) + 1.0);
    clock_.music("menu", 0, std::ceil(beat()) + 1.0);
}

void Game::die() {
    if (state != State::PLAY) return;
    state = State::DEAD; deadT = 0; shake = 20;
    bursts.push_back({player.x, player.y, 0xFFFF2E6Eu, 60, 1.4});
    if (score > best && kind == RunKind::ENDLESS) best = score;
    sink_(Fx::DEATH);
    clock_.setTempo(MENU_BPM, std::ceil(beat()) + 1.0);
    clock_.music("menu", 0, std::ceil(beat()) + 1.0);
    if (mode) mode->end(*this);
    mode.reset();
}

// ---------------------------------------------------------------- damage

void Game::damage(Kind k) {
    if (state != State::PLAY || player.safe()) return;
    if (cheats.invincible) { player.invuln = 0.3; hurtT = 0.2; return; }
    bool tutorial = kind == RunKind::TUTORIAL;
    if (k == Kind::ICE) {
        if (shield) { popShield(); return; }
        if (!player.frozen()) {
            player.frozenTaps = FREEZE_TAPS; player.invuln = 0.25;
            bursts.push_back({player.x, player.y, 0xFF9FE8FFu, 16, 0.6});
            sink_(Fx::FREEZE);
        }
        return;
    }
    if (k == Kind::SLASH) {
        if (shield && slashHits == 0) { popShield(); return; }
        slashHits++; lastSlashBeat_ = beat(); hitsThisMode_++; stats.hitsTaken++;
        player.invuln = hitInvuln(); combo = 0; shake = 14; hurtT = 0.6;
        bursts.push_back({player.x, player.y, 0xFFFF2E6Eu, 30, 1.0});
        sink_(Fx::SLASH);
        if (slashHits >= 2 && !tutorial) die();
        return;
    }
    if (shield) { popShield(); return; }
    health--;
    if (tutorial) health = std::max(1, health);
    hitsThisMode_++; stats.hitsTaken++; combo = 0;
    player.invuln = hitInvuln(); lastHitBeat_ = beat(); shake = 10; hurtT = 0.5;
    bursts.push_back({player.x, player.y, 0xFFFF2E6Eu, 24, 0.9});
    sink_(Fx::HIT);
    if (health <= 0) die();
}

void Game::graze(Hazard& h) {
    h.touched = true;
    stats.nearMisses++;
    combo = std::min(combo + 1, 99);
    stats.maxCombo = std::max(stats.maxCombo, combo);
    score += 25LL * (1 + combo / 4);
    nearT = 0.5;
    bursts.push_back({player.x, player.y, 0xFFFFFFFFu, 8, 0.35});
    sink_(Fx::NEAR);
}

void Game::popShield() {
    shield = false; player.invuln = 0.6;
    bursts.push_back({player.x, player.y, 0xFF22E5FFu, 24, 0.8});
    sink_(Fx::SHIELD_POP);
}

// ---------------------------------------------------------------- spawn helpers

void Game::dropBlock(int lane, double cross, double size) {
    if (lane < 0) lane = rng.nextInt(LANES);
    hazards.push_back(std::make_shared<Box>(laneX(lane) - size / 2, -size, size, size, 0.0, (aspect_ + size) / cross, beat()));
}

void Game::dropBar(int gapLane, double cross) {
    double h = 0.035, speed = (aspect_ + h) / cross;
    double g0 = clampv(gapLane, 0, LANES - 2) * LANE_W, g1 = g0 + 2 * LANE_W;
    if (g0 > 0) hazards.push_back(std::make_shared<Box>(0.0, -h, g0, h, 0.0, speed, beat()));
    if (g1 < 1.0) hazards.push_back(std::make_shared<Box>(g1, -h, 1.0 - g1, h, 0.0, speed, beat()));
}

void Game::slide(bool fromLeft, double y, double cross, double size) {
    if (y < 0) y = rng.nextDouble() * (aspect_ - 0.2) + 0.1;
    double speed = (1.0 + size) / cross;
    hazards.push_back(std::make_shared<Box>(fromLeft ? -size : 1.0, y - size / 2, size, size, fromLeft ? speed : -speed, 0.0, beat()));
}

void Game::rise(int lane, double cross, double size) {
    if (lane < 0) lane = rng.nextInt(LANES);
    hazards.push_back(std::make_shared<Box>(laneX(lane) - size / 2, aspect_, size, size, 0.0, -(aspect_ + size) / cross, beat()));
}

void Game::band(double y0, double h, double inBeats, double length) {
    double start = curBeat + inBeats;
    hazards.push_back(std::make_shared<Band>(clampv(y0, 0.0, aspect_ - h), h, start, start + length, inBeats));
}

void Game::ring(double cx, double cy, double speed) {
    double toYou = std::atan2(player.y - cy, player.x - cx) + (rng.nextDouble() - 0.5) * 1.2;
    hazards.push_back(std::make_shared<Ring>(cx, cy, curBeat, speed, 0.03, toYou, 1.25));
}

void Game::spokes(double cx, double cy, int arms, double len, double inBeats, double beats) {
    double start = curBeat + inBeats;
    double spin = (rng.nextBoolean() ? 1 : -1) * 0.5;
    hazards.push_back(std::make_shared<Spokes>(cx, cy, arms, len, rng.nextDouble() * PI, spin, start, start + beats, inBeats));
}

void Game::orb(int fromTop) {
    bool top = fromTop < 0 ? rng.nextBoolean() : fromTop != 0;
    double x = rng.nextDouble() * 0.8 + 0.1;
    hazards.push_back(std::make_shared<Orb>(x, top ? 0.04 : aspect_ - 0.04, curBeat, 8.0, 0.2 + 0.02 * tierBoost));
}

void Game::beam(int lane, double inBeats, double length, Kind k) {
    double start = curBeat + inBeats;
    hazards.push_back(std::make_shared<Beam>(lane, start, start + length, inBeats, k));
}

void Game::spawnPickup(Power t, double x, double y, double life) {
    if (x < 0) x = laneX(rng.nextInt(LANES));
    if (y < 0) y = aspect_ * (0.35 + rng.nextDouble() * 0.45);
    pickups.push_back({t, x, y, beat(), life});
}

double Game::farFromYou(double h) {
    for (int i = 0; i < 6; i++) {
        double y = rng.nextDouble() * (aspect_ - h);
        if (std::fabs(y + h / 2 - player.y) > 0.2) return y;
    }
    return rng.nextDouble() * (aspect_ - h);
}

void Game::debris(std::initializer_list<Debris> kinds) {
    if (!roll()) return;
    std::vector<Debris> v(kinds);
    switch (v[rng.nextInt(int(v.size()))]) {
    case DROP: dropBlock(-1, 2.3, 0.1); break;
    case SIDE: slide(rng.nextBoolean()); break;
    case RISE: rise(); break;
    case BAND: band(farFromYou(0.16), 0.16, 2.0, 0.4); break;
    case RING: ring(rng.nextDouble() * 0.6 + 0.2, rng.nextBoolean() ? 0.0 : aspect_); break;
    case SPOKES: spokes(rng.nextDouble() * 0.5 + 0.25, rng.nextDouble() * aspect_ * 0.5 + aspect_ * 0.25); break;
    case ORB: {
        int n = 0;
        for (auto& h : hazards) if (dynamic_cast<Orb*>(h.get())) n++;
        if (n < 2 + tierBoost) orb();
        break;
    }
    case BAR: dropBar(rng.nextInt(LANES), 2.6); break;
    }
}

// ---------------------------------------------------------------- tick

void Game::update(double dt) {
    shake = std::max(0.0, shake - dt * 40);
    judgeT = std::max(0.0, judgeT - dt);
    hurtT = std::max(0.0, hurtT - dt);
    flashT = std::max(0.0, flashT - dt);
    nearT = std::max(0.0, nearT - dt);
    if (state == State::DEAD || state == State::WON) { deadT += dt; return; }
    if (state == State::MENU || paused) return;

    Player& p = player;
    p.iframes = std::max(0.0, p.iframes - dt);
    dashCooldown = std::max(0.0, dashCooldown - dt);
    if (p.dashAnim < 1.0 || p.iframes > 0) { afterimages.push_back({p.x, p.y}); if (afterimages.size() > 8) afterimages.erase(afterimages.begin()); }
    else if (!afterimages.empty()) afterimages.erase(afterimages.begin());
    p.invuln = std::max(0.0, p.invuln - dt);
    if (p.dashAnim < 1.0) {
        p.dashAnim = std::min(1.0, p.dashAnim + dt / DASH_SLIDE);
        double e = 1 - (1 - p.dashAnim) * (1 - p.dashAnim);
        p.x = p.dashFrom + (p.dashTo - p.dashFrom) * e;
        p.y = p.dashFromY + (p.dashToY - p.dashFromY) * e;
    }

    if (state == State::COUNTDOWN) {
        if (beat() >= startBeat) {
            state = State::PLAY;
            lastBeat_ = int(std::floor(startBeat)) - 1;
            lastHitBeat_ = startBeat;
            beginMode(startBeat);
        } else return;
    }

    int nowBeat = int(std::floor(beat()));
    while (lastBeat_ < nowBeat && state == State::PLAY) {
        lastBeat_++;
        curBeat = lastBeat_;
        onWholeBeat(lastBeat_);
    }
    if (state != State::PLAY) return;
    if (mode) mode->update(*this, dt);
    if (state != State::PLAY) return;

    double b = beat(), bps = bpm() / 60.0;
    for (auto& h : hazards) { if (std::isnan(h->born)) h->born = b; h->step(dt, bps, p.x, p.y); }
    // damage() can end the run (and clear the list) mid-loop, so walk a copy
    auto snapshot = hazards;
    for (auto& h : snapshot) {
        bool hit = h->hits(p.x, p.y, p.r, b);
        if (hit && p.iframes > 0 && !h->touched && h->kind != Kind::RAM) {
            // dashed straight through it
            h->touched = true;
            stats.phased++;
            combo = std::min(combo + 1, 99);
            stats.maxCombo = std::max(stats.maxCombo, combo);
            score += 40LL * (1 + combo / 4);
            lastJudge = "phased"; judgeT = 0.45;
            bursts.push_back({p.x, p.y, 0xFFFFFFFFu, 12, 0.5});
            sink_(Fx::PERFECT);
        } else if (hit) {
            h->touched = true;
            if (!p.safe()) lastHitBy = h->name();
            damage(h->kind);
            if (state != State::PLAY) return;
        } else if (!h->touched && !p.safe() && !h->warning(b)) {
            bool close = h->hits(p.x, p.y, p.r * GRAZE, b);
            if (h->grazing && !close) graze(*h);
            h->grazing = close;
        }
    }
    double asp = aspect_;
    hazards.erase(std::remove_if(hazards.begin(), hazards.end(), [b, asp](const HazardP& h) { return h->gone(b, asp); }), hazards.end());

    for (size_t i = 0; i < pickups.size();) {
        Pickup k = pickups[i];
        if (b > k.spawn + k.life) { pickups.erase(pickups.begin() + i); continue; }
        if (std::hypot(k.x - p.x, k.y - p.y) < p.r + 0.035) { pickups.erase(pickups.begin() + i); collect(k); continue; }
        i++;
    }

    if (modifier != Modifier::NO_REGEN && b - lastHitBeat_ > REGEN_BEATS && health < maxHealth()) {
        health++; lastHitBeat_ = b;
        bursts.push_back({p.x, p.y, 0xFF7CFF9Bu, 14, 0.5});
    }
}

void Game::onWholeBeat(int b) {
    int mb = b - int(modeStart);
    bool isLast = (kind == RunKind::LEVEL || kind == RunKind::CUSTOM) && modeIndex >= totalModes() - 1;
    if (mb == modeLen - 4 && !isLast) clock_.setTempo(tempo(bpmFor(modeIndex + 1)), modeStart + modeLen);
    if (mb >= modeLen) {
        clearMode();
        if (isLast) { win(); return; }
        modeIndex++;
        baseBpm = bpmFor(modeIndex);
        beginMode(modeStart + modeLen);
        return;
    }
    score += 5LL * (modeIndex + 1);
    if (slowUntil > 0 && b >= slowUntil) slowUntil = -1;
    if (slashHits > 0 && b - lastSlashBeat_ >= SCAR_HEAL_BEATS) {
        slashHits--; lastSlashBeat_ = b;
        bursts.push_back({player.x, player.y, 0xFF7CFF9Bu, 10, 0.4});
    }
    int card = kind == RunKind::TUTORIAL ? 0 : CARD_BEATS;
    if (mb >= card) {
        if (mode) mode->onBeat(*this, mb);
        if (kind != RunKind::TUTORIAL && mb % 16 == 8 && mb < modeLen - 16) spawnPower();
    }
}

void Game::spawnPower() {
    int r = rng.nextInt(3);
    spawnPickup(r == 0 ? Power::SHIELD : r == 1 ? Power::SLOWMO : Power::MAGNET);
}

void Game::collect(const Pickup& k) {
    sink_(Fx::PICKUP);
    bursts.push_back({k.x, k.y, 0xFFFFF27Au, 18, 0.6});
    score += 50;
    if (k.type != Power::CURE) stats.powerups++;
    switch (k.type) {
    case Power::SHIELD: shield = true; break;
    case Power::MAGNET: magnet = 8; break;
    case Power::SLOWMO: {
        double at = std::ceil(beat());
        slowUntil = at + 4.0;
        clock_.setTempo(tempo(baseBpm) * SLOW_FACTOR, at, true);
        clock_.setTempo(tempo(baseBpm), at + 4.0);
        break;
    }
    case Power::CURE:
        infected[laneOf(k.x)] = 0;
        bursts.push_back({k.x, k.y, 0xFF7CFF9Bu, 30, 1.0});
        break;
    }
}

} // namespace drg
