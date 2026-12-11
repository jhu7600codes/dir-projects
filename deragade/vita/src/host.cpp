// port of core/GameHost.kt
#include "host.hpp"
#include "log.hpp"

namespace drg {

static int64_t nowMs() { return int64_t(SDL_GetTicksShim()); }

GameHost::GameHost(Platform p)
    : pf((dlog("host: begin"), p)), synth(p.sampleRate, p.playedFrames), game((dlog("host: synth ok"), synth), [this](Fx e) { synth.sfx(e); }, 1), progress((dlog("host: game ok"), *p.store)), session((dlog("host: progress ok"), game), progress, *p.files),
      renderer(game), ui(session, renderer, [this] { synth.playing = false; }, [this] { synth.playing = true; }, [this] { applySettings(); }) {
    dlog("host: ui ok");
    applySettings();
    dlog("host: settings ok");
}

void GameHost::applySettings() {
    sensitivity = progress.sensitivity();
    follow = progress.controlStyle() == 1;
    synth.musicVol = progress.musicVol() / 10.0;
    synth.sfxVol = progress.sfxVol() / 10.0;
    int sk = progress.skin();
    renderer.skin = sk >= 0 && sk < int(skins().size()) ? skins()[sk] : skins()[0];
}

void GameHost::frame(Gfx& g, double dt) {
    std::lock_guard<std::mutex> l(lock);
    followStep(dt);
    if ((keyDx != 0 || keyDy != 0) && ui.gameInput()) {
        double v = 1.15 * sensitivity / 1.5 * dt;
        worldDrag(keyDx * v, keyDy * v);
    }
    session.update(dt);
    renderer.draw(g, dt, ui.screen == Screen::GAME, false);
    ui.draw(g, game.beat(), dt);
}

/** a movement in screen directions, turned into the arena's directions */
void GameHost::worldDrag(double sx, double sy) {
    if (renderer.rotated) game.drag(sy, -sx); else game.drag(sx, sy);
}

void GameHost::followStep(double dt) {
    if (!(follow || pf.mouseMode) || fingerX < 0 || !ui.gameInput() || renderer.w <= 1) return;
    Player& p = game.player;
    // finger in world units (the arena is turned on landscape), aimed a bit above the finger on screen
    double u = renderer.s, lift = pf.mouseMode ? 0.0 : 0.12, tx, ty;
    if (renderer.rotated) { tx = fingerY / u - lift; ty = (renderer.w - fingerX) / u; }
    else { tx = fingerX / u; ty = fingerY / u - lift; }
    if (game.mirrorDrag) tx = 1 - tx;
    if (game.flipY) ty = game.aspect() - ty;
    double dx = tx - p.x, dy = ty - p.y, d = std::hypot(dx, dy), mx = 2.2 * sensitivity / 1.5 * dt;
    if (d > mx) { dx = dx / d * mx; dy = dy / d * mx; }
    game.drag(game.mirrorDrag ? -dx : dx, game.flipY ? -dy : dy);
}

void GameHost::pointerDown(int id, float x, float y) {
    std::lock_guard<std::mutex> l(lock);
    if (ui.down(x, y)) return;
    bool wasFrozen = game.player.frozen();
    game.tap();
    int64_t now = nowMs();
    if (dragId >= 0 && id != dragId) { if (!wasFrozen) game.dash(); return; }
    bool dbl = now - lastTapUpT < 260 && std::hypot(x - lastTapX, y - lastTapY) < tapSlop() * 5;
    if (dbl && !wasFrozen) { game.dash(); lastTapUpT = 0; }
    dragId = id; lastX = x; lastY = y; downX = x; downY = y; fingerX = x; fingerY = y; downT = now; downFrozen = wasFrozen;
}

void GameHost::pointerMove(int id, float x, float y) {
    std::lock_guard<std::mutex> l(lock);
    ui.move(x, y);
    if (id != dragId || !ui.gameInput()) return;
    fingerX = x; fingerY = y;
    if (!follow) { double k = sensitivity / renderer.s; worldDrag((x - lastX) * k, (y - lastY) * k); }
    lastX = x; lastY = y;
}

void GameHost::pointerUp(int id, float x, float y, bool last, bool cancel) {
    std::lock_guard<std::mutex> l(lock);
    if (last) ui.up(x, y);
    if (id == dragId) {
        bool quick = nowMs() - downT < 200, still = std::hypot(x - downX, y - downY) < tapSlop();
        if (quick && still && !downFrozen && !cancel) { lastTapUpT = nowMs(); lastTapX = x; lastTapY = y; }
        dragId = -1; fingerX = -1;
    }
    if (last) { dragId = -1; fingerX = -1; }
}

void GameHost::mouseDown(float x, float y) {
    std::lock_guard<std::mutex> l(lock);
    if (ui.down(x, y)) return;
    if (ui.gameInput()) { if (game.player.frozen()) game.tap(); else game.dash(); }
}

void GameHost::mouseMove(float x, float y, bool pressed) {
    std::lock_guard<std::mutex> l(lock);
    if (pressed) ui.move(x, y);
    if (ui.gameInput()) { fingerX = x; fingerY = y; }
}

void GameHost::keyDir(double dx, double dy) {
    std::lock_guard<std::mutex> l(lock);
    if (dx != 0 || dy != 0) fingerX = -1;
    keyDx = dx; keyDy = dy;
}

void GameHost::dashKey() {
    std::lock_guard<std::mutex> l(lock);
    if (ui.gameInput()) { if (game.player.frozen()) game.tap(); else game.dash(); }
}

} // namespace drg
