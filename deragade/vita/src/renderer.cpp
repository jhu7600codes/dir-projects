// port of core/Renderer.kt
#include "renderer.hpp"
#include "log.hpp"
#include <cstdarg>
#include <cstdio>

namespace drg {


Renderer::Renderer(Game& game) : g((dlog("renderer: begin"), game)) {
    skin = skins()[0];
    glow.additive = true;
    text.textAlign = Align::CENTER;
    for (auto& st : stars) { st[0] = float(rnd.nextDouble()); st[1] = float(rnd.nextDouble()); st[2] = 0.3f + float(rnd.nextDouble()); }
}

void Renderer::layout(int width, int height) {
    w = float(width); h = float(height);
    rotated = w > h;
    s = rotated ? h : w;
    aw = s; ah = rotated ? w : h;
    g.setAspect(double(ah) / s);
}

void Renderer::flushWorldText(Gfx& c) {
    text.textAlign = Align::CENTER;
    for (auto& t : wtexts) {
        text.textSize = t.size; text.color = t.color;
        c.drawText(t.s, toScreenX(t.x, t.y) + t.dx, toScreenY(t.x, t.y) + t.dy, text);
    }
    wtexts.clear();
}

void Renderer::draw(Gfx& c, double dt, bool showGame, bool idleShard) {
    c.clear(bg);
    double beat = g.beat();
    float frac = float(beat - std::floor(beat)), pulse = (1 - frac) * (1 - frac);
    Color accent = g.custom ? g.custom->accent() : g.mode ? g.mode->color : cyan;
    bool inGame = showGame && g.state != State::MENU;
    if (g.modeSwaps != lastSwaps) { lastSwaps = g.modeSwaps; wipeT = 1; }
    wipeT = std::max(0.0f, wipeT - float(dt) * 2.2f);
    if (g.state == State::DEAD && !wasDead) shatter();
    wasDead = g.state == State::DEAD;

    c.save();
    if (g.shake > 0) c.translate(float((rnd.nextDouble() - 0.5) * g.shake * 2), float((rnd.nextDouble() - 0.5) * g.shake * 2));
    drawBackground(c, beat, pulse, inGame ? accent : cyan, -1);
    if (inGame) {
        worldBegin(c);
        drawLanes(c, beat, pulse, accent);
        drawHazards(c, beat, false, g.hazards);
        drawPickups(c, beat);
        drawDecoys(c, beat);
        drawSwarm(c);
        drawBoss(c, beat);
        drawSlasher(c, beat);
        c.restore();
        if (g.dark) { drawDark(c, pulse); worldBegin(c); drawHazards(c, beat, true, g.hazards); c.restore(); }
        worldBegin(c);
        if (g.state != State::DEAD) drawPlayer(c, beat);
        drawParts(c, dt);
        c.restore();
        flushWorldText(c);
    } else {
        if (!showGame) drawMenuIdle(c, beat, pulse, idleShard);
        drawParts(c, dt);
    }
    c.restore();

    if (inGame && g.flashT > 0) { fill.color = alpha(g.flashColor, std::min(0.6f, float(g.flashT * 1.4))); c.drawRect(0, 0, w, h, fill); }
    if (inGame && g.hurtT > 0) { stroke.color = alpha(pink, float(g.hurtT * 0.9)); stroke.strokeWidth = s * 0.05f; c.drawRect(0, 0, w, h, stroke); }
    if (inGame && wipeT > 0) {
        float x = (1 - wipeT) * (w * 1.6f) - w * 0.3f;
        path.reset();
        path.moveTo(x - s * 0.25f, 0); path.lineTo(x + s * 0.05f, 0); path.lineTo(x - s * 0.25f, h); path.lineTo(x - s * 0.55f, h); path.close();
        fill.color = alpha(accent, 0.35f * wipeT); c.drawPath(path, fill);
    }
    if (showGame && g.inRun()) drawHud(c, accent);
}

void Renderer::drawBackground(Gfx& c, double beat, float pulse, Color accent, int force) {
    int style;
    if (force >= 0) style = force;
    else if (g.custom) style = g.custom->background;
    else {
        std::string m = g.mode ? g.mode->musicStyle() : "";
        if (m == "slasher" || m == "juggernaut" || m == "boss") style = 1;
        else if (m == "crown" || m == "hot potato") style = 2;
        else if (m == "freeze" || m == "blackout" || m == "tutorial") style = 3;
        else if (m == "infection" || m == "mirror") style = 4;
        else style = 0;
    }
    float t = float(beat);
    stroke.strokeWidth = 1.5f;
    if (style == 0) {
        stroke.color = alpha(accent, 0.05f + pulse * 0.05f);
        float step = s * 0.125f, off = std::fmod(t * step * 0.5f, step);
        for (float y = off - step; y < h; y += step) c.drawLine(0, y, w, y, stroke);
    } else if (style == 1) {
        for (auto& st : stars) {
            float y = std::fmod(st[1] + t * 0.25f * st[2], 1.0f) * h;
            stroke.color = alpha(accent, 0.08f * st[2]);
            c.drawLine(st[0] * w, y, st[0] * w, y + s * 0.08f * st[2], stroke);
        }
    } else if (style == 2) {
        float f = std::fmod(t, 1.0f);
        for (int k = 0; k < 4; k++) {
            float rr = (k + f) * s * 0.35f;
            stroke.color = alpha(accent, 0.07f * (1 - (k + f) / 4));
            c.drawCircle(w / 2, h * 0.45f, rr, stroke);
        }
    } else if (style == 3) {
        for (auto& st : stars) {
            float y = std::fmod(st[1] + t * 0.03f * st[2], 1.0f) * h;
            fill.color = alpha(col::WHITE, 0.12f * st[2] + pulse * 0.05f);
            c.drawCircle(st[0] * w, y, 1.5f + st[2], fill);
        }
    } else {
        float step = s * 0.1f;
        int row = 0;
        for (float y = 0; y < h; y += step * 0.87f, row++) {
            for (float x = row % 2 == 0 ? 0 : step / 2; x < w; x += step) {
                float d = std::hypot(x - w / 2, y - h / 2) / h;
                float a = 0.05f + 0.07f * ((std::sin(t * float(PI) - d * 8) + 1) / 2);
                fill.color = alpha(accent, a); c.drawCircle(x, y, 2.2f, fill);
            }
        }
    }
}

void Renderer::drawMenuIdle(Gfx& c, double beat, float pulse, bool shard) {
    float t = float(beat);
    for (int i = 0; i < 6; i++) {
        auto& st = stars[i * 7];
        float y = (std::fmod(st[1] + t * 0.04f * st[2], 1.2f) - 0.1f) * h, size = s * 0.05f * st[2];
        fill.color = alpha(pink, 0.08f);
        c.drawRect(st[0] * w - size, y - size, st[0] * w + size, y + size, fill);
    }
    if (!shard) return;
    float r = s * 0.035f, x = w / 2 + std::sin(t * float(PI) / 4) * s * 0.05f, y = h * 0.9f + std::sin(t * float(PI)) * s * 0.01f;
    glow.color = alpha(skin.color, 0.18f + pulse * 0.12f); c.drawCircle(x, y, r * 2.6f, glow);
    drawShape(c, x, y, r, skin.color, skin.shape, t * 0.5f);
}

void Renderer::drawLanes(Gfx& c, double beat, float pulse, Color accent) {
    float laneW = float(LANE_W * s);
    for (int l = 0; l < LANES; l++) {
        float x0 = l * laneW;
        if (g.infected[l] == 2) { fill.color = alpha(green, 0.16f + pulse * 0.08f); c.drawRect(x0, 0, x0 + laneW, ah, fill); }
        else if (g.infected[l] == 1) { fill.color = alpha(green, int(beat * 4) % 2 == 0 ? 0.14f : 0.03f); c.drawRect(x0, 0, x0 + laneW, ah, fill); }
    }
    stroke.strokeWidth = 2; stroke.color = alpha(accent, 0.08f + pulse * 0.1f);
    for (int l = 1; l < LANES; l++) c.drawLine(l * laneW, 0, l * laneW, ah, stroke);
}

void Renderer::drawDark(Gfx& c, float pulse) {
    float a = clampv(0.95f - pulse * 0.75f, 0.0f, 1.0f);
    float px = X(g.player.x), py = Y(g.player.y);
    c.darkness(toScreenX(px, py), toScreenY(px, py), s * 0.24f, a);
}

void Renderer::zone(Gfx& c, float x0, float y0, float x1, float y1, bool warning, bool active, double beat, double start, double warn, Color cl, bool vertical) {
    if (warning) {
        float t = float((beat - (start - warn)) / warn);
        fill.color = alpha(cl, 0.08f + 0.2f * t); c.drawRect(x0, y0, x1, y1, fill);
        stroke.color = alpha(cl, 0.65f); stroke.strokeWidth = 3;
        if (vertical) { float i = (1 - t) * (x1 - x0) * 0.45f; c.drawRect(x0 + i, y0, x1 - i, y1, stroke); }
        else { float i = (1 - t) * (y1 - y0) * 0.45f; c.drawRect(x0, y0 + i, x1, y1 - i, stroke); }
    } else if (active) {
        glow.color = alpha(cl, 0.3f); c.drawRect(x0 - 8, y0 - 8, x1 + 8, y1 + 8, glow);
        fill.color = cl; c.drawRect(x0 + 3, y0 + 3, x1 - 3, y1 - 3, fill);
        stroke.color = alpha(col::WHITE, 0.7f); stroke.strokeWidth = 4;
        if (vertical) c.drawLine((x0 + x1) / 2, y0, (x0 + x1) / 2, y1, stroke);
        else c.drawLine(x0, (y0 + y1) / 2, x1, (y0 + y1) / 2, stroke);
    }
}

void Renderer::drawHazards(Gfx& c, double beat, bool afterDark, const std::vector<HazardP>& list) {
    for (auto& hp : list) {
        Hazard* hz = hp.get();
        if (auto* b = dynamic_cast<Beam*>(hz)) {
            float x0 = X(b->lane * LANE_W), x1 = X((b->lane + 1) * LANE_W);
            Color cl = b->kind == Kind::SLASH ? col::rgb(255, 60, 80) : pink;
            zone(c, x0, 0, x1, ah, b->warning(beat), b->active(beat), beat, b->start, b->warn, cl, true);
            if (b->kind == Kind::SLASH && b->active(beat)) { stroke.color = col::WHITE; stroke.strokeWidth = 6; c.drawLine(x0, 0, x1, ah, stroke); }
        } else if (auto* bd = dynamic_cast<Band*>(hz)) {
            zone(c, 0, Y(bd->y0), aw, Y(bd->y0 + bd->h), bd->warning(beat), bd->active(beat), beat, bd->start, bd->warn, pink, false);
        } else if (auto* la = dynamic_cast<Laser*>(hz)) {
            float x0 = X(la->ax), y0 = Y(la->ay), x1 = X(la->ax + la->dx * 3), y1 = Y(la->ay + la->dy * 3);
            if (la->warning(beat)) {
                float t = float((beat - (la->start - la->warn)) / la->warn);
                stroke.color = alpha(laserCol, int(beat * 8) % 2 == 0 ? 0.3f + t * 0.5f : 0.15f); stroke.strokeWidth = 2 + t * 3;
                c.drawLine(x0, y0, x1, y1, stroke);
                fill.color = alpha(laserCol, 0.6f); c.drawCircle(x0, y0, s * 0.02f, fill);
            } else if (la->active(beat)) {
                Paint gl(Paint::STROKE); gl.additive = true; gl.color = alpha(laserCol, 0.35f); gl.strokeWidth = s * 0.06f;
                c.drawLine(x0, y0, x1, y1, gl);
                stroke.color = col::WHITE; stroke.strokeWidth = s * 0.015f; c.drawLine(x0, y0, x1, y1, stroke);
            }
        } else if (auto* bl = dynamic_cast<Blast*>(hz)) {
            float x = X(bl->x), y = Y(bl->y), r = float(bl->r * s);
            if (bl->warning(beat)) {
                float t = float((beat - (bl->start - bl->warn)) / bl->warn);
                fill.color = alpha(orange, 0.06f + t * 0.16f); c.drawCircle(x, y, r, fill);
                stroke.color = alpha(orange, 0.7f); stroke.strokeWidth = 3; c.drawCircle(x, y, r * (1.6f - t * 0.6f), stroke);
            } else if (bl->active(beat)) {
                glow.color = alpha(orange, 0.5f); c.drawCircle(x, y, r * 1.3f, glow);
                fill.color = alpha(col::WHITE, 0.85f); c.drawCircle(x, y, r * 0.7f, fill);
            }
        } else if (auto* rg = dynamic_cast<Ring*>(hz)) {
            float rr = float(rg->radius(beat) * s);
            if (rr > 0) {
                float cx = X(rg->cx), cy = Y(rg->cy);
                RectF ar(cx - rr, cy - rr, cx + rr, cy + rr);
                float gapDeg = float(rg->gapWidth * 180 / PI), start = float(rg->gapAngle * 180 / PI) + gapDeg / 2;
                stroke.color = alpha(pink, 0.3f); stroke.strokeWidth = float(rg->thick * s) * 2; c.drawArc(ar, start, 360 - gapDeg, stroke);
                stroke.color = pink; stroke.strokeWidth = float(rg->thick * s); c.drawArc(ar, start, 360 - gapDeg, stroke);
            }
        } else if (auto* sp = dynamic_cast<Spokes*>(hz)) {
            float cx = X(sp->cx), cy = Y(sp->cy), len = float(sp->len * s);
            bool warn = sp->warning(beat);
            if (warn || sp->active(beat)) {
                for (int k = 0; k < sp->arms; k++) {
                    float a = float(sp->angle(beat) + k * 2 * PI / sp->arms);
                    if (warn) { stroke.color = alpha(pink, int(beat * 6) % 2 == 0 ? 0.4f : 0.15f); stroke.strokeWidth = 3; }
                    else { stroke.color = pink; stroke.strokeWidth = s * 0.022f; }
                    c.drawLine(cx, cy, cx + std::cos(a) * len, cy + std::sin(a) * len, stroke);
                }
                fill.color = warn ? alpha(pink, 0.4f) : col::WHITE; c.drawCircle(cx, cy, s * 0.025f, fill);
            }
        } else if (auto* bx = dynamic_cast<Box*>(hz)) {
            if (bx->kind == Kind::RAM && beat < bx->spawn) {
                fill.color = alpha(orange, int(beat * 6) % 2 == 0 ? 0.24f : 0.07f);
                if (bx->vy != 0) c.drawRect(X(bx->x0), 0, X(bx->x0 + bx->w), ah, fill);
                else c.drawRect(0, Y(bx->y0), aw, Y(bx->y0 + bx->h), fill);
                continue;
            }
            double y = bx->y(beat), xx = bx->x(beat);
            rect.set(X(xx), Y(y), X(xx + bx->w), Y(y + bx->h));
            if (afterDark) { stroke.color = alpha(pink, 0.22f); stroke.strokeWidth = 2; c.drawRect(rect, stroke); }
            else if (bx->kind == Kind::RAM) {
                fill.color = col::rgb(120, 20, 10); c.drawRect(rect, fill);
                stroke.color = col::rgb(255, 122, 46); stroke.strokeWidth = 8; c.drawRect(rect, stroke);
                fill.color = col::rgb(255, 122, 46);
                c.drawCircle(rect.centerX() - rect.width() * 0.2f, rect.centerY(), s * 0.025f, fill);
                c.drawCircle(rect.centerX() + rect.width() * 0.2f, rect.centerY(), s * 0.025f, fill);
            } else {
                glow.color = alpha(pink, 0.18f); c.drawRect(rect.left - 6, rect.top - 6, rect.right + 6, rect.bottom + 6, glow);
                fill.color = pink; c.drawRect(rect, fill);
                float m = std::min(rect.width(), rect.height());
                if (m > 6) {
                    path.reset();
                    path.moveTo(rect.left, rect.top); path.lineTo(rect.right, rect.top); path.lineTo(rect.left, rect.bottom); path.close();
                    fill.color = alpha(col::WHITE, 0.22f); c.drawPath(path, fill);
                    float inset = m * 0.28f;
                    fill.color = alpha(col::rgb(60, 0, 25), 0.55f);
                    c.drawRect(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset, fill);
                    fill.color = alpha(col::WHITE, 0.9f);
                    c.drawRect(rect.left + inset * 1.5f, rect.top + inset * 1.5f, rect.right - inset * 1.5f, rect.bottom - inset * 1.5f, fill);
                }
                stroke.color = col::rgb(120, 10, 50); stroke.strokeWidth = 2; c.drawRect(rect, stroke);
            }
        } else if (auto* sh = dynamic_cast<Shot*>(hz)) {
            float x = X(sh->x(beat)), y = Y(sh->y(beat)), r = float(sh->r * s);
            Color cl = sh->kind == Kind::ICE ? col::rgb(170, 240, 255) : pink;
            if (afterDark) { stroke.color = alpha(cl, 0.3f); stroke.strokeWidth = 2; c.drawCircle(x, y, r, stroke); }
            else { glow.color = alpha(cl, 0.3f); c.drawCircle(x, y, r * 2, glow); fill.color = cl; c.drawCircle(x, y, r, fill); }
        } else if (auto* ob = dynamic_cast<Orb*>(hz)) {
            float x = X(ob->x), y = Y(ob->y), r = float(ob->r * s), fade = ob->warning(beat) ? 0.35f : 1.0f;
            if (afterDark) { stroke.color = alpha(pink, 0.3f); stroke.strokeWidth = 2; c.drawCircle(x, y, r, stroke); }
            else {
                glow.color = alpha(pink, 0.25f * fade); c.drawCircle(x, y, r * 2.2f, glow);
                fill.color = alpha(pink, fade); c.drawCircle(x, y, r, fill);
                fill.color = alpha(col::WHITE, fade); c.drawCircle(x, y, r * 0.35f, fill);
            }
        }
    }
}

void Renderer::drawPickups(Gfx& c, double beat) {
    text.textSize = s * 0.04f; text.textAlign = Align::CENTER;
    for (auto& p : g.pickups) {
        double left = p.spawn + p.life - beat;
        if (left < 2 && int(beat * 8) % 2 == 0) continue;
        float x = X(p.x), y = Y(p.y), r = s * 0.035f * (1 + 0.1f * float(std::sin(beat * PI * 2)));
        Color cl; const char* lab;
        switch (p.type) {
        case Power::SHIELD: cl = cyan; lab = "S"; break;
        case Power::SLOWMO: cl = col::rgb(180, 140, 255); lab = "~"; break;
        case Power::MAGNET: cl = yellow; lab = "M"; break;
        default: cl = green; lab = "+"; break;
        }
        glow.color = alpha(cl, 0.25f); c.drawCircle(x, y, r * 1.8f, glow);
        stroke.color = cl; stroke.strokeWidth = 4; c.drawCircle(x, y, r, stroke);
        wtext(lab, x, y, 0, text.textSize * 0.35f, text.textSize, cl);
    }
}

void Renderer::drawShape(Gfx& c, float x, float y, float r, Color color, Shape shape, float spin) {
    path.reset();
    switch (shape) {
    case Shape::DIAMOND: path.moveTo(x, y - r * 1.3f); path.lineTo(x + r, y); path.lineTo(x, y + r * 1.3f); path.lineTo(x - r, y); path.close(); break;
    case Shape::CIRCLE: path.addCircle(x, y, r * 1.05f); break;
    case Shape::SQUARE: path.addRect(x - r * 0.9f, y - r * 0.9f, x + r * 0.9f, y + r * 0.9f); break;
    case Shape::TRIANGLE: path.moveTo(x, y - r * 1.3f); path.lineTo(x + r * 1.1f, y + r * 0.8f); path.lineTo(x - r * 1.1f, y + r * 0.8f); path.close(); break;
    case Shape::STAR:
        for (int k = 0; k < 10; k++) {
            float a = spin + k * float(PI) / 5 - float(PI) / 2, rr = k % 2 == 0 ? r * 1.3f : r * 0.55f;
            if (k == 0) path.moveTo(x + std::cos(a) * rr, y + std::sin(a) * rr); else path.lineTo(x + std::cos(a) * rr, y + std::sin(a) * rr);
        }
        path.close();
        break;
    }
    fill.color = color;
    c.drawPath(path, fill);
}

void Renderer::bomb(Gfx& c, float x, float y, double beat) {
    float r = s * 0.022f;
    fill.color = col::rgb(30, 30, 36); c.drawCircle(x, y, r, fill);
    stroke.color = orange; stroke.strokeWidth = 3; c.drawCircle(x, y, r, stroke);
    fill.color = int(beat * 8) % 2 == 0 ? yellow : orange; c.drawCircle(x + r * 0.7f, y - r * 1.1f, r * 0.35f, fill);
}

void Renderer::drawDecoys(Gfx& c, double beat) {
    float r = s * 0.026f;
    for (size_t i = 0; i < g.decoys.size(); i++) {
        float x = X(g.decoys[i].x), y = Y(g.decoys[i].y);
        fill.color = alpha(col::WHITE, 0.08f); c.drawCircle(x, y, r * 2.2f, fill);
        drawShape(c, x, y, r, col::rgb(150, 150, 170), Shape::DIAMOND);
        if (int(i) == g.bombHolder) bomb(c, x, y - r * 2.2f, beat);
    }
}

void Renderer::drawSwarm(Gfx& c) {
    Color cl = col::rgb(255, 194, 58);
    for (auto& b : g.swarm) {
        float x = X(b.x), y = Y(b.y), r = s * 0.02f, a = float(std::atan2(b.vy, b.vx));
        path.reset();
        path.moveTo(x + std::cos(a) * r * 1.4f, y + std::sin(a) * r * 1.4f);
        path.lineTo(x + std::cos(a + 2.4f) * r, y + std::sin(a + 2.4f) * r);
        path.lineTo(x + std::cos(a - 2.4f) * r, y + std::sin(a - 2.4f) * r);
        path.close();
        glow.color = alpha(cl, 0.25f); c.drawCircle(x, y, r * 1.8f, glow);
        fill.color = cl; c.drawPath(path, fill);
    }
}

void Renderer::drawBoss(Gfx& c, double beat) {
    if (!g.boss) return;
    Boss& b = *g.boss;
    float x = X(b.x), y = Y(b.y), r = s * (0.09f + 0.01f * (1 - float(std::fmod(beat, 1.0))));
    Color cl = b.hurtT > 0 && int(beat * 10) % 2 == 0 ? col::WHITE : b.color;
    glow.color = alpha(b.color, 0.25f); c.drawCircle(x, y, r * 2, glow);
    int spikes = 6 + b.phase * 3;
    path.reset();
    for (int k = 0; k < spikes * 2; k++) {
        float a = float(beat * 0.4) + k * float(PI) / spikes, rr = k % 2 == 0 ? r * 1.25f : r * 0.8f;
        if (k == 0) path.moveTo(x + std::cos(a) * rr, y + std::sin(a) * rr); else path.lineTo(x + std::cos(a) * rr, y + std::sin(a) * rr);
    }
    path.close();
    fill.color = cl; c.drawPath(path, fill);
    float ex = float(g.player.x - b.x), ey = float(g.player.y - b.y), ed = std::max(0.001f, std::hypot(ex, ey));
    fill.color = col::rgb(15, 10, 20); c.drawCircle(x, y, r * 0.45f, fill);
    fill.color = col::WHITE; c.drawCircle(x + ex / ed * r * 0.18f, y + ey / ed * r * 0.18f, r * 0.17f, fill);
    stroke.color = col::rgb(20, 10, 20); stroke.strokeWidth = 4;
    for (int k = 0; k < b.phase; k++) c.drawLine(x - r * 0.9f + k * r * 0.5f, y - r * 0.9f, x - r * 0.3f + k * r * 0.5f, y - r * 0.2f, stroke);
}

void Renderer::drawSlasher(Gfx& c, double beat) {
    if (!g.slasher || g.boss) return;
    float x = X(g.slasher->x), y = Y(g.slasher->y), r = s * 0.05f, spin = float(beat * PI);
    stroke.color = col::rgb(255, 46, 74); stroke.strokeWidth = 7;
    for (int k = 0; k < 2; k++) { float a = spin + k * float(PI) / 2; c.drawLine(x - std::cos(a) * r, y - std::sin(a) * r, x + std::cos(a) * r, y + std::sin(a) * r, stroke); }
    fill.color = col::WHITE; c.drawCircle(x, y, r * 0.22f, fill);
}

Color Renderer::blend(Color a, Color b, float t) const {
    return col::rgb(int(col::red(a) + (col::red(b) - col::red(a)) * t), int(col::green(a) + (col::green(b) - col::green(a)) * t), int(col::blue(a) + (col::blue(b) - col::blue(a)) * t));
}

void Renderer::drawPlayer(Gfx& c, double beat) {
    Player& p = g.player;
    float x = X(p.x), y = Y(p.y), r = float(p.r * s);
    Color sc = skin.color;
    if (p.dashAnim < 1.0) { stroke.color = alpha(col::WHITE, float(1 - p.dashAnim) * 0.6f); stroke.strokeWidth = r * 1.4f; c.drawLine(X(p.dashFrom), Y(p.dashFromY), x, y, stroke); }
    // dash afterimages: fading copies along the dash path
    for (size_t i = 0; i < g.afterimages.size(); i++) {
        float a = (i + 1.0f) / (g.afterimages.size() + 1.0f);
        drawShape(c, X(g.afterimages[i].first), Y(g.afterimages[i].second), r * (0.5f + 0.4f * a), alpha(sc, 0.35f * a), skin.shape);
    }
    trail.emplace_back(x, y);
    while (trail.size() > 10) trail.pop_front();
    for (size_t i = 0; i < trail.size(); i++) {
        fill.color = alpha(sc, float(i) / trail.size() * 0.3f);
        c.drawCircle(trail[i].first, trail[i].second, r * i / trail.size(), fill);
    }
    int mx = g.maxHealth(), hp = clampv(g.health, 0, mx);
    float frac = float(hp) / mx;
    Color body = frac > 0.75f ? sc : frac > 0.5f ? blend(sc, orange, 0.4f) : frac > 0.25f ? orange : pink;
    float rr = r * 2.3f;
    RectF ar(x - rr, y - rr, x + rr, y + rr);
    stroke.strokeWidth = r * 0.35f;
    float seg = 360.0f / mx;
    for (int i = 0; i < mx; i++) { stroke.color = i < hp ? alpha(cyan, 0.85f) : alpha(col::WHITE, 0.08f); c.drawArc(ar, -90 + i * seg + 6, seg - 12, stroke); }
    if (g.state == State::PLAY) {
        // dash ring: fills back up while the dash recharges, faint when it's ready
        float ringR = r * 2.9f;
        if (g.dashCooldown > 0) {
            float f = 1 - clampv(float(g.dashCooldown / Game::DASH_COOLDOWN), 0.0f, 1.0f);
            stroke.color = alpha(col::WHITE, 0.45f); stroke.strokeWidth = 3;
            c.drawArc(RectF(x - ringR, y - ringR, x + ringR, y + ringR), -90, 360 * f, stroke);
        } else { stroke.color = alpha(sc, 0.18f); stroke.strokeWidth = 2; c.drawCircle(x, y, ringR, stroke); }
        float hx = float(g.dirX), hy = float(g.dirY);
        stroke.color = alpha(sc, 0.5f); stroke.strokeWidth = r * 0.25f;
        c.drawLine(x + hx * r * 2.9f, y + hy * r * 2.9f, x + hx * r * 3.9f, y + hy * r * 3.9f, stroke);
    }
    if (g.mirrorDrag) wtext(g.flipY ? "<> ^v" : "<>", x, y, 0, r * 5.2f, s * 0.04f, col::rgb(74, 242, 200));
    bool blink = p.invuln > 0 && int(beat * 8) % 2 == 0;
    if (!blink) {
        glow.color = alpha(body, p.iframes > 0 ? 0.5f : 0.22f); c.drawCircle(x, y, r * 2, glow);
        c.save();
        if (p.dashAnim < 1.0) {
            float a = float(std::atan2(g.dirY, g.dirX) * 180 / PI);
            c.rotate(a, x, y); c.scale(1.35f, 0.75f, x, y); c.rotate(-a, x, y);
        }
        if (g.hurtT > 0.2) {
            float o = float(g.hurtT * 10);
            drawShape(c, x - o, y, r, alpha(col::RED, 0.6f), skin.shape);
            drawShape(c, x + o, y, r, alpha(col::CYAN, 0.6f), skin.shape);
        }
        // jsab-style: the shard shrinks while dashing
        drawShape(c, x, y, p.iframes > 0 ? r * 0.62f : r, g.hurtT > 0.3 || p.iframes > 0 ? col::WHITE : body, skin.shape);
        c.restore();
        stroke.color = col::argb(220, 20, 10, 20); stroke.strokeWidth = r * 0.14f;
        int lost = mx - hp;
        if (lost >= 1) { c.drawLine(x - r * 0.1f, y - r * 1.1f, x + r * 0.25f, y - r * 0.2f, stroke); c.drawLine(x + r * 0.25f, y - r * 0.2f, x - r * 0.15f, y + r * 0.3f, stroke); }
        if (lost >= 2) { c.drawLine(x - r * 0.8f, y, x - r * 0.2f, y + r * 0.15f, stroke); c.drawLine(x - r * 0.2f, y + r * 0.15f, x, y + r * 0.9f, stroke); }
        if (lost >= 3) c.drawLine(x + r * 0.75f, y + r * 0.1f, x + r * 0.1f, y + r * 0.6f, stroke);
        if (g.slashHits > 0) {
            stroke.color = col::rgb(255, 46, 74); stroke.strokeWidth = r * 0.22f;
            c.drawLine(x - r * 1.2f, y - r * 1.2f, x + r * 1.2f, y + r * 1.2f, stroke);
            if (g.slashHits > 1) c.drawLine(x + r * 1.2f, y - r * 1.2f, x - r * 1.2f, y + r * 1.2f, stroke);
        }
    }
    if (g.hurtT > 0) { stroke.color = alpha(pink, float(g.hurtT * 1.6)); stroke.strokeWidth = 4; c.drawCircle(x, y, r * (2.4f + (0.6f - float(g.hurtT)) * 6), stroke); }
    if (g.shield) { stroke.color = cyan; stroke.strokeWidth = 4; c.drawCircle(x, y, r * 3, stroke); }
    if (g.crown) {
        float cy = y - r * 2.6f;
        path.reset();
        path.moveTo(x - r, cy); path.lineTo(x - r, cy - r * 0.8f); path.lineTo(x - r * 0.4f, cy - r * 0.3f);
        path.lineTo(x, cy - r); path.lineTo(x + r * 0.4f, cy - r * 0.3f); path.lineTo(x + r, cy - r * 0.8f); path.lineTo(x + r, cy); path.close();
        fill.color = col::rgb(255, 194, 58); c.drawPath(path, fill);
    }
    if (g.bombHolder == -1) {
        float bx = x + r * 2.2f, by = y - r * 2.2f;
        bomb(c, bx, by, beat);
        int left = std::max(0, int(std::ceil(g.bombFuse - beat)));
        wtext(std::to_string(left), x, y, r * 2.2f, -r * 3.6f, s * 0.035f, left <= 2 ? pink : orange);
    }
    if (p.frozen()) {
        fill.color = alpha(col::rgb(170, 240, 255), 0.55f); c.drawRect(x - r * 2, y - r * 2, x + r * 2, y + r * 2, fill);
        wtext("tap x" + std::to_string(p.frozenTaps), x, y, 0, -r * 3.2f, s * 0.04f, col::WHITE);
    }
    text.textAlign = Align::CENTER;
    if (g.judgeT > 0 && !g.lastJudge.empty()) wtext(g.lastJudge, x, y, 0, r * 4.6f, s * 0.045f, alpha(yellow, float(g.judgeT / 0.45)));
    if (g.nearT > 0) wtext("close!", x, y, 0, -r * 4.5f - (0.5f - float(g.nearT)) * s * 0.06f, s * 0.04f, alpha(col::WHITE, float(g.nearT / 0.5)));
}

void Renderer::shatter() {
    float x = X(g.player.x), y = Y(g.player.y);
    for (int i = 0; i < 14; i++) {
        double a = rnd.nextDouble() * PI * 2, v = (0.1 + rnd.nextDouble() * 0.35) * s;
        Part p{x, y, float(std::cos(a) * v), float(std::sin(a) * v), 1.6f, 1.6f, skin.color};
        p.size = s * (0.008f + float(rnd.nextDouble()) * 0.012f); p.shardPiece = true; p.rot = float(rnd.nextDouble()) * 6;
        parts.push_back(p);
    }
}

void Renderer::drawParts(Gfx& c, double dt) {
    for (auto& b : g.bursts)
        for (int i = 0; i < b.count; i++) {
            double a = rnd.nextDouble() * PI * 2, v = (0.2 + rnd.nextDouble() * 0.8) * b.power * s;
            parts.push_back({X(b.x), Y(b.y), float(std::cos(a) * v), float(std::sin(a) * v), 0.3f + float(rnd.nextDouble()) * 0.4f, 0.7f, b.color});
        }
    g.bursts.clear();
    float d = float(dt);
    for (size_t i = 0; i < parts.size();) {
        Part& q = parts[i];
        q.x += q.vx * d; q.y += q.vy * d;
        float drag = q.shardPiece ? 0.97f : 0.92f;
        q.vx *= drag; q.vy *= drag; q.life -= d; q.rot += d * 4;
        if (q.life <= 0) { parts.erase(parts.begin() + i); continue; }
        if (q.shardPiece) {
            path.reset();
            path.moveTo(q.x + std::cos(q.rot) * q.size, q.y + std::sin(q.rot) * q.size);
            path.lineTo(q.x + std::cos(q.rot + 2.3f) * q.size, q.y + std::sin(q.rot + 2.3f) * q.size);
            path.lineTo(q.x + std::cos(q.rot + 4.1f) * q.size * 0.7f, q.y + std::sin(q.rot + 4.1f) * q.size * 0.7f);
            path.close();
            fill.color = alpha(q.color, q.life / q.max); c.drawPath(path, fill);
        } else {
            glow.color = alpha(q.color, q.life / q.max);
            c.drawRect(q.x - q.size, q.y - q.size, q.x + q.size, q.y + q.size, glow);
        }
        i++;
    }
}

void Renderer::drawHud(Gfx& c, Color accent) {
    float top = s * 0.1f;
    if (g.state == State::COUNTDOWN) {
        text.textAlign = Align::CENTER; text.textSize = s * 0.25f; text.color = alpha(col::WHITE, 0.8f);
        c.drawText(std::to_string(g.countdown()), w / 2, h * 0.45f, text);
        text.textSize = s * 0.06f; text.color = accent;
        std::string title;
        if (g.kind == RunKind::LEVEL && g.level) title = std::to_string(g.level->id + 1) + ". " + g.level->name;
        else if (g.kind == RunKind::CUSTOM && g.custom) title = g.custom->name;
        else if (g.kind == RunKind::DAILY) title = std::string("daily: ") + modifierLabel(g.modifier);
        if (!title.empty()) c.drawText(title, w / 2, h * 0.25f, text);
        if (g.kind == RunKind::DAILY) { text.textSize = s * 0.04f; text.color = alpha(col::WHITE, 0.6f); c.drawText(modifierBlurb(g.modifier), w / 2, h * 0.29f, text); }
        text.textSize = s * 0.038f; text.color = alpha(col::WHITE, 0.5f);
        c.drawText(DIFFICULTIES[g.difficulty].label, w / 2, h * 0.52f, text);
        return;
    }
    if (g.kind == RunKind::LEVEL || g.kind == RunKind::CUSTOM) {
        fill.color = alpha(col::WHITE, 0.08f); c.drawRect(0, 0, w, 6, fill);
        fill.color = accent; c.drawRect(0, 0, float(w * g.levelProgress()), 6, fill);
    }
    if (g.boss) {
        Boss& b = *g.boss;
        float bw = w * 0.6f, bx = (w - bw) / 2, by = h - s * 0.1f;
        fill.color = alpha(col::WHITE, 0.1f); c.drawRect(bx, by, bx + bw, by + s * 0.018f, fill);
        fill.color = b.color; c.drawRect(bx, by, bx + bw * float(b.life), by + s * 0.018f, fill);
        text.textAlign = Align::CENTER; text.textSize = s * 0.035f; text.color = b.color;
        c.drawText(b.name, w / 2, by - s * 0.012f, text);
    }
    text.textAlign = Align::LEFT; text.textSize = s * 0.06f; text.color = col::WHITE;
    c.drawText(std::to_string(g.score), s * 0.04f, top, text);
    text.textSize = s * 0.035f; text.color = alpha(col::WHITE, 0.5f);
    std::string where;
    if (g.kind == RunKind::LEVEL) where = std::to_string(g.modeIndex + 1) + "/" + std::to_string(g.totalModes()) + " ";
    else if (g.kind == RunKind::ENDLESS || g.kind == RunKind::DAILY) where = "#" + std::to_string(g.modeIndex + 1) + " ";
    c.drawText(where + (g.mode ? g.mode->name : "") + "  " + std::to_string(int(g.bpm())) + "bpm", s * 0.04f, top + s * 0.05f, text);
    if (g.combo > 1) { text.color = skin.color; c.drawText("x" + std::to_string(g.combo), s * 0.04f, top + s * 0.095f, text); }
    if (g.magnet > 0) { text.color = yellow; c.drawText("overdrive " + std::to_string(g.magnet), s * 0.04f, top + s * 0.14f, text); }
    if (g.cheats.any()) { text.color = alpha(pink, 0.7f); c.drawText("cheats on", s * 0.04f, top + s * 0.185f, text); }
    text.textAlign = Align::CENTER;
    if (!g.hint.empty()) { text.textSize = s * 0.042f; text.color = col::WHITE; wrap(c, g.hint, w / 2, h * 0.3f, w * 0.85f); }
    if (g.cardShowing() && g.mode) {
        float t = float(g.modeBeat()), a = t < 3 ? 1 : 1 - (t - 3);
        float slide = (1 - std::min(1.0f, t / 0.5f)) * w * 0.3f;
        fill.color = alpha(col::BLACK, 0.5f * a); c.drawRect(0, h * 0.3f, w, h * 0.55f, fill);
        text.textSize = s * 0.12f; text.color = alpha(g.mode->color, a); c.drawText(g.mode->name, w / 2 - slide, h * 0.44f, text);
        text.textSize = s * 0.045f; text.color = alpha(col::WHITE, 0.8f * a); c.drawText(g.mode->tagline, w / 2 + slide, h * 0.51f, text);
    }
    if (g.slow()) { fill.color = alpha(col::rgb(180, 140, 255), 0.08f); c.drawRect(0, 0, w, h, fill); }
}

float Renderer::wrap(Gfx& c, const std::string& str, float cx, float y0, float maxW) {
    float y = y0;
    std::string line, word;
    auto flushWord = [&]() {
        if (word.empty()) return;
        std::string next = line.empty() ? word : line + " " + word;
        if (c.measureText(next, text) > maxW && !line.empty()) { c.drawText(line, cx, y, text); y += text.textSize * 1.3f; line = word; }
        else line = next;
        word.clear();
    };
    for (char ch : str) { if (ch == ' ') flushWord(); else word += ch; }
    flushWord();
    if (!line.empty()) { c.drawText(line, cx, y, text); y += text.textSize * 1.3f; }
    return y;
}

void Renderer::drawPreview(Gfx& c, double beat, const std::vector<HazardP>& hazards, const std::vector<Pickup>& pickups, Color accent, int bgi) {
    c.clear(col::rgb(9 + col::red(accent) / 40, 8 + col::green(accent) / 40, 18 + col::blue(accent) / 40));
    float frac = float(beat - std::floor(beat)), pulse = (1 - frac) * (1 - frac);
    drawBackground(c, beat, pulse, accent, bgi);
    stroke.strokeWidth = 2; stroke.color = alpha(accent, 0.08f + pulse * 0.1f);
    float laneW = float(LANE_W * s);
    worldBegin(c);
    for (int l = 1; l < LANES; l++) c.drawLine(l * laneW, 0, l * laneW, ah, stroke);
    std::vector<HazardP> live;
    for (auto& hz : hazards) if (!hz->gone(beat, g.aspect())) live.push_back(hz);
    drawHazards(c, beat, false, live);
    for (auto& p : pickups) {
        Color cl = p.type == Power::SHIELD ? cyan : p.type == Power::SLOWMO ? col::rgb(180, 140, 255) : p.type == Power::MAGNET ? yellow : green;
        stroke.color = cl; stroke.strokeWidth = 3; c.drawCircle(X(p.x), Y(p.y), s * 0.035f, stroke);
    }
    c.restore();
    wtexts.clear();
}

void Renderer::character(Gfx& c, Cast who, float x, float y0, float r, double beat, float lookX) {
    float t = float(beat);
    float f = float(beat - std::floor(beat)), pulse = (1 - f) * (1 - f);
    float y = y0 + std::sin(t * float(PI) / 2 + x * 0.01f) * r * 0.12f;
    switch (who) {
    case Cast::SHARD: {
        glow.color = alpha(skin.color, 0.2f + pulse * 0.15f); c.drawCircle(x, y, r * 2.4f, glow);
        stroke.color = alpha(cyan, 0.85f); stroke.strokeWidth = r * 0.3f;
        RectF ar(x - r * 2.1f, y - r * 2.1f, x + r * 2.1f, y + r * 2.1f);
        for (int i = 0; i < 4; i++) c.drawArc(ar, -90 + i * 90 + 8 + t * 20, 74, stroke);
        drawShape(c, x, y, r, skin.color, skin.shape, t * 0.3f);
        break;
    }
    case Cast::PRISM: {
        for (int k = 0; k < 3; k++) {
            float rr = r * (1.4f + k * 0.55f);
            float a0 = t * 0.15f * (k % 2 == 0 ? 1 : -1) + k * 0.4f;
            path.reset();
            for (int i = 0; i < 3; i++) {
                float a = a0 + i * 2 * float(PI) / 3 - float(PI) / 2;
                if (i == 0) path.moveTo(x + std::cos(a) * rr, y + std::sin(a) * rr); else path.lineTo(x + std::cos(a) * rr, y + std::sin(a) * rr);
            }
            path.close();
            stroke.color = alpha(k == 1 ? pink : cyan, 0.25f + pulse * 0.25f - k * 0.05f); stroke.strokeWidth = r * 0.08f;
            c.drawPath(path, stroke);
        }
        glow.color = alpha(col::WHITE, 0.12f + pulse * 0.1f); c.drawCircle(x, y, r * 1.2f, glow);
        break;
    }
    case Cast::BUTCHER: {
        Color cl = col::rgb(255, 46, 74);
        glow.color = alpha(cl, 0.22f); c.drawCircle(x, y, r * 2, glow);
        spiky(c, x, y, r, 7, t * 0.4f, cl);
        eye(c, x, y, r, lookX);
        stroke.color = cl; stroke.strokeWidth = r * 0.14f;
        float sp = t * float(PI) * 0.5f;
        for (int k = 0; k < 2; k++) {
            float a = sp + k * float(PI) / 2;
            c.drawLine(x + r * 1.9f - std::cos(a) * r * 0.6f, y - r * 1.3f - std::sin(a) * r * 0.6f, x + r * 1.9f + std::cos(a) * r * 0.6f, y - r * 1.3f + std::sin(a) * r * 0.6f, stroke);
        }
        break;
    }
    case Cast::QUEEN: {
        Color cl = col::rgb(255, 194, 58);
        glow.color = alpha(cl, 0.22f); c.drawCircle(x, y, r * 2, glow);
        spiky(c, x, y, r, 10, -t * 0.3f, cl);
        eye(c, x, y, r, lookX);
        float cy = y - r * 1.5f;
        path.reset();
        path.moveTo(x - r * 0.7f, cy); path.lineTo(x - r * 0.7f, cy - r * 0.6f); path.lineTo(x - r * 0.3f, cy - r * 0.25f);
        path.lineTo(x, cy - r * 0.75f); path.lineTo(x + r * 0.3f, cy - r * 0.25f); path.lineTo(x + r * 0.7f, cy - r * 0.6f); path.lineTo(x + r * 0.7f, cy); path.close();
        fill.color = col::WHITE; c.drawPath(path, fill);
        break;
    }
    case Cast::SWARM:
        for (int i = 0; i < 7; i++) {
            float a = t * 0.9f + i * 0.9f, rr = r * (0.9f + (i % 3) * 0.45f);
            float bx = x + std::cos(a) * rr, by = y + std::sin(a * 1.3f) * rr * 0.7f;
            glow.color = alpha(pink, 0.25f); c.drawCircle(bx, by, r * 0.35f, glow);
            fill.color = pink; c.drawCircle(bx, by, r * 0.2f, fill);
        }
        break;
    case Cast::DERAGADE: {
        Color cl = col::rgb(224, 64, 255);
        glow.color = alpha(cl, 0.25f + pulse * 0.1f); c.drawCircle(x, y, r * 2.2f, glow);
        float j = int(t * 4) % 4 == 0 ? r * 0.18f : r * 0.05f;
        spiky(c, x - j, y, r * 1.1f, 12, t * 0.6f, alpha(cyan, 0.5f));
        spiky(c, x + j, y, r * 1.1f, 12, t * 0.6f, alpha(pink, 0.5f));
        spiky(c, x, y, r * 1.1f, 12, t * 0.6f, cl);
        eye(c, x, y, r * 1.1f, lookX);
        break;
    }
    }
}

void Renderer::spiky(Gfx& c, float x, float y, float r, int spikes, float rot, Color cl) {
    path.reset();
    for (int k = 0; k < spikes * 2; k++) {
        float a = rot + k * float(PI) / spikes, rr = k % 2 == 0 ? r * 1.25f : r * 0.8f;
        float px = x + std::cos(a) * rr, py = y + std::sin(a) * rr;
        if (k == 0) path.moveTo(px, py); else path.lineTo(px, py);
    }
    path.close();
    fill.color = cl; c.drawPath(path, fill);
}

void Renderer::eye(Gfx& c, float x, float y, float r, float look) {
    fill.color = col::rgb(15, 10, 20); c.drawCircle(x, y, r * 0.45f, fill);
    fill.color = col::WHITE; c.drawCircle(x + look * r * 0.18f, y, r * 0.17f, fill);
}

} // namespace drg
