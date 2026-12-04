// port of core/logic/Progress.kt: saves, awards, skins, session glue
#pragma once
#include "editor.hpp"
#include "story.hpp"
#include <deque>

namespace drg {

struct Store {
    virtual ~Store() = default;
    virtual int64_t getLong(const std::string& k, int64_t def) = 0;
    virtual void putLong(const std::string& k, int64_t v) = 0;
    virtual std::string getString(const std::string& k, const std::string& def) = 0;
    virtual void putString(const std::string& k, const std::string& v) = 0;
    bool getBool(const std::string& k, bool def) { return getLong(k, def ? 1 : 0) != 0; }
    void putBool(const std::string& k, bool v) { putLong(k, v ? 1 : 0); }
};

struct Achievement;

class Progress {
public:
    explicit Progress(Store& s) : s(s) {}
    Store& s;
    int difficulty() { return clampv(int(s.getLong("difficulty", 1)), 0, 2); }
    void setDifficulty(int d) { s.putLong("difficulty", d); }
    std::string bestKey() { int d = difficulty(); return d == NORMAL ? "best" : d == CHILL ? "best_chill" : "best_hard"; }
    int64_t bestEndless() { return s.getLong(bestKey(), 0); }
    void setBestEndless(int64_t v) { s.putLong(bestKey(), v); }
    int64_t bestMode() { return s.getLong("best_mode", 0); }
    void setBestMode(int64_t v) { s.putLong("best_mode", v); }
    int levelsCleared() { return int(s.getLong("levels", 0)); }
    void setLevelsCleared(int v) { s.putLong("levels", v); }
    /** story levels cleared in story mode, in order (0..12) */
    int storyCleared() { return int(s.getLong("story", 0)); }
    void setStoryCleared(int v) { s.putLong("story", v); }
    bool tutorialDone() { return s.getBool("tutorial", false); }
    void setTutorialDone(bool v) { s.putBool("tutorial", v); }
    bool cheatsUnlocked() { return s.getBool("cheats_unlocked", false); }
    void setCheatsUnlocked(bool v) { s.putBool("cheats_unlocked", v); }
    int64_t levelBest(int id) { return s.getLong("lvl_best_" + std::to_string(id), 0); }
    void setLevelBest(int id, int64_t v) { s.putLong("lvl_best_" + std::to_string(id), v); }
    bool levelFlawless(int id) { return s.getBool("lvl_flawless_" + std::to_string(id), false); }
    void setLevelFlawless(int id) { s.putBool("lvl_flawless_" + std::to_string(id), true); }
    static std::string dn(int d) { return d == CHILL ? "chill" : d == HARD ? "hard" : "normal"; }
    bool levelBeatenOn(int id, int d) { return s.getBool("lvl_" + dn(d) + "_" + std::to_string(id), false); }
    void setLevelBeatenOn(int id, int d) { s.putBool("lvl_" + dn(d) + "_" + std::to_string(id), true); }
    int64_t dailyBest(int64_t day) { return s.getLong("daily_" + std::to_string(day), 0); }
    void setDailyBest(int64_t day, int64_t v) { s.putLong("daily_" + std::to_string(day), v); }
    int64_t dailiesPlayed() { return s.getLong("dailies", 0); }
    void setDailiesPlayed(int64_t v) { s.putLong("dailies", v); }
    double sensitivity() { return s.getLong("sens", 150) / 100.0; }
    void setSensitivity(double v) { s.putLong("sens", int64_t(std::lround(v * 100))); }
    int controlStyle() { return int(s.getLong("ctrl", 0)); }
    void setControlStyle(int v) { s.putLong("ctrl", v); }
    bool haptics() { return s.getBool("haptics", true); }
    void setHaptics(bool v) { s.putBool("haptics", v); }
    int musicVol() { return int(s.getLong("music_vol", 8)); }
    void setMusicVol(int v) { s.putLong("music_vol", v); }
    int sfxVol() { return int(s.getLong("sfx_vol", 8)); }
    void setSfxVol(int v) { s.putLong("sfx_vol", v); }
    int skin() { return int(s.getLong("skin", 0)); }
    void setSkin(int v) { s.putLong("skin", v); }
    bool has(const Achievement& a);
    void unlock(const Achievement& a);
};

struct Achievement {
    std::string id, name, desc;
    std::function<bool(Game&, Progress&)> check;
};
const std::vector<Achievement>& achievements();

enum class Shape { DIAMOND, CIRCLE, TRIANGLE, STAR, SQUARE };
struct Skin { int id; std::string name; uint32_t color; Shape shape; std::string unlock; };
const std::vector<Skin>& skins();
bool skinOpen(Progress& p, const Skin& k);

class Session {
public:
    struct Toast { std::string title, body; double t = 0; };
    Session(Game& g, Progress& p, Files& f) : game(g), progress(p), levels(f) {}
    Game& game;
    Progress& progress;
    LocalLevels levels;
    std::deque<Toast> toasts;
    bool newBest = false, justVerified = false;

    bool progressionOn() const { return !game.cheats.any(); }
    bool levelOpen(int id) { return game.cheats.unlockAll || id <= progress.levelsCleared(); }
    /** true while the current run is part of story mode */
    bool storyRun = false;
    bool storyOpen(int id) { return game.cheats.unlockAll || id <= progress.storyCleared(); }
    void startStoryLevel(int id);
    void startEndless() { storyRun = false; prep(); game.startEndless(); recorded_ = false; newBest = false; }
    void startTutorial() { storyRun = false; prep(); game.startTutorial(); recorded_ = false; newBest = false; }
    void startDaily() { storyRun = false; prep(); game.startDaily(today()); recorded_ = false; newBest = false; }
    void startLevel(int id);
    void startCustom(const CustomLevel& l, double from = 0, bool practice = false);
    void retry();
    bool hasNextLevel();
    static int64_t today();
    void update(double dt);

private:
    bool recorded_ = true;
    std::shared_ptr<CustomLevel> playing_;
    void prep() { game.difficulty = progress.difficulty(); game.tierBoost = progress.difficulty() == HARD ? 1 : 0; }
    void record();
    void checkAchievements();
};

} // namespace drg
