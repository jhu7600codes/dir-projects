// port of core/Art.kt: glitch logo, icons, shard buttons
#pragma once
#include "gfx.hpp"

namespace drg {
namespace Art {
extern const Color ink, cyan, pink, yellow;
Color alpha(Color c, float a);
float wordWidth(const std::string& text, float h);
void logo(Gfx& g, float cx, float cy, float h, double beat);
void shard(Gfx& g, float x, float y, float r, Color color, float tilt = 0, bool glow = true);
void appIcon(Gfx& g, float size);
enum class Icon { PLAY, LEVELS, DAILY, CREATE, ONLINE, AWARDS, SKINS, SETTINGS, TUTORIAL, CHEATS, BACK, UNDO, REDO, TRASH, COPY, PASTE, CHECK, UPLOAD, HEART, SEARCH, LOCK, BOSS, STORY };
void icon(Gfx& g, Icon which, float x, float y, float s, Color color);
void shardButton(Gfx& g, const RectF& r, Color color, float glowAmt, bool enabled);
} // namespace Art
} // namespace drg
