#pragma once
#include "macro.hpp"

enum class Lanes { Random, Pattern, Mixed };
struct Note {
    double t = 0, end = 0;  // seconds of level time. end == t for taps
    int lane = 0;
    bool hold() const { return end > t; }
};
struct ChartOptions {
    Lanes lanes = Lanes::Random;
    bool holds = true;
    bool thin = false;  // drop clicks that come faster than a human can play
    uint32_t seed = 1;
};
std::vector<Note> makeChart(const Macro&, const ChartOptions&);
