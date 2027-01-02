#include <SDL.h>
#include <SDL_ttf.h>
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <csignal>
#include <cstring>
#include <curl/curl.h>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <map>
#include <memory>
#include <mutex>
#include <nlohmann/json.hpp>
#include <set>
#include <sys/wait.h>
#include <thread>
#include <unistd.h>
#include "audio.hpp"
#include "chart.hpp"
#include "gd.hpp"

namespace fs = std::filesystem;
using json = nlohmann::json;
using std::string;

namespace {
constexpr float W = 1280, H = 800;
using Col = SDL_Color;
constexpr Col BG{17, 18, 23, 255}, PANEL{28, 30, 38, 255}, PANEL2{40, 43, 54, 255}, LINE{58, 62, 76, 255}, TEXT{236, 237, 242, 255},
    DIM{150, 154, 170, 255}, MINT{92, 224, 178, 255}, AMBER{255, 190, 92, 255}, RED{255, 104, 112, 255}, INK{14, 15, 19, 255};
Col alpha(Col c, float a) { c.a = Uint8(std::clamp(a, 0.f, 1.f) * 255); return c; }
Col mix(Col a, Col b, float t) { auto f = [&](int x, int y) { return Uint8(float(x) + float(y - x) * t); }; return {f(a.r, b.r), f(a.g, b.g), f(a.b, b.b), f(a.a, b.a)}; }

// ---------- drawing. everything uses a 1280x800 space that gets scaled to the window
struct Gfx {
    SDL_Window* win = nullptr;
    SDL_Renderer* ren = nullptr;
    float s = 1, ox = 0, oy = 0, mx = -1, my = -1;
    std::map<std::pair<int, bool>, TTF_Font*> fonts;
    struct Tex { SDL_Texture* t; int w, h; };
    std::map<std::tuple<string, int, bool>, Tex> cache;

    void clear() {
        for (auto& [k, t] : cache) SDL_DestroyTexture(t.t);
        cache.clear();
    }
    void begin() {
        int w, h, ww, wh, x, y;
        SDL_GetRendererOutputSize(ren, &w, &h);
        SDL_GetWindowSize(win, &ww, &wh);
        float ns = std::max(0.2f, std::min(float(w) / W, float(h) / H));
        if (std::fabs(ns - s) > 0.001f || cache.size() > 500) {
            clear();
            for (auto& [k, f] : fonts) TTF_CloseFont(f);
            fonts.clear();
        }
        s = ns; ox = (float(w) - W * s) / 2; oy = (float(h) - H * s) / 2;
        SDL_GetMouseState(&x, &y);
        float d = ww ? float(w) / float(ww) : 1;
        mx = (float(x) * d - ox) / s; my = (float(y) * d - oy) / s;
        SDL_SetRenderDrawColor(ren, BG.r, BG.g, BG.b, 255);
        SDL_RenderClear(ren);
    }
    void rect(float x, float y, float w, float h, Col c, float r = 0) {
        if (w <= 0 || h <= 0) return;
        r = std::min({r, w / 2, h / 2});
        std::vector<SDL_Vertex> v;
        std::vector<int> idx;
        auto put = [&](float px, float py) { v.push_back({{ox + px * s, oy + py * s}, c, {0, 0}}); };
        put(x + w / 2, y + h / 2);
        const float cx[4]{x + w - r, x + r, x + r, x + w - r}, cy[4]{y + h - r, y + h - r, y + r, y + r};
        int n = r > 0 ? 7 : 1;
        for (int k = 0; k < 4; k++)
            for (int i = 0; i < n; i++) {
                float a = (float(k) + (n > 1 ? float(i) / float(n - 1) : 0)) * float(M_PI) / 2;
                put(cx[k] + r * std::cos(a), cy[k] + r * std::sin(a));
            }
        int m = int(v.size()) - 1;
        for (int i = 0; i < m; i++) { idx.push_back(0); idx.push_back(1 + i); idx.push_back(1 + (i + 1) % m); }
        SDL_RenderGeometry(ren, nullptr, v.data(), int(v.size()), idx.data(), int(idx.size()));
    }
    TTF_Font* font(int size, bool bold) {
        auto& f = fonts[{size, bold}];
        if (!f) {
            string dir = "/usr/share/fonts/opentype/inter/";
            f = TTF_OpenFont((dir + (bold ? "Inter-Bold.otf" : "Inter-Medium.otf")).c_str(), std::max(6, int(std::lround(float(size) * s))));
            if (!f) { std::cerr << "gdfjk: the inter font is missing (apt install fonts-inter)\n"; exit(1); }
        }
        return f;
    }
    Tex* tex(const string& t, int size, bool bold) {
        auto k = std::tuple(t, size, bold);
        auto it = cache.find(k);
        if (it == cache.end()) {
            SDL_Surface* su = TTF_RenderUTF8_Blended(font(size, bold), t.c_str(), {255, 255, 255, 255});
            if (!su) return nullptr;
            Tex x{SDL_CreateTextureFromSurface(ren, su), su->w, su->h};
            SDL_FreeSurface(su);
            it = cache.emplace(k, x).first;
        }
        return &it->second;
    }
    float width(const string& t, int size, bool bold = false) {
        int w = 0;
        if (!t.empty()) TTF_SizeUTF8(font(size, bold), t.c_str(), &w, nullptr);
        return float(w) / s;
    }
    string fit(string t, float max, int size, bool bold) {
        if (width(t, size, bold) <= max) return t;
        while (!t.empty() && width(t + "...", size, bold) > max) {
            while (!t.empty() && (t.back() & 0xC0) == 0x80) t.pop_back();
            if (!t.empty()) t.pop_back();
        }
        return t + "...";
    }
    // align: 0 left, 0.5 center, 1 right. y is the vertical middle of the line
    void text(const string& raw, float x, float y, int size, Col c, bool bold = false, float align = 0, float max = 0) {
        if (raw.empty()) return;
        string t = max > 0 ? fit(raw, max, size, bold) : raw;
        Tex* k = tex(t, size, bold);
        if (!k || !k->t) return;
        SDL_SetTextureColorMod(k->t, c.r, c.g, c.b);
        SDL_SetTextureAlphaMod(k->t, c.a);
        SDL_FRect d{std::round(ox + x * s - float(k->w) * align), std::round(oy + y * s - float(k->h) / 2), float(k->w), float(k->h)};
        SDL_RenderCopyF(ren, k->t, nullptr, &d);
    }
    void clip(float x, float y, float w, float h) {
        SDL_Rect r{int(ox + x * s), int(oy + y * s), int(w * s), int(h * s)};
        SDL_RenderSetClipRect(ren, &r);
    }
    void unclip() { SDL_RenderSetClipRect(ren, nullptr); }
};

// ---------- settings and per macro memory
struct Config {
    std::array<int, 4> keys{SDLK_d, SDLK_f, SDLK_j, SDLK_k};
    int speed = 20, latency = 0, music = 80, hits = 50;
    Lanes lanes = Lanes::Random;
    bool holds = true, thin = false;
    std::vector<string> folders;
    json songs = json::object(), best = json::object();
    static string file() {
        const char* x = getenv("XDG_CONFIG_HOME");
        const char* h = getenv("HOME");
        return (x && *x ? string(x) : string(h ? h : "/tmp") + "/.config") + "/gdfjk/config.json";
    }
    void load() {
        std::ifstream f(file());
        json j = json::parse(f, nullptr, false);
        if (!j.is_object()) return;
        auto num = [&](const char* k, int& v, int lo, int hi) { if (j.contains(k) && j[k].is_number()) v = std::clamp(j[k].get<int>(), lo, hi); };
        num("speed", speed, 8, 50); num("latency", latency, -300, 300); num("music", music, 0, 100); num("hits", hits, 0, 100);
        int l = 0; num("lanes", l, 0, 2); lanes = Lanes(l);
        if (j.contains("holds") && j["holds"].is_boolean()) holds = j["holds"];
        if (j.contains("thin") && j["thin"].is_boolean()) thin = j["thin"];
        if (j.contains("keys") && j["keys"].is_array() && j["keys"].size() == 4) for (size_t i = 0; i < 4; i++) if (j["keys"][i].is_number()) keys[i] = j["keys"][i];
        if (j.contains("folders") && j["folders"].is_array()) for (auto& x : j["folders"]) if (x.is_string()) folders.push_back(x);
        if (j.contains("songs") && j["songs"].is_object()) songs = j["songs"];
        if (j.contains("best") && j["best"].is_object()) best = j["best"];
    }
    void save() const {
        std::error_code ec;
        fs::create_directories(fs::path(file()).parent_path(), ec);
        json j{{"speed", speed}, {"latency", latency}, {"music", music}, {"hits", hits}, {"lanes", int(lanes)}, {"holds", holds}, {"thin", thin},
               {"keys", keys}, {"folders", folders}, {"songs", songs}, {"best", best}};
        string tmp = file() + ".tmp";
        std::ofstream(tmp) << j.dump(1, ' ', false, json::error_handler_t::replace);
        fs::rename(tmp, file(), ec);
    }
};

// ---------- background work
struct Job {
    std::mutex m;
    string status, why;
    Song song;
    std::vector<Song> list;
    std::vector<string> paths;
    std::atomic<bool> done{false};
    string text() { std::lock_guard l(m); return status; }
};
using JobP = std::shared_ptr<Job>;
template <class F> JobP run(F f) {
    auto j = std::make_shared<Job>();
    std::thread([j, f] {
        gd::Status st = [j](const string& s) { std::lock_guard l(j->m); j->status = s; };
        try { f(*j, st); } catch (const std::exception& e) { j->why = e.what(); }
        j->done = true;
    }).detach();
    return j;
}
string pickFile(const string& title, const string& filter) {  // the desktop's own file dialog
    const char* de = getenv("XDG_CURRENT_DESKTOP");
    const char* home = getenv("HOME");
    std::vector<string> k{"kdialog", "--title", title, "--getopenfilename", home ? home : "/", filter + "|" + title};
    std::vector<string> z{"zenity", "--file-selection", "--title=" + title, "--file-filter=" + filter};
    std::vector<std::vector<string>> order{z, k};
    if (de && string(de).find("KDE") != string::npos) std::swap(order[0], order[1]);
    for (auto& cmd : order) {
        int p[2];
        if (pipe(p)) return "";
        std::vector<char*> av;
        for (auto& a : cmd) av.push_back(a.data());
        av.push_back(nullptr);
        pid_t pid = fork();
        if (pid == 0) { dup2(p[1], 1); ::close(p[0]); ::close(p[1]); execvp(av[0], av.data()); _exit(127); }
        ::close(p[1]);
        string out;
        char b[512];
        for (ssize_t n; (n = read(p[0], b, sizeof b)) > 0;) out.append(b, size_t(n));
        ::close(p[0]);
        int st = 0;
        if (pid > 0) waitpid(pid, &st, 0);
        if (pid > 0 && WIFEXITED(st) && WEXITSTATUS(st) == 127) continue;
        while (!out.empty() && out.back() == '\n') out.pop_back();
        return out;
    }
    throw std::runtime_error("no file dialog found, drag the file into the window instead");
}

string clockText(double t) {
    int s = int(std::max(0., t));
    char b[32];
    snprintf(b, sizeof b, "%d:%02d", s / 60, s % 60);
    return b;
}
string fmt(const char* f, double v) { char b[48]; snprintf(b, sizeof b, f, v); return b; }
string lowerAscii(string s) { for (auto& c : s) if ((unsigned char)c < 128) c = char(tolower(c)); return s; }
bool isAudioName(const string& p) { auto e = lowerAscii(fs::path(p).extension()); return e == ".mp3" || e == ".ogg" || e == ".wav" || e == ".flac"; }

// ---------- the game itself
constexpr double kPerfect = 0.035, kGreat = 0.075, kGood = 0.115, kMiss = 0.15, kLead = 2.5;
struct Play {
    std::vector<Note> notes;
    enum State : char { Waiting, Holding, Done };
    std::vector<State> st;
    std::array<size_t, 4> next{};
    std::array<int, 4> holding{-1, -1, -1, -1};
    std::array<double, 4> flash{-9, -9, -9, -9};
    std::array<bool, 4> down{};
    std::array<int, 4> count{};  // perfect great good miss
    int combo = 0, maxCombo = 0, judged = 0, drops = 0, total = 0;
    double points = 0, errSum = 0, lastAt = -9, lastErr = 0, endAt = 0;
    int errN = 0, lastKind = -1;
    bool autoplay = false, paused = false;
    std::array<std::vector<int>, 4> lane;
    size_t firstVisible = 0;

    Play() = default;
    Play(std::vector<Note> n, bool a) : notes(std::move(n)), st(notes.size(), Waiting), autoplay(a) {
        for (size_t i = 0; i < notes.size(); i++) {
            lane[size_t(notes[i].lane)].push_back(int(i));
            total += notes[i].hold() ? 2 : 1;
            endAt = std::max(endAt, notes[i].end);
        }
    }
    double acc() const { return judged ? points / judged * 100 : 100; }
    void judge(int kind, double t, double err) {
        static constexpr double worth[4]{1, 0.75, 0.4, 0};
        judged++; points += worth[kind]; count[size_t(kind)]++;
        if (kind == 3) combo = 0; else maxCombo = std::max(maxCombo, ++combo);
        lastKind = kind; lastAt = t; lastErr = err;
    }
    bool press(int l, double t) {
        auto L = size_t(l);
        down[L] = true;
        flash[L] = t;
        while (next[L] < lane[L].size()) {
            int i = lane[L][next[L]];
            Note& n = notes[size_t(i)];
            double e = t - n.t;
            if (e > kMiss) { miss(L, t); continue; }
            if (e < -kMiss) return false;
            double a = std::fabs(e);
            judge(a <= kPerfect ? 0 : a <= kGreat ? 1 : a <= kGood ? 2 : 3, t, e);
            if (getenv("GDFJK_DEBUG")) std::cerr << "press " << e * 1000 << " ms at " << t << "\n";
            if (!autoplay && a <= kGood) { errSum += e; errN++; }
            next[L]++;
            st[size_t(i)] = n.hold() && a <= kGood ? Holding : Done;
            if (n.hold()) { if (a <= kGood) holding[L] = i; else drop(t); }
            return a <= kGood;
        }
        return false;
    }
    void drop(double t) { drops++; judge(3, t, 0); }
    void miss(size_t L, double t) {
        int i = lane[L][next[L]++];
        st[size_t(i)] = Done;
        judge(3, t, 0);
        if (notes[size_t(i)].hold()) drop(t);
    }
    void release(int l, double t) {
        auto L = size_t(l);
        down[L] = false;
        if (holding[L] < 0) return;
        int i = holding[L];
        holding[L] = -1;
        st[size_t(i)] = Done;
        if (t >= notes[size_t(i)].end - kMiss) judge(0, t, 0); else drop(t);
    }
    // returns true if autoplay hit something
    bool update(double t) {
        bool hit = false;
        for (size_t L = 0; L < 4; L++) {
            if (autoplay) {
                while (next[L] < lane[L].size() && notes[size_t(lane[L][next[L]])].t <= t) {
                    double at = notes[size_t(lane[L][next[L]])].t;
                    if (holding[L] >= 0) release(int(L), notes[size_t(holding[L])].end);
                    hit |= press(int(L), at);
                    if (holding[L] < 0) down[L] = false;
                }
            } else while (next[L] < lane[L].size() && t - notes[size_t(lane[L][next[L]])].t > kMiss) miss(L, t);
            if (holding[L] >= 0 && t >= notes[size_t(holding[L])].end) {  // held to the end, letting go late is fine
                st[size_t(holding[L])] = Done;
                holding[L] = -1;
                judge(0, t, 0);
                if (autoplay) down[L] = false;
            }
        }
        return hit;
    }
    bool over(double t) const { return t > endAt + 1.5 && judged >= total; }
};

struct App {
    Gfx g;
    Audio audio;
    Config cfg;
    enum Screen { Home, Setup, Playing, Results, Settings } screen = Home, back = Home;
    bool click = false, quit = false, noAudio = false;
    float wheel = 0;
    string toast; double toastAt = -99;

    JobP scan, songJob, searchJob, pick;
    bool pickIsSong = false;
    std::vector<string> macros;
    std::map<string, string> names;
    float homeScroll = 0, listScroll = 0;
    Macro macro;
    std::vector<Note> notes;
    uint32_t seed = 1;
    Song song;
    bool songLoaded = false;
    string songWhy, query;
    bool typing = false;
    std::vector<Song> results;
    string resultsWhy;
    Play play;
    bool newBest = false;
    int rebinding = -1;

    double now() { return double(SDL_GetTicks64()) / 1000; }
    void say(const string& s) { toast = s; toastAt = now(); }

    // ---------- widgets
    bool over(float x, float y, float w, float h) const { return g.mx >= x && g.mx < x + w && g.my >= y && g.my < y + h; }
    bool button(const string& t, float x, float y, float w, float h, int style = 0, bool enabled = true) {  // 0 normal 1 main 2 selected
        bool o = enabled && over(x, y, w, h);
        Col c = style == 1 ? MINT : style == 2 ? TEXT : PANEL2;
        if (o) c = mix(c, {255, 255, 255, 255}, 0.14f);
        if (!enabled) c = PANEL;
        g.rect(x, y, w, h, c, 10);
        g.text(t, x + w / 2, y + h / 2, 17, !enabled ? LINE : style ? INK : TEXT, style == 1, 0.5f, w - 16);
        if (o && click) { click = false; return true; }
        return false;
    }
    // returns -1, 0 or 1
    int stepper(const string& label, const string& value, float x, float y, float w) {
        g.text(label, x, y + 20, 17, DIM, false, 0, w - 220);
        int r = 0;
        if (button("-", x + w - 210, y, 40, 40)) r = -1;
        g.text(value, x + w - 105, y + 20, 17, TEXT, true, 0.5f);
        if (button("+", x + w - 40, y, 40, 40)) r = 1;
        return r;
    }
    bool toggle(const string& label, const string& sub, bool v, float x, float y, float w) {
        bool o = over(x, y, w, 48);
        g.text(label, x, y + 13, 17, TEXT);
        g.text(sub, x, y + 35, 14, DIM, false, 0, w - 70);
        g.rect(x + w - 52, y + 10, 52, 28, v ? MINT : o ? LINE : PANEL2, 14);
        g.rect(x + w - 52 + (v ? 27 : 3), y + 13, 22, 22, v ? INK : DIM, 11);
        if (o && click) { click = false; return true; }
        return false;
    }

    // ---------- actions
    void rescan() { auto f = cfg.folders; scan = run([f](Job& j, const gd::Status&) { j.paths = gd::findMacros(f); }); }
    string macroKey() const { return macro.levelId ? "id" + std::to_string(macro.levelId) : "name:" + macro.levelName; }
    string bestKey() const { return fs::path(macro.path).filename().string() + "|" + std::to_string(macro.inputs.size()) + "|" + std::to_string(int(cfg.lanes)) + (cfg.thin ? "t" : "") + (cfg.holds ? "h" : ""); }
    void rebuild() { notes = makeChart(macro, {cfg.lanes, cfg.holds, cfg.thin, seed}); }
    void openMacro(const string& path) {
        try { macro = loadMacro(path); } catch (const std::exception& e) { say(e.what()); return; }
        seed = uint32_t(macro.inputs.size() * 31 + macro.levelId) | 1;
        rebuild();
        screen = Setup;
        song = {}; songLoaded = false; songWhy.clear(); results.clear(); resultsWhy.clear(); listScroll = 0;
        searchJob.reset();
        query = macro.levelName;
        typing = false;
        audio.load("", songWhy);
        // remembered from last time?
        if (auto it = cfg.songs.find(macroKey()); it != cfg.songs.end() && it->is_object()) {
            Song s;
            s.path = it->value("path", ""); s.title = it->value("title", ""); s.artist = it->value("artist", "");
            s.source = it->value("source", ""); s.offset = it->value("offset", 0.0);
            std::error_code ec;
            if (fs::exists(s.path, ec)) { useSong(s, false); if (songLoaded) return; }
        }
        findSong();
    }
    void findSong() {
        uint32_t id = macro.levelId;
        string n = macro.levelName;
        songWhy.clear();
        songJob = run([id, n](Job& j, const gd::Status& st) { j.song = gd::autoSong(id, n, j.why, st); });
    }
    void doSearch() {
        string q = query;
        typing = false;
        if (q.empty()) return;
        results.clear(); resultsWhy.clear(); listScroll = 0;
        searchJob = run([q](Job& j, const gd::Status& st) { j.list = gd::search(q, j.why, st); });
    }
    void choose(Song s) {
        songWhy.clear();
        if (s.offset == 0) s.offset = song.offset;  // the level's own offset still counts
        songJob = run([s](Job& j, const gd::Status& st) { j.song = s; gd::fetch(j.song, j.why, st); });
    }
    void remember() {
        cfg.songs[macroKey()] = {{"path", song.path}, {"title", song.title}, {"artist", song.artist}, {"source", song.source}, {"offset", song.offset}};
        cfg.save();
    }
    void useSong(const Song& s, bool save = true) {
        string err;
        song = s;
        songLoaded = audio.load(s.path, err);
        if (!songLoaded) { songWhy = err; return; }
        audio.offset = song.offset;
        if (save) remember();
    }
    void shiftSong(double d) {
        song.offset = std::round((song.offset + d) * 1000) / 1000;
        audio.offset = song.offset;
        if (songLoaded) remember();
    }
    void startPlay(bool autoplay) {
        play = Play(notes, autoplay);
        screen = Playing;
        typing = false;
        audio.volume = float(cfg.music) / 100; audio.tickVolume = float(cfg.hits) / 100;
        audio.start(-kLead);
    }
    void pause(bool p) { if (play.paused == p) return; play.paused = p; audio.setPaused(p); if (!p) play.down = {}; }
    void finish() {
        audio.setPaused(true);
        screen = Results;
        newBest = false;
        if (!play.autoplay) {
            double b = cfg.best.value(bestKey(), -1.0);
            if (play.acc() > std::max(b, 0.0)) { newBest = true; cfg.best[bestKey()] = play.acc(); cfg.save(); }
        }
    }
    void pickDialog(bool isSong) {
        if (pick && !pick->done) return;
        pickIsSong = isSong;
        pick = run([isSong](Job& j, const gd::Status&) { j.paths = {isSong ? pickFile("pick a song", "*.mp3 *.ogg *.wav *.flac") : pickFile("pick a macro", "*.gdr *.gdr2 *.json")}; });
    }
    void openAny(const string& p) {
        std::error_code ec;
        if (fs::is_directory(p, ec)) {
            if (std::find(cfg.folders.begin(), cfg.folders.end(), p) == cfg.folders.end()) { cfg.folders.push_back(p); cfg.save(); }
            say("looking for macros in that folder too");
            screen = Home;
            rescan();
        } else if (isAudioName(p)) {
            if (screen != Setup) { say("open a macro first, then drop the song"); return; }
            Song s; s.path = p; s.title = fs::path(p).stem().string(); s.source = "your file"; s.offset = song.offset;
            songJob.reset();
            useSong(s);
        } else if (screen != Playing) openMacro(p);
    }
    void jobs() {
        if (scan && scan->done) { macros = scan->paths; scan.reset(); }
        if (songJob && songJob->done) {
            auto j = songJob; songJob.reset();
            songWhy = j->why;
            if (!j->song.path.empty()) { songWhy.clear(); useSong(j->song); }
            else {
                if (!songLoaded) song.offset = j->song.offset;
                if (!songLoaded && results.empty() && !searchJob) {  // nothing automatic worked: fill the list
                    if (!j->song.title.empty() && j->song.id <= 0) query = j->song.label();
                    else if (j->song.id > 0) query = std::to_string(j->song.id);
                    doSearch();
                }
            }
        }
        if (searchJob && searchJob->done) { results = searchJob->list; resultsWhy = searchJob->why; searchJob.reset(); }
        if (pick && pick->done) {
            auto j = pick; pick.reset();
            if (!j->why.empty()) say(j->why);
            else if (!j->paths.empty() && !j->paths[0].empty()) openAny(j->paths[0]);
        }
    }

    // ---------- screens
    void header(const string& t, bool canBack) {
        float x = 40;
        if (canBack) { if (button("back", 40, 30, 90, 42)) { songJob.reset(); searchJob.reset(); screen = screen == Settings ? back : Home; typing = false; rebinding = -1; } x = 152; }
        g.text(t, x, 51, 30, TEXT, true, 0, 860 - x);
    }
    void scroll(float& v, float content, float view, bool hover) {
        if (hover) v -= wheel * 64;
        v = std::clamp(v, 0.f, std::max(0.f, content - view));
    }
    void home() {
        header("gdfjk", false);
        g.text("your gd macros, but it's dfjk", 150, 54, 17, DIM);
        if (button("open macro", 920, 30, 150, 42, 1)) pickDialog(false);
        if (button("settings", 1084, 30, 156, 42)) { back = Home; screen = Settings; }
        if (macros.empty()) {
            g.rect(40, 110, 1200, 640, PANEL, 16);
            bool busy = scan != nullptr;
            g.text(busy ? "looking for macros..." : "no macros found", 640, 390, 26, TEXT, true, 0.5f);
            if (!busy) {
                g.text("drop a .gdr file in here, or drop the folder where eclipse saves them", 640, 430, 17, DIM, false, 0.5f);
                if (button("look again", 565, 465, 150, 42)) rescan();
            }
            return;
        }
        float y0 = 110, view = 640, row = 74;
        scroll(homeScroll, float(macros.size()) * row, view, true);
        g.clip(40, y0, 1200, view);
        string open;
        for (size_t i = 0; i < macros.size(); i++) {
            float y = y0 + float(i) * row - homeScroll;
            if (y > y0 + view || y + row < y0) continue;
            bool o = over(40, y, 1200, row - 8) && g.my >= y0 && g.my < y0 + view;
            g.rect(40, y, 1200, row - 8, o ? PANEL2 : PANEL, 12);
            fs::path p = macros[i];
            string n = p.filename().string();
            if (auto d = lowerAscii(n).find(".gdr"); d != string::npos && d) n.resize(d);
            g.text(n, 64, y + 23, 20, TEXT, true, 0, 1120);
            string dir = p.parent_path().string();
            if (const char* h = getenv("HOME"); h && *h && dir.starts_with(h)) dir = "~" + dir.substr(strlen(h));
            if (auto a = dir.find("/AppData/Local/"); a != string::npos) dir = "..." + dir.substr(a + 14);
            g.text(dir, 64, y + 47, 14, DIM, false, 0, 1120);
            if (o && click) { open = macros[i]; click = false; }
        }
        g.unclip();
        if (!open.empty()) openMacro(open);
    }
    void setup() {
        header(macro.levelName, true);
        if (screen != Setup) return;
        if (button("settings", 1084, 30, 156, 42)) { back = Setup; screen = Settings; return; }
        int holds = 0;
        double peak = 0;
        for (size_t i = 0, a = 0; i < notes.size(); i++) {
            holds += notes[i].hold();
            while (notes[i].t - notes[a].t > 1) a++;
            peak = std::max(peak, double(i - a + 1));
        }
        string info = std::to_string(notes.size()) + " notes    " + std::to_string(holds) + " holds    " + clockText(macro.length()) + "    busiest second: " + fmt("%.0f", peak) + " notes    " +
            (macro.bot.empty() ? "" : macro.bot + "    ") + fmt("%g", macro.fps) + " fps" + (macro.levelId ? "    level " + std::to_string(macro.levelId) : "");
        g.text(info, 40, 100, 16, DIM, false, 0, 1200);

        // song, left
        g.rect(40, 130, 720, 630, PANEL, 16);
        g.text("song", 64, 160, 20, TEXT, true);
        bool busy = songJob != nullptr;
        string line = busy ? songJob->text() : songLoaded ? song.label() : songWhy;
        if (busy && line.empty()) line = "finding the song...";
        g.rect(64, 184, 672, 66, PANEL2, 12);
        g.rect(64, 196, 5, 42, songLoaded && !busy ? MINT : busy ? AMBER : RED, 2);
        g.text(line, 86, songLoaded && !busy ? 206 : 217, 18, TEXT, songLoaded && !busy, 0, 630);
        if (songLoaded && !busy) g.text(song.source + "    " + clockText(audio.songLength()) + "    starts at " + fmt("%.2f", song.offset) + "s", 86, 231, 14, DIM, false, 0, 630);

        bool boxHover = over(64, 268, 430, 42);
        g.rect(64, 268, 430, 42, typing ? LINE : boxHover ? mix(PANEL2, LINE, 0.5f) : PANEL2, 10);
        string shown = query;
        while (g.width(shown, 17) > 400 && !shown.empty()) { shown.erase(0, 1); while (!shown.empty() && (shown[0] & 0xC0) == 0x80) shown.erase(0, 1); }
        g.text(shown.empty() && !typing ? "song name, artist or id" : shown + (typing && int(now() * 2) % 2 ? "|" : ""), 80, 289, 17, shown.empty() && !typing ? DIM : TEXT);
        if (click) { typing = boxHover; if (boxHover) click = false; }
        if (button("search", 506, 268, 110, 42)) doSearch();
        if (button("my file", 626, 268, 110, 42)) pickDialog(true);

        float y0 = 326, view = 416, row = 58;
        if (searchJob) g.text(searchJob->text(), 400, 530, 17, DIM, false, 0.5f, 640);
        else if (results.empty()) g.text(resultsWhy.empty() ? "wrong song? search for it here" : resultsWhy, 400, 530, 17, DIM, false, 0.5f, 640);
        scroll(listScroll, float(results.size()) * row, view, over(64, y0, 672, view));
        g.clip(64, y0, 672, view);
        int chosen = -1;
        for (size_t i = 0; i < results.size(); i++) {
            float y = y0 + float(i) * row - listScroll;
            if (y > y0 + view || y + row < y0) continue;
            bool o = over(64, y, 672, row - 6) && g.my >= y0 && g.my < y0 + view;
            g.rect(64, y, 672, row - 6, o ? LINE : PANEL2, 10);
            g.text(results[i].label(), 82, y + 17, 17, TEXT, false, 0, 636);
            g.text(results[i].source + (results[i].id > 0 ? "    " + std::to_string(results[i].id) : "") + (results[i].id < 0 && results[i].path.empty() ? "    (needs your gd folder)" : ""), 82, y + 37, 13, DIM, false, 0, 636);
            if (o && click) { chosen = int(i); click = false; }
        }
        g.unclip();
        if (chosen >= 0 && !busy) choose(results[size_t(chosen)]);

        // chart, right
        g.rect(780, 130, 460, 630, PANEL, 16);
        g.text("keys", 804, 160, 20, TEXT, true);
        const char* mode[]{"random", "pattern", "mixed"};
        const char* about[]{"every click gets a random key", "keys swap hands in little patterns", "16 random notes, 16 pattern notes, repeat"};
        for (int i = 0; i < 3; i++)
            if (button(mode[i], 804 + float(i) * 139, 184, 133, 44, int(cfg.lanes) == i ? 2 : 0)) { cfg.lanes = Lanes(i); cfg.save(); rebuild(); }
        g.text(about[int(cfg.lanes)], 804, 250, 15, DIM);
        if (button("shuffle", 804, 272, 133, 40)) { seed = seed * 1103515245u + 12345u; rebuild(); }
        if (toggle("hold notes", "long presses stay long", cfg.holds, 804, 334, 412)) { cfg.holds = !cfg.holds; cfg.save(); rebuild(); }
        if (toggle("thin out spam", "skips clicks closer than 75 ms", cfg.thin, 804, 394, 412)) { cfg.thin = !cfg.thin; cfg.save(); rebuild(); }
        if (int d = stepper("song start", fmt("%.2f s", song.offset), 804, 460, 412)) shiftSong(d * (SDL_GetModState() & KMOD_SHIFT ? 1.0 : 0.01));
        g.text("off beat? nudge this. shift + click moves a full second", 804, 516, 14, DIM);
        double b = cfg.best.value(bestKey(), -1.0);
        if (b >= 0) g.text("your best: " + fmt("%.2f%%", b), 804, 570, 17, AMBER, true);
        if (button(songLoaded ? "play" : "play without song", 804, 600, 412, 64, 1, !busy)) startPlay(false);
        if (button("watch it play itself", 804, 676, 412, 46, 0, !busy)) startPlay(true);
    }
    void playing() {
        double t = audio.time() - double(cfg.latency) / 1000;
        if (!play.paused) {
            if (play.update(t) && cfg.hits) audio.tick();
            if (play.over(t)) { finish(); return; }
        }
        constexpr float LW = 104, X = (W - LW * 4) / 2, HIT = 660;
        float pps = float(cfg.speed) * 45;
        g.rect(X - 6, -400, LW * 4 + 12, H + 800, {22, 23, 30, 255});
        for (int l = 0; l < 4; l++) {
            auto L = size_t(l);
            Col c = l == 0 || l == 3 ? MINT : AMBER;
            float x = X + float(l) * LW, f = play.down[L] ? 1.f : std::max(0.f, 1 - float(t - play.flash[L]) / 0.15f);
            if (f > 0) g.rect(x, 0, LW, H + 400, alpha(c, 0.10f * f));
            if (l) g.rect(x - 0.5f, -400, 1, H + 800, {44, 47, 58, 255});
            g.rect(x + 6, HIT - 13, LW - 12, 26, mix(PANEL2, c, 0.55f * f), 9);
        }
        while (play.firstVisible < play.notes.size() && play.st[play.firstVisible] == Play::Done) play.firstVisible++;
        double ahead = (HIT + 500) / pps;
        size_t last = play.firstVisible;
        while (last < play.notes.size() && play.notes[last].t < t + ahead) last++;
        for (size_t i = last; i-- > play.firstVisible;) {
            if (play.st[i] == Play::Done) continue;
            auto& n = play.notes[i];
            Col c = n.lane == 0 || n.lane == 3 ? MINT : AMBER;
            float x = X + float(n.lane) * LW, y = HIT - float(n.t - t) * pps;
            bool held = play.st[i] == Play::Holding;
            if (held) y = HIT;
            if (n.hold()) {
                float top = HIT - float(n.end - t) * pps;
                g.rect(x + 20, top, LW - 40, y - top, alpha(c, held ? 0.75f : 0.4f), 10);
            }
            g.rect(x + 6, y - 13, LW - 12, 26, c, 9);
        }
        for (int l = 0; l < 4; l++) g.text(lowerAscii(SDL_GetKeyName(cfg.keys[size_t(l)])), X + (float(l) + 0.5f) * LW, HIT + 52, 22, play.down[size_t(l)] ? TEXT : DIM, true, 0.5f, LW - 8);

        if (play.combo > 2) g.text(std::to_string(play.combo), W / 2, 250, 60, TEXT, true, 0.5f);
        static const char* kinds[]{"perfect", "great", "good", "miss"};
        static const Col kc[]{MINT, AMBER, TEXT, RED};
        float age = float(t - play.lastAt);
        if (play.lastKind >= 0 && age < 0.5f) {
            g.text(kinds[play.lastKind], W / 2, 305, 24, alpha(kc[play.lastKind], 1 - age * 2), true, 0.5f);
            if ((play.lastKind == 1 || play.lastKind == 2) && play.lastErr != 0) g.text(play.lastErr < 0 ? "early" : "late", W / 2, 332, 15, alpha(DIM, 1 - age * 2), false, 0.5f);
        }
        g.text(macro.levelName, 40, 46, 22, TEXT, true, 0, 360);
        g.text(songLoaded ? song.label() : "no song", 40, 74, 15, DIM, false, 0, 360);
        g.text(fmt("%.2f%%", play.acc()), W - 40, 50, 32, TEXT, true, 1);
        if (play.autoplay) g.text("watching", W - 40, 84, 15, AMBER, false, 1);
        float pr = float(std::clamp(t / std::max(1., play.endAt), 0., 1.));
        g.rect(40, 100, 300, 5, PANEL2, 2);
        g.rect(40, 100, 300 * pr, 5, MINT, 2);
        g.text("esc pause", 40, H - 62, 14, DIM);
        g.text("` restart", 40, H - 40, 14, DIM);
        g.text("- / = move the song, now " + fmt("%.3f", song.offset) + " s", W - 40, H - 40, 14, DIM, false, 1);
        if (t < 0 && !play.paused) g.text(std::to_string(int(std::ceil(-t))), W / 2, 400, 90, alpha(TEXT, 0.9f), true, 0.5f);

        if (play.paused) {
            g.rect(-2000, -2000, 6000, 6000, {10, 11, 14, 190});
            g.rect(W / 2 - 170, 250, 340, 290, PANEL, 18);
            g.text("paused", W / 2, 290, 28, TEXT, true, 0.5f);
            if (button("keep going", W / 2 - 140, 325, 280, 52, 1)) pause(false);
            else if (button("restart", W / 2 - 140, 389, 280, 52)) startPlay(play.autoplay);
            else if (button("quit", W / 2 - 140, 453, 280, 52)) { screen = Setup; }
        }
    }
    void resultsScreen() {
        g.text(macro.levelName, W / 2, 110, 28, TEXT, true, 0.5f, 1000);
        g.text(play.autoplay ? "it played itself" : newBest ? "new best" : "", W / 2, 148, 18, AMBER, true, 0.5f);
        g.text(fmt("%.2f%%", play.acc()), W / 2, 235, 86, TEXT, true, 0.5f);
        const char* k[]{"perfect", "great", "good", "miss"};
        const Col kc[]{MINT, AMBER, TEXT, RED};
        for (int i = 0; i < 4; i++) {
            float x = W / 2 - 330 + float(i) * 220;
            g.text(std::to_string(play.count[size_t(i)]), x, 350, 34, kc[i], true, 0.5f);
            g.text(k[i], x, 384, 16, DIM, false, 0.5f);
        }
        g.text("best combo " + std::to_string(play.maxCombo) + (play.count[3] == 0 ? ", full combo" : "") + (play.drops ? "    dropped holds " + std::to_string(play.drops) : ""), W / 2, 440, 18, TEXT, false, 0.5f);
        if (play.errN >= 10) {
            int ms = int(std::lround(play.errSum / play.errN * 1000));
            string m = ms == 0 ? "your timing is dead on" : "you hit " + std::to_string(std::abs(ms)) + " ms " + (ms > 0 ? "late" : "early") + " on average";
            g.text(m, W / 2, 490, 17, DIM, false, 0.5f);
            if (std::abs(ms) >= 4 && button("fix it for next time", W / 2 - 120, 514, 240, 42)) {
                cfg.latency = std::clamp(cfg.latency + ms, -300, 300); cfg.save();
                play.errN = 0; say("done, timing moved by " + std::to_string(ms) + " ms");
            }
        }
        if (button("again", W / 2 - 250, 610, 240, 60, 1)) startPlay(play.autoplay);
        else if (button("back", W / 2 + 10, 610, 240, 60)) screen = Setup;
    }
    void settings() {
        header("settings", true);
        if (screen != Settings) return;
        g.rect(320, 110, 640, 590, PANEL, 16);
        float x = 352, w = 576, y = 140;
        g.text("keys", x, y + 24, 17, DIM);
        for (int i = 0; i < 4; i++) {
            string n = rebinding == i ? "..." : lowerAscii(SDL_GetKeyName(cfg.keys[size_t(i)]));
            if (button(n, x + w - 304 + float(i) * 78, y, 70, 48, rebinding == i ? 2 : 0)) rebinding = i;
        }
        auto num = [&](const char* l, int& v, int step, int lo, int hi, const string& show) {
            y += 74;
            if (int d = stepper(l, show, x, y, w)) { v = std::clamp(v + d * step, lo, hi); cfg.save(); }
        };
        num("note speed", cfg.speed, 1, 8, 50, std::to_string(cfg.speed));
        num("timing (plus = you hear it late)", cfg.latency, 5, -300, 300, std::to_string(cfg.latency) + " ms");
        num("music", cfg.music, 5, 0, 100, std::to_string(cfg.music) + "%");
        num("hit sound", cfg.hits, 5, 0, 100, std::to_string(cfg.hits) + "%");
        y += 78;
        g.text("extra macro folders: " + std::to_string(cfg.folders.size()), x, y + 20, 17, DIM);
        if (!cfg.folders.empty() && button("forget them", x + w - 150, y, 150, 40)) { cfg.folders.clear(); cfg.save(); rescan(); }
        g.text("songs are kept in " + gd::dataDir() + "/songs", x, y + 66, 14, DIM, false, 0, w);
        g.text("f11 is fullscreen", x, y + 92, 14, DIM);
    }

    void key(const SDL_KeyboardEvent& e) {
        int k = e.keysym.sym;
        bool dn = e.type == SDL_KEYDOWN;
        if (dn && !e.repeat && k == SDLK_F11) {
            SDL_SetWindowFullscreen(g.win, SDL_GetWindowFlags(g.win) & SDL_WINDOW_FULLSCREEN_DESKTOP ? 0 : SDL_WINDOW_FULLSCREEN_DESKTOP);
            return;
        }
        if (screen == Playing) {
            // the event knows when the key really went down, which can be a few ms before this frame
            double t = audio.time() - double(SDL_GetTicks() - e.timestamp) / 1000 - double(cfg.latency) / 1000;
            if (!play.paused && !play.autoplay && !e.repeat)
                for (int l = 0; l < 4; l++) {
                    // by key position too, so dfjk works while the russian layout is on
                    bool same = k == cfg.keys[size_t(l)] || int(e.keysym.scancode) == int(SDL_GetScancodeFromName(SDL_GetKeyName(cfg.keys[size_t(l)])));
                    if (!same) continue;
                    if (dn) { if (play.press(l, t) && cfg.hits) audio.tick(); }
                    else play.release(l, t);
                    return;
                }
            if (!dn) return;
            if (k == SDLK_ESCAPE && !e.repeat) { if (play.paused) pause(false); else pause(true); }
            else if (e.keysym.scancode == SDL_SCANCODE_GRAVE && !e.repeat) startPlay(play.autoplay);
            else if (e.keysym.scancode == SDL_SCANCODE_MINUS) shiftSong(-0.005);
            else if (e.keysym.scancode == SDL_SCANCODE_EQUALS) shiftSong(0.005);
            return;
        }
        if (!dn) return;
        if (rebinding >= 0) {
            bool used = false;
            for (int i = 0; i < 4; i++) used |= i != rebinding && cfg.keys[size_t(i)] == k;
            bool special = e.keysym.scancode == SDL_SCANCODE_GRAVE || e.keysym.scancode == SDL_SCANCODE_MINUS || e.keysym.scancode == SDL_SCANCODE_EQUALS;
            if (k == SDLK_ESCAPE) rebinding = -1;
            else if (used || special) say(used ? "that key is already used" : "the game needs that key");
            else { cfg.keys[size_t(rebinding)] = k; rebinding = -1; cfg.save(); }
            return;
        }
        if (typing) {
            if (k == SDLK_BACKSPACE) {
                if (e.keysym.mod & KMOD_CTRL) query.clear();
                while (!query.empty() && (query.back() & 0xC0) == 0x80) query.pop_back();
                if (!query.empty()) query.pop_back();
            } else if (k == SDLK_RETURN || k == SDLK_KP_ENTER) doSearch();
            else if (k == SDLK_ESCAPE) typing = false;
            else if (e.keysym.scancode == SDL_SCANCODE_V && e.keysym.mod & KMOD_CTRL) {
                if (char* c = SDL_GetClipboardText()) { for (char* p = c; *p; p++) if (*p != '\n' && *p != '\r') query += *p; SDL_free(c); }
            }
            return;
        }
        if (k == SDLK_ESCAPE) { if (screen == Settings) screen = back; else if (screen == Results) screen = Setup; else if (screen == Setup) { screen = Home; songJob.reset(); searchJob.reset(); } }
        if (k == SDLK_RETURN && screen == Setup && !songJob) startPlay(false);
        else if (k == SDLK_RETURN && screen == Results) startPlay(play.autoplay);
    }

    int main(const string& open) {
        SDL_SetHint(SDL_HINT_VIDEO_HIGHDPI_DISABLED, "0");
        SDL_SetHint(SDL_HINT_APP_NAME, "gdfjk");
        SDL_SetHint(SDL_HINT_RENDER_SCALE_QUALITY, "1");
        setenv("SDL_VIDEO_X11_WMCLASS", "gdfjk", 0);
        if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_EVENTS) != 0) { std::cerr << "gdfjk: " << SDL_GetError() << "\n"; return 1; }
        string err;
        if (SDL_InitSubSystem(SDL_INIT_AUDIO) != 0 || !audio.open(err)) { noAudio = true; say("no sound device found, playing without sound"); }
        TTF_Init();
        SDL_GL_SetAttribute(SDL_GL_MULTISAMPLEBUFFERS, 1);
        SDL_GL_SetAttribute(SDL_GL_MULTISAMPLESAMPLES, 4);
        auto flags = SDL_WINDOW_RESIZABLE | SDL_WINDOW_ALLOW_HIGHDPI;
        auto make = [&] {
            g.win = SDL_CreateWindow("gdfjk", SDL_WINDOWPOS_CENTERED, SDL_WINDOWPOS_CENTERED, int(W), int(H), flags);
            g.ren = g.win ? SDL_CreateRenderer(g.win, -1, SDL_RENDERER_ACCELERATED | SDL_RENDERER_PRESENTVSYNC) : nullptr;
            if (g.win && !g.ren) g.ren = SDL_CreateRenderer(g.win, -1, 0);
            return g.ren != nullptr;
        };
        if (!make()) {  // some drivers don't do antialiasing
            if (g.win) SDL_DestroyWindow(g.win);
            SDL_GL_SetAttribute(SDL_GL_MULTISAMPLEBUFFERS, 0);
            SDL_GL_SetAttribute(SDL_GL_MULTISAMPLESAMPLES, 0);
            if (!make()) { std::cerr << "gdfjk: " << SDL_GetError() << "\n"; return 1; }
        }
        SDL_SetWindowMinimumSize(g.win, 640, 400);
        SDL_SetRenderDrawBlendMode(g.ren, SDL_BLENDMODE_BLEND);
        SDL_StartTextInput();
        rescan();
        if (!open.empty()) openAny(open);
        const bool debug = getenv("GDFJK_DEBUG");
        const double freq = double(SDL_GetPerformanceFrequency());
        uint64_t nextFrame = 0;
        bool vsync = true;
        auto handle = [&](SDL_Event& e) {
            switch (e.type) {
                case SDL_QUIT: quit = true; break;
                case SDL_MOUSEBUTTONDOWN: if (e.button.button == SDL_BUTTON_LEFT) click = true; break;
                case SDL_MOUSEWHEEL: wheel += e.wheel.preciseY; break;
                case SDL_KEYDOWN: case SDL_KEYUP: key(e.key); break;
                case SDL_TEXTINPUT: if (typing && screen == Setup && query.size() < 120) query += e.text.text; break;
                case SDL_DROPFILE: openAny(e.drop.file); SDL_free(e.drop.file); break;
                case SDL_WINDOWEVENT: if (e.window.event == SDL_WINDOWEVENT_FOCUS_LOST && screen == Playing && !play.autoplay) pause(true); break;
                default: break;
            }
        };
        while (!quit) {
            auto frameStart = SDL_GetPerformanceCounter();
            click = false;
            wheel = 0;
            SDL_Event e;
            while (SDL_PollEvent(&e)) handle(e);
            // sdl stamps keys when they are read, so waiting for the screen would make every press up to a frame late.
            // while playing, vsync is off and keys are read every millisecond between frames
            bool live = screen == Playing && !play.paused;
            if (live == vsync) { SDL_RenderSetVSync(g.ren, live ? 0 : 1); vsync = !live; nextFrame = 0; }
            if (live) {
                SDL_DisplayMode m{};
                SDL_GetWindowDisplayMode(g.win, &m);
                uint64_t step = uint64_t(freq / std::clamp(m.refresh_rate, 60, 360));
                while (!quit && SDL_GetPerformanceCounter() < nextFrame) if (SDL_WaitEventTimeout(&e, 1)) handle(e);
                auto n = SDL_GetPerformanceCounter();
                nextFrame = nextFrame + step > n ? nextFrame + step : n + step / 2;
            }
            jobs();
            g.begin();
            switch (screen) {
                case Home: home(); break;
                case Setup: setup(); break;
                case Playing: playing(); break;
                case Results: resultsScreen(); break;
                case Settings: settings(); break;
            }
            if (float a = float(now() - toastAt); a < 4) {
                float w2 = g.width(toast, 17) + 48, f = std::min(1.f, 4 - a);
                g.rect(W / 2 - w2 / 2, 738, w2, 44, alpha(TEXT, f), 22);
                g.text(toast, W / 2, 760, 17, alpha(INK, f), false, 0.5f);
            }
            SDL_RenderPresent(g.ren);
            double ms = double(SDL_GetPerformanceCounter() - frameStart) / freq * 1000;
            if (debug) std::cerr << "frame " << ms << "\n";
            if (!live && ms < 3) SDL_Delay(Uint32(3 - ms));  // in case vsync is off
        }
        cfg.save();
        audio.close();
        g.clear();
        SDL_DestroyWindow(g.win);
        SDL_Quit();
        return 0;
    }
};
}  // namespace

int main(int argc, char** argv) {
    string a = argc > 1 ? argv[1] : "";
    if (a == "--help" || a == "-h") { std::cout << "gdfjk [macro.gdr]          play a macro\ngdfjk --info macro.gdr     show what's in it\n"; return 0; }
    if (a == "--version") { std::cout << "gdfjk " GDFJK_VERSION "\n"; return 0; }
    if (a == "--info") {
        try {
            Macro m = loadMacro(argc > 2 ? argv[2] : "");
            auto n = makeChart(m, {});
            std::cout << "level: " << m.levelName << " (" << m.levelId << ")\nbot: " << m.bot << "\nformat: gdr" << m.format << "\nfps: " << m.fps << "\ninputs: " << m.inputs.size() << "\nnotes: " << n.size() << "\nlength: " << clockText(m.length()) << "\n";
            return 0;
        } catch (const std::exception& e) { std::cerr << "gdfjk: " << e.what() << "\n"; return 1; }
    }
    curl_global_init(CURL_GLOBAL_DEFAULT);
    signal(SIGPIPE, SIG_IGN);
    App* app = new App;
    app->cfg.load();
    int r = app->main(a);
    std::cout.flush();
    _exit(r);  // don't wait for downloads that are still running
}
