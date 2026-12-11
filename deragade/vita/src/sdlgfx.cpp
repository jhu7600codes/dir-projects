#include "sdlgfx.hpp"
#include <algorithm>
#include <cmath>

namespace drg {

static const float PIf = 3.14159265f;

SdlGfx::SdlGfx(SDL_Renderer* r, const std::string& fontPath) : r_(r), fontPath_(fontPath) {}

SdlGfx::~SdlGfx() {
    for (auto& kv : texts_) SDL_DestroyTexture(kv.second.tex);
    for (auto& kv : fonts_) if (kv.second) TTF_CloseFont(kv.second);
}

SDL_Color SdlGfx::sc(Color c) const { return SDL_Color{Uint8(col::red(c)), Uint8(col::green(c)), Uint8(col::blue(c)), Uint8(col::alpha(c))}; }

void SdlGfx::vert(float x, float y, SDL_Color c) {
    SDL_Vertex v;
    m_.apply(x, y, v.position.x, v.position.y);
    v.color = c; v.tex_coord = {0, 0};
    verts_.push_back(v);
}

void SdlGfx::flushBlend(bool additive) {
    if (idx_.empty()) { verts_.clear(); return; }
    SDL_SetRenderDrawBlendMode(r_, additive ? SDL_BLENDMODE_ADD : SDL_BLENDMODE_BLEND);
    SDL_RenderGeometry(r_, nullptr, verts_.data(), int(verts_.size()), idx_.data(), int(idx_.size()));
    verts_.clear(); idx_.clear();
}
// shapes pile up into one batch per blend mode; the gpu only gets a draw call when the mode changes,
// before text / clears / clip changes, and at the end of the frame (one call per shape was the vita lag)
void SdlGfx::flush(const Paint& p) {
    if (p.additive != batchAdd_ && markI_ > 0) {
        // submit what came before this shape in the old mode, keep this shape for the new one
        SDL_SetRenderDrawBlendMode(r_, batchAdd_ ? SDL_BLENDMODE_ADD : SDL_BLENDMODE_BLEND);
        SDL_RenderGeometry(r_, nullptr, verts_.data(), markV_, idx_.data(), markI_);
        verts_.erase(verts_.begin(), verts_.begin() + markV_);
        idx_.erase(idx_.begin(), idx_.begin() + markI_);
        for (int& i : idx_) i -= markV_;
    }
    batchAdd_ = p.additive;
    markV_ = int(verts_.size()); markI_ = int(idx_.size());
}
void SdlGfx::submit() {
    if (idx_.empty()) verts_.clear();
    else flushBlend(batchAdd_);
    markV_ = markI_ = 0;
}

#ifdef __vita__
int SdlGfx::segs(float r) const { return std::max(8, std::min(28, int(r * m_.scaleLen() * 0.3f) + 8)); }
#else
int SdlGfx::segs(float r) const { return std::max(10, std::min(64, int(r * m_.scaleLen() * 0.6f) + 10)); }
#endif

void SdlGfx::clear(Color c) {
    submit();
    // like a canvas: only the current clip area gets cleared (the editor preview clears inside its box)
    SDL_SetRenderDrawColor(r_, Uint8(col::red(c)), Uint8(col::green(c)), Uint8(col::blue(c)), 255);
    SDL_SetRenderDrawBlendMode(r_, SDL_BLENDMODE_NONE);
    if (clip_.on) {
        SDL_FRect rc{clip_.l, clip_.t, clip_.r - clip_.l, clip_.b - clip_.t};
        SDL_RenderFillRectF(r_, &rc);
    } else SDL_RenderClear(r_);
}

// ---------------------------------------------------------------- primitives

void SdlGfx::fillPoly(const std::vector<float>& pts, Color c) {
    int n = int(pts.size() / 2);
    if (n < 3) return;
    SDL_Color k = sc(c);
    int base = int(verts_.size());
    for (int i = 0; i < n; i++) vert(pts[i * 2], pts[i * 2 + 1], k);
    // ear clipping, works for the simple concave shapes we draw (stars, slanted buttons)
    std::vector<int> v(n);
    for (int i = 0; i < n; i++) v[i] = i;
    double area = 0;
    for (int i = 0; i < n; i++) { int j = (i + 1) % n; area += pts[i * 2] * pts[j * 2 + 1] - pts[j * 2] * pts[i * 2 + 1]; }
    double sign = area > 0 ? 1 : -1;
    auto X = [&](int i) { return pts[i * 2]; };
    auto Y = [&](int i) { return pts[i * 2 + 1]; };
    int guard = 0;
    while (v.size() > 3 && guard++ < 1000) {
        bool cut = false;
        for (size_t i = 0; i < v.size(); i++) {
            int a = v[(i + v.size() - 1) % v.size()], b = v[i], cc = v[(i + 1) % v.size()];
            double cr = (X(b) - X(a)) * (Y(cc) - Y(a)) - (Y(b) - Y(a)) * (X(cc) - X(a));
            if (cr * sign <= 0) continue;
            bool inside = false;
            for (int q : v) {
                if (q == a || q == b || q == cc) continue;
                double d1 = (X(b) - X(a)) * (Y(q) - Y(a)) - (Y(b) - Y(a)) * (X(q) - X(a));
                double d2 = (X(cc) - X(b)) * (Y(q) - Y(b)) - (Y(cc) - Y(b)) * (X(q) - X(b));
                double d3 = (X(a) - X(cc)) * (Y(q) - Y(cc)) - (Y(a) - Y(cc)) * (X(q) - X(cc));
                if (d1 * sign >= 0 && d2 * sign >= 0 && d3 * sign >= 0) { inside = true; break; }
            }
            if (inside) continue;
            tri(base + a, base + b, base + cc);
            v.erase(v.begin() + i);
            cut = true;
            break;
        }
        if (!cut) break;
    }
    if (v.size() >= 3) for (size_t i = 1; i + 1 < v.size(); i++) tri(base + v[0], base + v[i], base + v[i + 1]);
}

void SdlGfx::thickLine(float x0, float y0, float x1, float y1, float w, SDL_Color c) {
    float dx = x1 - x0, dy = y1 - y0, len = std::sqrt(dx * dx + dy * dy);
    if (len < 1e-4f) return;
    float nx = -dy / len * w / 2, ny = dx / len * w / 2;
    int b = int(verts_.size());
    vert(x0 + nx, y0 + ny, c); vert(x1 + nx, y1 + ny, c); vert(x1 - nx, y1 - ny, c); vert(x0 - nx, y0 - ny, c);
    tri(b, b + 1, b + 2); tri(b, b + 2, b + 3);
}

void SdlGfx::strokePoly(const std::vector<float>& pts, bool closed, float width, Color c, bool roundCap) {
    int n = int(pts.size() / 2);
    SDL_Color k = sc(c);
    for (int i = 0; i + 1 < n; i++) thickLine(pts[i * 2], pts[i * 2 + 1], pts[i * 2 + 2], pts[i * 2 + 3], width, k);
    if (closed && n > 2) thickLine(pts[n * 2 - 2], pts[n * 2 - 1], pts[0], pts[1], width, k);
    // small joint discs keep corners from cracking
    if (width > 2.5f) {
        float r = width / 2;
        int sg = std::max(6, segs(r) / 2);
        for (int i = 0; i < n; i++) {
            if (!closed && !roundCap && (i == 0 || i == n - 1)) continue;
            int b = int(verts_.size());
            vert(pts[i * 2], pts[i * 2 + 1], k);
            for (int s = 0; s <= sg; s++) { float a = s * 2 * PIf / sg; vert(pts[i * 2] + std::cos(a) * r, pts[i * 2 + 1] + std::sin(a) * r, k); }
            for (int s = 0; s < sg; s++) tri(b, b + 1 + s, b + 2 + s);
        }
    }
}

void SdlGfx::drawRect(float l, float t, float r, float b, const Paint& p) {
    if (p.style == Paint::FILL) fillPoly({l, t, r, t, r, b, l, b}, p.color);
    else strokePoly({l, t, r, t, r, b, l, b}, true, p.strokeWidth, p.color, false);
    flush(p);
}

void SdlGfx::drawRoundRect(const RectF& rc, float rx, float ry, const Paint& p) {
    float r = std::min({rx, rc.width() / 2, rc.height() / 2});
    std::vector<float> pts;
    int sg = 6;
    float cx[4] = {rc.right - r, rc.right - r, rc.left + r, rc.left + r}, cy[4] = {rc.top + r, rc.bottom - r, rc.bottom - r, rc.top + r};
    float start[4] = {-PIf / 2, 0, PIf / 2, PIf};
    for (int k = 0; k < 4; k++)
        for (int s = 0; s <= sg; s++) { float a = start[k] + s * (PIf / 2) / sg; pts.push_back(cx[k] + std::cos(a) * r); pts.push_back(cy[k] + std::sin(a) * r); }
    if (p.style == Paint::FILL) fillPoly(pts, p.color); else strokePoly(pts, true, p.strokeWidth, p.color, false);
    flush(p);
}

void SdlGfx::drawCircle(float x, float y, float r, const Paint& p) {
    if (r <= 0) return;
    int sg = segs(r);
    SDL_Color k = sc(p.color);
    if (p.style == Paint::FILL) {
        int b = int(verts_.size());
        vert(x, y, k);
        for (int s = 0; s <= sg; s++) { float a = s * 2 * PIf / sg; vert(x + std::cos(a) * r, y + std::sin(a) * r, k); }
        for (int s = 0; s < sg; s++) tri(b, b + 1 + s, b + 2 + s);
    } else {
        float ri = r - p.strokeWidth / 2, ro = r + p.strokeWidth / 2;
        int b = int(verts_.size());
        for (int s = 0; s <= sg; s++) {
            float a = s * 2 * PIf / sg, c = std::cos(a), sn = std::sin(a);
            vert(x + c * std::max(0.0f, ri), y + sn * std::max(0.0f, ri), k); vert(x + c * ro, y + sn * ro, k);
        }
        for (int s = 0; s < sg; s++) { int i = b + s * 2; tri(i, i + 1, i + 3); tri(i, i + 3, i + 2); }
    }
    flush(p);
}

void SdlGfx::drawLine(float x0, float y0, float x1, float y1, const Paint& p) {
    SDL_Color k = sc(p.color);
    thickLine(x0, y0, x1, y1, std::max(1.0f, p.strokeWidth), k);
    if (p.roundCap && p.strokeWidth > 3) {
        float r = p.strokeWidth / 2;
        int sg = std::max(6, segs(r) / 2);
        for (int e = 0; e < 2; e++) {
            float cx = e ? x1 : x0, cy = e ? y1 : y0;
            int b = int(verts_.size());
            vert(cx, cy, k);
            for (int s = 0; s <= sg; s++) { float a = s * 2 * PIf / sg; vert(cx + std::cos(a) * r, cy + std::sin(a) * r, k); }
            for (int s = 0; s < sg; s++) tri(b, b + 1 + s, b + 2 + s);
        }
    }
    flush(p);
}

void SdlGfx::drawArc(const RectF& rc, float startDeg, float sweepDeg, const Paint& p) {
    float cx = rc.centerX(), cy = rc.centerY(), rx = rc.width() / 2, ry = rc.height() / 2;
    int sg = std::max(4, int(segs(std::max(rx, ry)) * std::fabs(sweepDeg) / 360.0f) + 2);
    std::vector<float> pts;
    for (int s = 0; s <= sg; s++) {
        float a = (startDeg + sweepDeg * s / sg) * PIf / 180;
        pts.push_back(cx + std::cos(a) * rx); pts.push_back(cy + std::sin(a) * ry);
    }
    if (p.style == Paint::FILL) { pts.push_back(cx); pts.push_back(cy); fillPoly(pts, p.color); }
    else strokePoly(pts, false, p.strokeWidth, p.color, p.roundCap);
    flush(p);
}

void SdlGfx::drawPath(Path& path, const Paint& p) {
    for (auto& c : path.all()) {
        if (p.style == Paint::FILL) fillPoly(c, p.color); else strokePoly(c, true, p.strokeWidth, p.color, false);
    }
    for (auto& c : path.circles) { flush(p); drawCircle(c[0], c[1], c[2], p); }
    flush(p);
}

// ---------------------------------------------------------------- text

TTF_Font* SdlGfx::font(int px) {
    auto it = fonts_.find(px);
    if (it != fonts_.end()) return it->second;
    TTF_Font* f = TTF_OpenFont(fontPath_.c_str(), px);
    fonts_[px] = f;
    return f;
}

void SdlGfx::drawText(const std::string& s, float x, float y, const Paint& p) {
    if (s.empty()) return;
    float scale = m_.scaleLen();
    int px = std::max(4, int(std::lround(p.textSize * scale)));
    TTF_Font* f = font(px);
    if (!f) return;
    std::string key = std::to_string(px) + "|" + s;
    auto it = texts_.find(key);
    if (it == texts_.end()) {
        SDL_Surface* surf = TTF_RenderUTF8_Blended(f, s.c_str(), SDL_Color{255, 255, 255, 255});
        if (!surf) return;
        SDL_Texture* t = SDL_CreateTextureFromSurface(r_, surf);
        int tw = surf->w, th = surf->h;
        SDL_FreeSurface(surf);
        if (!t) return;
        SDL_SetTextureBlendMode(t, SDL_BLENDMODE_BLEND);
        lru_.push_front(key);
        it = texts_.emplace(key, TextTex{t, tw, th, lru_.begin()}).first;
        // keep the cache bounded: drop least recently used strings
        while (texts_.size() > 400) {
            auto& old = lru_.back();
            auto o = texts_.find(old);
            if (o != texts_.end()) { SDL_DestroyTexture(o->second.tex); texts_.erase(o); }
            lru_.pop_back();
        }
    } else {
        lru_.splice(lru_.begin(), lru_, it->second.lru);
    }
    TextTex& tt = it->second;
    float w = tt.w / scale, h = tt.h / scale;
    float ax = p.textAlign == Align::LEFT ? 0 : p.textAlign == Align::CENTER ? -w / 2 : -w;
    // ttf's box starts at the line top; android draws from the baseline
    float asc = TTF_FontAscent(f) / scale;
    float ox, oy;
    m_.apply(x + ax, y - asc, ox, oy);
    SDL_FRect dst{ox, oy, tt.w * (scale > 0 ? 1.0f : 1.0f), float(tt.h)};
    SDL_SetTextureColorMod(tt.tex, Uint8(col::red(p.color)), Uint8(col::green(p.color)), Uint8(col::blue(p.color)));
    SDL_SetTextureAlphaMod(tt.tex, Uint8(col::alpha(p.color)));
    submit();
    SDL_RenderCopyF(r_, tt.tex, nullptr, &dst);
    (void)h;
}

float SdlGfx::measureText(const std::string& s, const Paint& p) {
    if (s.empty()) return 0;
    int px = std::max(4, int(std::lround(p.textSize)));
    TTF_Font* f = font(px);
    if (!f) return s.size() * p.textSize * 0.55f;
    int w = 0, h = 0;
    TTF_SizeUTF8(f, s.c_str(), &w, &h);
    return float(w);
}

void SdlGfx::darkness(float x, float y, float r, float alpha) {
    SDL_Color clear{0, 0, 0, 0}, dark{0, 0, 0, Uint8(std::max(0.0f, std::min(1.0f, alpha)) * 255)};
    int sg = 48;
    int b = int(verts_.size());
    // inner disc clear, ramp 0.4r -> r, then out to a huge radius solid dark
    float radii[3] = {r * 0.4f, r, std::max(w_, h_) * 3};
    SDL_Color cols[3] = {clear, dark, dark};
    vert(x, y, clear);
    for (int ring = 0; ring < 3; ring++)
        for (int s = 0; s <= sg; s++) { float a = s * 2 * PIf / sg; vert(x + std::cos(a) * radii[ring], y + std::sin(a) * radii[ring], cols[ring]); }
    int r0 = b + 1;
    for (int s = 0; s < sg; s++) tri(b, r0 + s, r0 + s + 1);
    for (int ring = 0; ring < 2; ring++) {
        int a0 = b + 1 + ring * (sg + 1), a1 = a0 + sg + 1;
        for (int s = 0; s < sg; s++) { tri(a0 + s, a1 + s, a1 + s + 1); tri(a0 + s, a1 + s + 1, a0 + s + 1); }
    }
    Paint plain; flush(plain);
}

// ---------------------------------------------------------------- state

void SdlGfx::save() { stack_.emplace_back(m_, clip_); }
void SdlGfx::restore() {
    if (stack_.empty()) return;
    m_ = stack_.back().first; clip_ = stack_.back().second; stack_.pop_back();
    applyClip();
}
void SdlGfx::translate(float dx, float dy) { Mat t; t.e = dx; t.f = dy; m_ = m_.mul(t); }
void SdlGfx::rotate(float deg, float px, float py) {
    float a = deg * PIf / 180, c = std::cos(a), s = std::sin(a);
    translate(px, py);
    Mat rm; rm.a = c; rm.b = s; rm.c = -s; rm.d = c;
    m_ = m_.mul(rm);
    translate(-px, -py);
}
void SdlGfx::scale(float sx, float sy, float px, float py) {
    translate(px, py);
    Mat sm; sm.a = sx; sm.d = sy;
    m_ = m_.mul(sm);
    translate(-px, -py);
}
void SdlGfx::clipRect(float l, float t, float r, float b) {
    float x0, y0, x1, y1;
    m_.apply(l, t, x0, y0); m_.apply(r, b, x1, y1);
    Clip n{true, std::min(x0, x1), std::min(y0, y1), std::max(x0, x1), std::max(y0, y1)};
    if (clip_.on) { n.l = std::max(n.l, clip_.l); n.t = std::max(n.t, clip_.t); n.r = std::min(n.r, clip_.r); n.b = std::min(n.b, clip_.b); }
    clip_ = n;
    applyClip();
}
void SdlGfx::applyClip() {
    submit();
    if (!clip_.on) { SDL_RenderSetClipRect(r_, nullptr); return; }
    SDL_Rect rc{int(std::floor(clip_.l)), int(std::floor(clip_.t)), std::max(0, int(std::ceil(clip_.r - clip_.l))), std::max(0, int(std::ceil(clip_.b - clip_.t)))};
    if (rc.w == 0 || rc.h == 0) rc = {-10, -10, 1, 1};
    SDL_RenderSetClipRect(r_, &rc);
}

} // namespace drg
