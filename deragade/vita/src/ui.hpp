// port of core/Ui.kt + core/ui/*.kt
#pragma once
#include "online.hpp"
#include "renderer.hpp"
#include "synth.hpp"
#include <cctype>
#include <chrono>
#include <cstring>
#include <mutex>

namespace drg {

inline uint32_t SDL_GetTicksShim() {
    return uint32_t(std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count());
}

enum class Screen { TITLE, STORY, STORY_SCENE, LEVELS, ACHIEVEMENTS, CHEATS, SETTINGS, SKINS, GAME, CREATE, EDITOR, LEVEL_SETTINGS, ONLINE, ONLINE_DETAIL };
enum class Key { UP, DOWN, LEFT, RIGHT, SPACE, DELETE_, UNDO, REDO, COPY, PASTE, PLAY, ENTER };

class Kit {
public:
    float w = 1, h = 1, s = 1;
    /** how far the menu column sits from the screen's left edge (landscape), for full-width strips */
    float ox = 0;
    Paint fill, stroke{Paint::STROKE}, text;
    Color bg = col::rgb(9, 8, 18), cyan = Art::cyan, pink = Art::pink, yellow = Art::yellow, green = col::rgb(124, 255, 90),
          gold = col::rgb(255, 194, 58), violet = col::rgb(224, 64, 255), mint = col::rgb(74, 242, 200), dim = col::argb(120, 255, 255, 255);
    struct Hit { RectF r; std::function<void()> tap; std::function<void(float, float, bool)> drag; bool deferTap = false; };
    std::vector<Hit> hits;
    Kit() { text.font = Font::DISPLAY; text.textAlign = Align::CENTER; }
    void begin(float ww, float hh, float ss, float oxx) { w = ww; h = hh; s = ss; ox = oxx; hits.clear(); }
    Color alpha(Color c, float a) const { return Art::alpha(c, a); }
    void label(Gfx& c, const std::string& str, float x, float y, float size, Color color, Align align = Align::CENTER);
    float fit(Gfx& c, const std::string& str, float size, float maxW);
    void tap(const RectF& r, bool defer, std::function<void()> f) { hits.push_back({r, std::move(f), nullptr, defer}); }
    void dragArea(const RectF& r, std::function<void(float, float, bool)> f) { hits.push_back({r, nullptr, std::move(f), false}); }
    void shard(Gfx& c, const RectF& r, const std::string& title, Color color, int icon, const std::string& sub, bool enabled, float pulse, bool defer, std::function<void()> onTap);
    void iconButton(Gfx& c, float cx, float cy, float rad, Art::Icon icon, Color color, const std::string& caption, bool active, bool enabled, std::function<void()> onTap);
    void chip(Gfx& c, const RectF& r, const std::string& title, Color color, bool selected, bool enabled, bool defer, std::function<void()> onTap);
    void stepper(Gfx& c, const RectF& r, const std::string& name, const std::string& value, Color color, std::function<void()> dec, std::function<void()> inc);
    void header(Gfx& c, const std::string& title, const std::string& sub, std::function<void()> back);
    void panel(Gfx& c, const RectF& r, Color color, float a = 0.06f);
    float wrap(Gfx& c, const std::string& str, float cx, float y0, float maxW, float size, Color color);
};

class TextEntry {
public:
    TextEntry(std::string title, std::string initial, int max, std::function<void(std::string)> onDone)
        : title(std::move(title)), value(initial.substr(0, max)), max(max), onDone(std::move(onDone)) {}
    std::string title, value; int max; std::function<void(std::string)> onDone;
    bool done = false, shift = false;
    void typed(char ch);
    void key(Key k);
    void draw(Gfx& c, Kit& kit);
private:
    void finish();
};

class Ui;

class EditorScreen {
public:
    explicit EditorScreen(Ui& ui);
    std::shared_ptr<CustomLevel> level;
    void open(const CustomLevel& l);
    void newLevel();
    void close();
    void test();
    void wheel(float amount);
    void key(Key k);
    void draw(Gfx& c, double dt);
    void drawList(Gfx& c);
    void drawSettings(Gfx& c);
    void upload(const CustomLevel& l);
private:
    Ui& ui;
    double cursor = 0, snap = 0.5; float zoom = 1;
    int tool = -1;              // EvType index, -1 none
    int sel = -1;               // index into level->events
    std::vector<std::string> undo, redo;
    std::vector<Ev> clipboard;
    bool playing = false, checking = false;
    std::vector<double> unsafe;
    std::string status; double statusT = 0;
    struct StillClock : BeatClock { double b = 0; double beat() override { return b; } double bpm() override { return 120; } void setTempo(double, double, bool) override {} } still;
    Game previewGame;
    Renderer preview;
    RectF pv;
    bool timelineActive = false; float tlStartX = 0; double tlStartV = 0; bool tlMoving = false;
    bool moveActive = false;
    void save();
    void snapshot();
    void changed() { save(); }
    void restore(const std::string& json);
    void doUndo();
    void doRedo();
    void say(const std::string& m) { status = m; statusT = 2.5; }
    double snapBeat(double b) const { return std::max(0.0, std::floor(b / snap + 0.5) * snap); }
    void playFromCursor();
    void checkFairness();
    void deleteSel();
    void copyBar();
    void pasteBar();
    void drawPreviewArea(Gfx& c, double aspect);
    int pick(double x, double y, double aspect);
    void drawTimeline(Gfx& c, const RectF& r);
    void drawPalette(Gfx& c, float top);
    void drawInspector(Gfx& c, float top);
    Ev* selected() { return level && sel >= 0 && sel < int(level->events.size()) ? &level->events[sel] : nullptr; }
};

class OnlineScreen {
public:
    explicit OnlineScreen(Ui& ui) : ui(ui) {}
    void opened();
    void draw(Gfx& c);
    void drawDetail(Gfx& c);
    void likeButton(Gfx& c, const RectF& r);
private:
    Ui& ui;
    std::string tab = "recent", search, error;
    std::vector<OnlineLevel> rows;
    int page = 0; bool loading = false, more = true;
    std::shared_ptr<OnlineLevel> current;
    std::shared_ptr<CustomLevel> currentLevel;
    std::set<std::string> liked;
    int gen = 0;   // drops replies from an older tab/search
    void reload();
    void load();
    void openDetail(const OnlineLevel& o);
};

class Ui {
public:
    Ui(Session& session, Renderer& r, std::function<void()> pauseAudio, std::function<void()> resumeAudio, std::function<void()> applySettings);
    Session& session; Renderer& r;
    std::function<void()> pauseAudio, resumeAudio, applySettings;
    Screen screen = Screen::TITLE;
    Kit kit;
    LevelApi api;
    EditorScreen editor;
    OnlineScreen online;
    Screen returnTo = Screen::TITLE;
    float scroll = 0, maxScroll = 0;
    std::unique_ptr<TextEntry> entry;
    Game& g() { return session.game; }
    Progress& p() { return session.progress; }
    void post(std::function<void()> f) { std::lock_guard<std::mutex> l(postLock_); posted_.push_back(std::move(f)); }
    void toast(const std::string& t, const std::string& b = "") { session.toasts.push_back({t, b}); }
    /** landscape screens show the menus as a centered column, the arena still fills everything */
    bool landscape() const { return r.w > r.h; }
    /** the title and the cutscenes use the whole screen, everything else the column */
    bool fullScreen() const { return screen == Screen::TITLE || screen == Screen::STORY_SCENE; }
    float W() const { return landscape() && !fullScreen() ? std::min(r.w, r.h * 0.5625f * 1.45f) : r.w; }
    float H() const { return r.h; }
    float S() const { return landscape() ? r.h * 0.5625f : r.w; }
    float offX() const { return (r.w - W()) / 2; }
    bool gameInput() { return screen == Screen::GAME && g().inRun() && !g().paused && !entry; }
    void go(Screen sc, bool back = false);
    void open(Screen sc);
    void playNow(std::function<void()> start);
    void pause();
    void leaveRun();
    bool back();
    bool down(float x, float y);
    void move(float x, float y);
    void up(float x, float y);
    void wheel(float amount);
    void key(Key k);
    void typed(char ch);
    void draw(Gfx& c, double beat, double dt);
    void skinIcon(Gfx& c, const Skin& k, float x, float y, float rad, float a);
    /** start a story level, with its cutscene first if it has one */
    void playStory(int level);
    void showScene(const Scene& sc, std::function<void()> then);
private:
    float slideT = 0, slideDir = 1;
    int logoTaps = 0; RectF logo;
    float lastY = -1, downX = 0, downY = 0; bool dragged = false;
    std::function<void()> pendingTap;
    std::function<void(float, float, bool)> dragging;
    std::mutex postLock_;
    std::vector<std::function<void()>> posted_;
    bool scrolls() const;
    void unpause();
    void title(Gfx& c, double beat, double dt);
    struct MenuItem { std::string title, sub; Color color; Art::Icon icon; std::function<void()> act; };
    std::vector<MenuItem> menuItems();
    int menuSel = 0; float menuSlide[8] = {}; float titleT = 0; Path bar;
    void story(Gfx& c);
    void scene(Gfx& c, double beat, double dt);
    const Scene* sceneNow = nullptr; int sceneLine = 0; float sceneT = 0; std::function<void()> sceneThen;
    bool lineDone() const;
    void advanceScene();
    void scrollArea(Gfx& c, float contentH, float top, float bottom, const std::function<void(float)>& body);
    void levels(Gfx& c);
    void achievementsScreen(Gfx& c);
    void skinsScreen(Gfx& c);
    void settings(Gfx& c);
    void cheats(Gfx& c);
    void game(Gfx& c);
    void pauseMenu(Gfx& c);
    void results(Gfx& c);
    void toasts(Gfx& c);
};

std::string fmtd(const char* f, double v);

} // namespace drg
