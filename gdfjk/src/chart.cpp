#include "chart.hpp"
#include <algorithm>
#include <array>
#include <map>
#include <random>

namespace {
constexpr double kHold = 0.18;     // shorter presses are taps
constexpr double kSameLane = 0.11; // never ask one finger to repeat faster than this
constexpr double kThin = 0.075;
// every pattern swaps hands on each note (0 1 = left hand, 2 3 = right hand)
constexpr std::array<std::array<int, 4>, 6> kPatterns{{{0, 2, 1, 3}, {1, 2, 0, 3}, {3, 1, 2, 0}, {1, 2, 1, 2}, {0, 3, 1, 2}, {2, 0, 3, 1}}};
}

std::vector<Note> makeChart(const Macro& m, const ChartOptions& o) {
    std::vector<Note> out;
    std::map<std::pair<bool, int>, int> held;  // (player, button) -> note index
    for (auto& in : m.inputs) {
        auto key = std::pair(in.p2, in.button);
        double t = in.frame / m.fps;
        auto it = held.find(key);
        if (in.down) {
            if (it != held.end()) continue;  // already held
            held[key] = int(out.size());
            out.push_back({t, t, 0});
        } else if (it != held.end()) {
            out[it->second].end = t;
            held.erase(it);
        }
    }
    for (auto& n : out)
        if (!o.holds || n.end - n.t < kHold) n.end = n.t;
    if (o.thin) {
        double last = -1;
        std::erase_if(out, [&](Note& n) {
            if (n.t - last < kThin) return true;
            last = n.t;
            return false;
        });
    }

    std::mt19937 rng(o.seed);
    auto roll = [&](int n) { return int(rng() % uint32_t(n)); };
    std::array<double, 4> busy{-9, -9, -9, -9};
    std::array<int, 4> lastIn{-1, -1, -1, -1};
    int step = 0, pat = roll(kPatterns.size());
    double prev = -9;
    for (size_t i = 0; i < out.size(); i++) {
        Note& n = out[i];
        auto isFree = [&](int l) { return n.t - busy[l] >= kSameLane; };
        bool pattern = o.lanes == Lanes::Pattern || (o.lanes == Lanes::Mixed && (i / 16) % 2);
        int lane = -1;
        if (pattern) {
            if (n.t - prev > 0.6 || step >= 16) { pat = roll(kPatterns.size()); step = 0; }
            for (int k = 0; k < 4 && lane < 0; k++) {
                int l = kPatterns[pat][step++ % 4];
                if (isFree(l)) lane = l;
            }
        }
        if (lane < 0) {
            std::array<int, 4> c{};
            int k = 0;
            for (int l = 0; l < 4; l++) if (isFree(l)) c[k++] = l;
            if (k) lane = c[roll(k)];
        }
        if (lane < 0) {  // everything is busy: take the lane that frees up first
            lane = int(std::min_element(busy.begin(), busy.end()) - busy.begin());
            if (Note& b = out[lastIn[lane]]; b.end > n.t - kSameLane) {
                b.end = n.t - kSameLane;
                if (b.end - b.t < kHold) b.end = b.t;
            }
        }
        n.lane = lane;
        busy[lane] = n.end;
        lastIn[lane] = int(i);
        prev = n.t;
    }
    return out;
}
