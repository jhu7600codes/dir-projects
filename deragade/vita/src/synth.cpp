// port of core/Synth.kt
#include "synth.hpp"
#include "log.hpp"
#include <chrono>

namespace drg {

static double nowSec() {
    return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

Synth::Synth(int sampleRate, std::function<int64_t()> played) : sr_(sampleRate), played_(std::move(played)) {
    dlog("synth: begin");
    std::vector<int> minor = {0, 3, 5, 7, 10, 12, 15}, major = {0, 4, 7, 9, 12, 14, 16}, phryg = {0, 1, 5, 7, 8, 12, 13}, dorian = {0, 2, 3, 7, 9, 12, 14};
    auto S = [&](std::string k, std::string s, std::string h, Bass b, std::string br, Lead l, std::vector<int> sc, std::vector<int> pr,
                 int key, bool pad, bool pump, double swing = 0, int intro = 2, int drop = 8) {
        return Style{k, s, h, b, br, l, sc, pr, key, pad, pump, swing, intro, drop};
    };
    styles_["menu"] = S("x-------x-------", "----x-------x---", "--x---x---x---x-", Bass::SUB, "x-------x---x---", Lead::BELL, dorian, {0, -4, -2, -5}, 0, true, false, 0, 0, 4);
    styles_["countdown"] = S("x---x---x---x---", "----------------", "x-x-x-x-x-x-x-x-", Bass::SUB, "x---x---x---x---", Lead::NONE, minor, {0, 0, 0, 0}, 0, false, false, 0, 0, 99);
    styles_["slasher"] = S("x--x--x---x--x--", "----x-------x--x", "x-x-xx-xx-x-xx-x", Bass::SAW, "x-xx-x-xx-x-xx-x", Lead::SQUARE, phryg, {0, 1, 0, -2}, -2, true, true);
    styles_["crown"] = S("x---x---x---x---", "----x-------x---", "-x-x-x-x-x-x-x-x", Bass::SQUARE, "x-x-x-x-x-x-x-x-", Lead::BELL, major, {0, 5, 7, 3}, 3, true, true);
    styles_["infection"] = S("x---x---x---x-x-", "----x-------x---", "xxx-xxx-xxx-xxx-", Bass::ACID, "x-xxx-x-x-xx-x-x", Lead::PLUCK, minor, {0, 0, -4, -2}, 5, false, true);
    styles_["freeze"] = S("x-------x-------", "----x-------x---", "x-x-x-x-x-x-x-x-", Bass::SUB, "x---x---x---x---", Lead::BELL, dorian, {0, -2, -4, -5}, 7, true, false, 0.12);
    styles_["juggernaut"] = S("x-x---x-x-x---x-", "----x-------x---", "x---x---x---x---", Bass::SAW, "xx--xx--xx--xx--", Lead::SQUARE, phryg, {0, 0, 1, -2}, -5, false, true);
    styles_["hot potato"] = S("x---x---x---x---", "--x---x---x---x-", "-x-x-x-x-x-x-x-x", Bass::SQUARE, "x-x-xx-xx-x-xx-x", Lead::PLUCK, major, {0, 7, 5, 4}, 2, false, true, 0.18);
    styles_["blackout"] = S("x-------x-------", "--------x-------", "----x-------x---", Bass::SUB, "x-------x-------", Lead::BELL, minor, {0, -4, -2, -7}, -1, true, false, 0, 2, 12);
    styles_["mirror"] = S("x---x---x---x---", "----x-------x---", "x-x-x-x-x-x-x-x-", Bass::ACID, "-x-x-x-x-x-x-x-x", Lead::PLUCK, dorian, {0, 3, -2, 5}, 4, false, true);
    styles_["sniper"] = S("x------x--x-----", "----x-------x---", "x-x-x-x-x-x-x-x-", Bass::SAW, "x------x--x-----", Lead::SQUARE, minor, {0, -2, -4, -2}, 1, true, false);
    styles_["chaos"] = S("x-x-x-x-x-x-x-x-", "----x--x----x--x", "xxxxxxxxxxxxxxxx", Bass::ACID, "x-xxx-xxx-xxx-xx", Lead::SQUARE, phryg, {0, 1, -2, 1}, 6, true, true, 0, 1, 4);
    styles_["boss"] = S("x--xx--xx--xx-x-", "----x--x----x--x", "x-xxx-xxx-xxx-xx", Bass::SAW, "xxx-xxx-xxx-xxx-", Lead::SQUARE, phryg, {0, 1, 3, 1}, -3, true, true, 0, 1, 4);
    styles_["tutorial"] = S("x-------x-------", "----x-------x---", "--x---x---x---x-", Bass::SUB, "x-------x-------", Lead::BELL, major, {0, 5, 3, 4}, 0, true, false, 0, 1, 4);
    segs_.push_back({0, 0, writeBpm_, false});
    applyStyle("menu", 0);
}

Synth::Seg Synth::segAt(double f) {
    std::lock_guard<std::mutex> g(lock_);
    Seg s = segs_[0];
    for (auto& x : segs_) { if (x.frame <= f) s = x; else break; }
    return s;
}

double Synth::beat() {
    int64_t head = played_();
    double now = nowSec();
    if (head != lastHead_) { lastHead_ = head; lastHeadT_ = now; }
    double extra = playing ? std::min((now - lastHeadT_) * sr_, sr_ * 0.04) : 0.0;
    double f = head + extra;
    Seg s = segAt(f);
    return s.beat + (f - s.frame) / sr_ * s.bpm / 60.0;
}

double Synth::bpm() { return segAt(double(played_())).bpm; }

void Synth::setTempo(double bpm, double at, bool slow) {
    std::lock_guard<std::mutex> g(lock_);
    pending_.push_back({bpm, at, slow});
    std::stable_sort(pending_.begin(), pending_.end(), [](const Pending& a, const Pending& b) { return a.at < b.at; });
}

void Synth::music(const std::string& style, int64_t seed, double at) {
    std::lock_guard<std::mutex> g(lock_);
    pendingStyles_.push_back({style, seed, at});
    std::stable_sort(pendingStyles_.begin(), pendingStyles_.end(), [](const PendingStyle& a, const PendingStyle& b) { return a.at < b.at; });
}

void Synth::sfx(Fx e) { std::lock_guard<std::mutex> g(lock_); sfxQ_.push_back(e); }

void Synth::applyStyle(const std::string& name, int64_t seed) {
    auto it = styles_.find(name);
    style_ = it != styles_.end() ? &it->second : &styles_["menu"];
    styleStartBar_ = int64_t(std::floor(writeBeat_ / 4));
    songRng_.seed(uint64_t(seed) ^ std::hash<std::string>{}(name));
    newLines();
}

void Synth::newLines() {
    auto& sc = style_->scale;
    for (int i = 0; i < 16; i++) {
        if (style_->bassRhythm[i] != 'x') bassLine_[i] = -99;
        else if (i % 4 == 0) bassLine_[i] = 0;
        else { int opts[6] = {0, 0, 12, sc[2], sc[3], -12}; bassLine_[i] = opts[songRng_.nextInt(6)]; }
    }
    int prev = 2;
    for (int i = 0; i < 16; i++) {
        if (songRng_.nextInt(3) == 0) leadLine_[i] = -99;
        else { prev = clampv(prev + songRng_.nextInt(5) - 2, 0, int(sc.size()) - 1); leadLine_[i] = sc[prev] + 12; }
    }
}

double Synth::note(int semi, double base) const { return base * std::pow(2.0, (semi + style_->key) / 12.0) * pitch_; }

void Synth::trigger(int64_t s) {
    int st = int(s % 16);
    int64_t bar = s / 16, songBar = bar - styleStartBar_;
    if (st == 0 && songBar > 0 && songBar % 8 == 0) newLines();
    auto& pr = style_->progression;
    int root = pr[size_t(std::max<int64_t>(0, songBar) % int64_t(pr.size()))];
    int64_t cycle = songBar % 16;
    bool intro = songBar < style_->introBars;
    bool brk = songBar >= style_->dropBar && cycle >= 14;
    bool drop = songBar >= style_->dropBar && !brk;
    if (style_->kick[st] == 'x' && !brk) { voices_.push_back({V::KICK, 0, intro ? 0.6 : 0.9, 0.35}); duckT_ = 0; }
    if (style_->snare[st] == 'x' && !intro && !brk) voices_.push_back({V::SNARE, 0, 0.45, 0.2});
    if (style_->hat[st] == 'x') voices_.push_back({V::HAT, 0, st % 4 == 2 ? 0.2 : 0.12, 0.05});
    else if (style_->hat[st] == 'o') voices_.push_back({V::OPENHAT, 0, 0.14, 0.18});
    int bl = bassLine_[st];
    if (bl > -99 && !intro) {
        Voice v{style_->bass == Bass::SUB ? V::SUB : V::BASS, note(root + bl, 55.0), style_->bass == Bass::SUB ? 0.45 : 0.3, 60.0 / writeBpm_ / 4 * 0.9};
        v.wave = int(style_->bass);
        voices_.push_back(v);
    }
    if (style_->pad && st == 0) {
        double chordLen = 60.0 / writeBpm_ * 4;
        for (int iv : {0, style_->scale[1], style_->scale[3]}) voices_.push_back({V::PAD, note(root + iv, 220.0), 0.045, chordLen});
    }
    int ll = leadLine_[st];
    if (drop && ll > -99 && style_->lead != Lead::NONE) {
        double f = note(root + ll, 440.0);
        if (style_->lead == Lead::SQUARE) voices_.push_back({V::LEAD, f, 0.07, 0.12});
        else if (style_->lead == Lead::PLUCK) voices_.push_back({V::PLUCK, f, 0.1, 0.18});
        else voices_.push_back({V::BELL, f, 0.07, 0.35});
    }
    if (st == 0 && (songBar == style_->dropBar - 1 || (songBar >= style_->dropBar && cycle == 15)))
        voices_.push_back({V::RISER, 0, 0.12, 60.0 / writeBpm_ * 4});
}

void Synth::startSfx(Fx e) {
    auto sx = [&](V t, double f, double a, double l) { Voice v{t, f, a, l}; v.music = false; voices_.push_back(v); };
    switch (e) {
    case Fx::PERFECT: sx(V::BLIP, 1320, 0.16, 0.06); break;
    case Fx::DASH: sx(V::NOISE, 0, 0.08, 0.05); break;
    case Fx::HIT: sx(V::NOISE, 0, 0.5, 0.25); sx(V::SWEEP_DOWN, 300, 0.3, 0.25); break;
    case Fx::SLASH: sx(V::NOISE, 0, 0.7, 0.4); sx(V::SWEEP_DOWN, 900, 0.35, 0.4); break;
    case Fx::DEATH: sx(V::SWEEP_DOWN, 440, 0.45, 1.2); sx(V::NOISE, 0, 0.4, 0.6); break;
    case Fx::FREEZE: sx(V::ICE, 2000, 0.15, 0.3); break;
    case Fx::THAW: sx(V::ARP, 660, 0.12, 0.15); break;
    case Fx::PICKUP: sx(V::ARP, 523, 0.15, 0.2); break;
    case Fx::KILL: sx(V::BLIP, 880, 0.14, 0.08); break;
    case Fx::MODE: sx(V::SWEEP_DOWN, 1600, 0.18, 0.5); break;
    case Fx::SHIELD_POP: sx(V::ICE, 1200, 0.2, 0.25); break;
    case Fx::START: sx(V::ARP, 392, 0.15, 0.3); break;
    case Fx::WIN: sx(V::ARP, 523, 0.18, 0.6); sx(V::ARP, 784, 0.12, 0.6); break;
    case Fx::BOMB: sx(V::SWEEP_DOWN, 700, 0.2, 0.2); break;
    case Fx::UNLOCK: sx(V::ARP, 880, 0.14, 0.4); break;
    case Fx::CLICK: sx(V::BLIP, 660, 0.1, 0.04); break;
    case Fx::NEAR: sx(V::BLIP, 1760, 0.08, 0.05); break;
    case Fx::BOSS: sx(V::SWEEP_DOWN, 220, 0.4, 0.8); sx(V::NOISE, 0, 0.4, 0.5); break;
    }
}

static inline double saw(double p) { return 2 * (p - std::floor(p)) - 1; }
static inline double sq(double p) { return p - std::floor(p) < 0.5 ? 1.0 : -1.0; }

double Synth::sample(Voice& v) {
    double t = v.t, dt = 1.0 / sr_;
    v.t += dt;
    switch (v.type) {
    case V::KICK: { double f = (46 + 130 * std::exp(-t * 34)) * pitch_; v.phase += f * dt; return std::sin(2 * PI * v.phase) * std::exp(-t * 8.5) * v.amp; }
    case V::SNARE: v.phase += 190 * pitch_ * dt; return ((rnd_.nextDouble() * 2 - 1) * std::exp(-t * 22) * 0.8 + std::sin(2 * PI * v.phase) * std::exp(-t * 30) * 0.5) * v.amp;
    case V::HAT: case V::OPENHAT: { double n = rnd_.nextDouble() * 2 - 1, hp = n - v.prevNoise; v.prevNoise = n; return hp * std::exp(-t * (v.type == V::HAT ? 70.0 : 14.0)) * v.amp; }
    case V::BASS: {
        v.phase += v.freq * dt;
        double raw = v.wave == int(Bass::SQUARE) ? sq(v.phase) : saw(v.phase);
        double cut = v.wave == int(Bass::ACID) ? 0.05 + 0.4 * std::exp(-t * 18) : 0.12;
        v.lp += (raw - v.lp) * cut;
        return v.lp * std::min(1.0, t * 400) * std::exp(-t * 5) * v.amp;
    }
    case V::SUB: v.phase += v.freq * dt; return std::sin(2 * PI * v.phase) * std::min(1.0, t * 200) * std::max(0.0, 1 - t / v.len) * v.amp;
    case V::LEAD: v.phase += v.freq * dt; return sq(v.phase) * std::exp(-t * 14) * v.amp;
    case V::PLUCK: v.phase += v.freq * dt; v.lp += (saw(v.phase) - v.lp) * (0.04 + 0.5 * std::exp(-t * 30)); return v.lp * std::exp(-t * 11) * v.amp;
    case V::BELL:
        v.phase += v.freq * dt; v.phase2 += v.freq * 2.76 * dt;
        return (std::sin(2 * PI * v.phase) + 0.4 * std::sin(2 * PI * v.phase2) * std::exp(-t * 12)) * std::exp(-t * 6) * v.amp;
    case V::PAD: {
        v.phase += v.freq * dt; v.phase2 += v.freq * 1.007 * dt;
        v.lp += ((saw(v.phase) + saw(v.phase2)) * 0.5 - v.lp) * 0.05;
        double env = std::min(1.0, t / 0.25) * std::max(0.0, std::min(1.0, (v.len - t) / 0.2));
        return v.lp * env * v.amp;
    }
    case V::RISER: { double n = rnd_.nextDouble() * 2 - 1, k = t / v.len; v.lp += (n - v.lp) * (0.02 + 0.5 * k); return v.lp * k * k * v.amp; }
    case V::BLIP: v.phase += v.freq * (1 + t * 8) * dt; return std::sin(2 * PI * v.phase) * std::exp(-t * 40) * v.amp;
    case V::NOISE: { double n = rnd_.nextDouble() * 2 - 1; v.lp += (n - v.lp) * 0.3; return v.lp * std::exp(-t * 12) * v.amp; }
    case V::SWEEP_DOWN: v.phase += v.freq * std::exp(-t * 3) * dt; return saw(v.phase) * std::max(0.0, 1 - t / v.len) * v.amp;
    case V::ARP: {
        static const int arp[4] = {0, 4, 7, 12};
        double f = v.freq * std::pow(2.0, arp[int(t / 0.05) % 4] / 12.0);
        v.phase += f * dt;
        return sq(v.phase) * std::exp(-t * 8) * v.amp;
    }
    case V::ICE: v.phase += v.freq * (1 + 0.3 * std::sin(t * 90)) * dt; return std::sin(2 * PI * v.phase) * std::exp(-t * 14) * v.amp;
    }
    return 0;
}

void Synth::applyPending() {
    std::lock_guard<std::mutex> g(lock_);
    while (!pending_.empty() && writeBeat_ >= pending_[0].at) {
        Pending p = pending_.front(); pending_.erase(pending_.begin());
        writeBpm_ = p.bpm; pitch_ = p.slow ? 0.8 : 1.0;
        segs_.push_back({written_, writeBeat_, writeBpm_, p.slow});
        if (segs_.size() > 64) segs_.erase(segs_.begin() + 1, segs_.end() - 32);
    }
    while (!pendingStyles_.empty() && writeBeat_ >= pendingStyles_[0].at) {
        PendingStyle p = pendingStyles_.front(); pendingStyles_.erase(pendingStyles_.begin());
        applyStyle(p.style, p.seed);
    }
}

void Synth::render(int16_t* out, int n) {
    std::vector<Fx> fx;
    { std::lock_guard<std::mutex> g(lock_); fx.swap(sfxQ_); }
    for (Fx e : fx) startSfx(e);
    double mv = musicVol, sv = sfxVol;
    for (int i = 0; i < n; i++) {
        if ((i & 31) == 0) applyPending();
        double sw = style_->swing, q = writeBeat_ * 4;
        int64_t s16 = int64_t(std::floor(q));
        double inStep = q - s16;
        int64_t s = (s16 % 2 == 1 && inStep < sw) ? s16 - 1 : s16;
        if (s != step_) { step_ = s; trigger(s); }
        duckT_ += 1.0 / sr_;
        double duck = style_->pump ? 1 - 0.55 * std::exp(-duckT_ * 14) : 1.0;
        double music = 0, sfxs = 0;
        for (auto& v : voices_) {
            double x = sample(v);
            if (!v.music) sfxs += x;
            else if (v.type == V::KICK) music += x;
            else music += x * duck;
        }
        double mix = music * mv + sfxs * sv;
        out[i] = int16_t(std::tanh(mix * 0.9) * 30000);
        writeBeat_ += writeBpm_ / 60.0 / sr_;
        written_++;
    }
    voices_.erase(std::remove_if(voices_.begin(), voices_.end(), [](const Voice& v) { return v.t >= v.len; }), voices_.end());
}

} // namespace drg
