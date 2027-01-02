#pragma once
#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

// plays one song against "level time": 0 is the start of the level, negative is the countdown
class Audio {
public:
    bool open(std::string& err);
    void close();
    bool load(const std::string& path, std::string& err);  // empty path = silence
    void start(double levelTime);
    void setPaused(bool);
    double time();      // smooth and never goes backwards
    void tick();        // hit sound
    double songLength() const { return double(pcm_.size() / 2) / kRate; }
    std::atomic<double> offset{0};  // where in the song the level starts
    std::atomic<float> volume{0.8f}, tickVolume{0.5f};

private:
    static constexpr int kRate = 48000, kBuffer = 256;
    static void callback(void*, uint8_t*, int);
    std::vector<int16_t> pcm_, click_;
    std::atomic<bool> playing_{false};
    std::atomic<int> tick_{1 << 30};
    std::mutex clock_;
    int64_t frame_ = 0;      // level time in frames, of the next buffer
    uint64_t stamp_ = 0;     // when the last buffer was asked for
    double last_ = -1e9;
    uint64_t lastStamp_ = 0;
    bool open_ = false;
};
