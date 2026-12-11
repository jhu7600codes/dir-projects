// plain asserts, no framework: the c++ port behaves like the kotlin core
#include "editor.hpp"
#include "progress.hpp"
#include <cassert>
#include <cstdio>
#include <map>

using namespace drg;

struct SimClock : BeatClock {
    double b = 0, t = 118;
    std::vector<std::pair<double, double>> pending;
    double beat() override { return b; }
    double bpm() override { return t; }
    void setTempo(double bpm, double at, bool) override { pending.emplace_back(at, bpm); std::sort(pending.begin(), pending.end()); }
    void advance(double dt) { b += dt * t / 60; while (!pending.empty() && b >= pending[0].first) { t = pending[0].second; pending.erase(pending.begin()); } }
};

struct MemStore : Store {
    std::map<std::string, std::string> m;
    int64_t getLong(const std::string& k, int64_t d) override { auto i = m.find(k); return i == m.end() ? d : std::stoll(i->second); }
    void putLong(const std::string& k, int64_t v) override { m[k] = std::to_string(v); }
    std::string getString(const std::string& k, const std::string& d) override { auto i = m.find(k); return i == m.end() ? d : i->second; }
    void putString(const std::string& k, const std::string& v) override { m[k] = v; }
};

struct MemFiles : Files {
    std::map<std::string, std::string> m;
    std::vector<std::string> list(const std::string& d) override {
        std::vector<std::string> v;
        for (auto& kv : m) if (kv.first.rfind(d + "/", 0) == 0) v.push_back(kv.first.substr(d.size() + 1));
        return v;
    }
    bool read(const std::string& d, const std::string& n, std::string& out) override { auto i = m.find(d + "/" + n); if (i == m.end()) return false; out = i->second; return true; }
    void write(const std::string& d, const std::string& n, const std::string& t) override { m[d + "/" + n] = t; }
    void remove(const std::string& d, const std::string& n) override { m.erase(d + "/" + n); }
};

static int fails = 0;
#define CHECK(c) do { if (!(c)) { printf("FAIL %s:%d %s\n", __FILE__, __LINE__, #c); fails++; } } while (0)

static void runUntil(SimClock& clk, Game& g, double beats, std::function<void(Game&)> each = nullptr) {
    double end = clk.b + beats;
    while (g.state != State::WON && g.state != State::DEAD && clk.b < end) { clk.advance(1 / 60.0); g.update(1 / 60.0); if (each) each(g); }
}

int main() {
    // every built-in level finishes with invincibility on
    for (auto& l : allLevels()) {
        SimClock clk; Game g(clk, [](Fx) {}, 1);
        g.setAspect(1.9); g.cheats.invincible = true;
        g.startLevel(l);
        clk.b = g.startBeat; g.update(0.01);
        double beats = 2;
        for (auto& s : l->segments) beats += s.bars * 4;
        runUntil(clk, g, beats + 4);
        if (g.state != State::WON) printf("level %s ended in state %d\n", l->name.c_str(), int(g.state));
        CHECK(g.state == State::WON);
    }
    // endless runs through 10 modes (all 9 basic + chaos) without crashing
    {
        SimClock clk; Game g(clk, [](Fx) {}, 1);
        g.setAspect(1.9); g.cheats.invincible = true;
        g.startEndless(); clk.b = g.startBeat; g.update(0.01);
        runUntil(clk, g, Game::MODE_BEATS * 10 + 2);
        CHECK(g.state == State::PLAY);
        CHECK(g.modeIndex == 10);
    }
    // custom level: json round trip, events hit on their beat
    {
        CustomLevel l; l.name = "smoke \"q\""; l.bars = 4; l.bpm = 120;
        Ev a(EvType::BEAM, 4); a.x = 0.1; l.events.push_back(a);
        Ev b(EvType::SHIELD, 2); l.events.push_back(b);
        CustomLevel back;
        CHECK(CustomLevel::fromJson(l.toJson(), back));
        CHECK(back.toJson() == l.toJson());
        CHECK(back.name == "smoke \"q\"");
        // and a level written by the kotlin side parses
        CustomLevel k;
        CHECK(CustomLevel::fromJson(R"({"v":1,"id":"x","name":"kt","bpm":130,"bars":2,"events":[{"t":"LASER","b":3,"a":30}]})", k));
        CHECK(k.events.size() == 1 && k.events[0].type == EvType::LASER);

        SimClock clk; Game g(clk, [](Fx) {}, 1);
        g.cheats.invincible = true;
        g.startCustom(l);
        clk.b = g.startBeat; g.update(0.01);
        double zero = g.modeStart + Game::CARD_BEATS, beamAt = -1, pickAt = -1;
        runUntil(clk, g, 30, [&](Game& gg) {
            for (auto& h : gg.hazards) if (auto* bm = dynamic_cast<Beam*>(h.get())) if (beamAt < 0 && bm->active(gg.beat())) beamAt = gg.beat() - zero;
            if (!gg.pickups.empty() && pickAt < 0) pickAt = gg.beat() - zero;
        });
        CHECK(std::fabs(beamAt - 4) < 0.05);
        CHECK(std::fabs(pickAt - 2) < 0.05);
        CHECK(g.state == State::WON);
    }
    // verify: practice never verifies, a real clear does
    {
        SimClock clk; Game g(clk, [](Fx) {}, 1);
        MemStore st; MemFiles fs; Progress p(st); Session s(g, p, fs);
        CustomLevel l; l.bars = 2;
        s.levels.save(l);
        s.startCustom(l, 0, true); clk.b = g.startBeat; s.update(0.01);
        while (g.state == State::PLAY) { clk.advance(1 / 60.0); s.update(1 / 60.0); }
        CustomLevel x; s.levels.load(l.id, x); CHECK(!x.verified);
        s.startCustom(l); clk.b = g.startBeat; s.update(0.01);
        while (g.state == State::PLAY) { clk.advance(1 / 60.0); s.update(1 / 60.0); }
        s.levels.load(l.id, x); CHECK(x.verified); CHECK(s.justVerified);
    }
    // fairness flags a wall of beams, not three
    {
        CustomLevel bad; bad.bars = 4;
        for (int i = 0; i < 4; i++) { Ev e(EvType::BEAM, 8); e.x = 0.125 + i * 0.25; e.len = 1; bad.events.push_back(e); }
        CHECK(Fairness::check(bad).size() == 1);
        CustomLevel ok = bad; ok.events.pop_back();
        CHECK(Fairness::check(ok).empty());
    }
    // story: goes in order, a story win moves it on, every boss gets a scene
    {
        SimClock clk; Game g(clk, [](Fx) {}, 1);
        g.setAspect(1.9);
        MemStore st; MemFiles fs;
        Progress pr(st);
        Session ses(g, pr, fs);
        CHECK(ses.storyOpen(0) && !ses.storyOpen(1));
        ses.startStoryLevel(1);
        CHECK(!ses.storyRun);
        ses.startStoryLevel(0);
        CHECK(ses.storyRun);
        clk.b = g.startBeat; ses.update(0.01);
        double beats = 2;
        for (auto& sg : allLevels()[0]->segments) beats += sg.bars * 4;
        double end = clk.b + beats + 4;
        while (g.state != State::WON && g.state != State::DEAD && clk.b < end) { g.player.invuln = 1e9; clk.advance(1 / 60.0); ses.update(1 / 60.0); }
        CHECK(g.state == State::WON);
        CHECK(pr.storyCleared() == 1);
        CHECK(Story::size() == int(allLevels().size()));
        for (auto& ch : Story::chapters()) CHECK(allLevels()[ch.last]->boss);
        for (auto& l : allLevels()) if (l->boss) CHECK(Story::before(l->id) != nullptr);
    }
    printf(fails ? "%d FAILED\n" : "all smoke checks passed\n", fails);
    return fails ? 1 : 0;
}
