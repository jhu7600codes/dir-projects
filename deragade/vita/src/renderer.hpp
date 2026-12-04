// port of core/Renderer.kt
#pragma once
#include "art.hpp"
#include "progress.hpp"
#include <deque>

namespace drg {

class Renderer {
public:
    explicit Renderer(Game& g);
    float w = 1, h = 1, s = 1;
    /** landscape screens run the arena turned 90 degrees: hazards that "fall" in the logic come from the right */
    bool rotated = false;
    float toScreenX(float wx, float wy) const { return rotated ? w - wy : wx; }
    float toScreenY(float wx, float wy) const { return rotated ? wx : wy; }
    Skin skin;
    Color bg = col::rgb(9, 8, 18), cyan = col::rgb(34, 229, 255), pink = col::rgb(255, 46, 110), yellow = col::rgb(255, 242, 122), green = col::rgb(124, 255, 90);
    void layout(int width, int height);
    void draw(Gfx& c, double dt, bool showGame, bool idleShard = true);
    void drawPreview(Gfx& c, double beat, const std::vector<HazardP>& hazards, const std::vector<Pickup>& pickups, Color accent, int bg);
    Color alpha(Color c, float a) const { return Art::alpha(c, a); }
    /** the cast, for the title screen and story scenes, in screen space. [r] is about the body radius */
    void character(Gfx& c, Cast who, float x, float y, float r, double beat, float lookX = 0);

private:
    void spiky(Gfx& c, float x, float y, float r, int spikes, float rot, Color col);
    void eye(Gfx& c, float x, float y, float r, float look);
    Game& g;
    Color orange = col::rgb(255, 159, 28), laserCol = col::rgb(255, 74, 216);
    Paint fill, glow, stroke{Paint::STROKE}, text;
    RectF rect;
    Path path;
    Rng rnd{1};
    struct Part { float x, y, vx, vy, life, max; Color color; float size = 4; bool shardPiece = false; float rot = 0; };
    std::vector<Part> parts;
    std::deque<std::pair<float, float>> trail;
    int lastSwaps = 0; float wipeT = 0; bool wasDead = false;
    float stars[60][3];

    /** arena size in pixels in world orientation (before the rotation) */
    float aw = 1, ah = 1;
    void worldBegin(Gfx& c) { c.save(); if (rotated) { c.translate(w, 0); c.rotate(90, 0, 0); } }
    // text inside the arena is drawn upright after the world pass, at the right screen spot
    struct WText { std::string s; float x, y, dx, dy, size; Color color; };
    std::vector<WText> wtexts;
    void wtext(const std::string& str, float x, float y, float dx, float dy, float size, Color color) { wtexts.push_back({str, x, y, dx, dy, size, color}); }
    void flushWorldText(Gfx& c);
    float X(double x) const { return float(x * s); }
    float Y(double y) const { return float(y * s); }
    void drawBackground(Gfx& c, double beat, float pulse, Color accent, int force);
    void drawMenuIdle(Gfx& c, double beat, float pulse, bool shard);
    void drawLanes(Gfx& c, double beat, float pulse, Color accent);
    void drawDark(Gfx& c, float pulse);
    void drawHazards(Gfx& c, double beat, bool afterDark, const std::vector<HazardP>& list);
    void zone(Gfx& c, float x0, float y0, float x1, float y1, bool warning, bool active, double beat, double start, double warn, Color col, bool vertical);
    void drawPickups(Gfx& c, double beat);
    void drawShape(Gfx& c, float x, float y, float r, Color color, Shape shape, float spin = 0);
    void bomb(Gfx& c, float x, float y, double beat);
    void drawDecoys(Gfx& c, double beat);
    void drawSwarm(Gfx& c);
    void drawBoss(Gfx& c, double beat);
    void drawSlasher(Gfx& c, double beat);
    void drawPlayer(Gfx& c, double beat);
    Color blend(Color a, Color b, float t) const;
    void shatter();
    void drawParts(Gfx& c, double dt);
    void drawHud(Gfx& c, Color accent);
public:
    float wrap(Gfx& c, const std::string& str, float cx, float y0, float maxW);
};

} // namespace drg
