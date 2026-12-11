// port of core/ui/EditorScreen.kt
#include "ui.hpp"
#include <thread>

namespace drg {

EditorScreen::EditorScreen(Ui& u) : ui(u), previewGame(still, [](Fx) {}, 1), preview(previewGame) {}

void EditorScreen::open(const CustomLevel& l) {
    level = std::make_shared<CustomLevel>(l);
    cursor = 0; sel = -1; tool = -1; undo.clear(); redo.clear(); unsafe.clear(); playing = false;
    ui.go(Screen::EDITOR);
}

void EditorScreen::newLevel() {
    CustomLevel l;
    l.name = "level " + std::to_string(ui.session.levels.all().size() + 1);
    l.creator = ui.api.creatorName();
    Ev a(EvType::BEAM, 4); a.x = 0.125; l.events.push_back(a);
    Ev b(EvType::BEAM, 6); b.x = 0.875; l.events.push_back(b);
    Ev c(EvType::RING, 8); c.x = 0.5; c.y = 0; c.angle = 90; l.events.push_back(c);
    ui.session.levels.save(l);
    open(l);
}

void EditorScreen::close() { save(); playing = false; }

void EditorScreen::save() {
    if (!level) return;
    CustomLevel old;
    if (ui.session.levels.load(level->id, old) && old.verified && !LocalLevels::sameContent(old, *level)) level->verified = false;
    ui.session.levels.save(*level);
}

void EditorScreen::snapshot() {
    if (!level) return;
    undo.push_back(level->toJson());
    if (undo.size() > 100) undo.erase(undo.begin());
    redo.clear();
    unsafe.clear();
}

void EditorScreen::restore(const std::string& json) {
    CustomLevel l;
    if (!CustomLevel::fromJson(json, l)) return;
    if (level) { l.id = level->id; l.onlineId = level->onlineId; }
    level = std::make_shared<CustomLevel>(l);
    sel = -1;
    save();
}

void EditorScreen::doUndo() { if (!level || undo.empty()) return; redo.push_back(level->toJson()); std::string j = undo.back(); undo.pop_back(); restore(j); }
void EditorScreen::doRedo() { if (!level || redo.empty()) return; undo.push_back(level->toJson()); std::string j = redo.back(); redo.pop_back(); restore(j); }

void EditorScreen::playFromCursor() {
    if (!level) return;
    save();
    ui.returnTo = Screen::EDITOR;
    double from = std::floor(cursor / 4) * 4;
    auto l = *level;
    ui.playNow([this, l, from] { ui.session.startCustom(l, from, true); });
}

void EditorScreen::test() {
    if (!level) return;
    save();
    ui.returnTo = Screen::EDITOR;
    CustomLevel l = *level;
    ui.session.levels.load(level->id, l);
    ui.playNow([this, l] { ui.session.startCustom(l); });
}

void EditorScreen::checkFairness() {
    if (!level || checking) return;
    CustomLevel l = *level;
    checking = true;
    say("checking...");
    double aspect = std::max(1.2, double(std::max(ui.r.w, ui.r.h) / std::min(ui.r.w, ui.r.h)));
    std::thread([this, l, aspect] {
        auto bad = Fairness::check(l, aspect);
        ui.post([this, bad] {
            checking = false;
            unsafe = bad;
            say(bad.empty() ? "no impossible spots" : std::to_string(bad.size()) + " spot(s) with nowhere safe, marked red");
        });
    }).detach();
}

void EditorScreen::wheel(float amount) { if (level) cursor = clampv(cursor + amount * snap, 0.0, double(level->beats())); }

void EditorScreen::key(Key k) {
    if (!level) return;
    switch (k) {
    case Key::LEFT: cursor = std::max(0.0, cursor - snap); break;
    case Key::RIGHT: cursor = std::min(double(level->beats()), cursor + snap); break;
    case Key::UP: zoom = std::min(6.0f, zoom * 1.25f); break;
    case Key::DOWN: zoom = std::max(0.25f, zoom / 1.25f); break;
    case Key::SPACE: playing = !playing; break;
    case Key::DELETE_: deleteSel(); break;
    case Key::UNDO: doUndo(); break;
    case Key::REDO: doRedo(); break;
    case Key::COPY: copyBar(); break;
    case Key::PASTE: pasteBar(); break;
    case Key::PLAY: playFromCursor(); break;
    case Key::ENTER: test(); break;
    }
}

void EditorScreen::deleteSel() {
    if (!selected()) return;
    snapshot();
    level->events.erase(level->events.begin() + sel);
    sel = -1;
    changed();
}

void EditorScreen::copyBar() {
    if (!level) return;
    double bar = std::floor(cursor / 4) * 4;
    clipboard.clear();
    for (auto& e : level->events) if (e.beat >= bar && e.beat < bar + 4) { Ev c = e; c.beat -= bar; clipboard.push_back(c); }
    say("copied bar " + std::to_string(int(bar / 4) + 1) + " (" + std::to_string(clipboard.size()) + " events)");
}

void EditorScreen::pasteBar() {
    if (!level) return;
    if (clipboard.empty()) { say("nothing copied"); return; }
    double bar = std::floor(cursor / 4) * 4;
    snapshot();
    for (auto e : clipboard) { e.beat += bar; level->events.push_back(e); }
    changed();
    say("pasted into bar " + std::to_string(int(bar / 4) + 1));
}

// ---------------------------------------------------------------- draw

void EditorScreen::draw(Gfx& c, double dt) {
    if (!level) { ui.go(Screen::CREATE, true); return; }
    Kit& kit = ui.kit;
    float w = kit.w, h = kit.h, s = kit.s;
    if (playing) { cursor += dt * level->bpm / 60; if (cursor >= level->beats()) { cursor = level->beats(); playing = false; } }
    statusT -= dt;

    float tb = s * 0.13f;
    kit.fill.color = kit.bg; c.drawRect(-kit.ox, 0, w + kit.ox, tb, kit.fill);
    kit.iconButton(c, s * 0.07f, tb / 2, s * 0.045f, Art::Icon::BACK, col::WHITE, "", false, true, [this] { close(); ui.go(Screen::CREATE, true); });
    kit.chip(c, RectF(s * 0.14f, tb * 0.18f, w * 0.5f, tb * 0.82f), level->name, level->accent(), false, true, false, [this] { ui.go(Screen::LEVEL_SETTINGS); });
    float bx = w * 0.56f, step = (w - bx) / 5;
    kit.iconButton(c, bx + step * 0.5f, tb / 2, s * 0.04f, Art::Icon::UNDO, col::WHITE, "", false, !undo.empty(), [this] { doUndo(); });
    kit.iconButton(c, bx + step * 1.5f, tb / 2, s * 0.04f, Art::Icon::REDO, col::WHITE, "", false, !redo.empty(), [this] { doRedo(); });
    kit.iconButton(c, bx + step * 2.5f, tb / 2, s * 0.04f, playing ? Art::Icon::LEVELS : Art::Icon::PLAY, kit.cyan, "", playing, true, [this] { playing = !playing; });
    kit.iconButton(c, bx + step * 3.5f, tb / 2, s * 0.04f, Art::Icon::PLAY, kit.green, "", false, true, [this] { playFromCursor(); });
    kit.iconButton(c, bx + step * 4.5f, tb / 2, s * 0.04f, Art::Icon::CHECK, level->verified ? kit.yellow : kit.gold, "", level->verified, true, [this] { test(); });

    double aspect = std::max(1.2, double(std::max(ui.r.w, ui.r.h) / std::min(ui.r.w, ui.r.h)));
    float ph = h * 0.42f, pw, phh;
    if (ui.landscape()) {
        // the arena lies on its side in landscape, so the preview does too
        pw = w * 0.96f; phh = float(pw / aspect);
        if (phh > ph) { phh = ph; pw = float(ph * aspect); }
    } else {
        pw = float(ph / aspect); phh = ph;
        if (pw > w * 0.9f) { pw = w * 0.9f; phh = float(pw * aspect); }
    }
    pv.set((w - pw) / 2, tb + s * 0.01f, (w + pw) / 2, tb + s * 0.01f + phh);
    drawPreviewArea(c, aspect);

    float tlTop = pv.bottom + s * 0.02f, tlH = s * 0.3f;
    drawTimeline(c, RectF(0, tlTop, w, tlTop + tlH));
    float bottomTop = tlTop + tlH + s * 0.015f;
    if (selected()) drawInspector(c, bottomTop); else { sel = -1; drawPalette(c, bottomTop); }

    float by = h - s * 0.1f, cw = (w - s * 0.04f) / 6;
    auto cx = [&](int i) { return RectF(s * 0.02f + i * cw + 3, by, s * 0.02f + (i + 1) * cw - 3, by + s * 0.075f); };
    std::string sl = snap == 1.0 ? "1" : snap == 0.5 ? "1/2" : "1/4";
    kit.chip(c, cx(0), "snap " + sl, kit.cyan, false, true, false, [this] { snap = snap == 1.0 ? 0.5 : snap == 0.5 ? 0.25 : 1.0; });
    kit.chip(c, cx(1), "zoom -", kit.cyan, false, true, false, [this] { zoom = std::max(0.25f, zoom / 1.3f); });
    kit.chip(c, cx(2), "zoom +", kit.cyan, false, true, false, [this] { zoom = std::min(6.0f, zoom * 1.3f); });
    kit.chip(c, cx(3), "copy bar", kit.violet, false, true, false, [this] { copyBar(); });
    kit.chip(c, cx(4), "paste", kit.violet, false, !clipboard.empty(), false, [this] { pasteBar(); });
    kit.chip(c, cx(5), checking ? "..." : "check", unsafe.empty() ? kit.green : kit.pink, false, !checking, false, [this] { checkFairness(); });

    if (statusT > 0) {
        kit.fill.color = kit.alpha(col::BLACK, 0.7f);
        c.drawRect(pv.left, pv.bottom - s * 0.07f, pv.right, pv.bottom, kit.fill);
        kit.label(c, status, pv.centerX(), pv.bottom - s * 0.025f, kit.fit(c, status, s * 0.03f, pv.width() * 0.95f), col::WHITE);
    }
}

void EditorScreen::drawPreviewArea(Gfx& c, double aspect) {
    Kit& kit = ui.kit;
    c.save();
    c.translate(pv.left, pv.top);
    c.clipRect(0, 0, pv.width(), pv.height());
    preview.layout(std::max(2, int(pv.width())), std::max(2, int(pv.height())));
    previewGame.setAspect(aspect);
    std::vector<HazardP> hz;
    std::vector<Pickup> pk;
    auto ident = [](double b) { return b; };
    for (auto& e : level->events) {
        if (e.appears() > cursor + 1e-6 || e.beat + e.len + 12 < cursor) continue;
        Power pw;
        if (Spawner::power(e, pw)) { if (cursor - e.beat < 8) pk.push_back({pw, e.x, e.y * aspect, e.beat, 8}); continue; }
        for (auto& h : Spawner::hazards(e, aspect, ident)) if (!h->gone(cursor, aspect)) hz.push_back(h);
    }
    preview.drawPreview(c, cursor, hz, pk, level->accent(), level->background);
    float ps = std::min(pv.width(), pv.height());
    bool rot = preview.rotated;
    int i = 0;
    for (auto& ch : level->events) {
        if (ch.type != EvType::CHUNK || cursor < ch.beat || cursor >= ch.beat + ch.len * 4) continue;
        kit.fill.color = kit.alpha(evInfo(EvType::CHUNK).color, 0.25f);
        c.drawRect(0, i * ps * 0.08f, pv.width(), (i + 1) * ps * 0.08f, kit.fill);
        kit.label(c, "mode: " + Palette::chunkName(ch.count) + " (" + std::to_string(int(ch.len)) + " bars)", pv.width() / 2, i * ps * 0.08f + ps * 0.055f, ps * 0.045f, col::WHITE);
        i++;
    }
    if (Ev* e = selected()) {
        if (evPositional(e->type)) {
            float wx = float(e->x * ps), wy = float(e->y * aspect * ps);
            float x = rot ? pv.width() - wy : wx, y = rot ? wx : wy;
            kit.stroke.color = col::WHITE; kit.stroke.strokeWidth = 3;
            c.drawCircle(x, y, ps * 0.05f, kit.stroke);
            c.drawLine(x - ps * 0.08f, y, x - ps * 0.03f, y, kit.stroke); c.drawLine(x + ps * 0.03f, y, x + ps * 0.08f, y, kit.stroke);
            c.drawLine(x, y - ps * 0.08f, x, y - ps * 0.03f, kit.stroke); c.drawLine(x, y + ps * 0.03f, x, y + ps * 0.08f, kit.stroke);
        }
    }
    c.restore();
    kit.stroke.color = kit.alpha(level->accent(), 0.6f); kit.stroke.strokeWidth = 2;
    c.drawRect(pv, kit.stroke);
    kit.label(c, "beat " + fmtd("%.2f", cursor) + "  -  bar " + std::to_string(int(cursor / 4) + 1) + "/" + std::to_string(level->bars),
              pv.left + 8, pv.top + kit.s * 0.04f, kit.s * 0.028f, kit.alpha(col::WHITE, 0.7f), Align::LEFT);

    kit.dragArea(pv, [this, aspect](float x, float y, bool end) {
        // screen -> arena fractions (the landscape preview is the arena turned on its side)
        bool rot = preview.rotated;
        double wx = clampv(double(rot ? (y - pv.top) / pv.height() : (x - pv.left) / pv.width()), 0.0, 1.0);
        double wy = clampv(double(rot ? (pv.right - x) / pv.width() : (y - pv.top) / pv.height()), 0.0, 1.0);
        if (!moveActive) {
            if (tool >= 0) {
                snapshot();
                Ev ev(EvType(tool), snapBeat(cursor));
                ev.x = wx; ev.y = wy;
                if (EvType(tool) == EvType::RING) ev.angle = 90;
                level->events.push_back(ev);
                sel = int(level->events.size()) - 1;
                changed();
            } else {
                sel = pick(wx, wy, aspect);
                if (sel >= 0) snapshot();
            }
            moveActive = true;
        } else if (Ev* e = selected()) {
            if (evPositional(e->type)) { e->x = wx; e->y = wy; }
        }
        if (end) { moveActive = false; changed(); }
    });
}

int EditorScreen::pick(double x, double y, double aspect) {
    int best = -1; double bd = 0.12;
    for (size_t i = 0; i < level->events.size(); i++) {
        auto& e = level->events[i];
        if (!evPositional(e.type) || cursor < e.appears() - 0.01 || cursor > e.beat + e.len + 0.5) continue;
        double d = std::hypot(e.x - x, (e.y - y) * aspect);
        if (d < bd) { bd = d; best = int(i); }
    }
    return best;
}

void EditorScreen::drawTimeline(Gfx& c, const RectF& r) {
    Kit& kit = ui.kit;
    float s = kit.s, ppb = s * 0.06f * zoom, mid = r.centerX();
    kit.fill.color = col::rgb(14, 12, 26); c.drawRect(r, kit.fill);
    auto bx = [&](double b) { return float(mid + (b - cursor) * ppb); };
    int first = std::max(0, int(std::floor(cursor - mid / ppb))), last = std::min(level->beats(), int(cursor + mid / ppb));
    for (int b = first; b <= last; b++) {
        float x = bx(b);
        bool bar = b % 4 == 0;
        kit.stroke.color = kit.alpha(col::WHITE, bar ? 0.3f : 0.08f); kit.stroke.strokeWidth = bar ? 2.0f : 1.0f;
        c.drawLine(x, r.top + (bar ? 0 : s * 0.03f), x, r.bottom, kit.stroke);
        if (bar) kit.label(c, std::to_string(b / 4 + 1), x + 4, r.top + s * 0.03f, s * 0.026f, kit.alpha(col::WHITE, 0.5f), Align::LEFT);
    }
    float endX = bx(level->beats());
    if (endX < r.right) { kit.fill.color = kit.alpha(col::BLACK, 0.6f); c.drawRect(endX, r.top, r.right, r.bottom, kit.fill); }
    for (double u : unsafe) { kit.fill.color = kit.alpha(kit.pink, 0.35f); c.drawRect(bx(u), r.top, bx(u + 1), r.bottom, kit.fill); }
    float rowTop = r.top + s * 0.045f, rowH = (r.height() - s * 0.05f) / 4;
    for (size_t i = 0; i < level->events.size(); i++) {
        auto& e = level->events[i];
        const EvInfo& inf = evInfo(e.type);
        float x0 = bx(e.appears());
        float x1 = bx(e.beat + (e.type == EvType::CHUNK ? e.len * 4 : evHasLen(e.type) && evTelegraphed(e.type) ? e.len : 0.0));
        if (x1 < r.left - 20 || x0 > r.right + 20) continue;
        float y0 = rowTop + inf.row * rowH + 3, y1 = y0 + rowH - 6;
        bool isSel = int(i) == sel;
        if (evTelegraphed(e.type)) { kit.fill.color = kit.alpha(inf.color, 0.18f); c.drawRect(x0, y0, bx(e.beat), y1, kit.fill); }
        kit.fill.color = kit.alpha(inf.color, isSel ? 1.0f : 0.75f);
        float hx = bx(e.beat);
        c.drawRect(hx - 3, y0, std::max(hx + 3, x1), y1, kit.fill);
        if (isSel) { kit.stroke.color = col::WHITE; kit.stroke.strokeWidth = 2; c.drawRect(hx - 5, y0 - 2, std::max(hx + 5, x1) + 2, y1 + 2, kit.stroke); }
    }
    kit.stroke.color = col::WHITE; kit.stroke.strokeWidth = 3;
    c.drawLine(mid, r.top, mid, r.bottom, kit.stroke);

    kit.dragArea(r, [this, mid, ppb, rowTop, rowH, s](float x, float y, bool end) {
        if (!timelineActive) {
            double beatAt = cursor + (x - mid) / ppb;
            int row = int((y - rowTop) / rowH);
            int hit = -1; double bd = s * 0.03f / ppb;
            for (size_t i = 0; i < level->events.size(); i++) {
                auto& e = level->events[i];
                if (evInfo(e.type).row != row) continue;
                double d = std::fabs(e.beat - beatAt);
                if (d < bd) { bd = d; hit = int(i); }
            }
            timelineActive = true; tlStartX = x;
            if (hit >= 0 && hit == sel) { snapshot(); tlMoving = true; tlStartV = level->events[hit].beat; }
            else { if (hit >= 0) sel = hit; tlMoving = false; tlStartV = cursor; }
        } else {
            if (tlMoving) { if (Ev* e = selected()) e->beat = snapBeat(tlStartV + (x - tlStartX) / ppb); }
            else { cursor = clampv(tlStartV - (x - tlStartX) / ppb, 0.0, double(level->beats())); playing = false; }
        }
        if (end) {
            if (!tlMoving && std::fabs(x - tlStartX) < s * 0.01f) cursor = clampv(snapBeat(cursor + (x - mid) / ppb), 0.0, double(level->beats()));
            if (tlMoving) changed();
            timelineActive = false;
        }
    });
}

void EditorScreen::drawPalette(Gfx& c, float top) {
    Kit& kit = ui.kit;
    float w = kit.w, s = kit.s;
    kit.label(c, tool < 0 ? "pick a tool, then tap the arena to place it at the cursor" : std::string("placing: ") + evInfo(EvType(tool)).label + "  -  tap the tool again to stop",
              w / 2, top + s * 0.03f, s * 0.027f, kit.alpha(col::WHITE, 0.55f));
    int cols = 4;
    float cw = (w - s * 0.04f) / cols, chH = s * 0.075f;
    for (int i = 0; i < int(EvType::COUNT); i++) {
        int row = i / cols, coln = i % cols;
        float x0 = s * 0.02f + coln * cw, y0 = top + s * 0.05f + row * (chH + s * 0.012f);
        const EvInfo& inf = evInfo(EvType(i));
        kit.chip(c, RectF(x0 + 3, y0, x0 + cw - 3, y0 + chH), inf.label, inf.color, tool == i, true, false, [this, i] { tool = tool == i ? -1 : i; sel = -1; });
    }
}

void EditorScreen::drawInspector(Gfx& c, float top) {
    Kit& kit = ui.kit;
    float w = kit.w, s = kit.s;
    Ev& e = *selected();
    EvType t = e.type;
    const EvInfo& inf = evInfo(t);
    kit.label(c, std::string(inf.label) + " at beat " + fmtd("%.2f", e.beat), w / 2, top + s * 0.03f, s * 0.032f, inf.color);
    struct Knob { std::string name, value; std::function<void()> dec, inc; };
    std::vector<Knob> knobs;
    int idx = sel;
    auto edit = [this, idx](std::function<void(Ev&)> f) { return [this, idx, f] { if (!level || idx >= int(level->events.size())) return; snapshot(); f(level->events[idx]); changed(); }; };
    knobs.push_back({"beat", fmtd("%.2f", e.beat), edit([this](Ev& x) { x.beat = std::max(0.0, x.beat - snap); }), edit([this](Ev& x) { x.beat += snap; })});
    if (evTelegraphed(t)) knobs.push_back({"warning", fmtd("%.2f", e.warn), edit([](Ev& x) { x.warn = std::max(0.5, x.warn - 0.25); }), edit([](Ev& x) { x.warn = std::min(8.0, x.warn + 0.25); })});
    if (evHasLen(t)) knobs.push_back({t == EvType::BLOCK || t == EvType::BAR || t == EvType::RAM ? "cross time" : "length", fmtd("%.2f", e.len),
                                      edit([](Ev& x) { x.len = std::max(0.25, x.len - 0.25); }), edit([](Ev& x) { x.len = std::min(32.0, x.len + 0.25); })});
    if (t == EvType::CHUNK) knobs.push_back({"bars", std::to_string(int(e.len)), edit([](Ev& x) { x.len = std::max(1.0, x.len - 1); }), edit([](Ev& x) { x.len = std::min(64.0, x.len + 1); })});
    if (evPositional(t) || t == EvType::SHAKE || t == EvType::FLASH)
        knobs.push_back({"size", fmtd("%.1f", e.size), edit([](Ev& x) { x.size = std::max(0.3, x.size - 0.1); }), edit([](Ev& x) { x.size = std::min(4.0, x.size + 0.1); })});
    if (evHasAngle(t)) knobs.push_back({"angle", std::to_string(int(std::lround(e.angle))) + " deg", edit([](Ev& x) { x.angle = std::fmod(x.angle - 15 + 360, 360.0); }), edit([](Ev& x) { x.angle = std::fmod(x.angle + 15, 360.0); })});
    if (evHasDir(t)) {
        std::vector<std::string> names = t == EvType::SPOKES ? std::vector<std::string>{"clockwise", "counter"} : std::vector<std::string>{"from top", "from right", "from bottom", "from left"};
        int n = int(names.size());
        knobs.push_back({"direction", names[e.dir % n], edit([n](Ev& x) { x.dir = (x.dir + n - 1) % n; }), edit([n](Ev& x) { x.dir = (x.dir + 1) % n; })});
    }
    if (t == EvType::SPOKES) knobs.push_back({"arms", std::to_string(e.count), edit([](Ev& x) { x.count = std::max(1, x.count - 1); }), edit([](Ev& x) { x.count = std::min(6, x.count + 1); })});
    if (t == EvType::CHUNK) {
        int n = Palette::chunkCount();
        knobs.push_back({"mode", Palette::chunkName(e.count), edit([n](Ev& x) { x.count = (x.count + n - 1) % n; }), edit([n](Ev& x) { x.count = (x.count + 1) % n; })});
    }
    float cw = (w - s * 0.06f) / 2, kh = s * 0.068f;
    for (size_t i = 0; i < knobs.size(); i++) {
        float x0 = s * 0.03f + (i % 2) * cw, y0 = top + s * 0.085f + (i / 2) * (kh + s * 0.045f);
        kit.stepper(c, RectF(x0 + 6, y0, x0 + cw - 6, y0 + kh), knobs[i].name, knobs[i].value, inf.color, knobs[i].dec, knobs[i].inc);
    }
    float by = top + s * 0.085f + ((knobs.size() + 1) / 2) * (kh + s * 0.045f), bw = (w - s * 0.06f) / 3;
    kit.chip(c, RectF(s * 0.03f + 4, by, s * 0.03f + bw - 4, by + kh), "duplicate", kit.cyan, false, true, false, [this] {
        Ev* e = selected(); if (!e) return;
        snapshot(); Ev d = *e; d.beat += snap; level->events.push_back(d); sel = int(level->events.size()) - 1; changed();
    });
    kit.chip(c, RectF(s * 0.03f + bw + 4, by, s * 0.03f + bw * 2 - 4, by + kh), "delete", kit.pink, false, true, false, [this] { deleteSel(); });
    kit.chip(c, RectF(s * 0.03f + bw * 2 + 4, by, s * 0.03f + bw * 3 - 4, by + kh), "done", kit.green, false, true, false, [this] { sel = -1; });
}

// ---------------------------------------------------------------- my levels

void EditorScreen::drawList(Gfx& c) {
    Kit& kit = ui.kit;
    float w = kit.w, h = kit.h, s = kit.s;
    auto all = ui.session.levels.all();
    float rowH = s * 0.2f, top = s * 0.48f;
    ui.maxScroll = std::max(0.0f, all.size() * rowH - (h - top));
    ui.scroll = clampv(ui.scroll, 0.0f, ui.maxScroll);
    c.save(); c.clipRect(0, top, w, h);
    float y = top - ui.scroll;
    for (auto& l : all) {
        if (y + rowH > top && y < h) {
            RectF r(w * 0.05f, y, w * 0.95f, y + rowH * 0.88f);
            kit.panel(c, r, l.accent(), 0.07f);
            kit.label(c, l.name, r.left + s * 0.04f, r.top + rowH * 0.3f, kit.fit(c, l.name, s * 0.045f, r.width() * 0.5f), col::WHITE, Align::LEFT);
            std::string badge = !l.onlineId.empty() ? "online" : l.verified ? "verified" : "not verified";
            kit.label(c, std::to_string(l.bars) + " bars - " + std::to_string(int(l.bpm)) + " bpm - " + std::to_string(l.events.size()) + " events - " + badge,
                      r.left + s * 0.04f, r.top + rowH * 0.52f, s * 0.026f, kit.alpha(col::WHITE, 0.55f), Align::LEFT);
            float bw = r.width() * 0.22f, by0 = r.top + rowH * 0.6f, by1 = r.bottom - rowH * 0.06f;
            CustomLevel lv = l;
            kit.chip(c, RectF(r.left + s * 0.03f, by0, r.left + s * 0.03f + bw, by1), "edit", kit.cyan, false, true, true, [this, lv] { open(lv); });
            kit.chip(c, RectF(r.left + s * 0.04f + bw, by0, r.left + s * 0.04f + bw * 2, by1), "play", kit.green, false, true, true, [this, lv] {
                ui.returnTo = Screen::CREATE; ui.playNow([this, lv] { ui.session.startCustom(lv); });
            });
            if (!l.onlineId.empty()) kit.label(c, "uploaded", r.left + s * 0.05f + bw * 2.5f, (by0 + by1) / 2 + s * 0.01f, s * 0.028f, kit.violet);
            else kit.chip(c, RectF(r.left + s * 0.05f + bw * 2, by0, r.left + s * 0.05f + bw * 3, by1), "upload", kit.violet, false, l.verified, true, [this, lv] { upload(lv); });
            kit.chip(c, RectF(r.right - bw * 0.7f - s * 0.03f, by0, r.right - s * 0.03f, by1), "delete", kit.pink, false, true, true, [this, lv] {
                ui.entry.reset(new TextEntry("type DELETE to delete \"" + lv.name + "\"", "", 6, [this, lv](std::string v) {
                    if (v == "DELETE") { ui.session.levels.remove(lv.id); ui.toast("deleted", lv.name); }
                }));
            });
        }
        y += rowH;
    }
    c.restore();
    kit.header(c, "create", "make levels, beat them, upload them", [this] { ui.go(Screen::TITLE, true); });
    kit.shard(c, RectF(w * 0.08f, s * 0.31f, w * 0.92f, s * 0.43f), "new level", kit.gold, int(Art::Icon::CREATE), "opens the editor", true, 0, false, [this] { newLevel(); });
    if (all.empty()) kit.wrap(c, "nothing here yet. make a level, beat it once to verify it, then upload it for everyone.", w / 2, h * 0.55f, w * 0.8f, s * 0.035f, kit.alpha(col::WHITE, 0.5f));
}

void EditorScreen::upload(const CustomLevel& l) {
    if (!l.verified) { ui.toast("not verified", "beat your level once from the start first"); return; }
    if (ui.api.creatorName().empty()) {
        ui.entry.reset(new TextEntry("pick a creator name", "", 20, [this, l](std::string v) { if (!v.empty()) { ui.api.setCreatorName(v); upload(l); } }));
        return;
    }
    ui.toast("uploading...", l.name);
    ui.api.upload(l, [this, l](Res<std::string> res) {
        ui.post([this, l, res] {
            if (res.ok) {
                CustomLevel saved = l;
                ui.session.levels.load(l.id, saved);
                saved.onlineId = res.value; saved.creator = ui.api.creatorName();
                ui.session.levels.save(saved);
                if (level && level->id == l.id) level = std::make_shared<CustomLevel>(saved);
                ui.toast("uploaded!", "everyone can play " + l.name + " now");
            } else ui.toast("upload failed", res.error);
        });
    });
}

void EditorScreen::drawSettings(Gfx& c) {
    if (!level) { ui.go(Screen::CREATE, true); return; }
    Kit& kit = ui.kit;
    float w = kit.w, s = kit.s;
    CustomLevel& l = *level;
    kit.header(c, "level settings", l.verified ? "verified" : "not verified yet", [this] { save(); ui.go(Screen::EDITOR, true); });
    float left = w * 0.08f, right = w * 0.92f, rowH = s * 0.09f, y = s * 0.34f;
    auto edit = [this](std::function<void(CustomLevel&)> f) { return [this, f] { snapshot(); f(*level); changed(); }; };
    kit.chip(c, RectF(left, y, right, y + rowH), "name: " + l.name, l.accent(), false, true, false, [this] {
        ui.entry.reset(new TextEntry("level name", level->name, 32, [this](std::string v) { if (!v.empty()) { snapshot(); level->name = v; changed(); } }));
    });
    y += s * 0.15f;
    float half = (right - left - s * 0.03f) / 2;
    kit.stepper(c, RectF(left, y, left + half, y + rowH), "bpm", std::to_string(int(l.bpm)), kit.cyan,
                edit([](CustomLevel& x) { x.bpm = std::max(60.0, x.bpm - 2); }), edit([](CustomLevel& x) { x.bpm = std::min(240.0, x.bpm + 2); }));
    kit.stepper(c, RectF(left + half + s * 0.03f, y, right, y + rowH), "length (bars)", std::to_string(l.bars), kit.cyan,
                edit([](CustomLevel& x) { x.bars = std::max(1, x.bars - 1); }), edit([](CustomLevel& x) { x.bars = std::min(256, x.bars + 1); }));
    y += s * 0.15f;
    int ns = int(Palette::styles.size());
    int si = 0;
    for (int i = 0; i < ns; i++) if (Palette::styles[i] == l.style) si = i;
    kit.stepper(c, RectF(left, y, right, y + rowH), "music", l.style, kit.violet,
                edit([si, ns](CustomLevel& x) { x.style = Palette::styles[(si + ns - 1) % ns]; }), edit([si, ns](CustomLevel& x) { x.style = Palette::styles[(si + 1) % ns]; }));
    y += s * 0.15f;
    int nb = int(Palette::backgrounds.size());
    kit.stepper(c, RectF(left, y, right, y + rowH), "background", Palette::backgrounds[clampv(l.background, 0, nb - 1)], kit.violet,
                edit([nb](CustomLevel& x) { x.background = (x.background + nb - 1) % nb; }), edit([nb](CustomLevel& x) { x.background = (x.background + 1) % nb; }));
    y += s * 0.13f;
    kit.label(c, "color", w / 2, y, s * 0.03f, kit.alpha(col::WHITE, 0.55f));
    y += s * 0.02f;
    float sw = (right - left) / 8;
    for (int i = 0; i < 8; i++) {
        RectF r(left + i * sw + 4, y, left + (i + 1) * sw - 4, y + sw - 8);
        kit.fill.color = Palette::colors[i]; c.drawRoundRect(r, 10, 10, kit.fill);
        if (i == l.color) { kit.stroke.color = col::WHITE; kit.stroke.strokeWidth = 4; c.drawRoundRect(r, 10, 10, kit.stroke); }
        kit.tap(r, false, edit([i](CustomLevel& x) { x.color = i; }));
    }
    y += sw + s * 0.05f;
    kit.shard(c, RectF(left, y, right, y + s * 0.12f), l.verified ? "verified" : "beat it to verify", l.verified ? kit.yellow : kit.gold, int(Art::Icon::CHECK),
              "play from the start, no practice", true, 0, false, [this] { test(); });
    y += s * 0.15f;
    std::string cn = ui.api.creatorName();
    kit.shard(c, RectF(left, y, right, y + s * 0.12f), !l.onlineId.empty() ? "uploaded" : "upload", kit.violet, int(Art::Icon::UPLOAD),
              l.verified ? "as " + (cn.empty() ? std::string("(pick a name)") : cn) : "verify first", l.verified && l.onlineId.empty(), 0, false, [this] { upload(*level); });
}

} // namespace drg
