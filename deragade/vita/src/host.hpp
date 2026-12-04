// port of core/GameHost.kt
#pragma once
#include "ui.hpp"

namespace drg {

struct Platform {
    Store* store; Files* files; float density = 1; bool mouseMode = false;
    std::function<int64_t()> playedFrames; int sampleRate = 44100;
};

class GameHost {
public:
    explicit GameHost(Platform pf);
    Platform pf;
    Synth synth;
    Game game;
    Progress progress;
    Session session;
    Renderer renderer;
    Ui ui;
    std::mutex lock;
    void applySettings();
    void layout(int w, int h) { std::lock_guard<std::mutex> l(lock); renderer.layout(w, h); }
    void frame(Gfx& g, double dt);
    void pointerDown(int id, float x, float y);
    void pointerMove(int id, float x, float y);
    void pointerUp(int id, float x, float y, bool last, bool cancel = false);
    void mouseDown(float x, float y);
    void mouseMove(float x, float y, bool pressed);
    void mouseUp(float x, float y) { std::lock_guard<std::mutex> l(lock); ui.up(x, y); }
    void keyDir(double dx, double dy);
    void dashKey();
    void scroll(float a) { std::lock_guard<std::mutex> l(lock); ui.wheel(a); }
    void key(Key k) { std::lock_guard<std::mutex> l(lock); ui.key(k); }
    void typed(char c) { std::lock_guard<std::mutex> l(lock); ui.typed(c); }
    bool typing() { return ui.entry != nullptr; }
    bool back() { std::lock_guard<std::mutex> l(lock); return ui.back(); }
    void appPaused() { std::lock_guard<std::mutex> l(lock); ui.pause(); }
private:
    int dragId = -1;
    float lastX = 0, lastY = 0, downX = 0, downY = 0, lastTapX = 0, lastTapY = 0, fingerX = -1, fingerY = -1;
    int64_t downT = 0, lastTapUpT = 0;
    bool downFrozen = false;
    double sensitivity = 1.5, keyDx = 0, keyDy = 0;
    bool follow = false;
    float tapSlop() const { return 14 * pf.density; }
    void followStep(double dt);
    void worldDrag(double sx, double sy);
};

} // namespace drg
