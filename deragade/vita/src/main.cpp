// sdl shell for the vita (landscape, touch + buttons) and a linux test build (landscape window, mouse + keys)
#include "host.hpp"
#include "log.hpp"
#include "sdlgfx.hpp"
#include <atomic>
#include <cstdarg>
#include <cstdio>
#include <dirent.h>
#include <fstream>
#include <sstream>
#include <sys/stat.h>
#ifdef __vita__
#include <psp2/kernel/processmgr.h>
#include <psp2/net/http.h>
#include <psp2/net/net.h>
#include <psp2/net/netctl.h>
#include <psp2/sysmodule.h>
#endif

using namespace drg;

#ifdef __vita__
// the default main thread stack on the vita is tiny; the game objects and sdl want more
extern "C" { unsigned int sceUserMainThreadStackSize = 4 * 1024 * 1024; }
#endif

// startup log, so a crash on hardware says how far it got (ux0:data/deragade/log.txt on vita)
using drg::dlog;

#ifdef __vita__
static const std::string DATA = "ux0:data/deragade/";
static const std::string ASSETS = "app0:assets/";
#else
static std::string DATA;
static std::string ASSETS = "assets/";
#endif

static void mkdirs(const std::string& p) {
    std::string cur;
    for (size_t i = 0; i < p.size(); i++) {
        cur += p[i];
        if (p[i] == '/') mkdir(cur.c_str(), 0777);
    }
    mkdir(p.c_str(), 0777);
}

/** key=value file, rewritten on every change (it's tiny). safe across threads */
class KvStore : public Store {
public:
    explicit KvStore(std::string path) : path_(std::move(path)) {
        std::ifstream in(path_);
        std::string line;
        while (std::getline(in, line)) {
            auto eq = line.find('=');
            if (eq != std::string::npos) m_[line.substr(0, eq)] = line.substr(eq + 1);
        }
    }
    int64_t getLong(const std::string& k, int64_t def) override {
        std::lock_guard<std::mutex> l(mu_);
        auto it = m_.find(k);
        return it == m_.end() ? def : strtoll(it->second.c_str(), nullptr, 10);
    }
    void putLong(const std::string& k, int64_t v) override { put(k, std::to_string(v)); }
    std::string getString(const std::string& k, const std::string& def) override {
        std::lock_guard<std::mutex> l(mu_);
        auto it = m_.find(k);
        return it == m_.end() ? def : it->second;
    }
    void putString(const std::string& k, const std::string& v) override {
        std::string clean;
        for (char c : v) if (c != '\n' && c != '\r') clean += c;
        put(k, clean);
    }
private:
    std::string path_;
    std::map<std::string, std::string> m_;
    std::mutex mu_;
    void put(const std::string& k, const std::string& v) {
        std::lock_guard<std::mutex> l(mu_);
        m_[k] = v;
        std::ofstream out(path_, std::ios::trunc);
        for (auto& kv : m_) out << kv.first << "=" << kv.second << "\n";
    }
};

class DirFiles : public Files {
public:
    explicit DirFiles(std::string root) : root_(std::move(root)) {}
    static std::string safe(const std::string& n) {
        std::string s;
        for (char c : n) s += (isalnum((unsigned char)c) || c == '_' || c == '.' || c == '-') ? c : '_';
        return s;
    }
    std::string dir(const std::string& d) { std::string p = root_ + d; mkdirs(p); return p + "/"; }
    std::vector<std::string> list(const std::string& d) override {
        std::vector<std::string> v;
        if (DIR* dp = opendir(dir(d).c_str())) {
            while (dirent* e = readdir(dp)) { std::string n = e->d_name; if (n != "." && n != "..") v.push_back(n); }
            closedir(dp);
        }
        std::sort(v.begin(), v.end());
        return v;
    }
    bool read(const std::string& d, const std::string& name, std::string& out) override {
        std::ifstream in(dir(d) + safe(name), std::ios::binary);
        if (!in) return false;
        std::stringstream ss; ss << in.rdbuf(); out = ss.str();
        return true;
    }
    void write(const std::string& d, const std::string& name, const std::string& text) override {
        std::ofstream out(dir(d) + safe(name), std::ios::binary | std::ios::trunc); out << text;
    }
    void remove(const std::string& d, const std::string& name) override { std::remove((dir(d) + safe(name)).c_str()); }
private:
    std::string root_;
};

// ---------------------------------------------------------------- audio

static std::atomic<int64_t> g_rendered{0};
static Synth* g_synth = nullptr;
static const int AUDIO_FRAMES = 512;
static bool g_audioDevice = false;
static Uint32 g_silentStart = 0;

static void audioCb(void*, Uint8* stream, int len) {
    int n = len / 2;
    if (g_synth) g_synth->render(reinterpret_cast<int16_t*>(stream), n);
    else SDL_memset(stream, 0, len);
    g_rendered += n;
}

static int64_t playedFrames() {
    if (!g_audioDevice) return int64_t(SDL_GetTicks() - g_silentStart) * 44100 / 1000; // no sound card: wall clock
    return std::max<int64_t>(0, g_rendered.load() - AUDIO_FRAMES);
}

// ---------------------------------------------------------------- screen mapping

// landscape everywhere: the vita screen is 960x544, the game lays its arena on its side itself
static const int LW = 960, LH = 544;
static int g_winW = LW, g_winH = LH;     // window size (what mouse / touch report in)
static int g_outW = LW, g_outH = LH;     // drawable size (can differ on hi-dpi)

/** window pixel -> drawable pixel */
static void toLogical(float sx, float sy, float& lx, float& ly) {
    lx = sx * float(g_outW) / g_winW; ly = sy * float(g_outH) / g_winH;
}

// ---------------------------------------------------------------- screenshots

static void savePng(SDL_Renderer* r, SDL_Texture* target, const std::string& path) {
    SDL_SetRenderTarget(r, target);
    SDL_Surface* s = SDL_CreateRGBSurfaceWithFormat(0, LW, LH, 32, SDL_PIXELFORMAT_ARGB8888);
    SDL_RenderReadPixels(r, nullptr, SDL_PIXELFORMAT_ARGB8888, s->pixels, s->pitch);
    SDL_SaveBMP(s, path.c_str());
    SDL_FreeSurface(s);
}

static int runShots(const std::string& out) {
    SDL_setenv("SDL_VIDEODRIVER", "dummy", 1);
    SDL_Init(SDL_INIT_VIDEO | SDL_INIT_TIMER);
    TTF_Init();
    mkdirs(out);
    SDL_Window* win = SDL_CreateWindow("shots", 0, 0, LW, LH, SDL_WINDOW_HIDDEN);
    SDL_Renderer* ren = SDL_CreateRenderer(win, -1, SDL_RENDERER_SOFTWARE | SDL_RENDERER_TARGETTEXTURE);
    SDL_Texture* target = SDL_CreateTexture(ren, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_TARGET, LW, LH);
    std::string data = out + "/data/";
    mkdirs(data);
    KvStore store(data + "settings.txt");
    DirFiles files(data);
    g_silentStart = SDL_GetTicks();
    Platform pf{&store, &files, 1, true, playedFrames, 44100};
    GameHost host(pf);
    host.layout(LW, LH);
    SdlGfx gfx(ren, ASSETS + "display.ttf");
    auto shot = [&](const std::string& name, double seconds, std::function<void()> before) {
        before();
        for (double t = 0; t < seconds; t += 1 / 60.0) {
            SDL_SetRenderTarget(ren, target);
            gfx.begin(LW, LH);
            host.frame(gfx, 1 / 60.0); gfx.end();
            SDL_Delay(16);
        }
        savePng(ren, target, out + "/" + name + ".bmp");
        printf("wrote %s\n", name.c_str());
    };
    shot("01-title", 2.0, [] {});
    shot("01b-title-select", 0.4, [&] { host.ui.key(Key::DOWN); host.ui.key(Key::DOWN); });
    shot("01c-story", 0.5, [&] { host.session.progress.setStoryCleared(5); host.ui.open(Screen::STORY); });
    shot("01d-scene", 3.0, [&] { host.ui.showScene(*Story::before(7), [] {}); });
    host.session.progress.setStoryCleared(0);
    shot("02-levels", 0.5, [&] { host.ui.open(Screen::LEVELS); });
    shot("03-settings", 0.5, [&] { host.ui.open(Screen::SETTINGS); });
    host.game.cheats.invincible = true;
    shot("05-run", 9.0, [&] { host.ui.playNow([&] { host.session.startLevel(0); }); });
    host.game.cheats.unlockAll = true;
    shot("07-boss", 14.0, [&] { host.ui.playNow([&] { host.session.startLevel(3); }); });
    shot("08-pause", 0.3, [&] { host.ui.pause(); });
    host.ui.leaveRun();
    host.game.cheats = Cheats();
    shot("10-editor", 1.0, [&] { host.ui.editor.newLevel(); });
    shot("11-level-settings", 0.5, [&] { host.ui.open(Screen::LEVEL_SETTINGS); });
    shot("13-create-list", 0.5, [&] { host.ui.open(Screen::CREATE); });
    shot("14-online", 4.0, [&] { host.ui.open(Screen::ONLINE); });
    // livearea art for the vpk: the app icon and a startup card
    {
        SDL_Texture* ic = SDL_CreateTexture(ren, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_TARGET, 128, 128);
        SDL_SetRenderTarget(ren, ic);
        SDL_SetRenderDrawColor(ren, 9, 8, 18, 255); SDL_RenderClear(ren);
        gfx.begin(128, 128);
        Art::appIcon(gfx, 128);
        gfx.end();
        SDL_Surface* s = SDL_CreateRGBSurfaceWithFormat(0, 128, 128, 32, SDL_PIXELFORMAT_ARGB8888);
        SDL_RenderReadPixels(ren, nullptr, SDL_PIXELFORMAT_ARGB8888, s->pixels, s->pitch);
        SDL_SaveBMP(s, (out + "/icon0.bmp").c_str());
        SDL_FreeSurface(s);
    }
    {
        SDL_Texture* bg = SDL_CreateTexture(ren, SDL_PIXELFORMAT_ARGB8888, SDL_TEXTUREACCESS_TARGET, 840, 500);
        SDL_SetRenderTarget(ren, bg);
        SDL_SetRenderDrawColor(ren, 9, 8, 18, 255); SDL_RenderClear(ren);
        gfx.begin(840, 500);
        Art::logo(gfx, 420, 230, 110, 0.6);
        gfx.end();
        SDL_Surface* s = SDL_CreateRGBSurfaceWithFormat(0, 840, 500, 32, SDL_PIXELFORMAT_ARGB8888);
        SDL_RenderReadPixels(ren, nullptr, SDL_PIXELFORMAT_ARGB8888, s->pixels, s->pitch);
        SDL_SaveBMP(s, (out + "/bg.bmp").c_str());
        SDL_FreeSurface(s);
    }
    return 0;
}

// ---------------------------------------------------------------- main

#ifdef __vita__
static void netInit() {
    sceSysmoduleLoadModule(SCE_SYSMODULE_NET);
    static char mem[1024 * 1024];
    SceNetInitParam p{mem, sizeof mem, 0};
    sceNetInit(&p);
    sceNetCtlInit();
    sceSysmoduleLoadModule(SCE_SYSMODULE_HTTP);
    sceSysmoduleLoadModule(SCE_SYSMODULE_SSL);
    sceHttpInit(1024 * 1024);
}
#endif

int main(int argc, char** argv) {
#ifndef __vita__
    for (int i = 1; i + 1 < argc; i++) if (std::string(argv[i]) == "--shots") return runShots(argv[i + 1]);
    const char* xdg = getenv("XDG_DATA_HOME");
    const char* home = getenv("HOME");
    DATA = std::string(xdg && *xdg ? xdg : std::string(home ? home : ".") + "/.local/share") + "/deragade-sdl/";
    if (const char* a = getenv("DERAGADE_ASSETS")) ASSETS = a;
#endif
    mkdirs(DATA);
#ifdef __vita__
    drg::logPath = DATA + "log.txt";
    if (FILE* f = fopen(drg::logPath.c_str(), "w")) fclose(f);   // fresh log each launch
    dlog("deragade starting");
    netInit();
    dlog("net ok");
    LevelApi::caFile = ASSETS + "cacert.pem";
#endif
    if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_AUDIO | SDL_INIT_GAMECONTROLLER | SDL_INIT_TIMER) != 0) { dlog("sdl init failed: %s", SDL_GetError()); return 1; }
    dlog("sdl init ok");
    if (TTF_Init() != 0) dlog("ttf init failed: %s", TTF_GetError());
#ifdef __vita__
    const Uint32 winFlags = 0;
    const bool desktop = false;
#else
    const Uint32 winFlags = SDL_WINDOW_RESIZABLE | SDL_WINDOW_ALLOW_HIGHDPI;
    const bool desktop = true;
#endif
    SDL_Window* win = SDL_CreateWindow("deragade", SDL_WINDOWPOS_CENTERED, SDL_WINDOWPOS_CENTERED, LW, LH, winFlags);
    if (!win) { dlog("window failed: %s", SDL_GetError()); return 1; }
    dlog("window ok");
    for (int i = 0; i < SDL_GetNumRenderDrivers(); i++) { SDL_RendererInfo ri; if (SDL_GetRenderDriverInfo(i, &ri) == 0) dlog("render driver %d: %s", i, ri.name); }
#ifdef __vita__
    SDL_SetHint(SDL_HINT_RENDER_DRIVER, "VITA gxm");   // the native one, not vitagl
#endif
    SDL_Renderer* ren = SDL_CreateRenderer(win, -1, SDL_RENDERER_ACCELERATED | SDL_RENDERER_PRESENTVSYNC);
    if (!ren) { dlog("accelerated renderer failed: %s", SDL_GetError()); ren = SDL_CreateRenderer(win, -1, 0); }
    if (!ren) { dlog("renderer failed: %s", SDL_GetError()); return 1; }
    { SDL_RendererInfo ri; SDL_GetRendererInfo(ren, &ri); dlog("renderer: %s", ri.name); }

    KvStore store(DATA + "settings.txt");
    DirFiles files(DATA);
    g_silentStart = SDL_GetTicks();
    Platform pf{&store, &files, 1, desktop, playedFrames, 44100};

    SDL_AudioSpec want{}, have{};
    want.freq = 44100; want.format = AUDIO_S16SYS; want.channels = 1; want.samples = AUDIO_FRAMES; want.callback = audioCb;
    SDL_AudioDeviceID dev = SDL_OpenAudioDevice(nullptr, 0, &want, &have, 0);
    g_audioDevice = dev != 0;
    if (dev) dlog("audio ok: %d hz, %d frames", have.freq, have.samples); else dlog("no audio: %s", SDL_GetError());

    // on the heap: it's big, and the vita's main stack isn't
    GameHost& host = *new GameHost(pf);
    dlog("game ok");
    g_synth = &host.synth;
    if (dev) SDL_PauseAudioDevice(dev, 0);
    SDL_GetWindowSize(win, &g_winW, &g_winH);
    SDL_GetRendererOutputSize(ren, &g_outW, &g_outH);
    host.layout(g_outW, g_outH);
    SdlGfx gfx(ren, ASSETS + "display.ttf");
    if (FILE* ff = fopen((ASSETS + "display.ttf").c_str(), "rb")) { fclose(ff); dlog("font found"); } else dlog("font missing at %s", (ASSETS + "display.ttf").c_str());
    dlog("output %dx%d", g_outW, g_outH);

    SDL_GameController* pad = nullptr;
    for (int i = 0; i < SDL_NumJoysticks(); i++) if (SDL_IsGameController(i)) { pad = SDL_GameControllerOpen(i); break; }
    if (desktop) SDL_StartTextInput();

    bool running = true, mouseDown = false;
    int frames = 0;
    Uint64 last = SDL_GetPerformanceCounter();
    bool held[8] = {};
    while (running) {
        SDL_Event e;
        while (SDL_PollEvent(&e)) {
            float lx, ly;
            switch (e.type) {
            case SDL_QUIT: running = false; break;
            case SDL_WINDOWEVENT:
                if (e.window.event == SDL_WINDOWEVENT_SIZE_CHANGED) { g_winW = e.window.data1; g_winH = e.window.data2; SDL_GetRendererOutputSize(ren, &g_outW, &g_outH); host.layout(g_outW, g_outH); }
                if (e.window.event == SDL_WINDOWEVENT_FOCUS_LOST) host.appPaused();
                break;
            case SDL_FINGERDOWN: case SDL_FINGERMOTION: case SDL_FINGERUP: {
                if (desktop) break; // desktop: the mouse events cover it
                if (e.tfinger.touchId != SDL_GetTouchDevice(0)) break; // only the front screen, the rear touchpad just gets in the way
                lx = e.tfinger.x * g_outW; ly = e.tfinger.y * g_outH;
                int id = int(e.tfinger.fingerId);
                if (e.type == SDL_FINGERDOWN) host.pointerDown(id, lx, ly);
                else if (e.type == SDL_FINGERMOTION) host.pointerMove(id, lx, ly);
                else host.pointerUp(id, lx, ly, SDL_GetNumTouchFingers(e.tfinger.touchId) <= 0);
                break;
            }
            case SDL_MOUSEBUTTONDOWN:
                if (e.button.which == SDL_TOUCH_MOUSEID) break;
                toLogical(float(e.button.x), float(e.button.y), lx, ly); mouseDown = true; host.mouseDown(lx, ly); break;
            case SDL_MOUSEBUTTONUP:
                if (e.button.which == SDL_TOUCH_MOUSEID) break;
                toLogical(float(e.button.x), float(e.button.y), lx, ly); mouseDown = false; host.mouseUp(lx, ly); break;
            case SDL_MOUSEMOTION:
                if (e.motion.which == SDL_TOUCH_MOUSEID) break;
                toLogical(float(e.motion.x), float(e.motion.y), lx, ly); host.mouseMove(lx, ly, mouseDown); break;
            case SDL_MOUSEWHEEL: host.scroll(-float(e.wheel.y)); break;
            case SDL_TEXTINPUT: if (host.typing()) for (const char* p = e.text.text; *p; p++) host.typed(*p); break;
            case SDL_KEYDOWN: {
                SDL_Keycode k = e.key.keysym.sym;
                bool ctrl = (e.key.keysym.mod & KMOD_CTRL) != 0;
                if (host.typing()) {
                    if (k == SDLK_ESCAPE) host.back();
                    else if (k == SDLK_RETURN) host.typed('\n');
                    else if (k == SDLK_BACKSPACE) host.typed('\b');
                    break;
                }
                if (k == SDLK_ESCAPE) host.back();
                else if (k == SDLK_SPACE || k == SDLK_LSHIFT) { host.dashKey(); host.key(Key::SPACE); }
                else if (k == SDLK_DELETE || k == SDLK_BACKSPACE) host.key(Key::DELETE_);
                else if (k == SDLK_RETURN) host.key(Key::ENTER);
                else if (k == SDLK_z && ctrl) host.key((e.key.keysym.mod & KMOD_SHIFT) ? Key::REDO : Key::UNDO);
                else if (k == SDLK_y && ctrl) host.key(Key::REDO);
                else if (k == SDLK_c && ctrl) host.key(Key::COPY);
                else if (k == SDLK_v && ctrl) host.key(Key::PASTE);
                else if (k == SDLK_p) host.key(Key::PLAY);
                else if (k == SDLK_LEFT) host.key(Key::LEFT);
                else if (k == SDLK_RIGHT) host.key(Key::RIGHT);
                else if (k == SDLK_UP) host.key(Key::UP);
                else if (k == SDLK_DOWN) host.key(Key::DOWN);
                break;
            }
            case SDL_CONTROLLERBUTTONDOWN: {
                switch (e.cbutton.button) {
                case SDL_CONTROLLER_BUTTON_A: case SDL_CONTROLLER_BUTTON_X: case SDL_CONTROLLER_BUTTON_LEFTSHOULDER: case SDL_CONTROLLER_BUTTON_RIGHTSHOULDER:
                    host.dashKey(); host.key(Key::SPACE); break;           // cross / square / L / R
                case SDL_CONTROLLER_BUTTON_B: host.back(); break;          // circle
                case SDL_CONTROLLER_BUTTON_START: host.back(); break;      // start pauses (back from a run = pause)
                case SDL_CONTROLLER_BUTTON_Y: host.key(Key::PLAY); break;  // triangle: play from cursor in the editor
                case SDL_CONTROLLER_BUTTON_BACK: host.key(Key::UNDO); break; // select: undo in the editor
                case SDL_CONTROLLER_BUTTON_DPAD_UP: host.key(Key::UP); break;      // menus (the stick / d-pad still steer in a run)
                case SDL_CONTROLLER_BUTTON_DPAD_DOWN: host.key(Key::DOWN); break;
                }
                break;
            }
            }
        }
        // steering from the d-pad / left stick (and wasd on desktop), in screen directions
        double sx = 0, sy = 0;
        if (pad) {
            double ax = SDL_GameControllerGetAxis(pad, SDL_CONTROLLER_AXIS_LEFTX) / 32767.0, ay = SDL_GameControllerGetAxis(pad, SDL_CONTROLLER_AXIS_LEFTY) / 32767.0;
            if (std::hypot(ax, ay) > 0.25) { sx = ax; sy = ay; }
            if (SDL_GameControllerGetButton(pad, SDL_CONTROLLER_BUTTON_DPAD_RIGHT)) sx = 1;
            if (SDL_GameControllerGetButton(pad, SDL_CONTROLLER_BUTTON_DPAD_LEFT)) sx = -1;
            if (SDL_GameControllerGetButton(pad, SDL_CONTROLLER_BUTTON_DPAD_DOWN)) sy = 1;
            if (SDL_GameControllerGetButton(pad, SDL_CONTROLLER_BUTTON_DPAD_UP)) sy = -1;
        }
        if (desktop && !host.typing()) {
            const Uint8* ks = SDL_GetKeyboardState(nullptr);
            if (ks[SDL_SCANCODE_D]) sx = 1;
            if (ks[SDL_SCANCODE_A]) sx = -1;
            if (ks[SDL_SCANCODE_S]) sy = 1;
            if (ks[SDL_SCANCODE_W]) sy = -1;
        }
        double gx = sx, gy = sy;
        bool now[2] = {gx != 0, gy != 0};
        if (now[0] || now[1] || held[0] || held[1]) host.keyDir(gx, gy);
        held[0] = now[0]; held[1] = now[1];

        Uint64 t = SDL_GetPerformanceCounter();
        double dt = std::min(0.05, double(t - last) / SDL_GetPerformanceFrequency());
        last = t;

        // straight to the screen, no offscreen texture or rotation needed any more
        SDL_RenderSetClipRect(ren, nullptr);
        gfx.begin(float(g_outW), float(g_outH));
        host.frame(gfx, dt);
        gfx.end();
        SDL_RenderPresent(ren);
        if (++frames <= 3 || frames == 120) dlog("frame %d ok", frames);
    }
    if (dev) SDL_CloseAudioDevice(dev);
    g_synth = nullptr;
    SDL_Quit();
#ifdef __vita__
    sceKernelExitProcess(0);
#endif
    return 0;
}
