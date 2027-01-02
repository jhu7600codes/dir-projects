#include "audio.hpp"
#include <SDL.h>
#include <SDL_mixer.h>
#include <algorithm>
#include <cmath>

bool Audio::open(std::string& err) {
    if (Mix_OpenAudioDevice(kRate, AUDIO_S16SYS, 2, kBuffer, nullptr, 0) != 0) { err = Mix_GetError(); return false; }
    Mix_Init(MIX_INIT_MP3 | MIX_INIT_OGG);
    for (int i = 0; i < kRate / 25; i++) {
        double t = double(i) / kRate;
        click_.push_back(int16_t(12000 * std::exp(-t * 180) * std::sin(2 * M_PI * 1700 * t)));
    }
    open_ = true;
    stamp_ = SDL_GetPerformanceCounter();
    Mix_HookMusic(callback, this);
    return true;
}
void Audio::close() {
    if (open_) { Mix_HookMusic(nullptr, nullptr); Mix_CloseAudio(); }
    open_ = false;
}
bool Audio::load(const std::string& path, std::string& err) {
    playing_ = false;
    std::vector<int16_t> pcm;
    if (!path.empty()) {
        if (!open_) { err = "no sound device"; return false; }
        Mix_Chunk* c = Mix_LoadWAV(path.c_str());  // decodes the whole file to our format
        if (!c) { err = std::string("can't read that song: ") + Mix_GetError(); return false; }
        auto p = reinterpret_cast<int16_t*>(c->abuf);
        pcm.assign(p, p + c->alen / 4 * 2);
        Mix_FreeChunk(c);
    }
    if (open_) Mix_HookMusic(nullptr, nullptr);
    pcm_.swap(pcm);
    if (open_) Mix_HookMusic(callback, this);
    return true;
}
void Audio::start(double t) {
    if (open_) Mix_HookMusic(nullptr, nullptr);
    frame_ = int64_t(t * kRate);
    stamp_ = SDL_GetPerformanceCounter();
    last_ = t;
    lastStamp_ = stamp_;
    playing_ = true;
    if (open_) Mix_HookMusic(callback, this);
}
void Audio::setPaused(bool p) {
    double now = time();
    if (open_) Mix_HookMusic(nullptr, nullptr);
    frame_ = int64_t(now * kRate);
    stamp_ = SDL_GetPerformanceCounter();
    lastStamp_ = stamp_;
    playing_ = !p;
    if (open_) Mix_HookMusic(callback, this);
}
void Audio::tick() { tick_ = 0; }

// the sound card asks for audio in uneven bursts, so its position is jumpy. this runs on the system clock
// and gets pulled towards the sound card slowly, which keeps notes smooth and still can't drift
double Audio::time() {
    if (!playing_) return last_;
    int64_t f; uint64_t s;
    { std::lock_guard l(clock_); f = frame_; s = stamp_; }
    uint64_t now = SDL_GetPerformanceCounter();
    double freq = double(SDL_GetPerformanceFrequency()), dt = double(now - lastStamp_) / freq;
    lastStamp_ = now;
    if (!open_) return last_ += dt;
    double heard = double(f) / kRate + std::min(now > s ? double(now - s) / freq : 0, 0.1);
    double err = heard - (last_ + dt);
    double next = std::fabs(err) > 0.06 ? heard : last_ + dt + err * std::min(1.0, dt * 4);
    return last_ = std::max(last_, next);
}

void Audio::callback(void* u, uint8_t* out, int len) {
    auto& a = *static_cast<Audio*>(u);
    auto o = reinterpret_cast<int16_t*>(out);
    int n = len / 4;
    std::fill(o, o + n * 2, int16_t(0));
    if (a.playing_) {
        int64_t shift = int64_t(a.offset * kRate), total = int64_t(a.pcm_.size() / 2);
        float v = a.volume;
        for (int i = 0; i < n; i++) {
            int64_t level = a.frame_ + i, s = level + shift;
            if (level < 0 || s < 0 || s >= total) continue;
            o[i * 2] = int16_t(a.pcm_[size_t(s) * 2] * v);
            o[i * 2 + 1] = int16_t(a.pcm_[size_t(s) * 2 + 1] * v);
        }
        std::lock_guard l(a.clock_);  // held for two stores, never long enough to matter
        a.frame_ += n;
        a.stamp_ = SDL_GetPerformanceCounter();
    }
    int k = a.tick_;
    if (k < int(a.click_.size())) {
        float v = a.tickVolume;
        int i = 0;
        for (; i < n && k + i < int(a.click_.size()); i++)
            for (int c = 0; c < 2; c++) o[i * 2 + c] = int16_t(std::clamp(int(o[i * 2 + c] + a.click_[size_t(k + i)] * v), -32768, 32767));
        int want = k;
        a.tick_.compare_exchange_strong(want, k + i);
    }
}
