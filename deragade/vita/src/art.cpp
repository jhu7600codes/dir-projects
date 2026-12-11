// port of core/Art.kt
#include "art.hpp"
#include <cmath>
#include <map>

namespace drg {
namespace Art {

const Color ink = col::rgb(9, 8, 18), cyan = col::rgb(34, 229, 255), pink = col::rgb(255, 46, 110), yellow = col::rgb(255, 242, 122);
static Paint stroke = [] { Paint p(Paint::STROKE); p.roundCap = false; return p; }();
static Paint fill;
static Path path;

Color alpha(Color c, float a) { a = a < 0 ? 0 : a > 1 ? 1 : a; return col::argb(int(a * 255), col::red(c), col::green(c), col::blue(c)); }

static const std::map<char, std::vector<std::vector<float>>>& glyphs() {
    static std::map<char, std::vector<std::vector<float>>> g = {
        {'D', {{0, 0, 0.42f, 0, 0.7f, 0.28f, 0.7f, 0.72f, 0.42f, 1, 0, 1, 0, -0.08f}}},
        {'E', {{0.7f, 0, 0, 0, 0, 1, 0.7f, 1}, {0, 0.5f, 0.48f, 0.5f}}},
        {'R', {{0, 1.08f, 0, 0, 0.52f, 0, 0.7f, 0.18f, 0.7f, 0.36f, 0.52f, 0.52f, 0, 0.52f}, {0.34f, 0.52f, 0.7f, 1.04f}}},
        {'A', {{0, 1.08f, 0, 0.32f, 0.32f, 0, 0.38f, 0, 0.7f, 0.32f, 0.7f, 1.08f}, {0, 0.62f, 0.7f, 0.62f}}},
        {'G', {{0.7f, 0.2f, 0.5f, 0, 0, 0, 0, 1, 0.7f, 1, 0.7f, 0.54f, 0.32f, 0.54f}}},
    };
    return g;
}

static void word(Gfx& g, const std::string& text, float x0, float y0, float h, Color color, float weight) {
    stroke.color = color; stroke.strokeWidth = h * weight;
    float x = x0;
    for (char ch : text) {
        auto it = glyphs().find(ch);
        if (it != glyphs().end())
            for (auto& line : it->second)
                for (size_t i = 0; i + 3 < line.size(); i += 2)
                    g.drawLine(x + line[i] * h, y0 + line[i + 1] * h, x + line[i + 2] * h, y0 + line[i + 3] * h, stroke);
        x += h * 0.96f;
    }
}

float wordWidth(const std::string& text, float h) { return text.size() * h * 0.96f - h * 0.26f; }

static float hash(int n) {
    uint32_t x = uint32_t(n) * 374761393u + 668265263u;
    x = (x ^ (x >> 13)) * 1274126177u;
    return ((x ^ (x >> 16)) & 0xffff) / 65535.0f;
}

void logo(Gfx& g, float cx, float cy, float h, double beat) {
    std::string text = "DERAGADE";
    float w = wordWidth(text, h), x0 = cx - w / 2, y0 = cy - h / 2;
    float frac = float(beat - std::floor(beat)), kick = (1 - frac) * (1 - frac);
    float split = h * (0.03f + 0.07f * kick), weight = 0.17f;
    word(g, text, x0 - split, y0, h, alpha(cyan, 0.75f), weight);
    word(g, text, x0 + split, y0 + split * 0.3f, h, alpha(pink, 0.75f), weight);
    word(g, text, x0, y0, h, col::WHITE, weight);
    int seed = int(std::floor(beat * 2));
    for (int k = 0; k < 2; k++) {
        if (hash(seed * 7 + k) < 0.45f) continue;
        float bandY = y0 + h * (0.1f + hash(seed * 13 + k) * 0.8f), bandH = h * (0.06f + hash(seed * 17 + k) * 0.08f);
        float shift = (hash(seed * 23 + k) - 0.5f) * h * 0.5f;
        g.save();
        g.clipRect(x0 - h, bandY, x0 + w + h, bandY + bandH);
        fill.color = ink; g.drawRect(x0 - h, bandY, x0 + w + h, bandY + bandH, fill);
        word(g, text, x0 + shift, y0, h, k == 0 ? cyan : col::WHITE, weight);
        g.restore();
    }
    float ax = x0 + h * 0.96f * 3 + h * 0.35f, ay = y0 + h * 0.62f;
    shard(g, ax, ay, h * 0.2f, yellow, float(beat * 0.25));
}

void shard(Gfx& g, float x, float y, float r, Color color, float tilt, bool glow) {
    g.save();
    g.rotate(tilt * 20, x, y);
    path.reset();
    path.moveTo(x, y - r * 1.4f); path.lineTo(x + r, y); path.lineTo(x, y + r * 1.4f); path.lineTo(x - r, y); path.close();
    if (glow) { fill.color = alpha(color, 0.25f); g.drawCircle(x, y, r * 1.9f, fill); }
    fill.color = color; g.drawPath(path, fill);
    path.reset();
    path.moveTo(x, y - r * 1.4f); path.lineTo(x + r, y); path.lineTo(x, y); path.close();
    fill.color = alpha(col::WHITE, 0.45f); g.drawPath(path, fill);
    g.restore();
}

void appIcon(Gfx& g, float size) {
    RectF r(size * 0.04f, size * 0.04f, size * 0.96f, size * 0.96f);
    fill.color = ink; g.drawRoundRect(r, size * 0.2f, size * 0.2f, fill);
    stroke.strokeWidth = size * 0.012f; stroke.color = alpha(cyan, 0.25f);
    for (int k = 1; k <= 3; k++) { float x = r.left + r.width() * k / 4; g.drawLine(x, r.top + size * 0.1f, x, r.bottom - size * 0.1f, stroke); }
    fill.color = pink;
    g.drawRect(r.left + r.width() * 0.5f + size * 0.02f, r.top + size * 0.12f, r.left + r.width() * 0.75f - size * 0.02f, r.top + size * 0.34f, fill);
    float cx = size * 0.5f, cy = size * 0.6f, sr = size * 0.17f;
    shard(g, cx - size * 0.035f, cy, sr, alpha(cyan, 0.9f), 0, false);
    shard(g, cx + size * 0.035f, cy, sr, alpha(pink, 0.9f), 0, false);
    shard(g, cx, cy, sr, yellow, 0, false);
}

void icon(Gfx& g, Icon which, float x, float y, float s, Color color) {
    stroke.color = color; stroke.strokeWidth = s * 0.11f; stroke.roundCap = true;
    fill.color = color;
    float h = s / 2;
    auto l = [&](float ax, float ay, float bx, float by) { g.drawLine(x + ax * h, y + ay * h, x + bx * h, y + by * h, stroke); };
    auto poly = [&](std::initializer_list<float> pts, bool filled = true) {
        std::vector<float> p(pts);
        path.reset(); path.moveTo(x + p[0] * h, y + p[1] * h);
        for (size_t i = 2; i < p.size(); i += 2) path.lineTo(x + p[i] * h, y + p[i + 1] * h);
        path.close();
        g.drawPath(path, filled ? fill : stroke);
    };
    switch (which) {
    case Icon::PLAY: poly({-0.55f, -0.75f, 0.8f, 0, -0.55f, 0.75f}); break;
    case Icon::LEVELS: for (int k = 0; k < 3; k++) { float yy = -0.6f + k * 0.6f; l(-0.8f, yy, -0.5f, yy); l(-0.2f, yy, 0.8f, yy); } break;
    case Icon::DAILY: g.drawCircle(x, y, h * 0.8f, stroke); l(0, 0, 0, -0.55f); l(0, 0, 0.4f, 0.25f); break;
    case Icon::CREATE: l(-0.7f, 0.7f, 0.5f, -0.5f); poly({0.45f, -0.75f, 0.75f, -0.45f, 0.55f, -0.25f, 0.25f, -0.55f}); l(-0.8f, 0.8f, -0.4f, 0.8f); break;
    case Icon::ONLINE: g.drawCircle(x, y, h * 0.8f, stroke); l(-0.8f, 0, 0.8f, 0); g.drawArc(RectF(x - h * 0.4f, y - h * 0.8f, x + h * 0.4f, y + h * 0.8f), 0, 360, stroke); break;
    case Icon::AWARDS: poly({-0.55f, -0.75f, 0.55f, -0.75f, 0.4f, 0.05f, -0.4f, 0.05f}); l(0, 0.05f, 0, 0.5f); l(-0.4f, 0.75f, 0.4f, 0.75f); break;
    case Icon::SKINS: poly({0, -0.85f, 0.6f, 0, 0, 0.85f, -0.6f, 0}); break;
    case Icon::SETTINGS:
        g.drawCircle(x, y, h * 0.35f, stroke);
        for (int k = 0; k < 6; k++) { float a = k * float(M_PI) / 3; l(std::cos(a) * 0.55f, std::sin(a) * 0.55f, std::cos(a) * 0.85f, std::sin(a) * 0.85f); }
        break;
    case Icon::TUTORIAL: g.drawCircle(x, y, h * 0.8f, stroke); l(0, 0.1f, 0, 0.15f); l(0, -0.45f, 0, -0.4f); break;
    case Icon::CHEATS: poly({-0.6f, -0.3f, 0.6f, -0.3f, 0.6f, 0.7f, -0.6f, 0.7f}, false); l(-0.35f, -0.3f, -0.35f, -0.6f); l(0.35f, -0.3f, 0.35f, -0.6f); l(-0.35f, -0.6f, 0.35f, -0.6f); break;
    case Icon::BACK: l(0.6f, 0, -0.6f, 0); l(-0.6f, 0, -0.15f, -0.45f); l(-0.6f, 0, -0.15f, 0.45f); break;
    case Icon::UNDO: l(-0.6f, -0.2f, 0.3f, -0.2f); l(0.3f, -0.2f, 0.6f, 0.1f); l(0.6f, 0.1f, 0.3f, 0.5f); l(-0.6f, -0.2f, -0.3f, -0.5f); l(-0.6f, -0.2f, -0.3f, 0.1f); break;
    case Icon::REDO: l(0.6f, -0.2f, -0.3f, -0.2f); l(-0.3f, -0.2f, -0.6f, 0.1f); l(-0.6f, 0.1f, -0.3f, 0.5f); l(0.6f, -0.2f, 0.3f, -0.5f); l(0.6f, -0.2f, 0.3f, 0.1f); break;
    case Icon::TRASH: l(-0.6f, -0.5f, 0.6f, -0.5f); poly({-0.45f, -0.4f, 0.45f, -0.4f, 0.35f, 0.75f, -0.35f, 0.75f}, false); l(-0.2f, -0.7f, 0.2f, -0.7f); break;
    case Icon::COPY: poly({-0.6f, -0.3f, 0.3f, -0.3f, 0.3f, 0.7f, -0.6f, 0.7f}, false); l(-0.3f, -0.6f, 0.6f, -0.6f); l(0.6f, -0.6f, 0.6f, 0.4f); break;
    case Icon::PASTE: poly({-0.55f, -0.5f, 0.55f, -0.5f, 0.55f, 0.75f, -0.55f, 0.75f}, false); l(-0.25f, -0.7f, 0.25f, -0.7f); break;
    case Icon::CHECK: l(-0.65f, 0, -0.2f, 0.5f); l(-0.2f, 0.5f, 0.7f, -0.55f); break;
    case Icon::UPLOAD: l(0, 0.5f, 0, -0.6f); l(0, -0.6f, -0.45f, -0.15f); l(0, -0.6f, 0.45f, -0.15f); l(-0.7f, 0.8f, 0.7f, 0.8f); break;
    case Icon::HEART: poly({0, 0.75f, -0.8f, -0.1f, -0.55f, -0.65f, 0, -0.35f, 0.55f, -0.65f, 0.8f, -0.1f}); break;
    case Icon::SEARCH: g.drawCircle(x - h * 0.15f, y - h * 0.15f, h * 0.5f, stroke); l(0.2f, 0.2f, 0.75f, 0.75f); break;
    case Icon::LOCK: poly({-0.55f, -0.1f, 0.55f, -0.1f, 0.55f, 0.75f, -0.55f, 0.75f}); g.drawArc(RectF(x - h * 0.35f, y - h * 0.7f, x + h * 0.35f, y + h * 0.1f), 180, 180, stroke); break;
    case Icon::STORY:
        poly({-0.85f, -0.55f, -0.06f, -0.4f, -0.06f, 0.7f, -0.85f, 0.55f}, false);
        poly({0.85f, -0.55f, 0.06f, -0.4f, 0.06f, 0.7f, 0.85f, 0.55f}, false);
        break;
    case Icon::BOSS: poly({-0.7f, 0.3f, -0.7f, -0.5f, -0.35f, -0.15f, 0, -0.7f, 0.35f, -0.15f, 0.7f, -0.5f, 0.7f, 0.3f}); break;
    }
    stroke.roundCap = false;
}

void shardButton(Gfx& g, const RectF& r, Color color, float glowAmt, bool enabled) {
    float slant = r.height() * 0.28f;
    path.reset();
    path.moveTo(r.left + slant, r.top); path.lineTo(r.right, r.top); path.lineTo(r.right - slant, r.bottom);
    path.lineTo(r.left + slant * 0.25f, r.bottom); path.lineTo(r.left, r.bottom - slant * 0.75f); path.close();
    fill.color = alpha(color, enabled ? 0.10f + glowAmt * 0.08f : 0.03f); g.drawPath(path, fill);
    stroke.color = alpha(color, enabled ? 0.75f + glowAmt * 0.25f : 0.18f); stroke.strokeWidth = 3;
    g.drawPath(path, stroke);
    if (enabled) { stroke.strokeWidth = 5; stroke.color = color; g.drawLine(r.left + slant, r.top, r.left + slant + r.width() * 0.25f, r.top, stroke); }
}

} // namespace Art
} // namespace drg
