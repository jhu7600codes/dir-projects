// port of core/logic/Modes.kt, Modes2.kt, Bosses.kt, Levels.kt
#include "logic.hpp"

namespace drg {

using D = Game::Debris;

// ---------------------------------------------------------------- slasher
struct SlasherMode : Mode {
    SlasherMode() : Mode("slasher", "two slashes. you're done.", 0xFFFF2E4Au) {}
    void start(Game& g) override { g.slasher.reset(new Slasher{0.5, 0.1}); }
    void onBeat(Game& g, int mb) override {
        if (!g.slasher) return;
        Slasher& s = *g.slasher;
        bool hard = tier(g) >= 1;
        double warn = hard ? 1.5 : 2.0;
        if (t(mb) % every(hard ? 2 : 4) == 0) {
            s.targetLane = g.playerLane();
            g.beam(s.targetLane, warn, 0.25, Kind::SLASH);
        }
        if (mb % 2 == 1 && g.roll()) {
            std::vector<int> free;
            for (int l = 0; l < LANES; l++) if (l != s.targetLane && l != g.playerLane()) free.push_back(l);
            if (g.rng.nextBoolean() && !free.empty()) g.dropBlock(free[g.rng.nextInt(int(free.size()))], 2.4, 0.1);
            else g.slide(g.rng.nextBoolean(), -1, 2.6);
        }
    }
    void update(Game& g, double dt) override {
        if (g.slasher && g.slasher->targetLane >= 0) g.slasher->x += (laneX(g.slasher->targetLane) - g.slasher->x) * std::min(1.0, dt * 12);
    }
    void end(Game& g) override { g.slasher.reset(); }
};

// ---------------------------------------------------------------- crown
struct CrownMode : Mode {
    int maxBits = 4;
    CrownMode() : Mode("crown", "lead them into the red!", 0xFFFFC23Au) {}
    void spawnBit(Game& g) {
        double a = g.aspect();
        switch (g.rng.nextInt(4)) {
        case 0: g.swarm.push_back({g.rng.nextDouble(), -0.05}); break;
        case 1: g.swarm.push_back({g.rng.nextDouble(), a + 0.05}); break;
        case 2: g.swarm.push_back({-0.05, g.rng.nextDouble() * a}); break;
        default: g.swarm.push_back({1.05, g.rng.nextDouble() * a}); break;
        }
    }
    void start(Game& g) override { g.crown = true; g.swarm.clear(); for (int i = 0; i < 4; i++) spawnBit(g); }
    void onBeat(Game& g, int mb) override {
        if (t(mb) % every(2) == 0) {
            if (g.rng.nextBoolean()) {
                int lane = g.rng.nextDouble() < 0.6 ? g.playerLane() : g.rng.nextInt(LANES);
                g.beam(lane, 2.0, 0.75);
            } else g.band(clampv(g.player.y - 0.08, 0.0, g.aspect() - 0.16), 0.16, 2.0, 0.75);
        }
        if (mb % 2 == 1 && int(g.swarm.size()) < maxBits + tier(g) * 2) spawnBit(g);
        if (mb % 8 == 6) g.debris({D::RING, D::DROP});
    }
    void update(Game& g, double dt) override {
        Player& p = g.player;
        double maxV = (0.3 + 0.03 * (g.modeIndex + g.tierBoost * 3)) * (g.slow() ? Game::SLOW_FACTOR : 1.0);
        double b = g.beat();
        std::vector<Beam*> beams; std::vector<Band*> bands;
        for (auto& h : g.hazards) {
            if (auto* bm = dynamic_cast<Beam*>(h.get())) { if (bm->active(b)) beams.push_back(bm); }
            else if (auto* bd = dynamic_cast<Band*>(h.get())) { if (bd->active(b)) bands.push_back(bd); }
        }
        for (size_t i = 0; i < g.swarm.size();) {
            SwarmBit& s = g.swarm[i];
            double dx = p.x - s.x, dy = p.y - s.y, d = std::max(0.001, std::hypot(dx, dy));
            s.vx += (dx / d * maxV - s.vx) * std::min(1.0, dt * 1.5);
            s.vy += (dy / d * maxV - s.vy) * std::min(1.0, dt * 1.5);
            s.x += s.vx * dt; s.y += s.vy * dt;
            bool killed = false;
            for (auto* bm : beams) if (bm->covers(s.x, 0.02)) killed = true;
            for (auto* bd : bands) if (bd->covers(s.y, 0.02)) killed = true;
            if (killed) {
                g.score += 100; g.stats.kills++;
                g.bursts.push_back({s.x, s.y, color, 16, 0.7});
                g.fx(Fx::KILL);
                g.swarm.erase(g.swarm.begin() + i);
                continue;
            }
            if (d < p.r + 0.02 && !p.safe()) {
                g.swarm.erase(g.swarm.begin() + i);
                g.lastHitBy = "swarm";
                g.damage(Kind::NORMAL);
                if (g.state != State::PLAY) return;
                continue;
            }
            i++;
        }
        for (size_t i = 0; i < g.swarm.size(); i++) for (size_t j = i + 1; j < g.swarm.size(); j++) {
            SwarmBit& a = g.swarm[i]; SwarmBit& c = g.swarm[j];
            double dx = c.x - a.x, dy = c.y - a.y, d = std::hypot(dx, dy);
            if (d > 0.0001 && d <= 0.05) {
                double push = (0.05 - d) / d * 0.5;
                a.x -= dx * push; a.y -= dy * push; c.x += dx * push; c.y += dy * push;
            }
        }
    }
    void end(Game& g) override { g.crown = false; g.swarm.clear(); }
};

// ---------------------------------------------------------------- infection
struct InfectionMode : Mode {
    double turnAt[LANES] = {0, 0, 0, 0};
    double drainT = 0;
    InfectionMode() : Mode("infection", "don't stand in the green.", 0xFF7CFF5Au) {}
    void start(Game& g) override { std::fill(g.infected, g.infected + LANES, 0); drainT = 0; }
    void spread(Game& g, double b) {
        int clean = 0;
        for (int l = 0; l < LANES; l++) if (g.infected[l] == 0) clean++;
        if (clean <= 1) return;
        std::vector<int> cand;
        for (int l = 0; l < LANES; l++)
            if (g.infected[l] == 0 && ((l > 0 && g.infected[l - 1] != 0) || (l < LANES - 1 && g.infected[l + 1] != 0))) cand.push_back(l);
        if (cand.empty()) for (int l = 0; l < LANES; l++) if (g.infected[l] == 0) cand.push_back(l);
        int l = cand[g.rng.nextInt(int(cand.size()))];
        g.infected[l] = 1; turnAt[l] = b + 2;
    }
    void onBeat(Game& g, int mb) override {
        double b = g.curBeat;
        for (int l = 0; l < LANES; l++) if (g.infected[l] == 1 && b >= turnAt[l]) g.infected[l] = 2;
        if (mb == Game::CARD_BEATS) { int l = (g.playerLane() + 2) % LANES; g.infected[l] = 1; turnAt[l] = b + 2; }
        int spreadEvery = every(tier(g) >= 1 ? 4 : 6);
        if (t(mb) > 0 && t(mb) % spreadEvery == 0) spread(g, b);
        if (mb % 6 == 0) {
            std::vector<int> rotten;
            for (int l = 0; l < LANES; l++) if (g.infected[l] == 2) rotten.push_back(l);
            if (!rotten.empty()) {
                int l = rotten[g.rng.nextInt(int(rotten.size()))];
                g.pickups.push_back({Power::CURE, laneX(l), g.aspect() * (0.3 + g.rng.nextDouble() * 0.5), b, 6.0});
            }
        }
        if (mb % 2 == 1 && g.roll()) {
            std::vector<int> clean;
            for (int l = 0; l < LANES; l++) if (g.infected[l] == 0) clean.push_back(l);
            if (g.rng.nextBoolean() && !clean.empty()) g.dropBlock(clean[g.rng.nextInt(int(clean.size()))], 2.4, 0.09);
            else g.slide(g.rng.nextBoolean(), -1, 2.6, 0.08);
        }
    }
    void update(Game& g, double dt) override {
        if (g.infected[g.playerLane()] == 2 && g.player.invuln <= 0) {
            drainT += dt;
            if (drainT > 90.0 / g.bpm()) { drainT = 0; g.lastHitBy = "infection"; g.damage(Kind::NORMAL); }
        } else drainT = 0;
    }
    void end(Game& g) override {
        std::fill(g.infected, g.infected + LANES, 0);
        g.pickups.erase(std::remove_if(g.pickups.begin(), g.pickups.end(), [](const Pickup& p) { return p.type == Power::CURE; }), g.pickups.end());
    }
};

// ---------------------------------------------------------------- freeze
struct FreezeMode : Mode {
    FreezeMode() : Mode("freeze", "tagged? mash to break out.", 0xFF9FE8FFu) {}
    void onBeat(Game& g, int mb) override {
        Player& p = g.player;
        bool volley = t(mb) % every(8) == 0;
        bool single = t(mb) % every(2) == 1 && g.roll(1.2);
        if (volley || single) {
            int n = volley ? 2 + tier(g) : 1;
            double x0, y0, a = g.aspect();
            switch (g.rng.nextInt(4)) {
            case 0: x0 = g.rng.nextDouble(); y0 = -0.03; break;
            case 1: x0 = g.rng.nextDouble(); y0 = a + 0.03; break;
            case 2: x0 = -0.03; y0 = g.rng.nextDouble() * a; break;
            default: x0 = 1.03; y0 = g.rng.nextDouble() * a; break;
            }
            double beats = 1.8;
            for (int i = 0; i < n; i++) {
                double off = (i - (n - 1) / 2.0) * 0.2;
                double tx = p.x + off, ty = p.y + off * 0.3;
                g.hazards.push_back(std::make_shared<Shot>(x0, y0, (tx - x0) / beats, (ty - y0) / beats, g.curBeat, 0.022, Kind::ICE));
            }
        }
        if (mb % 2 == 0) g.debris({D::DROP, D::SIDE, D::RISE});
    }
};

// ---------------------------------------------------------------- juggernaut
struct JuggernautMode : Mode {
    JuggernautMode() : Mode("juggernaut", "it's coming. move.", 0xFFFF7A2Eu) {}
    void onBeat(Game& g, int mb) override {
        int cycle = every(tier(g) >= 1 ? 6 : 8);
        int phase = t(mb) % cycle;
        if (phase == 0) {
            double at = g.curBeat + 2, a = g.aspect();
            if (g.rng.nextBoolean()) {
                int lane = g.rng.nextInt(LANES - 1);
                double h = 0.42;
                g.hazards.push_back(std::make_shared<Box>(lane * LANE_W, -h, 2 * LANE_W, h, 0.0, (a + h) / 1.6, at, Kind::RAM));
                g.jugWarnLane = lane;
            } else {
                double band = clampv(g.player.y - 0.15 + (g.rng.nextDouble() - 0.5) * 0.2, 0.0, a - 0.3);
                bool left = g.rng.nextBoolean();
                double w = 0.45;
                g.hazards.push_back(std::make_shared<Box>(left ? -w : 1.0, band, w, 0.3, left ? (1 + w) / 1.6 : -(1 + w) / 1.6, 0.0, at, Kind::RAM));
                g.jugWarnBand = band;
            }
            g.jugWarnUntil = at;
            g.shake += 4;
        }
        if (phase == 2) { g.shake += 16; g.jugWarnLane = -1; g.jugWarnBand = -1; }
        if (mb % 2 == 1 && !(phase >= 0 && phase <= 2)) g.debris({D::DROP, D::SIDE, D::BAR});
    }
    void end(Game& g) override { g.jugWarnLane = -1; g.jugWarnBand = -1; }
};

// ---------------------------------------------------------------- hot potato
struct HotPotatoMode : Mode {
    double fuseBeats = 8.0, blastR = 0.14;
    HotPotatoMode() : Mode("hot potato", "pass the bomb before it blows.", 0xFFFF9F1Cu) {}
    Decoy randomDecoy(Game& g) {
        double a = g.rng.nextDouble() * PI * 2;
        return {0.15 + g.rng.nextDouble() * 0.7, g.aspect() * (0.15 + g.rng.nextDouble() * 0.5), std::cos(a) * 0.12, std::sin(a) * 0.12};
    }
    void start(Game& g) override {
        g.decoys.clear();
        for (int i = 0; i < 3; i++) g.decoys.push_back(randomDecoy(g));
        g.bombHolder = -1;
        g.bombFuse = g.modeStart + Game::CARD_BEATS + fuseBeats;
    }
    void update(Game& g, double dt) override {
        Player& p = g.player;
        double b = g.beat(), a = g.aspect();
        for (size_t i = 0; i < g.decoys.size(); i++) {
            if (int(i) == g.bombHolder) continue;
            Decoy& d = g.decoys[i];
            d.x += d.vx * dt; d.y += d.vy * dt;
            if (d.x < 0.06 || d.x > 0.94) d.vx = -d.vx;
            if (d.y < 0.06 || d.y > a * 0.8) d.vy = -d.vy;
            d.x = clampv(d.x, 0.06, 0.94); d.y = clampv(d.y, 0.06, a * 0.8);
        }
        if (g.modeBeat() < Game::CARD_BEATS) return;
        if (g.bombHolder == -1) {
            for (size_t i = 0; i < g.decoys.size(); i++) {
                Decoy& d = g.decoys[i];
                if (std::hypot(d.x - p.x, d.y - p.y) < p.r + 0.04) {
                    g.bombHolder = int(i);
                    g.bombFuse = b + 2.0;
                    g.hazards.push_back(std::make_shared<Blast>(d.x, d.y, blastR, b + 2.0, b + 2.35, 2.0));
                    g.stats.bombPasses++; g.score += 150;
                    g.fx(Fx::BOMB);
                    return;
                }
            }
            if (b >= g.bombFuse) {
                g.bursts.push_back({p.x, p.y, color, 40, 1.2});
                g.shake += 12;
                if (!p.safe()) g.lastHitBy = "bomb";
                g.damage(Kind::NORMAL);
                g.bombFuse = b + fuseBeats;
            }
        } else if (g.bombHolder >= 0 && b >= g.bombFuse + 0.35) {
            Decoy& d = g.decoys[g.bombHolder];
            g.bursts.push_back({d.x, d.y, color, 40, 1.2});
            g.shake += 8;
            g.decoys[g.bombHolder] = randomDecoy(g);
            g.bombHolder = -1;
            g.bombFuse = b + fuseBeats - 1;
        }
    }
    void onBeat(Game& g, int mb) override { if (mb % 2 == 0) g.debris({D::DROP, D::SIDE, D::ORB}); }
    void end(Game& g) override { g.decoys.clear(); g.bombHolder = -2; }
};

// ---------------------------------------------------------------- blackout
struct BlackoutMode : Mode {
    BlackoutMode() : Mode("blackout", "trust the beat.", 0xFF8A7CFFu) {}
    void start(Game& g) override { g.dark = true; }
    void onBeat(Game& g, int mb) override {
        if (mb % 2 == 0) g.debris({D::DROP, D::SIDE, D::RISE});
        if (t(mb) % every(4) == 2) {
            if (g.rng.nextBoolean()) g.beam(g.rng.nextInt(LANES), 2.0, 0.5);
            else g.band(g.rng.nextDouble() * (g.aspect() - 0.16), 0.16, 2.0, 0.5);
        }
    }
    void end(Game& g) override { g.dark = false; }
};

// ---------------------------------------------------------------- mirror
struct MirrorMode : Mode {
    MirrorMode() : Mode("mirror", "left is right. up is... sometimes down.", 0xFF4AF2C8u) {}
    void start(Game& g) override { g.mirrorDrag = true; g.flipY = false; }
    void onBeat(Game& g, int mb) override {
        if (t(mb) % 8 == 0 && t(mb) > 0) { g.flipY = !g.flipY; g.shake += 5; g.fx(Fx::MODE); }
        if (t(mb) % every(4) == 0) g.beam(g.playerLane(), 2.0, 0.4);
        if (mb % 2 == 1) g.debris({D::DROP, D::SIDE, D::RING});
    }
    void end(Game& g) override { g.mirrorDrag = false; g.flipY = false; }
};

// ---------------------------------------------------------------- sniper
struct SniperMode : Mode {
    SniperMode() : Mode("sniper", "don't stand still.", 0xFFFF4AD8u) {}
    void onBeat(Game& g, int mb) override {
        int cadence = every(tier(g) >= 1 ? 2 : 3);
        if (t(mb) % cadence == 0) {
            Player& p = g.player;
            double ax, ay, a = g.aspect();
            switch (g.rng.nextInt(4)) {
            case 0: ax = g.rng.nextDouble(); ay = 0; break;
            case 1: ax = g.rng.nextDouble(); ay = a; break;
            case 2: ax = 0; ay = g.rng.nextDouble() * a; break;
            default: ax = 1; ay = g.rng.nextDouble() * a; break;
            }
            double dx = p.x - ax, dy = p.y - ay, d = std::max(0.001, std::hypot(dx, dy));
            g.hazards.push_back(std::make_shared<Laser>(ax, ay, dx / d, dy / d, g.curBeat + 2.0, g.curBeat + 2.25, 2.0));
        }
        if (mb % 4 == 1) g.debris({D::DROP, D::ORB});
    }
};

// ---------------------------------------------------------------- chaos
struct ChaosMode : Mode {
    ModeP a, b;
    ChaosMode(ModeP x, ModeP y) : Mode("chaos", x->name + " + " + y->name, 0xFFE040FFu), a(std::move(x)), b(std::move(y)) {}
    void start(Game& g) override { a->inChaos = b->inChaos = true; g.chaosFactor = 0.6; a->start(g); b->start(g); }
    void onBeat(Game& g, int mb) override { a->onBeat(g, mb); b->onBeat(g, mb); }
    void update(Game& g, double dt) override { a->update(g, dt); b->update(g, dt); }
    void end(Game& g) override { a->end(g); b->end(g); g.chaosFactor = 1.0; }
    std::vector<std::string> names() const override {
        auto v = std::vector<std::string>{name};
        for (auto& n : a->names()) v.push_back(n);
        for (auto& n : b->names()) v.push_back(n);
        return v;
    }
    std::string musicStyle() const override { return "chaos"; }
};

// ---------------------------------------------------------------- tutorial
struct TutorialMode : Mode {
    int step = 0, baseline = 0, beams = 0;
    double stepBeat = 0;
    std::vector<std::string> hints = {
        "drag anywhere to move",
        "dash: tap with a second finger or double-tap (space / click on pc, a button on vita). short burst, then a quick cooldown",
        "while dashing you're invincible. dash straight through the red beam",
        "red hurts when you're not dashing. step out of the beams before they fire",
        "grab the power-up",
        "that's it. modes swap every 16 bars and it keeps speeding up",
    };
    TutorialMode() : Mode("tutorial", "", 0xFF22E5FFu) {}
    void setStep(Game& g, int s) {
        step = s; stepBeat = g.beat(); g.hint = hints[s];
        baseline = s == 1 ? g.stats.dashes : s == 2 ? g.stats.phased : 0;
        beams = 0;
        if (s == 4) g.spawnPickup(Power::SHIELD, 0.5, g.aspect() * 0.4, 1e6);
        if (s > 0) g.fx(Fx::PICKUP);
    }
    void start(Game& g) override { setStep(g, 0); }
    void update(Game& g, double) override {
        switch (step) {
        case 0: if (g.stats.dragDist > 0.8) setStep(g, 1); break;
        case 1: if (g.stats.dashes - baseline >= 4) setStep(g, 2); break;
        case 2: if (g.stats.phased - baseline >= 1) setStep(g, 3); break;
        case 3: if (beams >= 6 && g.hazards.empty()) setStep(g, 4); break;
        case 4: if (g.pickups.empty()) setStep(g, 5); break;
        case 5: if (g.beat() - stepBeat > 8) g.win(); break;
        }
    }
    void onBeat(Game& g, int mb) override {
        // step 2: a beam right on you every 4 beats until you dash through one
        if (step == 2 && mb % 4 == 0) g.beam(g.playerLane(), 2.0, 1.0);
        if (step == 3 && mb % 2 == 0 && beams < 6) { g.beam(g.playerLane(), 2.0, 0.5); beams++; }
    }
};

// ---------------------------------------------------------------- bosses
struct BossMode : Mode {
    int phases, barsPerPhase;
    BossMode(std::string n, std::string t, uint32_t c, int ph = 3, int bpp = 8) : Mode(std::move(n), std::move(t), c), phases(ph), barsPerPhase(bpp) {}
    int beatsPerPhase() const { return barsPerPhase * 4; }
    std::string musicStyle() const override { return "boss"; }
    void start(Game& g) override {
        g.boss.reset(new Boss{name, color, phases});
        g.fx(Fx::BOSS);
    }
    void onBeat(Game& g, int mb) final {
        if (!g.boss) return;
        Boss& boss = *g.boss;
        int fight = mb - Game::CARD_BEATS;
        int phase = clampv(fight / beatsPerPhase(), 0, phases - 1);
        if (phase != boss.phase) {
            boss.phase = phase; boss.hurtT = 0.8;
            g.shake += 18;
            g.bursts.push_back({boss.x, boss.y, color, 50, 1.3});
            g.hazards.clear();
            onPhase(g, phase);
            g.fx(Fx::BOSS);
            return;
        }
        attack(g, mb, fight, phase);
    }
    virtual void onPhase(Game&, int) {}
    virtual void attack(Game& g, int mb, int fight, int phase) = 0;
    void update(Game& g, double dt) override {
        if (!g.boss) return;
        Boss& boss = *g.boss;
        boss.hurtT = std::max(0.0, boss.hurtT - dt);
        double total = phases * beatsPerPhase();
        boss.life = clampv(1.0 - (g.modeBeat() - Game::CARD_BEATS) / total, 0.0, 1.0);
        boss.x += (g.player.x - boss.x) * std::min(1.0, dt * 0.6);
        boss.x = clampv(boss.x, 0.18, 0.82);
        boss.y = 0.16 + std::sin(g.beat() * PI / 4) * 0.03;
    }
    void end(Game& g) override {
        if (g.boss) { g.boss->dead = true; g.bursts.push_back({g.boss->x, g.boss->y, color, 120, 2.0}); }
        g.boss.reset();
    }
};

struct ButcherBoss : BossMode {
    SlasherMode slasher;
    ButcherBoss() : BossMode("the butcher", "it sharpened everything.", 0xFFFF2E4Au) {}
    void start(Game& g) override { BossMode::start(g); g.slasher.reset(new Slasher{0.5, 0.1}); }
    void slash(Game& g, int lane, double warn) { if (g.slasher) g.slasher->targetLane = lane; g.beam(lane, warn, 0.25, Kind::SLASH); }
    void attack(Game& g, int, int fight, int phase) override {
        if (phase == 0) {
            if (fight % 4 == 0) slash(g, g.playerLane(), 2.0);
            if (fight % 2 == 1) g.debris({D::SIDE});
        } else if (phase == 1) {
            if (fight % 4 == 0) slash(g, g.playerLane(), 2.0);
            if (fight % 8 == 2 && g.boss) g.spokes(g.boss->x, g.boss->y + 0.1, 2, 0.55, 2.0, 6.0);
            if (fight % 2 == 1) g.debris({D::SIDE, D::DROP});
        } else {
            if (fight % 4 == 0) {
                int l = g.playerLane();
                slash(g, l, 2.0);
                slash(g, l == 0 ? 1 : l == LANES - 1 ? LANES - 2 : l + (g.rng.nextBoolean() ? 1 : -1), 2.0);
            }
            if (fight % 4 == 2) g.band(clampv(g.player.y - 0.08, 0.0, g.aspect() - 0.16), 0.16, 2.0, 0.4);
        }
    }
    void update(Game& g, double dt) override {
        BossMode::update(g, dt);
        slasher.update(g, dt);
        if (g.slasher && g.boss) g.slasher->y = g.boss->y + 0.08;
    }
    void end(Game& g) override { BossMode::end(g); g.slasher.reset(); }
};

struct QueenBoss : BossMode {
    CrownMode crown;
    QueenBoss() : BossMode("swarm queen", "her children want the crown.", 0xFFFFC23Au) {}
    void start(Game& g) override { BossMode::start(g); crown.start(g); }
    void attack(Game& g, int, int fight, int phase) override {
        if (!g.boss) return;
        Boss& boss = *g.boss;
        int cap = 5 + phase * 2;
        if (fight % 2 == 1 && int(g.swarm.size()) < cap) g.swarm.push_back({boss.x + (g.rng.nextDouble() - 0.5) * 0.2, boss.y});
        if (fight % 2 == 0) {
            if (g.rng.nextBoolean()) g.beam(g.rng.nextDouble() < 0.6 ? g.playerLane() : g.rng.nextInt(LANES), 2.0, 0.75);
            else g.band(clampv(g.player.y - 0.08, 0.0, g.aspect() - 0.16), 0.16, 2.0, 0.75);
        }
        if (phase >= 1 && fight % 8 == 4) g.ring(boss.x, boss.y, 0.3);
        if (phase >= 2 && fight % 6 == 3) g.debris({D::ORB});
    }
    void update(Game& g, double dt) override { BossMode::update(g, dt); crown.update(g, dt); }
    void end(Game& g) override { BossMode::end(g); crown.end(g); }
};

struct FinalBoss : BossMode {
    JuggernautMode jugg;
    FinalBoss() : BossMode("deragade", "all of it. at once.", 0xFFE040FFu, 3, 10) { jugg.inChaos = true; }
    void laser(Game& g, Boss& boss) {
        double a = std::atan2(g.player.y - boss.y, g.player.x - boss.x);
        g.hazards.push_back(std::make_shared<Laser>(boss.x, boss.y, std::cos(a), std::sin(a), g.curBeat + 2.0, g.curBeat + 2.25, 2.0));
    }
    void attack(Game& g, int mb, int fight, int phase) override {
        if (!g.boss) return;
        Boss& boss = *g.boss;
        if (phase == 0) {
            if (fight % 3 == 0) laser(g, boss);
            if (fight % 8 == 4) g.ring(boss.x, boss.y, 0.3);
            if (fight % 2 == 1) g.debris({D::SIDE, D::RISE});
        } else if (phase == 1) {
            jugg.onBeat(g, mb);
            if (fight % 4 == 2) g.band(g.rng.nextDouble() * (g.aspect() - 0.16), 0.16, 2.0, 0.4);
        } else {
            if (fight % 8 == 0) g.spokes(0.5, g.aspect() * 0.5, 3, 0.6, 2.0, 6.0);
            if (fight % 4 == 1) laser(g, boss);
            if (fight % 4 == 3) g.debris({D::SIDE, D::ORB});
        }
    }
    void end(Game& g) override { BossMode::end(g); jugg.end(g); }
};

// ---------------------------------------------------------------- registry

std::vector<ModeP> basicModes() {
    return {std::make_shared<SlasherMode>(), std::make_shared<CrownMode>(), std::make_shared<InfectionMode>(),
            std::make_shared<FreezeMode>(), std::make_shared<JuggernautMode>(), std::make_shared<HotPotatoMode>(),
            std::make_shared<BlackoutMode>(), std::make_shared<MirrorMode>(), std::make_shared<SniperMode>()};
}

ModeP modeByIndex(int i) { auto v = basicModes(); return v[clampv(i, 0, int(v.size()) - 1)]; }

bool chaosAllowed(const Mode& a, const Mode& b) {
    if (a.name == b.name) return false;
    static const std::set<std::pair<std::string, std::string>> banned = {
        {"blackout", "sniper"}, {"blackout", "mirror"}, {"sniper", "slasher"}, {"blackout", "freeze"}};
    return !banned.count({a.name, b.name}) && !banned.count({b.name, a.name});
}

ModeP makeChaos(ModeP a, ModeP b) { return std::make_shared<ChaosMode>(std::move(a), std::move(b)); }

ModeP chaosPick(Rng& rng) {
    while (true) {
        auto pool = basicModes();
        rng.shuffle(pool);
        if (chaosAllowed(*pool[0], *pool[1])) return makeChaos(pool[0], pool[1]);
    }
}

ModeP makeTutorial() { return std::make_shared<TutorialMode>(); }

template <class T> ModeFactory f() { return [] { return ModeP(std::make_shared<T>()); }; }
template <class A, class B> ModeFactory ch() { return [] { return makeChaos(std::make_shared<A>(), std::make_shared<B>()); }; }
template <class T> Segment bossSeg() { T t; return Segment{1 + t.phases * t.barsPerPhase, f<T>()}; }

static std::shared_ptr<LevelDef> L(int id, const char* n, const char* b, double bpm, double step, int64_t seed, std::vector<Segment> segs, bool boss = false) {
    auto l = std::make_shared<LevelDef>();
    l->id = id; l->name = n; l->blurb = b; l->bpm = bpm; l->bpmStep = step; l->seed = seed; l->segments = std::move(segs); l->boss = boss;
    return l;
}

const std::vector<std::shared_ptr<LevelDef>>& allLevels() {
    static std::vector<std::shared_ptr<LevelDef>> all = {
        L(0, "first steps", "something big is coming", 118, 4, 101, {{8, f<JuggernautMode>()}, {8, f<CrownMode>()}}),
        L(1, "cold open", "ice and rot", 124, 4, 202, {{8, f<FreezeMode>()}, {8, f<InfectionMode>()}}),
        L(2, "the stalk", "something's watching", 128, 4, 303, {{8, f<SniperMode>()}, {8, f<SlasherMode>()}}),
        L(3, "the butcher", "boss", 130, 0, 404, {bossSeg<ButcherBoss>()}, true),
        L(4, "hot hands", "pass it on", 134, 4, 505, {{12, f<HotPotatoMode>()}, {8, f<CrownMode>()}}),
        L(5, "lights out", "trust the beat", 138, 4, 606, {{8, f<BlackoutMode>()}, {8, f<JuggernautMode>()}, {8, ch<BlackoutMode, CrownMode>()}}),
        L(6, "backwards", "nothing is where it was", 142, 4, 707, {{12, f<MirrorMode>()}, {8, ch<MirrorMode, InfectionMode>()}}),
        L(7, "swarm queen", "boss", 144, 0, 808, {bossSeg<QueenBoss>()}, true),
        L(8, "rot", "everything spreads", 148, 4, 909, {{12, f<InfectionMode>()}, {12, ch<InfectionMode, HotPotatoMode>()}}),
        L(9, "crossfire", "from every side", 152, 4, 1010, {{8, f<SniperMode>()}, {8, ch<SniperMode, CrownMode>()}, {8, f<FreezeMode>()}}),
        L(10, "overload", "no breaks", 156, 4, 1111, {{8, f<SlasherMode>()}, {8, ch<SlasherMode, JuggernautMode>()}, {8, ch<FreezeMode, HotPotatoMode>()}}),
        L(11, "deragade", "final boss", 160, 0, 1212, {bossSeg<FinalBoss>()}, true),
    };
    return all;
}

} // namespace drg
