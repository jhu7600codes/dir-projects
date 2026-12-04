// port of core/logic/Progress.kt
#include "progress.hpp"

namespace drg {

bool Progress::has(const Achievement& a) { return s.getBool("ach_" + a.id, false); }
void Progress::unlock(const Achievement& a) { s.putBool("ach_" + a.id, true); }

static bool inRun(Game& g) { return g.state == State::PLAY || g.state == State::DEAD || g.state == State::WON; }

const std::vector<Achievement>& achievements() {
    static std::vector<Achievement> all = {
        {"tutorial", "warmed up", "finish the tutorial", [](Game&, Progress& p) { return p.tutorialDone(); }},
        {"perfect10", "phase shift", "dash through 10 hazards in one run", [](Game& g, Progress&) { return inRun(g) && g.stats.phased >= 10; }},
        {"combo32", "hair's breadth", "x16 combo of near misses and phase-throughs", [](Game& g, Progress&) { return inRun(g) && g.stats.maxCombo >= 16; }},
        {"clean", "untouchable", "clear a mode without getting hit", [](Game& g, Progress&) { return inRun(g) && g.stats.cleanModes >= 1 && g.kind != RunKind::TUTORIAL; }},
        {"slasher", "still in one piece", "clear slasher without a single slash", [](Game& g, Progress&) { return inRun(g) && g.stats.clearedClean.count("slasher"); }},
        {"swarm25", "kingmaker", "lead 25 swarm into the red in one run", [](Game& g, Progress&) { return inRun(g) && g.stats.kills >= 25; }},
        {"thaw10", "ice breaker", "break out of ice 10 times in one run", [](Game& g, Progress&) { return inRun(g) && g.stats.thaws >= 10; }},
        {"bomb10", "hot hands", "pass the bomb 10 times in one run", [](Game& g, Progress&) { return inRun(g) && g.stats.bombPasses >= 10; }},
        {"blackout", "night owl", "clear blackout without getting hit", [](Game& g, Progress&) { return inRun(g) && g.stats.clearedClean.count("blackout"); }},
        {"powerups", "greedy", "grab 5 power-ups in one run", [](Game& g, Progress&) { return inRun(g) && g.stats.powerups >= 5; }},
        {"endless5", "five deep", "reach mode 5 in endless", [](Game& g, Progress&) { return inRun(g) && g.kind == RunKind::ENDLESS && g.modeIndex >= 4; }},
        {"endless10", "no brakes", "reach mode 10 in endless", [](Game& g, Progress&) { return inRun(g) && g.kind == RunKind::ENDLESS && g.modeIndex >= 9; }},
        {"bpm200", "overclocked", "survive at 200 bpm", [](Game& g, Progress&) { return inRun(g) && g.stats.maxBpm >= 199.0; }},
        {"score10k", "five digits", "score 10,000 in one run (not on chill)", [](Game& g, Progress&) { return inRun(g) && g.difficulty != CHILL && g.score >= 10000; }},
        {"score50k", "big number", "score 50,000 in one run (not on chill)", [](Game& g, Progress&) { return inRun(g) && g.difficulty != CHILL && g.score >= 50000; }},
        {"near20", "close call", "20 near misses in one run", [](Game& g, Progress&) { return inRun(g) && g.stats.nearMisses >= 20; }},
        {"boss1", "butchered", "beat the butcher", [](Game&, Progress& p) { return p.levelsCleared() >= 4; }},
        {"boss2", "dethroned", "beat the swarm queen", [](Game&, Progress& p) { return p.levelsCleared() >= 8; }},
        {"boss3", "deragaded", "beat the final boss", [](Game&, Progress& p) { return p.levelsCleared() >= 12; }},
        {"hard", "no chill", "beat any level on hard", [](Game&, Progress& p) {
             for (auto& l : allLevels()) if (p.levelBeatenOn(l->id, HARD)) return true;
             return false; }},
        {"dashless", "who needs dashes", "beat a level without dashing once", [](Game& g, Progress&) { return g.state == State::WON && g.kind == RunKind::LEVEL && g.stats.dashes == 0; }},
        {"daily", "daily driver", "play a daily challenge", [](Game&, Progress& p) { return p.dailiesPlayed() >= 1; }},
        {"daily5", "regular", "play 5 daily challenges", [](Game&, Progress& p) { return p.dailiesPlayed() >= 5; }},
        {"level1", "first steps", "beat level 1", [](Game&, Progress& p) { return p.levelsCleared() >= 1; }},
        {"level6", "halfway", "beat level 6", [](Game&, Progress& p) { return p.levelsCleared() >= 6; }},
        {"flawless", "flawless", "beat a level without getting hit", [](Game&, Progress& p) {
             for (auto& l : allLevels()) if (p.levelFlawless(l->id)) return true;
             return false; }},
    };
    return all;
}

const std::vector<Skin>& skins() {
    static std::vector<Skin> all = {
        {0, "shard", 0xFFFFF27Au, Shape::DIAMOND, ""}, {1, "mint", 0xFF7CFFB0u, Shape::DIAMOND, "tutorial"},
        {2, "dot", 0xFF22E5FFu, Shape::CIRCLE, "perfect10"}, {3, "dart", 0xFFFF7A2Eu, Shape::TRIANGLE, "level1"},
        {4, "block", 0xFFB0A8FFu, Shape::SQUARE, "clean"}, {5, "star", 0xFFFFC23Au, Shape::STAR, "near20"},
        {6, "blood", 0xFFFF2E4Au, Shape::TRIANGLE, "boss1"}, {7, "royal", 0xFFFFD700u, Shape::STAR, "boss2"},
        {8, "void", 0xFFE040FFu, Shape::DIAMOND, "boss3"}, {9, "ice", 0xFFBFF6FFu, Shape::SQUARE, "thaw10"},
        {10, "daily", 0xFF4AF2C8u, Shape::CIRCLE, "daily5"}, {11, "hardcore", 0xFFFFFFFFu, Shape::STAR, "hard"},
    };
    return all;
}

bool skinOpen(Progress& p, const Skin& k) {
    if (k.unlock.empty()) return true;
    for (auto& a : achievements()) if (a.id == k.unlock) return p.has(a);
    return false;
}

int64_t Session::today() {
    std::time_t t = std::time(nullptr);
    std::tm* lt = std::localtime(&t);
    return (lt->tm_year + 1900) * 10000LL + (lt->tm_mon + 1) * 100 + lt->tm_mday;
}

void Session::startLevel(int id) {
    if (!levelOpen(id)) return;
    storyRun = false;
    prep(); game.startLevel(allLevels()[id]); recorded_ = false; newBest = false;
}

void Session::startStoryLevel(int id) {
    if (id < 0 || id >= Story::size() || !storyOpen(id)) return;
    prep(); game.startLevel(allLevels()[id]); recorded_ = false; newBest = false;
    storyRun = true;
}

void Session::startCustom(const CustomLevel& l, double from, bool practice) {
    storyRun = false;
    prep();
    playing_ = std::make_shared<CustomLevel>(l);
    justVerified = false;
    game.startCustom(l, from, practice);
    recorded_ = false; newBest = false;
}

void Session::retry() {
    switch (game.kind) {
    case RunKind::ENDLESS: startEndless(); break;
    case RunKind::TUTORIAL: startTutorial(); break;
    case RunKind::LEVEL: if (storyRun) startStoryLevel(game.level ? game.level->id : 0); else startLevel(game.level ? game.level->id : 0); break;
    case RunKind::DAILY: startDaily(); break;
    case RunKind::CUSTOM: if (playing_) { auto p = *playing_; startCustom(p, game.customFrom, game.practice); } break;
    }
}

bool Session::hasNextLevel() {
    return game.kind == RunKind::LEVEL && game.state == State::WON && game.level && game.level->id + 1 < int(allLevels().size());
}

void Session::update(double dt) {
    game.update(dt);
    if (!recorded_ && (game.state == State::DEAD || game.state == State::WON)) {
        recorded_ = true;
        if (progressionOn()) record();
    }
    if (progressionOn()) checkAchievements();
    if (!toasts.empty()) { toasts.front().t += dt; if (toasts.front().t > 2.6) toasts.pop_front(); }
}

void Session::record() {
    Game& g = game;
    switch (g.kind) {
    case RunKind::ENDLESS:
        if (g.score > progress.bestEndless()) { progress.setBestEndless(g.score); newBest = true; }
        progress.setBestMode(std::max(progress.bestMode(), int64_t(g.modeIndex + 1)));
        break;
    case RunKind::TUTORIAL: if (g.state == State::WON) progress.setTutorialDone(true); break;
    case RunKind::CUSTOM: {
        auto l = playing_;
        if (g.state == State::WON && !g.practice && l && l->onlineId.empty()) {
            CustomLevel saved;
            if (levels.load(l->id, saved) && !saved.verified && LocalLevels::sameContent(saved, *l)) {
                saved.verified = true;
                levels.save(saved);
                l->verified = true;
                justVerified = true;
            }
        }
        break;
    }
    case RunKind::DAILY:
        progress.setDailiesPlayed(progress.dailiesPlayed() + 1);
        if (g.score > progress.dailyBest(g.dailySeed)) { progress.setDailyBest(g.dailySeed, g.score); newBest = true; }
        break;
    case RunKind::LEVEL: {
        if (!g.level) break;
        int id = g.level->id;
        if (g.state == State::WON) {
            if (storyRun && id + 1 > progress.storyCleared()) progress.setStoryCleared(id + 1);
            if (id + 1 > progress.levelsCleared()) progress.setLevelsCleared(id + 1);
            if (g.stats.hitsTaken == 0) progress.setLevelFlawless(id);
            progress.setLevelBeatenOn(id, g.difficulty);
        }
        if (g.score > progress.levelBest(id)) { progress.setLevelBest(id, g.score); newBest = g.state == State::WON; }
        break;
    }
    }
}

void Session::checkAchievements() {
    for (auto& a : achievements()) {
        if (progress.has(a)) continue;
        if (a.check(game, progress)) {
            progress.unlock(a);
            toasts.push_back({a.name, a.desc});
            game.fx(Fx::UNLOCK);
        }
    }
}

} // namespace drg
