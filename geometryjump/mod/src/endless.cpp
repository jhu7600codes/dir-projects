// endless mode for the 1.0 gdps: 5 daily levels, 3 hourly levels and daily coins.
//
// everything runs inside the game: the lib hooks a few functions in libgame.so
// and calls the game's own exported functions, so no server changes are needed.
//
// levels are picked from a seeded page of an online search, the seed is the
// utc day (dailies) or utc hour (hourlies), so every player gets the same set
// as long as that search page doesn't change under them.
#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>

#include <algorithm>
#include <string>
#include <vector>

#include "hook.h"

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "endless", __VA_ARGS__)

// ---------------------------------------------------------------- settings

namespace cfg {
const int kDailyCount = 5;
const int kHourlyCount = 3;
// game search types: 1 = most downloaded, 2 = most liked, 3 = trending, 4 = recent
const int kDailySearchType = 2;
const int kHourlySearchType = 1;
// picks come from one of the first N pages (10 levels a page)
const int kDailyPages = 10;
const int kHourlyPages = 10;
// daily coin lifetimes
const long kHourlyCoinLife = 24 * 3600;     // beating an hourly level
const long kDailyCoinLife = 7 * 24 * 3600;  // beating all 5 dailies
// main menu button, offset from the top-right corner (in points)
const float kButtonFromRight = 38.f;
const float kButtonFromTop = 38.f;
const float kButtonScale = 1.f;
const char* kButtonSprite = "GJ_endlessBtn_001.png";
const int kAlertTag = 7701;
}  // namespace cfg

// ---------------------------------------------------------------- game types

struct CCPoint { float x, y; };
struct CCSize { float w, h; };
struct ccColor3B { uint8_t r, g, b; };

// gnustl (gcc 4.x) copy-on-write std::string, which is what libgame.so uses.
// the object is a single pointer to the chars, with a header in front of them.
struct GnuString { char* p; };
static GnuString make_gnu_string(const char* s) {
  size_t n = strlen(s);
  // header: length, capacity, refcount (0 = one owner). it is never freed by us,
  // the game frees its own copies when their refcount drops, so this tiny leak
  // per menu tap is on purpose.
  char* rep = static_cast<char*>(malloc(12 + n + 1));
  uint32_t hdr[3] = {static_cast<uint32_t>(n), static_cast<uint32_t>(n), 0};
  memcpy(rep, hdr, 12);
  memcpy(rep + 12, s, n + 1);
  return GnuString{rep + 12};
}

// ---------------------------------------------------------------- game functions

namespace game {
void* lib = nullptr;

void* (*Director_shared)();
void (*Director_getWinSize)(CCSize* out, void* director);  // sret first on arm
void (*Director_replaceScene)(void* director, void* scene);
void* (*TransitionFade_create)(float t, void* scene, const ccColor3B* color);

void* (*Sprite_create)(const char* file);
void* (*ButtonSprite_create)(const char* text);
void* (*Menu_create)();
void* (*MenuItemSpriteExtra_create)(void* sprite, void* sel_sprite, void* target, void* fn, int adj);
void (*Node_addChild)(void* parent, void* child);
void (*Node_addChildZ)(void* parent, void* child, int z);
void (*Node_setPosition)(void* node, const CCPoint* pos);
void (*Node_setScale)(void* node, float s);
void (*Node_setTag)(void* node, int tag);
int (*Node_getTag)(void* node);

void* (*Array_create)();
void (*Array_addObject)(void* arr, void* obj);
unsigned (*Array_count)(void* arr);
void* (*Array_objectAtIndex)(void* arr, unsigned i);

void* (*Alert_create)(void* protocol, const char* title, const char* desc, const char* btn1, const char* btn2);
void (*Alert_show)(void* alert);

void* (*SearchObject_create)(int type, GnuString* str, GnuString* diff, GnuString* len, int page);
int (*SearchObject_getType)(void* obj);
int (*SearchObject_getPage)(void* obj);
void* (*LevelBrowser_scene)(void* searchObject);

int (*Level_getID)(void* level);

template <typename T>
bool sym(T& out, const char* name) {
  out = reinterpret_cast<T>(dlsym(lib, name));
  if (!out) LOG("missing symbol %s", name);
  return out != nullptr;
}

bool load() {
  lib = dlopen("libgame.so", RTLD_NOW | RTLD_NOLOAD);
  if (!lib) lib = dlopen("libgame.so", RTLD_NOW);
  if (!lib) { LOG("can't open libgame.so: %s", dlerror()); return false; }
  bool ok = true;
  ok &= sym(Director_shared, "_ZN7cocos2d10CCDirector14sharedDirectorEv");
  ok &= sym(Director_getWinSize, "_ZN7cocos2d10CCDirector10getWinSizeEv");
  ok &= sym(Director_replaceScene, "_ZN7cocos2d10CCDirector12replaceSceneEPNS_7CCSceneE");
  ok &= sym(TransitionFade_create, "_ZN7cocos2d16CCTransitionFade6createEfPNS_7CCSceneERKNS_10_ccColor3BE");
  ok &= sym(Sprite_create, "_ZN7cocos2d8CCSprite6createEPKc");
  ok &= sym(ButtonSprite_create, "_ZN12ButtonSprite6createEPKc");
  ok &= sym(Menu_create, "_ZN7cocos2d6CCMenu6createEv");
  ok &= sym(MenuItemSpriteExtra_create, "_ZN21CCMenuItemSpriteExtra6createEPN7cocos2d6CCNodeES2_PNS0_8CCObjectEMS3_FvS4_E");
  ok &= sym(Node_addChild, "_ZN7cocos2d6CCNode8addChildEPS0_");
  ok &= sym(Node_addChildZ, "_ZN7cocos2d6CCNode8addChildEPS0_i");
  ok &= sym(Node_setPosition, "_ZN7cocos2d6CCNode11setPositionERKNS_7CCPointE");
  ok &= sym(Node_setScale, "_ZN7cocos2d6CCNode8setScaleEf");
  ok &= sym(Node_setTag, "_ZN7cocos2d6CCNode6setTagEi");
  ok &= sym(Node_getTag, "_ZN7cocos2d6CCNode6getTagEv");
  ok &= sym(Array_create, "_ZN7cocos2d7CCArray6createEv");
  ok &= sym(Array_addObject, "_ZN7cocos2d7CCArray9addObjectEPNS_8CCObjectE");
  ok &= sym(Array_count, "_ZN7cocos2d7CCArray5countEv");
  ok &= sym(Array_objectAtIndex, "_ZN7cocos2d7CCArray13objectAtIndexEj");
  ok &= sym(Alert_create, "_ZN12FLAlertLayer6createEP20FLAlertLayerProtocolPKcS3_S3_S3_");
  ok &= sym(Alert_show, "_ZN12FLAlertLayer4showEv");
  ok &= sym(SearchObject_create, "_ZN14GJSearchObject6createE10SearchTypeSsSsSsi");
  ok &= sym(SearchObject_getType, "_ZNK14GJSearchObject7getTypeEv");
  ok &= sym(SearchObject_getPage, "_ZNK14GJSearchObject7getPageEv");
  ok &= sym(LevelBrowser_scene, "_ZN17LevelBrowserLayer5sceneEP14GJSearchObject");
  ok &= sym(Level_getID, "_ZNK11GJGameLevel10getLevelIDEv");
  return ok;
}
}  // namespace game

// offsets found by disassembling 1.0 (see README)
static const int kMenuLayerAlertProtocol = 0x13C;     // MenuLayer -> FLAlertLayerProtocol base
static const int kLevelBrowserSearchObject = 0x150;   // LevelBrowserLayer::m_searchObject

// ---------------------------------------------------------------- save data

enum Mode { kNone = 0, kDaily = 1, kHourly = 2 };

struct State {
  std::vector<long> coins;  // expiry times (unix seconds)
  long dPeriod = -1;        // utc day the daily picks belong to
  std::vector<int> dPicks, dBeaten;
  bool dRewarded = false;
  long hPeriod = -1;  // utc hour the hourly picks belong to
  std::vector<int> hPicks, hBeaten;
};

static State g_state;
static std::string g_savePath;
static Mode g_openMode = kNone;  // which endless browser is open
static int g_openType = -1, g_openPage = -1;

static long now() { return static_cast<long>(time(nullptr)); }
static long today() { return now() / 86400; }
static long thisHour() { return now() / 3600; }

static bool has(const std::vector<int>& v, int x) { return std::find(v.begin(), v.end(), x) != v.end(); }

static void readInts(char* rest, std::vector<int>& out) {
  out.clear();
  for (char* tok = strtok(rest, " \n"); tok; tok = strtok(nullptr, " \n")) out.push_back(atoi(tok));
}

static void writeInts(FILE* f, const char* key, long period, const std::vector<int>& v) {
  fprintf(f, "%s %ld", key, period);
  for (int x : v) fprintf(f, " %d", x);
  fprintf(f, "\n");
}

static void dropExpired() {
  long t = now();
  auto& c = g_state.coins;
  c.erase(std::remove_if(c.begin(), c.end(), [t](long e) { return e <= t; }), c.end());
}

static void rollPeriods() {
  if (g_state.dPeriod != today()) {
    g_state.dPeriod = today();
    g_state.dPicks.clear();
    g_state.dBeaten.clear();
    g_state.dRewarded = false;
  }
  if (g_state.hPeriod != thisHour()) {
    g_state.hPeriod = thisHour();
    g_state.hPicks.clear();
    g_state.hBeaten.clear();
  }
}

static void loadState() {
  State s;
  FILE* f = fopen(g_savePath.c_str(), "r");
  if (f) {
    char line[1024];
    while (fgets(line, sizeof line, f)) {
      char key[16];
      long period = 0;
      int used = 0;
      if (sscanf(line, "%15s %ld %n", key, &period, &used) < 2) continue;
      char* rest = line + used;
      if (!strcmp(key, "coin")) s.coins.push_back(period);
      else if (!strcmp(key, "dpick")) { s.dPeriod = period; readInts(rest, s.dPicks); }
      else if (!strcmp(key, "dbeat")) readInts(rest, s.dBeaten);
      else if (!strcmp(key, "drun")) s.dRewarded = atoi(rest) != 0;
      else if (!strcmp(key, "hpick")) { s.hPeriod = period; readInts(rest, s.hPicks); }
      else if (!strcmp(key, "hbeat")) readInts(rest, s.hBeaten);
    }
    fclose(f);
  }
  g_state = s;
  dropExpired();
  rollPeriods();
}

static void saveState() {
  dropExpired();
  std::string tmp = g_savePath + ".tmp";
  FILE* f = fopen(tmp.c_str(), "w");
  if (!f) { LOG("can't write %s", tmp.c_str()); return; }
  for (long e : g_state.coins) fprintf(f, "coin %ld\n", e);
  writeInts(f, "dpick", g_state.dPeriod, g_state.dPicks);
  writeInts(f, "dbeat", g_state.dPeriod, g_state.dBeaten);
  fprintf(f, "drun %ld %d\n", g_state.dPeriod, g_state.dRewarded ? 1 : 0);
  writeInts(f, "hpick", g_state.hPeriod, g_state.hPicks);
  writeInts(f, "hbeat", g_state.hPeriod, g_state.hBeaten);
  fclose(f);
  rename(tmp.c_str(), g_savePath.c_str());
}

static std::string findSavePath() {
  char pkg[256] = {0};
  FILE* f = fopen("/proc/self/cmdline", "r");
  if (f) { fread(pkg, 1, sizeof pkg - 1, f); fclose(f); }
  char* colon = strchr(pkg, ':');  // strip ":process" suffixes
  if (colon) *colon = 0;
  std::string dir = std::string("/data/data/") + pkg + "/files";
  mkdir(dir.c_str(), 0700);
  return dir + "/endless_mode.txt";
}

// ---------------------------------------------------------------- picking

// small deterministic rng so every phone picks the same levels
static uint32_t mix(uint32_t x) {
  x ^= x >> 16; x *= 0x7feb352d;
  x ^= x >> 15; x *= 0x846ca68b;
  x ^= x >> 16;
  return x;
}

struct Rng {
  uint32_t s;
  explicit Rng(uint32_t seed) : s(mix(seed) | 1) {}
  uint32_t next() { s ^= s << 13; s ^= s >> 17; s ^= s << 5; return s; }
};

static uint32_t seedFor(Mode m, long period) {
  return mix(static_cast<uint32_t>(period) * 2654435761u + static_cast<uint32_t>(m) * 40503u + 0x6a756d70u);
}

static int pageFor(Mode m, long period) {
  int pages = m == kDaily ? cfg::kDailyPages : cfg::kHourlyPages;
  return static_cast<int>(mix(seedFor(m, period) ^ 0x9e3779b9u) % pages);
}

// ---------------------------------------------------------------- ui text

static std::string timeLeft(long secs) {
  char b[32];
  if (secs >= 3600) snprintf(b, sizeof b, "%ldh %ldm", secs / 3600, (secs % 3600) / 60);
  else snprintf(b, sizeof b, "%ldm", std::max(1L, secs / 60));
  return b;
}

static std::string menuText() {
  loadState();
  long t = now();
  int dDone = 0, hDone = 0;
  for (int id : g_state.dPicks) dDone += has(g_state.dBeaten, id);
  for (int id : g_state.hPicks) hDone += has(g_state.hBeaten, id);
  int dTotal = g_state.dPicks.empty() ? cfg::kDailyCount : static_cast<int>(g_state.dPicks.size());
  int hTotal = g_state.hPicks.empty() ? cfg::kHourlyCount : static_cast<int>(g_state.hPicks.size());

  char b[512];
  std::string s;
  snprintf(b, sizeof b, "<cy>Daily Coins: %d</c>\n", static_cast<int>(g_state.coins.size()));
  s += b;
  if (!g_state.coins.empty()) {
    long soonest = *std::min_element(g_state.coins.begin(), g_state.coins.end());
    s += "next one fades in " + timeLeft(soonest - t) + "\n";
  }
  snprintf(b, sizeof b, "<cg>Daily run</c>: %d/%d%s, new in %s\n", dDone, dTotal,
           g_state.dRewarded ? " (done!)" : "", timeLeft((today() + 1) * 86400 - t).c_str());
  s += b;
  snprintf(b, sizeof b, "<cl>Hourly</c>: %d/%d, new in %s", hDone, hTotal,
           timeLeft((thisHour() + 1) * 3600 - t).c_str());
  s += b;
  return s;
}

static void popup(const char* title, const std::string& text) {
  void* a = game::Alert_create(nullptr, title, text.c_str(), "OK", nullptr);
  if (a) game::Alert_show(a);
}

// ---------------------------------------------------------------- opening the browser

static void openEndless(Mode m) {
  loadState();
  long period = m == kDaily ? today() : thisHour();
  int type = m == kDaily ? cfg::kDailySearchType : cfg::kHourlySearchType;
  int page = pageFor(m, period);

  g_openMode = m;
  g_openType = type;
  g_openPage = page;

  GnuString str = make_gnu_string("");
  GnuString diff = make_gnu_string("-");
  GnuString len = make_gnu_string("-");
  void* search = game::SearchObject_create(type, &str, &diff, &len, page);
  void* scene = game::LevelBrowser_scene(search);
  ccColor3B black = {0, 0, 0};
  void* fade = game::TransitionFade_create(0.5f, scene, &black);
  game::Director_replaceScene(game::Director_shared(), fade);
}

static bool isOurBrowser(void* browser) {
  if (g_openMode == kNone || !browser) return false;
  void* search = *reinterpret_cast<void**>(static_cast<char*>(browser) + kLevelBrowserSearchObject);
  if (!search) return false;
  return game::SearchObject_getType(search) == g_openType && game::SearchObject_getPage(search) == g_openPage;
}

// ---------------------------------------------------------------- hooks

static int (*orig_MenuLayer_init)(void*);
static void (*orig_MenuLayer_alertClicked)(void*, void*, bool);
static void (*orig_Browser_setup)(void*, void*);
static void (*orig_Browser_next)(void*);
static void (*orig_Browser_prev)(void*);
static void (*orig_Level_savePercentage)(void*, int, bool);

// menu button callback: called as (target->*selector)(sender)
static void onEndlessButton(void* menuLayer, void* /*sender*/) {
  std::string text = menuText();
  void* protocol = static_cast<char*>(menuLayer) + kMenuLayerAlertProtocol;
  void* a = game::Alert_create(protocol, "Endless Mode", text.c_str(), "Hourly", "Daily");
  if (!a) return;
  game::Node_setTag(a, cfg::kAlertTag);
  game::Alert_show(a);
}

static int hook_MenuLayer_init(void* self) {
  int ok = orig_MenuLayer_init(self);
  if (!ok) return ok;
  g_openMode = kNone;

  void* sprite = game::Sprite_create(cfg::kButtonSprite);
  if (!sprite) sprite = game::ButtonSprite_create("Endless");
  if (!sprite) return ok;
  game::Node_setScale(sprite, cfg::kButtonScale);

  void* item = game::MenuItemSpriteExtra_create(sprite, nullptr, self,
                                                reinterpret_cast<void*>(&onEndlessButton), 0);
  void* menu = game::Menu_create();
  if (!item || !menu) return ok;
  game::Node_addChild(menu, item);

  CCSize win;
  game::Director_getWinSize(&win, game::Director_shared());
  CCPoint pos = {win.w - cfg::kButtonFromRight, win.h - cfg::kButtonFromTop};
  game::Node_setPosition(menu, &pos);
  game::Node_addChildZ(self, menu, 10);
  return ok;
}

static void hook_MenuLayer_alertClicked(void* self, void* alert, bool btn2) {
  if (alert && game::Node_getTag(alert) == cfg::kAlertTag) {
    openEndless(btn2 ? kDaily : kHourly);
    return;
  }
  orig_MenuLayer_alertClicked(self, alert, btn2);
}

// filter the downloaded page down to today's / this hour's picks
static void hook_Browser_setup(void* self, void* levels) {
  if (!levels || !isOurBrowser(self)) { orig_Browser_setup(self, levels); return; }

  loadState();
  Mode m = g_openMode;
  long period = m == kDaily ? today() : thisHour();
  unsigned want = m == kDaily ? cfg::kDailyCount : cfg::kHourlyCount;
  std::vector<int>& picks = m == kDaily ? g_state.dPicks : g_state.hPicks;

  unsigned n = game::Array_count(levels);
  std::vector<void*> objs(n);
  std::vector<int> ids(n);
  for (unsigned i = 0; i < n; i++) {
    objs[i] = game::Array_objectAtIndex(levels, i);
    ids[i] = game::Level_getID(objs[i]);
  }

  // keep earlier picks for this period if the page still has them,
  // so progress doesn't reset when likes shuffle the page a bit
  std::vector<unsigned> chosen;
  for (int id : picks)
    for (unsigned i = 0; i < n; i++)
      if (ids[i] == id) chosen.push_back(i);

  if (chosen.empty()) {
    std::vector<unsigned> idx(n);
    for (unsigned i = 0; i < n; i++) idx[i] = i;
    Rng r(seedFor(m, period));
    for (unsigned i = n; i > 1; i--) std::swap(idx[i - 1], idx[r.next() % i]);
    chosen.assign(idx.begin(), idx.begin() + std::min(want, n));
    std::sort(chosen.begin(), chosen.end());
    picks.clear();
    for (unsigned i : chosen) picks.push_back(ids[i]);
    saveState();
    LOG("new %s picks for %ld: %zu levels from page %d", m == kDaily ? "daily" : "hourly", period,
        picks.size(), g_openPage);
  }

  void* filtered = game::Array_create();
  for (unsigned i : chosen) game::Array_addObject(filtered, objs[i]);
  orig_Browser_setup(self, filtered);
}

static void hook_Browser_next(void* self) { if (!isOurBrowser(self)) orig_Browser_next(self); }
static void hook_Browser_prev(void* self) { if (!isOurBrowser(self)) orig_Browser_prev(self); }

// called with 100 and practice=false when a level is beaten for real
static void hook_Level_savePercentage(void* level, int percent, bool practice) {
  orig_Level_savePercentage(level, percent, practice);
  if (percent < 100 || practice || !level) return;

  int id = game::Level_getID(level);
  if (id <= 0) return;
  loadState();

  std::string msg;
  if (has(g_state.hPicks, id) && !has(g_state.hBeaten, id)) {
    g_state.hBeaten.push_back(id);
    g_state.coins.push_back(now() + cfg::kHourlyCoinLife);
    msg += "Hourly level beaten!\n+1 <cy>Daily Coin</c> (lasts 1 day)";
  }
  if (has(g_state.dPicks, id) && !has(g_state.dBeaten, id)) {
    g_state.dBeaten.push_back(id);
    bool all = !g_state.dPicks.empty();
    for (int p : g_state.dPicks) all = all && has(g_state.dBeaten, p);
    if (all && !g_state.dRewarded) {
      g_state.dRewarded = true;
      g_state.coins.push_back(now() + cfg::kDailyCoinLife);
      if (!msg.empty()) msg += "\n";
      msg += "Daily run complete!\n+1 <cy>Daily Coin</c> (lasts 1 week)";
    } else if (msg.empty()) {
      int done = 0;
      for (int p : g_state.dPicks) done += has(g_state.dBeaten, p);
      char b[64];
      snprintf(b, sizeof b, "Daily level beaten! %d/%d", done, static_cast<int>(g_state.dPicks.size()));
      msg = b;
    }
  }
  saveState();
  if (!msg.empty()) popup("Endless Mode", msg);
}

// ---------------------------------------------------------------- setup

template <typename F>
static bool hook(const char* name, F replacement, F& original) {
  void* target = dlsym(game::lib, name);
  if (!target) { LOG("hook target missing: %s", name); return false; }
  void* tramp = hook_thumb(target, reinterpret_cast<void*>(replacement));
  if (!tramp) { LOG("hook failed: %s", name); return false; }
  original = reinterpret_cast<F>(tramp);
  return true;
}

static bool g_started = false;

static void start() {
  if (g_started) return;
  g_started = true;
  if (!game::load()) { LOG("endless mode disabled, symbols missing"); return; }
  g_savePath = findSavePath();
  loadState();

  hook("_ZN9MenuLayer4initEv", hook_MenuLayer_init, orig_MenuLayer_init);
  hook("_ZN9MenuLayer15FLAlert_ClickedEP12FLAlertLayerb", hook_MenuLayer_alertClicked, orig_MenuLayer_alertClicked);
  hook("_ZN17LevelBrowserLayer17setupLevelBrowserEPN7cocos2d7CCArrayE", hook_Browser_setup, orig_Browser_setup);
  hook("_ZN17LevelBrowserLayer10onNextPageEv", hook_Browser_next, orig_Browser_next);
  hook("_ZN17LevelBrowserLayer10onPrevPageEv", hook_Browser_prev, orig_Browser_prev);
  hook("_ZN11GJGameLevel14savePercentageEib", hook_Level_savePercentage, orig_Level_savePercentage);
  LOG("endless mode ready, save at %s", g_savePath.c_str());
}

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM*, void*) {
  start();
  return JNI_VERSION_1_4;
}
