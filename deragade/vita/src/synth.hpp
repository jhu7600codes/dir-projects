// port of core/Synth.kt. pull model: the platform's audio callback calls render().
#pragma once
#include "logic.hpp"
#include <atomic>
#include <map>
#include <mutex>

namespace drg {

class Synth : public BeatClock {
public:
    /** [played] returns frames the speaker has actually played */
    Synth(int sampleRate, std::function<int64_t()> played);
    double beat() override;
    double bpm() override;
    void setTempo(double bpm, double atBeat, bool slow = false) override;
    void music(const std::string& style, int64_t seed, double atBeat) override;
    void sfx(Fx e);
    void render(int16_t* out, int n);   // audio thread
    std::atomic<double> musicVol{0.8}, sfxVol{0.8};
    std::atomic<bool> playing{true};

private:
    struct Seg { int64_t frame; double beat, bpm; bool slow; };
    struct Pending { double bpm, at; bool slow; };
    struct PendingStyle { std::string style; int64_t seed; double at; };
    enum class Bass { SAW, SQUARE, SUB, ACID };
    enum class Lead { SQUARE, PLUCK, BELL, NONE };
    struct Style {
        std::string kick, snare, hat; Bass bass; std::string bassRhythm; Lead lead;
        std::vector<int> scale, progression; int key; bool pad, pump; double swing; int introBars, dropBar;
    };
    enum class V { KICK, SNARE, HAT, OPENHAT, BASS, LEAD, PAD, PLUCK, BELL, SUB, RISER, BLIP, NOISE, SWEEP_DOWN, ARP, ICE };
    struct Voice { V type; double freq, amp, len; bool music = true; double t = 0, phase = 0, phase2 = 0, lp = 0, prevNoise = 0; int wave = 0; };

    int sr_;
    std::function<int64_t()> played_;
    std::mutex lock_;
    std::vector<Seg> segs_;
    std::vector<Pending> pending_;
    std::vector<PendingStyle> pendingStyles_;
    std::vector<Fx> sfxQ_;
    int64_t written_ = 0;
    double writeBeat_ = 0, writeBpm_ = 118, pitch_ = 1;
    int64_t step_ = -1;
    Rng rnd_{7};
    int64_t lastHead_ = -1;
    double lastHeadT_ = 0;

    std::map<std::string, Style> styles_;
    const Style* style_ = nullptr;
    int64_t styleStartBar_ = 0;
    int bassLine_[16] = {}, leadLine_[16] = {};
    Rng songRng_{0};
    std::vector<Voice> voices_;
    double duckT_ = 1;

    void applyStyle(const std::string& name, int64_t seed);
    void newLines();
    double note(int semi, double base) const;
    void trigger(int64_t s);
    void startSfx(Fx e);
    double sample(Voice& v);
    void applyPending();
    Seg segAt(double f);
};

} // namespace drg
