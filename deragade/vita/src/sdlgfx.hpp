// Gfx on SDL2: everything becomes triangles through SDL_RenderGeometry, text via SDL2_ttf.
#pragma once
#include "gfx.hpp"
#include <SDL.h>
#include <SDL_ttf.h>
#include <list>
#include <map>
#include <unordered_map>

namespace drg {

class SdlGfx : public Gfx {
public:
    SdlGfx(SDL_Renderer* r, const std::string& fontPath);
    ~SdlGfx() override;
    void end() { submit(); }
    void begin(float w, float h) { submit(); w_ = w; h_ = h; stack_.clear(); m_ = Mat(); clip_ = {false, 0, 0, 0, 0}; SDL_RenderSetClipRect(r_, nullptr); }
    float width() const override { return w_; }
    float height() const override { return h_; }
    void clear(Color c) override;
    void drawRect(float l, float t, float r, float b, const Paint& p) override;
    void drawRoundRect(const RectF& r, float rx, float ry, const Paint& p) override;
    void drawCircle(float x, float y, float r, const Paint& p) override;
    void drawLine(float x0, float y0, float x1, float y1, const Paint& p) override;
    void drawArc(const RectF& r, float startDeg, float sweepDeg, const Paint& p) override;
    void drawPath(Path& path, const Paint& p) override;
    void drawText(const std::string& s, float x, float y, const Paint& p) override;
    float measureText(const std::string& s, const Paint& p) override;
    void darkness(float x, float y, float r, float alpha) override;
    void save() override;
    void restore() override;
    void translate(float dx, float dy) override;
    void rotate(float deg, float px, float py) override;
    void scale(float sx, float sy, float px, float py) override;
    void clipRect(float l, float t, float r, float b) override;

private:
    struct Mat {
        float a = 1, b = 0, c = 0, d = 1, e = 0, f = 0; // x' = a x + c y + e ; y' = b x + d y + f
        Mat mul(const Mat& o) const { return {a * o.a + c * o.b, b * o.a + d * o.b, a * o.c + c * o.d, b * o.c + d * o.d, a * o.e + c * o.f + e, b * o.e + d * o.f + f}; }
        void apply(float x, float y, float& ox, float& oy) const { ox = a * x + c * y + e; oy = b * x + d * y + f; }
        float scaleLen() const { return std::sqrt(std::fabs(a * d - b * c)); }
    };
    struct Clip { bool on; float l, t, r, b; };
    SDL_Renderer* r_;
    float w_ = 1, h_ = 1;
    Mat m_;
    Clip clip_{false, 0, 0, 0, 0};
    std::vector<std::pair<Mat, Clip>> stack_;
    std::vector<SDL_Vertex> verts_;
    std::vector<int> idx_;
    std::string fontPath_;
    std::map<int, TTF_Font*> fonts_;
    struct TextTex { SDL_Texture* tex; int w, h; std::list<std::string>::iterator lru; };
    std::unordered_map<std::string, TextTex> texts_;
    std::list<std::string> lru_;

    TTF_Font* font(int px);
    void flush(const Paint& p);
    void submit();
    bool batchAdd_ = false;
    int markV_ = 0, markI_ = 0;
    void flushBlend(bool additive);
    SDL_Color sc(Color c) const;
    void vert(float x, float y, SDL_Color c);
    void tri(int a, int b, int c) { idx_.push_back(a); idx_.push_back(b); idx_.push_back(c); }
    void fillPoly(const std::vector<float>& pts, Color c);
    void strokePoly(const std::vector<float>& pts, bool closed, float width, Color c, bool roundCap);
    void thickLine(float x0, float y0, float x1, float y1, float w, SDL_Color c);
    void applyClip();
    int segs(float r) const;
};

} // namespace drg
