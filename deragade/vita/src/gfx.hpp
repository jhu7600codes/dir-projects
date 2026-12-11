// the tiny drawing api the game draws through (same shape as core/gfx/Gfx.kt).
#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace drg {

using Color = uint32_t; // argb

namespace col {
constexpr Color BLACK = 0xFF000000u, WHITE = 0xFFFFFFFFu, TRANSPARENT = 0, RED = 0xFFFF0000u, CYAN = 0xFF00FFFFu,
                GRAY = 0xFF888888u, LTGRAY = 0xFFCCCCCCu;
inline int cl(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }
inline Color argb(int a, int r, int g, int b) { return (Color(cl(a)) << 24) | (Color(cl(r)) << 16) | (Color(cl(g)) << 8) | Color(cl(b)); }
inline Color rgb(int r, int g, int b) { return argb(255, r, g, b); }
inline int alpha(Color c) { return (c >> 24) & 0xff; }
inline int red(Color c) { return (c >> 16) & 0xff; }
inline int green(Color c) { return (c >> 8) & 0xff; }
inline int blue(Color c) { return c & 0xff; }
} // namespace col

enum class Align { LEFT, CENTER, RIGHT };
enum class Font { BODY, DISPLAY };

struct Paint {
    enum Style { FILL, STROKE } style = FILL;
    Color color = col::WHITE;
    float strokeWidth = 1;
    float textSize = 16;
    Align textAlign = Align::LEFT;
    Font font = Font::BODY;
    bool additive = false;
    bool roundCap = true;
    explicit Paint(Style s = FILL) : style(s) {}
    void setAlpha(int a) { color = (color & 0x00ffffffu) | (Color(col::cl(a)) << 24); }
};

struct RectF {
    float left = 0, top = 0, right = 0, bottom = 0;
    RectF() = default;
    RectF(float l, float t, float r, float b) : left(l), top(t), right(r), bottom(b) {}
    void set(float l, float t, float r, float b) { left = l; top = t; right = r; bottom = b; }
    float width() const { return right - left; }
    float height() const { return bottom - top; }
    float centerX() const { return (left + right) / 2; }
    float centerY() const { return (top + bottom) / 2; }
    bool contains(float x, float y) const { return x >= left && x < right && y >= top && y < bottom; }
};

/** polygons + circles, straight segments only */
struct Path {
    std::vector<std::vector<float>> contours;
    std::vector<std::vector<float>> circles;
    std::vector<float> cur;
    void reset() { contours.clear(); circles.clear(); cur.clear(); }
    void moveTo(float x, float y) { flush(); cur.push_back(x); cur.push_back(y); }
    void lineTo(float x, float y) { cur.push_back(x); cur.push_back(y); }
    void close() { flush(); }
    void addCircle(float x, float y, float r) { circles.push_back({x, y, r}); }
    void addRect(float l, float t, float r, float b) { flush(); cur = {l, t, r, t, r, b, l, b}; flush(); }
    const std::vector<std::vector<float>>& all() { flush(); return contours; }
private:
    void flush() { if (cur.size() >= 4) contours.push_back(cur); cur.clear(); }
};

class Gfx {
public:
    virtual ~Gfx() = default;
    virtual float width() const = 0;
    virtual float height() const = 0;
    virtual void clear(Color c) = 0;
    virtual void drawRect(float l, float t, float r, float b, const Paint& p) = 0;
    void drawRect(const RectF& r, const Paint& p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    virtual void drawRoundRect(const RectF& r, float rx, float ry, const Paint& p) = 0;
    virtual void drawCircle(float x, float y, float r, const Paint& p) = 0;
    virtual void drawLine(float x0, float y0, float x1, float y1, const Paint& p) = 0;
    virtual void drawArc(const RectF& r, float startDeg, float sweepDeg, const Paint& p) = 0;
    virtual void drawPath(Path& path, const Paint& p) = 0;
    virtual void drawText(const std::string& s, float x, float y, const Paint& p) = 0;
    virtual float measureText(const std::string& s, const Paint& p) = 0;
    virtual void darkness(float x, float y, float r, float alpha) = 0;
    virtual void save() = 0;
    virtual void restore() = 0;
    virtual void translate(float dx, float dy) = 0;
    virtual void rotate(float deg, float px, float py) = 0;
    virtual void scale(float sx, float sy, float px, float py) = 0;
    virtual void clipRect(float l, float t, float r, float b) = 0;
};

} // namespace drg
