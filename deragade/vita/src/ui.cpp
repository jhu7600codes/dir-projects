// port of core/Ui.kt, core/ui/Kit.kt, core/ui/TextEntry.kt
#include "ui.hpp"
#include <cstdio>

namespace drg {

std::string fmtd(const char* f, double v) { char b[64]; snprintf(b, sizeof b, f, v); return b; }

// ================================================================= Kit

void Kit::label(Gfx& c, const std::string& str, float x, float y, float size, Color color, Align align) {
    text.textAlign = align; text.textSize = size; text.color = color;
    c.drawText(str, x, y, text);
}

float Kit::fit(Gfx& c, const std::string& str, float size, float maxW) {
    text.textSize = size;
    float mw = c.measureText(str, text);
    return mw > maxW ? size * maxW / mw : size;
}

void Kit::shard(Gfx& c, const RectF& r, const std::string& title, Color color, int icon, const std::string& sub, bool enabled, float pulse, bool defer, std::function<void()> onTap) {
    Art::shardButton(c, r, color, pulse, enabled);
    float ih = r.height() * 0.42f, tx = r.left + r.height() * 0.45f;
    if (icon >= 0) { Art::icon(c, Art::Icon(icon), tx + ih * 0.4f, r.centerY(), ih, enabled ? color : alpha(color, 0.3f)); tx += ih * 1.25f; }
    float ts = fit(c, title, r.height() * (sub.empty() ? 0.36f : 0.32f), r.right - tx - r.height() * 0.4f);
    float ty = sub.empty() ? r.centerY() + ts * 0.35f : r.centerY() - r.height() * 0.02f;
    label(c, title, tx, ty, ts, enabled ? col::WHITE : alpha(col::WHITE, 0.3f), Align::LEFT);
    if (!sub.empty()) label(c, sub, tx, r.centerY() + r.height() * 0.27f, r.height() * 0.18f, alpha(col::WHITE, enabled ? 0.55f : 0.25f), Align::LEFT);
    if (enabled) tap(r, defer, std::move(onTap));
}

void Kit::iconButton(Gfx& c, float cx, float cy, float rad, Art::Icon icon, Color color, const std::string& caption, bool active, bool enabled, std::function<void()> onTap) {
    fill.color = alpha(color, active ? 0.3f : enabled ? 0.1f : 0.03f); c.drawCircle(cx, cy, rad, fill);
    stroke.color = alpha(color, enabled ? 0.85f : 0.2f); stroke.strokeWidth = 3; c.drawCircle(cx, cy, rad, stroke);
    Art::icon(c, icon, cx, cy, rad * 0.95f, enabled ? color : alpha(color, 0.3f));
    if (!caption.empty()) label(c, caption, cx, cy + rad + s * 0.035f, s * 0.028f, alpha(col::WHITE, enabled ? 0.7f : 0.3f));
    if (enabled) tap(RectF(cx - rad * 1.2f, cy - rad * 1.2f, cx + rad * 1.2f, cy + rad * 1.2f), false, std::move(onTap));
}

void Kit::chip(Gfx& c, const RectF& r, const std::string& title, Color color, bool selected, bool enabled, bool defer, std::function<void()> onTap) {
    float rad = r.height() * 0.35f;
    fill.color = alpha(color, selected ? 0.35f : enabled ? 0.08f : 0.02f); c.drawRoundRect(r, rad, rad, fill);
    stroke.color = alpha(color, selected ? 1.0f : enabled ? 0.5f : 0.15f); stroke.strokeWidth = selected ? 3.5f : 2;
    c.drawRoundRect(r, rad, rad, stroke);
    float ts = fit(c, title, r.height() * 0.42f, r.width() * 0.86f);
    label(c, title, r.centerX(), r.centerY() + ts * 0.36f, ts, enabled ? col::WHITE : alpha(col::WHITE, 0.3f));
    if (enabled) tap(r, defer, std::move(onTap));
}

void Kit::stepper(Gfx& c, const RectF& r, const std::string& name, const std::string& value, Color color, std::function<void()> dec, std::function<void()> inc) {
    label(c, name, r.centerX(), r.top - s * 0.012f, s * 0.03f, alpha(col::WHITE, 0.55f));
    float bw = r.height();
    chip(c, RectF(r.left, r.top, r.left + bw, r.bottom), "-", color, false, true, false, std::move(dec));
    chip(c, RectF(r.right - bw, r.top, r.right, r.bottom), "+", color, false, true, false, std::move(inc));
    float ts = fit(c, value, r.height() * 0.5f, r.width() - bw * 2.2f);
    label(c, value, r.centerX(), r.centerY() + ts * 0.36f, ts, col::WHITE);
}

void Kit::header(Gfx& c, const std::string& title, const std::string& sub, std::function<void()> back) {
    fill.color = bg; c.drawRect(-ox, 0, w + ox, s * 0.27f, fill);
    label(c, title, w / 2, s * 0.17f, s * 0.085f, col::WHITE);
    stroke.color = alpha(cyan, 0.35f); stroke.strokeWidth = 2; c.drawLine(w * 0.3f, s * 0.2f, w * 0.7f, s * 0.2f, stroke);
    if (!sub.empty()) label(c, sub, w / 2, s * 0.245f, s * 0.032f, alpha(col::WHITE, 0.5f));
    if (back) iconButton(c, s * 0.09f, s * 0.14f, s * 0.05f, Art::Icon::BACK, col::WHITE, "", false, true, std::move(back));
}

void Kit::panel(Gfx& c, const RectF& r, Color color, float a) {
    fill.color = alpha(color, a); c.drawRoundRect(r, s * 0.025f, s * 0.025f, fill);
    stroke.color = alpha(color, a * 4); stroke.strokeWidth = 2; c.drawRoundRect(r, s * 0.025f, s * 0.025f, stroke);
}

float Kit::wrap(Gfx& c, const std::string& str, float cx, float y0, float maxW, float size, Color color) {
    text.textSize = size; text.color = color; text.textAlign = Align::CENTER;
    float y = y0;
    std::string line, word;
    auto flush = [&]() {
        if (word.empty()) return;
        std::string next = line.empty() ? word : line + " " + word;
        if (c.measureText(next, text) > maxW && !line.empty()) { c.drawText(line, cx, y, text); y += size * 1.3f; line = word; }
        else line = next;
        word.clear();
    };
    for (char ch : str) { if (ch == ' ') flush(); else word += ch; }
    flush();
    if (!line.empty()) { c.drawText(line, cx, y, text); y += size * 1.3f; }
    return y;
}

// ================================================================= TextEntry

void TextEntry::typed(char ch) {
    if (ch == '\b') { if (!value.empty()) value.pop_back(); return; }
    if (ch == '\n' || ch == '\r') { finish(); return; }
    if (ch < 32 || int(value.size()) >= max) return;
    value += ch;
}
void TextEntry::key(Key k) { if (k == Key::DELETE_) typed('\b'); else if (k == Key::ENTER) finish(); }
void TextEntry::finish() {
    done = true;
    std::string v = value;
    while (!v.empty() && v.back() == ' ') v.pop_back();
    while (!v.empty() && v.front() == ' ') v.erase(v.begin());
    onDone(v);
}

void TextEntry::draw(Gfx& c, Kit& kit) {
    float w = kit.w, h = kit.h, s = kit.s;
    kit.fill.color = kit.alpha(col::BLACK, 0.85f); c.drawRect(-kit.ox, 0, w + kit.ox, h, kit.fill);
    kit.tap(RectF(0, 0, w, h), false, [] {});
    kit.label(c, title, w / 2, h * 0.2f, s * 0.06f, col::WHITE);
    RectF box(w * 0.08f, h * 0.24f, w * 0.92f, h * 0.24f + s * 0.12f);
    kit.panel(c, box, kit.cyan, 0.1f);
    bool blink = (SDL_GetTicksShim() / 500) % 2 == 0;
    std::string shown = value + (blink ? "_" : " ");
    kit.label(c, shown, box.centerX(), box.centerY() + s * 0.02f, kit.fit(c, shown, s * 0.055f, box.width() * 0.9f), col::WHITE);
    kit.label(c, std::to_string(value.size()) + "/" + std::to_string(max), box.right, box.bottom + s * 0.04f, s * 0.026f, kit.dim, Align::RIGHT);
    static const char* rows[] = {"1234567890", "qwertyuiop", "asdfghjkl-", "zxcvbnm_.!"};
    float kw = w * 0.92f / 10, kh = s * 0.11f, y = h * 0.42f;
    for (auto* row : rows) {
        int n = int(strlen(row));
        float x0 = (w - n * kw) / 2;
        for (int i = 0; i < n; i++) {
            char ch = shift ? char(toupper(row[i])) : row[i];
            kit.chip(c, RectF(x0 + i * kw + 3, y, x0 + (i + 1) * kw - 3, y + kh), std::string(1, ch), kit.cyan, false, true, false, [this, ch] { typed(ch); });
        }
        y += kh + s * 0.015f;
    }
    float q = w * 0.92f / 4, x0 = w * 0.04f;
    kit.chip(c, RectF(x0, y, x0 + q - 4, y + kh), shift ? "ABC" : "abc", kit.violet, shift, true, false, [this] { shift = !shift; });
    kit.chip(c, RectF(x0 + q, y, x0 + q * 2 - 4, y + kh), "space", kit.cyan, false, true, false, [this] { typed(' '); });
    kit.chip(c, RectF(x0 + q * 2, y, x0 + q * 3 - 4, y + kh), "del", kit.pink, false, true, false, [this] { typed('\b'); });
    kit.chip(c, RectF(x0 + q * 3, y, x0 + q * 4 - 4, y + kh), "done", kit.green, true, true, false, [this] { finish(); });
}

// ================================================================= Ui

Ui::Ui(Session& s, Renderer& rr, std::function<void()> pa, std::function<void()> ra, std::function<void()> as)
    : session(s), r(rr), pauseAudio(std::move(pa)), resumeAudio(std::move(ra)), applySettings(std::move(as)), api(s.progress.s), editor(*this), online(*this) {}

bool Ui::scrolls() const {
    return screen == Screen::LEVELS || screen == Screen::ACHIEVEMENTS || screen == Screen::SKINS || screen == Screen::CREATE || screen == Screen::ONLINE;
}

void Ui::go(Screen sc, bool back) {
    if (sc == screen) return;
    screen = sc; scroll = 0; slideT = 1; slideDir = back ? -1.0f : 1.0f;
    g().fx(Fx::CLICK);
    if (sc == Screen::ONLINE) online.opened();
}

void Ui::open(Screen sc) { screen = sc; scroll = 0; slideT = 0; if (sc == Screen::ONLINE) online.opened(); }

void Ui::playNow(std::function<void()> start) { g().fx(Fx::CLICK); start(); screen = Screen::GAME; slideT = 0; }

void Ui::pause() { if (screen == Screen::GAME && g().inRun() && !g().paused) { g().paused = true; pauseAudio(); } }

void Ui::unpause() { g().paused = false; g().player.invuln = std::max(g().player.invuln, 0.8); resumeAudio(); }

void Ui::leaveRun() {
    if (g().paused) { g().paused = false; resumeAudio(); }
    bool custom = g().kind == RunKind::CUSTOM;
    g().quit();
    go(custom ? returnTo : Screen::TITLE, true);
}

bool Ui::back() {
    if (entry) { entry.reset(); return true; }
    switch (screen) {
    case Screen::TITLE: return false;
    case Screen::GAME:
        if (g().inRun() && !g().paused) pause();
        else if (g().inRun() && g().paused) unpause();
        else leaveRun();
        break;
    case Screen::EDITOR: editor.close(); go(Screen::CREATE, true); break;
    case Screen::LEVEL_SETTINGS: go(Screen::EDITOR, true); break;
    case Screen::ONLINE_DETAIL: go(Screen::ONLINE, true); break;
    default: go(Screen::TITLE, true);
    }
    return true;
}

bool Ui::down(float sx, float y) {
    if (gameInput()) {
        if (sx > r.w - S() * 0.16f && y < S() * 0.16f) { pause(); return true; }
        return false;
    }
    float x = sx - offX();
    if (screen == Screen::TITLE && !entry && logo.contains(x, y)) {
        logoTaps++;
        if (logoTaps >= 7 && !p().cheatsUnlocked()) { p().setCheatsUnlocked(true); toast("cheats unlocked", "progression is off while any cheat is on"); g().fx(Fx::UNLOCK); }
        return true;
    }
    lastY = y; downX = x; downY = y; dragged = false;
    Kit::Hit* hit = nullptr;
    for (auto it = kit.hits.rbegin(); it != kit.hits.rend(); ++it) if (it->r.contains(x, y)) { hit = &*it; break; }
    if (!hit) return true;
    if (hit->drag) { dragging = hit->drag; pendingTap = hit->tap; dragging(x, y, false); return true; }
    if (scrolls() || hit->deferTap) pendingTap = hit->tap;
    else if (hit->tap) { auto f = hit->tap; f(); }
    return true;
}

void Ui::move(float sx, float y) {
    float x = sx - offX();
    if (std::hypot(x - downX, y - downY) > S() * 0.025f) dragged = true;
    if (dragging) { if (dragged) dragging(x, y, false); return; }
    if (!scrolls() || lastY < 0) return;
    scroll = clampv(scroll - (y - lastY), 0.0f, maxScroll);
    lastY = y;
}

void Ui::up(float sx, float y) {
    float x = sx - offX();
    if (dragging) { auto d = dragging; dragging = nullptr; pendingTap = nullptr; d(x, y, true); return; }
    if (!dragged && pendingTap) { auto f = pendingTap; pendingTap = nullptr; f(); }
    pendingTap = nullptr;
    lastY = -1;
}

void Ui::wheel(float amount) {
    if (screen == Screen::EDITOR) { editor.wheel(amount); return; }
    if (scrolls()) scroll = clampv(scroll + amount * S() * 0.15f, 0.0f, maxScroll);
}

void Ui::key(Key k) {
    if (entry) { entry->key(k); return; }
    if (screen == Screen::EDITOR) editor.key(k);
}

void Ui::typed(char ch) { if (entry) entry->typed(ch); }

void Ui::draw(Gfx& c, double beat, double dt) {
    std::vector<std::function<void()>> jobs;
    { std::lock_guard<std::mutex> l(postLock_); jobs.swap(posted_); }
    for (auto& j : jobs) j();
    kit.begin(W(), H(), S(), offX());
    slideT = std::max(0.0f, slideT - float(dt) * 4.5f);
    float off = slideT * slideT * W() * 0.22f * slideDir;
    c.save();
    c.translate(offX() + off, 0);
    switch (screen) {
    case Screen::TITLE: title(c, beat); break;
    case Screen::LEVELS: levels(c); break;
    case Screen::ACHIEVEMENTS: achievementsScreen(c); break;
    case Screen::CHEATS: cheats(c); break;
    case Screen::SETTINGS: settings(c); break;
    case Screen::SKINS: skinsScreen(c); break;
    case Screen::GAME: game(c); break;
    case Screen::CREATE: editor.drawList(c); break;
    case Screen::EDITOR: editor.draw(c, dt); break;
    case Screen::LEVEL_SETTINGS: editor.drawSettings(c); break;
    case Screen::ONLINE: online.draw(c); break;
    case Screen::ONLINE_DETAIL: online.drawDetail(c); break;
    }
    c.restore();
    if (slideT > 0) { kit.fill.color = kit.alpha(col::BLACK, slideT * 0.5f); c.drawRect(0, 0, r.w, H(), kit.fill); }
    c.save(); c.translate(offX(), 0);
    if (entry) { if (entry->done) entry.reset(); else entry->draw(c, kit); }
    toasts(c);
    c.restore();
}

// ---------------------------------------------------------------- title
void Ui::title(Gfx& c, double beat) {
    float w = W(), h = H(), s = S();
    float pulse = float(1 - (beat - std::floor(beat))); pulse *= pulse;
    float lh = s * 0.105f, ly = h * 0.12f;
    Art::logo(c, w / 2, ly, lh, beat);
    float lw = Art::wordWidth("DERAGADE", lh);
    logo.set(w / 2 - lw / 2, ly - lh, w / 2 + lw / 2, ly + lh);
    kit.label(c, "dash. dodge. don't get tagged.", w / 2, ly + lh * 0.95f, s * 0.034f, kit.alpha(col::WHITE, 0.5f));
    float y = h * 0.215f, segW = w * 0.76f / 3;
    for (int i = 0; i < 3; i++) {
        Color cl = i == 0 ? kit.green : i == 1 ? kit.cyan : kit.pink;
        kit.chip(c, RectF(w * 0.12f + i * segW + 4, y, w * 0.12f + (i + 1) * segW - 4, y + s * 0.075f), DIFFICULTIES[i].label, cl, p().difficulty() == i, true, false,
                 [this, i] { p().setDifficulty(i); g().fx(Fx::CLICK); });
    }
    kit.label(c, DIFFICULTIES[p().difficulty()].blurb, w / 2, y + s * 0.11f, s * 0.028f, kit.alpha(col::WHITE, 0.45f));
    y = h * 0.3f;
    float bh = s * 0.155f, gap = s * 0.178f, left = w * 0.08f, right = w * 0.92f;
    int beaten = std::min(p().levelsCleared(), int(allLevels().size()));
    kit.shard(c, RectF(left, y, right, y + bh), "play", kit.cyan, int(Art::Icon::PLAY), std::to_string(beaten) + "/" + std::to_string(allLevels().size()) + " levels beaten",
              true, pulse, false, [this] { go(Screen::LEVELS); });
    y += gap;
    float half = (right - left - s * 0.03f) / 2;
    int64_t best = p().bestEndless();
    kit.shard(c, RectF(left, y, left + half, y + bh), "endless", kit.pink, int(Art::Icon::LEVELS), best > 0 ? "best " + std::to_string(best) : "forever", true, 0, false,
              [this] { playNow([this] { session.startEndless(); }); });
    kit.shard(c, RectF(left + half + s * 0.03f, y, right, y + bh), "daily", kit.mint, int(Art::Icon::DAILY), modifierLabel(modifierForDay(Session::today())), true, 0, false,
              [this] { playNow([this] { session.startDaily(); }); });
    y += gap;
    kit.shard(c, RectF(left, y, left + half, y + bh), "create", kit.gold, int(Art::Icon::CREATE), std::to_string(session.levels.all().size()) + " levels", true, 0, false,
              [this] { go(Screen::CREATE); });
    kit.shard(c, RectF(left + half + s * 0.03f, y, right, y + bh), "online", kit.violet, int(Art::Icon::ONLINE), "play others' levels", true, 0, false,
              [this] { go(Screen::ONLINE); });
    y += gap + s * 0.06f;
    int got = 0;
    for (auto& a : achievements()) if (p().has(a)) got++;
    struct Item { Art::Icon icon; std::string cap; Color color; };
    std::vector<Item> items = {{Art::Icon::TUTORIAL, "tutorial", p().tutorialDone() ? kit.green : kit.yellow},
                               {Art::Icon::AWARDS, std::to_string(got) + "/" + std::to_string(achievements().size()), kit.gold},
                               {Art::Icon::SKINS, "skins", r.skin.color}, {Art::Icon::SETTINGS, "settings", col::LTGRAY}};
    if (p().cheatsUnlocked()) items.push_back({Art::Icon::CHEATS, g().cheats.any() ? "cheats on" : "cheats", kit.violet});
    float step = (right - left) / items.size();
    for (size_t i = 0; i < items.size(); i++) {
        auto it = items[i];
        kit.iconButton(c, left + step * (i + 0.5f), y, s * 0.06f, it.icon, it.color, it.cap, false, true, [this, it] {
            switch (it.icon) {
            case Art::Icon::TUTORIAL: playNow([this] { session.startTutorial(); }); break;
            case Art::Icon::AWARDS: go(Screen::ACHIEVEMENTS); break;
            case Art::Icon::SKINS: go(Screen::SKINS); break;
            case Art::Icon::SETTINGS: go(Screen::SETTINGS); break;
            default: go(Screen::CHEATS);
            }
        });
    }
    std::string foot = !p().tutorialDone() ? "new? start with the tutorial" : g().cheats.any() ? "cheats on: nothing gets saved" : "";
    if (!foot.empty()) kit.label(c, foot, w / 2, h - s * 0.06f, s * 0.032f, kit.alpha(g().cheats.any() ? kit.pink : kit.yellow, 0.5f + pulse * 0.4f));
}

// ---------------------------------------------------------------- lists
void Ui::scrollArea(Gfx& c, float contentH, float top, float bottom, const std::function<void(float)>& body) {
    maxScroll = std::max(0.0f, contentH - (bottom - top));
    scroll = clampv(scroll, 0.0f, maxScroll);
    c.save(); c.clipRect(0, top, W(), bottom);
    body(top - scroll);
    c.restore();
    if (maxScroll > 0) {
        float frac = scroll / maxScroll, barH = (bottom - top) * clampv((bottom - top) / contentH, 0.1f, 1.0f);
        kit.fill.color = kit.alpha(col::WHITE, 0.25f);
        c.drawRect(W() - 6, top + (bottom - top - barH) * frac, W() - 2, top + (bottom - top - barH) * frac + barH, kit.fill);
    }
}

void Ui::levels(Gfx& c) {
    float s = S(), w = W(), rowH = s * 0.17f, top = s * 0.3f;
    scrollArea(c, allLevels().size() * rowH, top, H() - s * 0.05f, [&](float y) {
        for (auto& l : allLevels()) {
            if (y + rowH > top && y < H()) {
                bool open = session.levelOpen(l->id), done = l->id < p().levelsCleared(), flawless = p().levelFlawless(l->id);
                int64_t best = p().levelBest(l->id);
                std::string sub = !open ? "locked" : flawless ? "flawless  -  best " + std::to_string(best) : done ? "beaten  -  best " + std::to_string(best) : l->blurb;
                Color cl = l->boss ? kit.pink : flawless ? kit.yellow : done ? kit.green : kit.cyan;
                Art::Icon icon = !open ? Art::Icon::LOCK : l->boss ? Art::Icon::BOSS : done ? Art::Icon::CHECK : Art::Icon::PLAY;
                int id = l->id;
                kit.shard(c, RectF(w * 0.06f, y, w * 0.94f, y + rowH * 0.86f), std::to_string(l->id + 1) + "  " + l->name, cl, int(icon), sub, open, 0, true,
                          [this, id] { playNow([this, id] { session.startLevel(id); }); });
            }
            y += rowH;
        }
    });
    kit.header(c, "levels", std::string("on ") + DIFFICULTIES[p().difficulty()].label, [this] { go(Screen::TITLE, true); });
}

void Ui::achievementsScreen(Gfx& c) {
    float s = S(), w = W(), rowH = s * 0.13f;
    scrollArea(c, achievements().size() * rowH, s * 0.3f, H() - s * 0.05f, [&](float y) {
        for (auto& a : achievements()) {
            bool has = p().has(a);
            Color cl = has ? kit.gold : col::WHITE;
            RectF rc(w * 0.06f, y, w * 0.94f, y + rowH * 0.88f);
            kit.panel(c, rc, cl, has ? 0.1f : 0.03f);
            Art::icon(c, has ? Art::Icon::AWARDS : Art::Icon::LOCK, rc.left + rowH * 0.42f, rc.centerY(), rowH * 0.36f, kit.alpha(cl, has ? 1 : 0.3f));
            kit.label(c, a.name, rc.left + rowH * 0.8f, rc.top + rowH * 0.38f, s * 0.042f, has ? cl : kit.alpha(col::WHITE, 0.6f), Align::LEFT);
            kit.label(c, a.desc, rc.left + rowH * 0.8f, rc.top + rowH * 0.7f, s * 0.028f, kit.alpha(col::WHITE, has ? 0.7f : 0.4f), Align::LEFT);
            y += rowH;
        }
    });
    int got = 0;
    for (auto& a : achievements()) if (p().has(a)) got++;
    kit.header(c, "awards", std::to_string(got) + "/" + std::to_string(achievements().size()) + (session.progressionOn() ? "" : "  -  paused, cheats on"),
               [this] { go(Screen::TITLE, true); });
}

void Ui::skinIcon(Gfx& c, const Skin& k, float x, float y, float rad, float a) {
    Path path;
    switch (k.shape) {
    case Shape::DIAMOND: path.moveTo(x, y - rad * 1.3f); path.lineTo(x + rad, y); path.lineTo(x, y + rad * 1.3f); path.lineTo(x - rad, y); path.close(); break;
    case Shape::CIRCLE: path.addCircle(x, y, rad); break;
    case Shape::SQUARE: path.addRect(x - rad * 0.9f, y - rad * 0.9f, x + rad * 0.9f, y + rad * 0.9f); break;
    case Shape::TRIANGLE: path.moveTo(x, y - rad * 1.3f); path.lineTo(x + rad * 1.1f, y + rad * 0.8f); path.lineTo(x - rad * 1.1f, y + rad * 0.8f); path.close(); break;
    case Shape::STAR:
        for (int i = 0; i < 10; i++) {
            float an = i * float(PI) / 5 - float(PI) / 2, rr = i % 2 == 0 ? rad * 1.3f : rad * 0.55f;
            if (i == 0) path.moveTo(x + std::cos(an) * rr, y + std::sin(an) * rr); else path.lineTo(x + std::cos(an) * rr, y + std::sin(an) * rr);
        }
        path.close();
        break;
    }
    kit.fill.color = kit.alpha(k.color, a);
    c.drawPath(path, kit.fill);
}

void Ui::skinsScreen(Gfx& c) {
    float s = S(), w = W(), top = s * 0.3f;
    int cols = 3;
    float cell = w * 0.88f / cols;
    int rows = int((skins().size() + cols - 1) / cols);
    scrollArea(c, rows * cell, top, H() - s * 0.05f, [&](float y0) {
        for (size_t i = 0; i < skins().size(); i++) {
            const Skin& k = skins()[i];
            float x0 = w * 0.06f + (i % cols) * cell, yy = y0 + (i / cols) * cell;
            RectF rc(x0 + 8, yy + 8, x0 + cell - 8, yy + cell - 8);
            bool open = skinOpen(p(), k), picked = p().skin() == k.id;
            kit.panel(c, rc, k.color, picked ? 0.2f : 0.05f);
            if (picked) { kit.stroke.color = k.color; kit.stroke.strokeWidth = 5; c.drawRoundRect(rc, s * 0.025f, s * 0.025f, kit.stroke); }
            skinIcon(c, k, rc.centerX(), rc.centerY() - s * 0.02f, s * 0.045f, open ? 1 : 0.2f);
            kit.label(c, k.name, rc.centerX(), rc.bottom - s * 0.03f, s * 0.03f, open ? col::WHITE : kit.alpha(col::WHITE, 0.35f));
            if (!open) {
                std::string an = "locked";
                for (auto& a : achievements()) if (a.id == k.unlock) an = a.name;
                Art::icon(c, Art::Icon::LOCK, rc.right - s * 0.04f, rc.top + s * 0.04f, s * 0.035f, kit.dim);
                kit.label(c, an, rc.centerX(), rc.top + s * 0.05f, s * 0.024f, kit.alpha(col::WHITE, 0.4f));
            }
            int id = k.id;
            if (open && yy + cell > top) kit.tap(rc, true, [this, id] { p().setSkin(id); applySettings(); g().fx(Fx::CLICK); });
        }
    });
    kit.header(c, "skins", "earn awards to unlock more", [this] { go(Screen::TITLE, true); });
}

void Ui::settings(Gfx& c) {
    float s = S(), w = W();
    kit.header(c, "settings", "", [this] { go(Screen::TITLE, true); });
    float left = w * 0.12f, right = w * 0.88f, y = s * 0.42f, gap = s * 0.19f, rowH = s * 0.1f;
    kit.stepper(c, RectF(left, y, right, y + rowH), "drag sensitivity", fmtd("%.1f", p().sensitivity()), kit.cyan,
                [this] { p().setSensitivity(std::max(0.6, p().sensitivity() - 0.1)); applySettings(); },
                [this] { p().setSensitivity(std::min(3.0, p().sensitivity() + 0.1)); applySettings(); });
    y += gap;
    kit.label(c, "controls", w / 2, y - s * 0.012f, s * 0.03f, kit.alpha(col::WHITE, 0.55f));
    float half = (right - left - s * 0.02f) / 2;
    kit.chip(c, RectF(left, y, left + half, y + rowH), "trackpad", kit.cyan, p().controlStyle() == 0, true, false, [this] { p().setControlStyle(0); applySettings(); });
    kit.chip(c, RectF(left + half + s * 0.02f, y, right, y + rowH), "follow finger", kit.cyan, p().controlStyle() == 1, true, false, [this] { p().setControlStyle(1); applySettings(); });
    y += gap;
    kit.stepper(c, RectF(left, y, right, y + rowH), "music", std::to_string(p().musicVol()), kit.violet,
                [this] { p().setMusicVol(std::max(0, p().musicVol() - 1)); applySettings(); }, [this] { p().setMusicVol(std::min(10, p().musicVol() + 1)); applySettings(); });
    y += gap;
    kit.stepper(c, RectF(left, y, right, y + rowH), "sound effects", std::to_string(p().sfxVol()), kit.violet,
                [this] { p().setSfxVol(std::max(0, p().sfxVol() - 1)); applySettings(); }, [this] { p().setSfxVol(std::min(10, p().sfxVol() + 1)); applySettings(); });
    y += gap;
    std::string cn = api.creatorName();
    kit.chip(c, RectF(left, y, right, y + rowH), "creator name: " + (cn.empty() ? std::string("not set") : cn), kit.gold, false, true, false, [this] {
        entry.reset(new TextEntry("creator name", api.creatorName(), 20, [this](std::string v) { api.setCreatorName(v); }));
    });
    kit.wrap(c, "touch works like on a phone. stick or d-pad moves, cross/square/R dashes, start pauses, circle goes back",
             w / 2, H() - s * 0.16f, w * 0.85f, s * 0.028f, kit.alpha(col::WHITE, 0.4f));
}

void Ui::cheats(Gfx& c) {
    float s = S(), w = W();
    kit.header(c, "cheats", "any cheat on = no saves, no awards", [this] { go(Screen::TITLE, true); });
    Cheats& ch = g().cheats;
    float left = w * 0.12f, right = w * 0.88f, y = s * 0.4f, rowH = s * 0.1f;
    auto toggle = [&](const char* name, bool& v) {
        kit.chip(c, RectF(left, y, right, y + rowH), std::string(name) + ": " + (v ? "on" : "off"), v ? kit.green : col::GRAY, v, true, false, [&v] { v = !v; });
        y += s * 0.14f;
    };
    toggle("invincible", ch.invincible);
    toggle("slow world", ch.slowWorld);
    toggle("free shield", ch.freeShield);
    toggle("all levels", ch.unlockAll);
    y += s * 0.06f;
    kit.stepper(c, RectF(left, y, right, y + rowH), "endless starts at mode", std::to_string(ch.startMode + 1), kit.violet,
                [&ch] { ch.startMode = std::max(0, ch.startMode - 1); }, [&ch] { ch.startMode = std::min(19, ch.startMode + 1); });
}

// ---------------------------------------------------------------- in a run
void Ui::game(Gfx& c) {
    float s = S();
    if (g().inRun()) {
        float px = r.w - offX() - s * 0.09f, py = s * 0.08f;
        kit.fill.color = kit.alpha(col::WHITE, 0.6f);
        c.drawRect(px - s * 0.022f, py - s * 0.03f, px - s * 0.008f, py + s * 0.03f, kit.fill);
        c.drawRect(px + s * 0.008f, py - s * 0.03f, px + s * 0.022f, py + s * 0.03f, kit.fill);
        if (g().paused) pauseMenu(c);
        return;
    }
    if (g().state == State::DEAD || g().state == State::WON) results(c);
}

void Ui::pauseMenu(Gfx& c) {
    float s = S(), w = W(), h = H();
    kit.fill.color = kit.alpha(col::BLACK, 0.78f); c.drawRect(-offX(), 0, w + offX(), h, kit.fill);
    Art::logo(c, w / 2, h * 0.18f, s * 0.07f, 0.5);
    kit.label(c, "paused", w / 2, h * 0.3f, s * 0.07f, col::WHITE);
    float left = w * 0.14f, right = w * 0.86f, y = h * 0.38f, bh = s * 0.14f;
    kit.shard(c, RectF(left, y, right, y + bh), "resume", kit.cyan, int(Art::Icon::PLAY), "", true, 0, false, [this] { unpause(); }); y += s * 0.17f;
    kit.shard(c, RectF(left, y, right, y + bh), "restart", kit.yellow, int(Art::Icon::UNDO), "", true, 0, false, [this] { g().paused = false; resumeAudio(); session.retry(); }); y += s * 0.17f;
    kit.shard(c, RectF(left, y, right, y + bh), g().kind == RunKind::CUSTOM && returnTo == Screen::EDITOR ? "back to editor" : "quit", kit.pink, int(Art::Icon::BACK), "", true, 0, false,
              [this] { leaveRun(); });
}

void Ui::results(Gfx& c) {
    float s = S(), w = W(), h = H();
    Game& gm = g();
    kit.fill.color = kit.alpha(col::BLACK, std::min(0.72f, float(gm.deadT * 1.5))); c.drawRect(-offX(), 0, w + offX(), h, kit.fill);
    bool won = gm.state == State::WON;
    std::string head = won && gm.kind == RunKind::TUTORIAL ? "you're ready" : won && gm.level && gm.level->boss ? "boss down" : won && session.justVerified ? "verified!" : won ? "cleared" : "tagged";
    kit.label(c, head, w / 2, h * 0.16f, s * 0.11f, won ? kit.yellow : kit.pink);
    kit.label(c, std::to_string(gm.score), w / 2, h * 0.25f, s * 0.1f, col::WHITE);
    std::string sub;
    if (gm.kind == RunKind::CUSTOM && session.justVerified) sub = "you beat it, it can go online now";
    else if (gm.kind == RunKind::CUSTOM && gm.practice) sub = "practice run";
    else if (!session.progressionOn()) sub = "cheats on, not saved";
    else if (session.newBest) sub = "new best!";
    else if (gm.kind == RunKind::ENDLESS) sub = "best " + std::to_string(p().bestEndless()) + " on " + DIFFICULTIES[gm.difficulty].label;
    else if (gm.kind == RunKind::LEVEL && gm.level) sub = "best " + std::to_string(p().levelBest(gm.level->id));
    else if (gm.kind == RunKind::DAILY) sub = "today's best " + std::to_string(p().dailyBest(gm.dailySeed));
    kit.label(c, sub, w / 2, h * 0.29f, s * 0.038f, kit.alpha(col::WHITE, 0.6f));
    std::vector<std::string> lines;
    if (gm.kind == RunKind::ENDLESS) lines.push_back("reached mode " + std::to_string(gm.modeIndex + 1));
    else if (gm.kind == RunKind::LEVEL || gm.kind == RunKind::CUSTOM) {
        std::string nm = gm.custom ? gm.custom->name : gm.level ? std::to_string(gm.level->id + 1) + ". " + gm.level->name : "";
        lines.push_back(nm + "  " + (won ? std::string("done") : std::to_string(int(gm.levelProgress() * 100)) + "%"));
    } else if (gm.kind == RunKind::DAILY) lines.push_back(std::string("daily: ") + modifierLabel(gm.modifier) + ", mode " + std::to_string(gm.modeIndex + 1));
    lines.push_back("perfects " + std::to_string(gm.stats.perfects) + "   best combo x" + std::to_string(gm.stats.maxCombo));
    lines.push_back("near misses " + std::to_string(gm.stats.nearMisses) + "   hits taken " + std::to_string(gm.stats.hitsTaken));
    float ly = h * 0.36f;
    for (auto& l : lines) { kit.label(c, l, w / 2, ly, s * 0.034f, kit.alpha(col::WHITE, 0.75f)); ly += s * 0.052f; }
    if (gm.deadT < 0.6) return;
    float left = w * 0.14f, right = w * 0.86f, y = h * 0.53f, bh = s * 0.135f, gap = s * 0.16f;
    if (gm.kind == RunKind::CUSTOM && gm.custom && !gm.custom->onlineId.empty() && returnTo == Screen::ONLINE_DETAIL) { online.likeButton(c, RectF(left, y, right, y + bh)); y += gap; }
    if (session.hasNextLevel()) {
        int next = gm.level->id + 1;
        kit.shard(c, RectF(left, y, right, y + bh), "next level", kit.green, int(Art::Icon::PLAY), "", true, 0, false, [this, next] { session.startLevel(next); });
        y += gap;
    }
    if (gm.kind != RunKind::TUTORIAL || !won) kit.shard(c, RectF(left, y, right, y + bh), "retry", kit.yellow, int(Art::Icon::UNDO), "", true, 0, false, [this] { g().fx(Fx::CLICK); session.retry(); });
    else kit.shard(c, RectF(left, y, right, y + bh), "play level 1", kit.pink, int(Art::Icon::PLAY), "", true, 0, false, [this] { session.startLevel(0); });
    y += gap;
    std::string bl = gm.kind == RunKind::CUSTOM && returnTo == Screen::EDITOR ? "back to editor" : gm.kind == RunKind::CUSTOM && returnTo == Screen::ONLINE_DETAIL ? "back to online" : gm.kind == RunKind::CUSTOM ? "back" : "menu";
    kit.shard(c, RectF(left, y, right, y + bh), bl, kit.cyan, int(Art::Icon::BACK), "", true, 0, false, [this] { leaveRun(); });
}

void Ui::toasts(Gfx& c) {
    if (session.toasts.empty()) return;
    auto& t = session.toasts.front();
    float s = S(), w = W();
    float slide = clampv(t.t < 0.25 ? float(t.t / 0.25) : t.t > 2.3 ? float((2.6 - t.t) / 0.3) : 1.0f, 0.0f, 1.0f);
    float th = s * 0.15f, top = -th + slide * (th + s * 0.04f);
    RectF rc(w * 0.06f, top, w * 0.94f, top + th);
    kit.fill.color = col::rgb(24, 18, 30); c.drawRoundRect(rc, 20, 20, kit.fill);
    kit.stroke.color = kit.gold; kit.stroke.strokeWidth = 3; c.drawRoundRect(rc, 20, 20, kit.stroke);
    Art::icon(c, Art::Icon::AWARDS, rc.left + th * 0.45f, rc.centerY(), th * 0.4f, kit.gold);
    kit.label(c, t.title, rc.left + th * 0.85f, rc.top + th * 0.45f, s * 0.042f, kit.gold, Align::LEFT);
    if (!t.body.empty()) kit.label(c, t.body, rc.left + th * 0.85f, rc.top + th * 0.76f, kit.fit(c, t.body, s * 0.028f, rc.width() - th), kit.alpha(col::WHITE, 0.75f), Align::LEFT);
}

} // namespace drg
