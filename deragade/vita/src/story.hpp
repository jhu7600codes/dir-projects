#pragma once
// story mode: the 12 levels in 3 chapters, with cutscenes before the big moments and an ending.
// mirror of core/logic/Story.kt
#include "gfx.hpp"
#include <map>
#include <string>
#include <vector>

namespace drg {

/** who can stand on stage in a story scene */
enum class Cast { SHARD, PRISM, BUTCHER, QUEEN, SWARM, DERAGADE };

/** a short cutscene: a few characters and lines you tap through */
struct Scene { std::string id; std::vector<Cast> cast; std::vector<std::string> lines; };

/** a chapter is a run of the normal levels ending in its boss */
struct Chapter { std::string title, sub; int first, last; Color color; };

struct Story {
    static const std::vector<Chapter>& chapters() {
        static const std::vector<Chapter> c = {
            {"1. the cut", "the butcher", 0, 3, 0xFFFF2E4Au},
            {"2. the hive", "swarm queen", 4, 7, 0xFFFFC23Au},
            {"3. the glitch", "deragade", 8, 11, 0xFFE040FFu},
        };
        return c;
    }
    static int size() { return chapters().back().last + 1; }

    /** the cutscene to show before story level [level], or nullptr */
    static const Scene* before(int level) {
        static const std::map<int, Scene> m = {
            {0, {"prologue", {Cast::PRISM, Cast::SHARD}, {
                "there was a light, and it was whole.",
                "then something glitched.",
                "the light broke into a thousand pieces.",
                "you're one of them. a shard.",
                "the others went quiet. you didn't.",
                "move. dodge. find the pieces."}}},
            {3, {"butcher", {Cast::SHARD, Cast::BUTCHER}, {
                "something big is coming.",
                "the butcher took the first piece of the light.",
                "it cuts on the beat. two cuts close together and you're done.",
                "don't run from the blade. dash through it."}}},
            {4, {"hive", {Cast::SHARD, Cast::PRISM}, {
                "the butcher falls apart. a piece of light is left behind.",
                "you feel a little brighter.",
                "but the hive heard it break."}}},
            {7, {"queen", {Cast::SHARD, Cast::SWARM, Cast::QUEEN}, {
                "the swarm queen keeps the second piece.",
                "her swarm follows you everywhere you go.",
                "lead them into the red."}}},
            {8, {"glitch", {Cast::SHARD, Cast::PRISM}, {
                "two pieces. the light flickers back on.",
                "and everything starts breaking faster.",
                "the glitch knows you're coming."}}},
            {11, {"deragade", {Cast::SHARD, Cast::DERAGADE}, {
                "this is it. the thing that broke the light.",
                "it calls itself deragade.",
                "it doesn't hate you. it just doesn't stop.",
                "neither do you."}}},
        };
        auto it = m.find(level);
        return it == m.end() ? nullptr : &it->second;
    }

    static const Scene& ending() {
        static const Scene e{"ending", {Cast::PRISM, Cast::SHARD}, {
            "the glitch goes still.",
            "the pieces find their way home.",
            "the light is whole again.",
            "almost. one shard is still out here, dancing.",
            "thanks for playing."}};
        return e;
    }

    static const Chapter& chapterOf(int level) {
        for (auto& c : chapters()) if (level >= c.first && level <= c.last) return c;
        return chapters().back();
    }
};

} // namespace drg
