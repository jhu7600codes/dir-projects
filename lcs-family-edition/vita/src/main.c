/*
 * LFVitaH - liberty family vita helper
 *
 * the native vita version of the liberty family helper. everything is
 * inside the vpk, so you don't need the psp helper at all:
 *   - installs lcsfamily, cheat device, nativeres and remastered controls
 *   - turns every plugin in game.txt on/off with one button
 *   - sets the chair/bleep text mode
 *   - shows the lcsfamily log
 *
 * ms0: on the psp side is ux0:pspemu/ on the vita side.
 */
#include <psp2/appmgr.h>
#include <psp2/ctrl.h>
#include <psp2/display.h>
#include <psp2/io/dirent.h>
#include <psp2/io/fcntl.h>
#include <psp2/io/stat.h>
#include <psp2/kernel/processmgr.h>
#include <psp2/kernel/sysmem.h>
#include <psp2/power.h>
#include <psp2/promoterutil.h>
#include <psp2/sysmodule.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "font.h"
#include "bubble_info.h"

#define SCREEN_W 960
#define SCREEN_H 544
#define COLS (SCREEN_W / FONT_W)

#define PSPEMU    "ux0:pspemu"
#define SEPLUGINS PSPEMU "/seplugins"
#define GAME_TXT  SEPLUGINS "/game.txt"
#define LFH_DIR   PSPEMU "/LFH"
#define FILES     "app0:files"

/* colors are ABGR */
/* liberty city at night: sunset sky, skyline, gold + pink hud */
#define C_BG     0xFF180A10
#define C_TEXT   0xFFFFFFFF
#define C_DIM    0xFFC8B8B0
#define C_TITLE  0xFF30C8FF
#define C_SEL    0xFFFFFFFF
#define C_GOOD   0xFF50E870
#define C_BAD    0xFF4848FF
#define C_BAR    0xFF000000
#define C_PINK   0xFF9028E8
#define C_EDGE   0xFF000000

/* ------------------------------------------------------------------ screen */

static uint32_t *fb[2];
static SceUID fb_block[2];
static int cur;

static void screen_init(void)
{
    const int size = 2 * 1024 * 1024; /* 960*544*4 rounded up to 256kb blocks */
    for (int i = 0; i < 2; i++) {
        fb_block[i] = sceKernelAllocMemBlock("fb", SCE_KERNEL_MEMBLOCK_TYPE_USER_CDRAM_RW, size, NULL);
        sceKernelGetMemBlockBase(fb_block[i], (void **)&fb[i]);
    }
}

static void screen_flip(void)
{
    SceDisplayFrameBuf f;
    memset(&f, 0, sizeof f);
    f.size = sizeof f;
    f.base = fb[cur];
    f.pitch = SCREEN_W;
    f.pixelformat = SCE_DISPLAY_PIXELFORMAT_A8B8G8R8;
    f.width = SCREEN_W;
    f.height = SCREEN_H;
    sceDisplaySetFrameBuf(&f, SCE_DISPLAY_SETBUF_NEXTFRAME);
    sceDisplayWaitVblankStart();
    cur ^= 1;
}

static void fill(int x, int y, int w, int h, uint32_t c)
{
    for (int j = y; j < y + h && j < SCREEN_H; j++)
        for (int i = x; i < x + w && i < SCREEN_W; i++)
            fb[cur][j * SCREEN_W + i] = c;
}

static void glyph(int x0, int y0, int c, int scale, uint32_t color)
{
    if (c < 32 || c > 126) c = '?';
    const uint16_t *g = font_data[c - 32];
    for (int y = 0; y < FONT_H; y++)
        for (int x = 0; x < FONT_W; x++)
            if (g[y] & (1 << (FONT_W - 1 - x))) {
                int px = x0 + x * scale, py = y0 + y * scale;
                for (int j = 0; j < scale; j++)
                    for (int i = 0; i < scale; i++)
                        if (px + i >= 0 && px + i < SCREEN_W && py + j >= 0 && py + j < SCREEN_H)
                            fb[cur][(py + j) * SCREEN_W + px + i] = color;
            }
}

/* chunky hud text: black outline all around, then the color on top */
static void text_px(int x0, int y0, int scale, uint32_t color, const char *str)
{
    int o = scale + 1;
    for (int k = 0; str[k]; k++) {
        int x = x0 + k * FONT_W * scale;
        for (int dy = -o; dy <= o; dy += o)
            for (int dx = -o; dx <= o; dx += o)
                if (dx || dy) glyph(x + dx, y0 + dy, (unsigned char)str[k], scale, C_EDGE);
    }
    for (int k = 0; str[k]; k++)
        glyph(x0 + k * FONT_W * scale, y0, (unsigned char)str[k], scale, color);
}

static uint32_t *bg;

static uint32_t mix(int r0, int g0, int b0, int r1, int g1, int b1, int t, int n)
{
    int r = r0 + (r1 - r0) * t / n, g = g0 + (g1 - g0) * t / n, b = b0 + (b1 - b0) * t / n;
    return 0xFF000000 | (b << 16) | (g << 8) | r;
}

/* sunset over the city, drawn once */
static void make_bg(void)
{
    static uint32_t buf[SCREEN_W * SCREEN_H];
    bg = buf;
    const int hz = 470;
    for (int y = 0; y < SCREEN_H; y++) {
        uint32_t c = y < hz ? mix(14, 8, 34, 130, 40, 78, y, hz) : mix(130, 40, 78, 200, 90, 60, y - hz, SCREEN_H - hz);
        for (int x = 0; x < SCREEN_W; x++) buf[y * SCREEN_W + x] = c;
    }
    /* skyline: buildings with lit windows, same every time */
    unsigned seed = 1997;
    for (int x = 0; x < SCREEN_W;) {
        seed = seed * 1103515245 + 12345;
        int w = 30 + (seed >> 16) % 50;
        int h = 50 + (seed >> 8) % 110;
        if ((seed >> 20) % 7 == 0) h += 60; /* a tall one now and then */
        int top = SCREEN_H - h;
        for (int y = top; y < SCREEN_H; y++)
            for (int i = x; i < x + w && i < SCREEN_W; i++) buf[y * SCREEN_W + i] = 0xFF140A0A;
        for (int wy = top + 8; wy < SCREEN_H - 6; wy += 12)
            for (int wx = x + 5; wx < x + w - 6; wx += 10) {
                seed = seed * 1103515245 + 12345;
                if ((seed >> 16) % 3) continue;
                for (int j = 0; j < 5; j++)
                    for (int i = 0; i < 4 && wx + i < SCREEN_W; i++)
                        buf[(wy + j) * SCREEN_W + wx + i] = 0xFF40B8E8;
            }
        x += w + 2;
    }
}

static void draw_bg(void)
{
    memcpy(fb[cur], bg, SCREEN_W * SCREEN_H * 4);
}

static void draw_header(const char *sub)
{
    fill(0, 0, SCREEN_W, 46, C_BAR);
    fill(0, 46, SCREEN_W, 3, C_PINK);
    text_px(12, 0, 2, C_TITLE, "LFVitaH");
    text_px(12 + 8 * FONT_W * 2, 22, 1, C_DIM, sub);
}

/* highlight bar behind a menu row, like a pause menu */
static void sel_bar(int row)
{
    fill(FONT_W, row * FONT_H, 27 * FONT_W, FONT_H, C_PINK);
    fill(FONT_W, row * FONT_H, 4, FONT_H, C_TITLE);
}

/* text at a column/row grid position */
static void text(int col, int row, uint32_t color, const char *fmt, ...)
{
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof buf, fmt, ap);
    va_end(ap);
    if ((int)strlen(buf) > COLS - col) buf[COLS - col > 0 ? COLS - col : 0] = 0;
    /* thin 1px outline so it reads on top of the sky */
    int x0 = col * FONT_W, y0 = row * FONT_H;
    for (int k = 0; buf[k]; k++) {
        int c = (unsigned char)buf[k];
        if (c == ' ') continue;
        glyph(x0 + k * FONT_W + 1, y0 + 1, c, 1, C_EDGE);
        glyph(x0 + k * FONT_W - 1, y0, c, 1, C_EDGE);
        glyph(x0 + k * FONT_W + 1, y0, c, 1, C_EDGE);
        glyph(x0 + k * FONT_W, y0 + 1, c, 1, C_EDGE);
        glyph(x0 + k * FONT_W, y0 - 1, c, 1, C_EDGE);
        glyph(x0 + k * FONT_W, y0, c, 1, color);
    }
}

/* ------------------------------------------------------------------ files */

static char status[128] = "hi! x = do it, o = exit, up/down = move";
static uint32_t status_color = C_DIM;

static void set_status(uint32_t color, const char *msg)
{
    snprintf(status, sizeof status, "%s", msg);
    status_color = color;
}

static int exists(const char *p)
{
    SceIoStat st;
    return sceIoGetstat(p, &st) >= 0;
}

static SceOff file_size(const char *p)
{
    SceIoStat st;
    if (sceIoGetstat(p, &st) < 0) return -1;
    return st.st_size;
}

static int last_err;

/* returns 0 on success, otherwise the vita error code is kept in last_err */
static int copy_file(const char *src, const char *dst)
{
    /* already there with the same size? then it's installed, don't touch it */
    SceOff ss = file_size(src);
    if (ss >= 0 && ss == file_size(dst)) return 0;

    SceUID in = sceIoOpen(src, SCE_O_RDONLY, 0);
    if (in < 0) { last_err = in; return -1; }
    SceUID out = sceIoOpen(dst, SCE_O_WRONLY | SCE_O_CREAT | SCE_O_TRUNC, 0777);
    if (out < 0) { /* old copy in the way (made by the psp side?): delete it and retry */
        sceIoRemove(dst);
        out = sceIoOpen(dst, SCE_O_WRONLY | SCE_O_CREAT | SCE_O_TRUNC, 0777);
    }
    if (out < 0) { last_err = out; sceIoClose(in); return -1; }
    static char buf[64 * 1024];
    int n, res = 0;
    while ((n = sceIoRead(in, buf, sizeof buf)) > 0) {
        int w = sceIoWrite(out, buf, n);
        if (w != n) { last_err = w; res = -1; break; }
    }
    if (n < 0) { last_err = n; res = -1; }
    sceIoClose(in);
    sceIoClose(out);
    return res;
}

static char last_fail[64];

static int copy_tree(const char *src, const char *dst)
{
    SceUID d = sceIoDopen(src);
    if (d < 0) { last_err = d; snprintf(last_fail, sizeof last_fail, "open %s", src + 10); return -1; }
    sceIoMkdir(dst, 0777);
    SceIoDirent e;
    int n = 0;
    while (sceIoDread(d, &e) > 0) {
        if (e.d_name[0] == '.') continue;
        char a[512], b[512];
        snprintf(a, sizeof a, "%s/%s", src, e.d_name);
        snprintf(b, sizeof b, "%s/%s", dst, e.d_name);
        if (SCE_S_ISDIR(e.d_stat.st_mode)) n += copy_tree(a, b) > 0 ? 1 : 0;
        else if (copy_file(a, b) == 0) n++;
        else snprintf(last_fail, sizeof last_fail, "%.40s", e.d_name);
    }
    sceIoDclose(d);
    return n;
}

/* ------------------------------------------------------------------ game.txt */

#define MAX_LINES 32
static char lines[MAX_LINES][256];
static int nlines;

static void gametxt_load(void)
{
    nlines = 0;
    FILE *f = fopen(GAME_TXT, "r");
    if (!f) return;
    char l[256];
    while (nlines < MAX_LINES && fgets(l, sizeof l, f)) {
        l[strcspn(l, "\r\n")] = 0;
        if (!l[0]) continue;
        strcpy(lines[nlines++], l);
    }
    fclose(f);
}

static void gametxt_save(void)
{
    sceIoMkdir(SEPLUGINS, 0777);
    FILE *f = fopen(GAME_TXT, "w");
    if (!f) return;
    for (int i = 0; i < nlines; i++) fprintf(f, "%s\n", lines[i]);
    fclose(f);
}

static int gametxt_find(const char *needle)
{
    for (int i = 0; i < nlines; i++)
        if (strstr(lines[i], needle)) return i;
    return -1;
}

static int line_on(int i)
{
    size_t n = strlen(lines[i]);
    return n && lines[i][n - 1] == '1';
}

static void line_toggle(int i)
{
    size_t n = strlen(lines[i]);
    if (!n) return;
    char last = lines[i][n - 1];
    if (last == '1') lines[i][n - 1] = '0';
    else if (last == '0') lines[i][n - 1] = '1';
    else if (n + 2 < sizeof lines[i]) strcat(lines[i], " 0");
}

/* short name for a plugin line: just the file name */
static const char *line_name(int i)
{
    static char name[64];
    const char *s = lines[i], *slash = strrchr(s, '/');
    if (slash) s = slash + 1;
    int k = 0;
    while (s[k] && s[k] != ' ' && k < 40) { name[k] = s[k]; k++; }
    name[k] = 0;
    if (!strcmp(name, "lcsfamily.prx")) return "lcsfamily (chairs)";
    if (!strcmp(name, "cdr_compat_loader.prx")) return "cheat device";
    if (!strcmp(name, "gta_native.prx")) return "nativeres (hd)";
    if (!strcmp(name, "gta_remastered.prx")) return "remastered controls";
    return name;
}

/* adds a plugin line if missing. cheat device must load before nativeres */
static void gametxt_add(const char *line, const char *needle)
{
    if (gametxt_find(needle) >= 0 || nlines >= MAX_LINES) return;
    strcpy(lines[nlines++], line);
    int nat = gametxt_find("gta_native.prx");
    if (nat >= 0 && nat != nlines - 1) {
        char tmp[256];
        strcpy(tmp, lines[nat]);
        for (int i = nat; i < nlines - 1; i++) strcpy(lines[i], lines[i + 1]);
        strcpy(lines[nlines - 1], tmp);
    }
}

/* ------------------------------------------------------------------ settings */

static const char *modes[] = { "chair", "bleep", "off" };
static int mode = 0, scan8 = 1;

static void config_load(void)
{
    FILE *f = fopen(LFH_DIR "/config.txt", "r");
    if (!f) return;
    char l[64];
    while (fgets(l, sizeof l, f)) {
        for (int i = 0; i < 3; i++) {
            char want[32];
            snprintf(want, sizeof want, "text=%s", modes[i]);
            if (!strncmp(l, want, strlen(want))) mode = i;
        }
        if (!strncmp(l, "scan8=1", 7)) scan8 = 1;
        if (!strncmp(l, "scan8=0", 7)) scan8 = 0;
    }
    fclose(f);
}

static void config_save(void)
{
    sceIoMkdir(LFH_DIR, 0777);
    FILE *f = fopen(LFH_DIR "/config.txt", "w");
    if (!f) { set_status(C_BAD, "couldn't save settings :("); return; }
    fprintf(f, "text=%s\nscan8=%d\n", modes[mode], scan8);
    fclose(f);
    if (!exists(LFH_DIR "/words.txt")) copy_file(FILES "/words.txt", LFH_DIR "/words.txt");
    set_status(C_GOOD, "saved! restart lcs to use it");
}

/* ------------------------------------------------------------------ install */

static char failed[200];
static void rm_tree(const char *path);
static void passed(const char *big, const char *small);

static void note_fail(const char *what)
{
    if (strlen(failed) + strlen(what) + 3 < sizeof failed) {
        if (failed[0]) strcat(failed, ", ");
        strcat(failed, what);
    }
}

static void install_all(void)
{
    failed[0] = 0;
    sceIoMkdir(SEPLUGINS, 0777);
    sceIoMkdir(LFH_DIR, 0777);
    sceIoMkdir(PSPEMU "/PSP", 0777);
    sceIoMkdir(PSPEMU "/PSP/PLUGINS", 0777);
    sceIoMkdir(PSPEMU "/PSP/SAVEDATA", 0777);
    sceIoMkdir(PSPEMU "/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS", 0777); /* радио стул */

    const char *prx[] = { "lcsfamily.prx", "gta_remastered.prx", "gta_native.prx" };
    for (int i = 0; i < 3; i++) {
        char a[128], b[128];
        snprintf(a, sizeof a, FILES "/%s", prx[i]);
        snprintf(b, sizeof b, SEPLUGINS "/%s", prx[i]);
        if (!exists(a)) { note_fail(prx[i]); note_fail("(not in vpk)"); continue; }
        if (copy_file(a, b) < 0 || !exists(b)) {
            char what[64];
            snprintf(what, sizeof what, "%s %08X", prx[i], (unsigned)last_err);
            note_fail(what);
        }
    }
    if (copy_tree(FILES "/cheatdevice_remastered", PSPEMU "/PSP/PLUGINS/cheatdevice_remastered") <= 0 ||
        !exists(PSPEMU "/PSP/PLUGINS/cheatdevice_remastered/cdr_compat_loader.prx"))
    {
        char what[64];
        snprintf(what, sizeof what, "cheat device %08X %s", (unsigned)last_err, last_fail);
        note_fail(what);
    }
    if (!exists(LFH_DIR "/words.txt")) copy_file(FILES "/words.txt", LFH_DIR "/words.txt");

    /* bubble art for adrenaline bubbles manager: it reads ux0:ABM/<game id>/ */
    sceIoMkdir("ux0:ABM", 0777);
    /* never overwrite art that's already there (like your own custom art) */
    rm_tree("ux0:ABM/ULUS10041");
    if (copy_tree(FILES "/abm/ULUS10041", "ux0:ABM/ULUS10041") <= 0) note_fail("bubble art");

    gametxt_load();
    gametxt_add("ms0:/seplugins/lcsfamily.prx 1", "lcsfamily.prx");
    gametxt_add("ms0:PSP/PLUGINS/cheatdevice_remastered/cdr_compat_loader.prx 1", "cdr_compat_loader.prx");
    gametxt_add("ms0:/seplugins/gta_remastered.prx 1", "gta_remastered.prx");
    /* nativeres starts off: it needs force high memory off, full cheat device needs it on */
    gametxt_add("ms0:/seplugins/gta_native.prx 0", "gta_native.prx");
    gametxt_save();
    config_save();

    if (failed[0]) {
        char msg[240];
        snprintf(msg, sizeof msg, "failed: %s", failed);
        set_status(C_BAD, msg);
    } else {
        set_status(C_GOOD, "all installed! now press make lcs bubble");
        passed("INSTALL PASSED!", "+100 chairs");
    }
}

/* ------------------------------------------------------------------ bubble */

#define ADR_MODS   "ux0:app/PSPEMUCFW/sce_module"
#define ADR_BACKUP "ux0:data/LFVitaH/adrenaline_v7_backup"
#define PKG_DIR    "ux0:data/LFVitaH/pkg"
#define LCS_EBOOT  PSPEMU "/PSP/GAME/ULUS10041/EBOOT.PBP"

enum { BOOTER_OK, BOOTER_MISSING, BOOTER_UNKNOWN, BOOTER_NO_ADRENALINE };
static int booter_state;

static int check_booter(void)
{
    SceOff k = file_size(ADR_MODS "/adrenaline_kernel.skprx");
    if (k < 0) return BOOTER_NO_ADRENALINE;
    if (exists(ADR_MODS "/adrbubblebooter.suprx") &&
        k == file_size(FILES "/booter/abm_v7/adrenaline_kernel.skprx"))
        return BOOTER_OK;
    if (k == STOCK_V7_ADRENALINE_KERNEL &&
        file_size(ADR_MODS "/adrenaline_user.suprx") == STOCK_V7_ADRENALINE_USER)
        return BOOTER_MISSING;
    return BOOTER_UNKNOWN; /* some other adrenaline: don't touch it */
}

static void rm_tree(const char *path)
{
    SceUID d = sceIoDopen(path);
    if (d < 0) { sceIoRemove(path); return; }
    SceIoDirent e;
    while (sceIoDread(d, &e) > 0) {
        if (!strcmp(e.d_name, ".") || !strcmp(e.d_name, "..")) continue;
        char p[512];
        snprintf(p, sizeof p, "%s/%s", path, e.d_name);
        if (SCE_S_ISDIR(e.d_stat.st_mode)) rm_tree(p);
        else sceIoRemove(p);
    }
    sceIoDclose(d);
    sceIoRmdir(path);
}

/* big centered message screen, returns 1 for x, 0 for o */
static int ask(uint32_t color, const char *l1, const char *l2, const char *l3, const char *l4, const char *keys)
{
    SceCtrlData pad, old;
    sceCtrlPeekBufferPositive(0, &old, 1);
    for (;;) {
        draw_bg();
        draw_header("liberty family vita helper");
        text(3, 4, color, "%s", l1);
        if (l2) text(3, 6, C_TEXT, "%s", l2);
        if (l3) text(3, 7, C_TEXT, "%s", l3);
        if (l4) text(3, 8, C_TEXT, "%s", l4);
        text(3, 12, C_SEL, "%s", keys);
        screen_flip();
        sceCtrlPeekBufferPositive(0, &pad, 1);
        unsigned press = pad.buttons & ~old.buttons;
        old = pad;
        if (press & SCE_CTRL_CROSS) return 1;
        if (press & SCE_CTRL_CIRCLE) return 0;
    }
}

static void busy(const char *msg)
{
    for (int i = 0; i < 2; i++) { /* both framebuffers */
        draw_bg();
        draw_header("working...");
        text(3, 10, C_TITLE, "%s", msg);
        text(3, 12, C_DIM, "don't turn off the vita");
        screen_flip();
    }
}

/* big gold banner when something worked, gone after ~2s or a button */
static void passed(const char *big, const char *small)
{
    SceCtrlData pad;
    for (int f = 0; f < 120; f++) {
        draw_bg();
        int sc = 3, w = strlen(big) * FONT_W * sc;
        fill(0, 170, SCREEN_W, 130, 0xFF000000);
        fill(0, 170, SCREEN_W, 3, C_PINK);
        fill(0, 297, SCREEN_W, 3, C_PINK);
        text_px((SCREEN_W - w) / 2, 180, sc, C_TITLE, big);
        text_px((SCREEN_W - (int)strlen(small) * FONT_W) / 2, 260, 1, C_TEXT, small);
        screen_flip();
        sceCtrlPeekBufferPositive(0, &pad, 1);
        if (f > 20 && pad.buttons) break;
    }
}

static void reboot_prompt(void)
{
    if (ask(C_BAD, "REBOOT NEEDED",
            "adrenaline's modules changed. they only work after a full reboot.",
            "save anything you have open first.", NULL,
            "x = reboot now     o = later"))
        scePowerRequestColdReset();
}

static void install_booter(void)
{
    busy("installing bubble support into adrenaline...");
    /* back up the stock adrenaline v7 modules first */
    sceIoMkdir("ux0:data", 0777);
    sceIoMkdir("ux0:data/LFVitaH", 0777);
    if (!exists(ADR_BACKUP "/adrenaline_kernel.skprx"))
        copy_tree(ADR_MODS, ADR_BACKUP);
    int n = copy_tree(FILES "/booter/abm_v7", ADR_MODS);
    booter_state = check_booter();
    if (n <= 0 || booter_state != BOOTER_OK) {
        set_status(C_BAD, "booter install failed, adrenaline untouched or restorable");
        return;
    }
    set_status(C_GOOD, "bubble support installed, reboot to use it");
    reboot_prompt();
}

static void restore_adrenaline(void)
{
    if (!exists(ADR_BACKUP "/adrenaline_kernel.skprx")) { set_status(C_BAD, "no backup found"); return; }
    if (!ask(C_BAD, "restore stock adrenaline v7 modules?",
             "this removes bubble support again.", NULL, NULL, "x = restore     o = cancel"))
        return;
    busy("restoring adrenaline...");
    sceIoRemove(ADR_MODS "/adrbubblebooter.suprx");
    sceIoRemove(ADR_MODS "/bootconv.suprx");
    /* copy_file skips same-size files, so remove the modified ones first */
    const char *m[] = { "adrenaline_kernel.skprx", "adrenaline_user.suprx", "adrenaline_vsh.suprx" };
    for (int i = 0; i < 3; i++) {
        char p[128];
        snprintf(p, sizeof p, ADR_MODS "/%s", m[i]);
        sceIoRemove(p);
    }
    copy_tree(ADR_BACKUP, ADR_MODS);
    booter_state = check_booter();
    set_status(C_GOOD, "stock adrenaline restored");
    reboot_prompt();
}

static int load_paf(void)
{
    static uint32_t argp[] = { 0x180000, -1, -1, 1, -1, -1 };
    int result = -1;
    SceSysmoduleOpt opt;
    opt.flags = sizeof(opt);
    opt.result = &result;
    opt.unused[0] = -1;
    opt.unused[1] = -1;
    return sceSysmoduleLoadModuleInternalWithArg(SCE_SYSMODULE_INTERNAL_PAF, sizeof(argp), argp, &opt);
}

static void unload_paf(void)
{
    SceSysmoduleOpt opt;
    memset(&opt, 0, sizeof(opt));
    sceSysmoduleUnloadModuleInternalWithArg(SCE_SYSMODULE_INTERNAL_PAF, 0, NULL, &opt);
}

/* copies one art file into the bubble, from your art if it's there */
static void bubble_art(const char *name, const char *dst)
{
    char a[160], b[160];
    /* your art is bundled in the vpk, always use that one */
    snprintf(a, sizeof a, FILES "/abm/ULUS10041/%s", name);
    if (!exists(a)) snprintf(a, sizeof a, "ux0:ABM/ULUS10041/%s", name);
    snprintf(b, sizeof b, PKG_DIR "/%s", dst);
    if (copy_file(a, b) < 0 || !exists(b)) {
        char what[64];
        snprintf(what, sizeof what, "%s %08X", name, (unsigned)last_err);
        note_fail(what);
    }
}

static void make_bubble(void)
{
    if (booter_state == BOOTER_NO_ADRENALINE) { set_status(C_BAD, "adrenaline not found in ux0:app/PSPEMUCFW"); return; }
    if (booter_state != BOOTER_OK) {
        if (ask(C_BAD, "bubble support isn't installed yet.",
                "it goes into adrenaline (your files get backed up first).",
                "after it you have to REBOOT, then press this button again.", NULL,
                "x = install bubble support     o = cancel"))
            install_booter();
        return;
    }
    if (!exists(LCS_EBOOT)) { set_status(C_BAD, "lcs not found in PSP/GAME/ULUS10041"); return; }

    busy("making the lcs bubble...");
    rm_tree(PKG_DIR);
    sceIoMkdir("ux0:data/LFVitaH", 0777);
    if (copy_tree(FILES "/bubble", PKG_DIR) <= 0) { set_status(C_BAD, "couldn't copy bubble template"); return; }
    failed[0] = 0;
    sceIoMkdir(PKG_DIR "/data", 0777);
    sceIoMkdir(PKG_DIR "/sce_sys/livearea", 0777);
    sceIoMkdir(PKG_DIR "/sce_sys/livearea/contents", 0777);
    bubble_art("icon0.png", "sce_sys/icon0.png");
    bubble_art("pic0.png", "sce_sys/pic0.png");
    bubble_art("bg0.png", "sce_sys/livearea/contents/bg0.png");
    bubble_art("startup.png", "sce_sys/livearea/contents/startup.png");
    bubble_art("boot.png", "data/boot.png");

    int res = load_paf();
    if (res >= 0) res = sceSysmoduleLoadModuleInternal(SCE_SYSMODULE_INTERNAL_PROMOTER_UTIL);
    if (res >= 0) res = scePromoterUtilityInit();
    if (res >= 0) {
        int exist = 0;
        /* remake it cleanly if an old one is there */
        if (scePromoterUtilityCheckExist(BUBBLE_TITLEID, &exist) >= 0)
            scePromoterUtilityDeletePkg(BUBBLE_TITLEID);
        res = scePromoterUtilityPromotePkgWithRif(PKG_DIR, 1);
        scePromoterUtilityExit();
    }
    sceSysmoduleUnloadModuleInternal(SCE_SYSMODULE_INTERNAL_PROMOTER_UTIL);
    unload_paf();

    if (res < 0) {
        char msg[96];
        snprintf(msg, sizeof msg, "bubble install failed: %08X", (unsigned)res);
        set_status(C_BAD, msg);
    } else {
        rm_tree(PKG_DIR);
        if (failed[0]) {
            char msg[240];
            snprintf(msg, sizeof msg, "bubble made, but art failed: %s", failed);
            set_status(C_BAD, msg);
        } else {
            set_status(C_GOOD, "lcs bubble made with your art! go tap it");
            passed("BUBBLE PASSED!", "go tap it on the livearea");
        }
    }
}

/* ------------------------------------------------------------------ log */

static void show_log(void)
{
    static char l[40][COLS + 1];
    int n = 0;
    FILE *f = fopen(LFH_DIR "/log.txt", "r");
    if (f) {
        char buf[256];
        while (fgets(buf, sizeof buf, f)) {
            buf[strcspn(buf, "\r\n")] = 0;
            if (n == 40) { memmove(l[0], l[1], sizeof l[0] * 39); n = 39; }
            snprintf(l[n++], COLS + 1, "%s", buf);
        }
        fclose(f);
    }
    SceCtrlData pad, old;
    memset(&old, 0, sizeof old);
    for (;;) {
        draw_bg();
        draw_header("lcsfamily log");
        int start = n > 18 ? n - 18 : 0;
        if (!n) text(2, 3, C_DIM, "no log yet. play lcs with the plugin on first");
        for (int i = start; i < n; i++) text(2, 2 + i - start, C_TEXT, "%s", l[i]);
        text(1, 21, C_DIM, "o = back   square = clear log");
        screen_flip();
        sceCtrlPeekBufferPositive(0, &pad, 1);
        unsigned press = pad.buttons & ~old.buttons;
        old = pad;
        if (press & SCE_CTRL_CIRCLE) return;
        if (press & SCE_CTRL_SQUARE) { sceIoRemove(LFH_DIR "/log.txt"); n = 0; }
    }
}

/* ------------------------------------------------------------------ main */

#include "web.h"

/* ------------------------------------------------------------------ pkgj iso */

#define PKGJ_CFG     "ux0:pkgj/config.txt"
#define PKGJ_PENDING "ux0:data/LFVitaH/pkgj_restore.txt"

/* sets install_psp_as_pbp in pkgj's config. returns the old value
 * (-1 = the line wasn't there), or -2 if the config can't be read */
static int pkgj_set_pbp(int v)
{
    static char buf[16384], out[16384];
    SceUID fd = sceIoOpen(PKGJ_CFG, SCE_O_RDONLY, 0);
    int n = 0;
    if (fd >= 0) { n = sceIoRead(fd, buf, sizeof buf - 1); sceIoClose(fd); }
    if (n < 0) return -2;
    buf[n] = 0;
    int old = -1, o = 0;
    for (char *line = buf; *line;) {
        int l = strcspn(line, "\n");
        if (!strncmp(line, "install_psp_as_pbp", 18)) {
            old = atoi(line + 18);
        } else if (l || line[l]) {
            o += snprintf(out + o, sizeof out - o, "%.*s\n", l, line);
        }
        line += l;
        if (*line) line++;
    }
    if (v >= 0) o += snprintf(out + o, sizeof out - o, "install_psp_as_pbp %d\n", v);
    sceIoMkdir("ux0:pkgj", 0777);
    fd = sceIoOpen(PKGJ_CFG, SCE_O_WRONLY | SCE_O_CREAT | SCE_O_TRUNC, 0777);
    if (fd < 0) return -2;
    sceIoWrite(fd, out, o);
    sceIoClose(fd);
    return old;
}

/* button: switch pkgj to iso, remember the old setting, open pkgj */
static void get_iso(void)
{
    if (iso_find()) { set_status(C_GOOD, "the lcs iso is already there, use share game files"); return; }
    if (!ask(C_TITLE, "get lcs as an iso",
             "LFVitaH switches pkgj to iso mode and opens it.",
             "download lcs again there (same game, comes out as an iso).",
             "when it's done, open LFVitaH again: it switches pkgj back.",
             "x = go     o = cancel"))
        return;
    int old = pkgj_set_pbp(0);
    if (old == -2) { set_status(C_BAD, "couldn't edit ux0:pkgj/config.txt"); return; }
    sceIoMkdir("ux0:data", 0777);
    sceIoMkdir("ux0:data/LFVitaH", 0777);
    FILE *f = fopen(PKGJ_PENDING, "w");
    if (f) { fprintf(f, "%d\n", old); fclose(f); }
    int r = sceAppMgrLaunchAppByUri(0x20000, "psgm:play?titleid=PKGJ00000");
    if (r < 0) set_status(C_GOOD, "pkgj is in iso mode now, open pkgj and download lcs");
    else sceKernelExitProcess(0);
}

/* on launch: if we switched pkgj and the iso is there now, switch it back */
static void pkgj_restore_check(void)
{
    if (!exists(PKGJ_PENDING)) return;
    if (!iso_find()) {
        set_status(C_DIM, "waiting for the lcs iso from pkgj (it's in iso mode)");
        return;
    }
    int old = 1;
    FILE *f = fopen(PKGJ_PENDING, "r");
    if (f) { if (fscanf(f, "%d", &old) != 1) old = 1; fclose(f); }
    pkgj_set_pbp(old); /* -1: the line wasn't there before, so it's left out again */
    sceIoRemove(PKGJ_PENDING);
    set_status(C_GOOD, "got the iso! pkgj is back to normal. now use share game files");
    passed("ISO PASSED!", "pkgj switched back to normal");
}

enum { M_INSTALL, M_BUBBLE, M_GETISO, M_SHARE, M_MODE, M_SCAN8, M_SAVE, M_LOG, M_RESTORE, M_EXIT, M_FIXED };

int main(void)
{
    sceCtrlSetSamplingMode(SCE_CTRL_MODE_DIGITAL);
    screen_init();
    make_bg();
    config_load();
    gametxt_load();

    /* bubble fix on launch: stock adrenaline 7 can't boot bubbles, ABM's booter can */
    pkgj_restore_check();
    booter_state = check_booter();
    if (booter_state == BOOTER_UNKNOWN) {
        char sz[96];
        snprintf(sz, sizeof sz, "kernel %d bytes, user %d bytes (stock v7 is %d / %d)",
                 (int)file_size(ADR_MODS "/adrenaline_kernel.skprx"),
                 (int)file_size(ADR_MODS "/adrenaline_user.suprx"),
                 STOCK_V7_ADRENALINE_KERNEL, STOCK_V7_ADRENALINE_USER);
        if (ask(C_BAD, "your adrenaline files aren't the ones i expected.", sz,
                "bubble support can still go in, your files get backed up first.",
                "if adrenaline breaks after: 'restore stock adrenaline' + REBOOT.",
                "x = install anyway (then reboot)     o = skip"))
            install_booter();
    } else if (booter_state == BOOTER_MISSING &&
        ask(C_TITLE, "adrenaline 7 can't start game bubbles on its own.",
            "LFVitaH can install the bubble booter from ABM into adrenaline",
            "(your stock modules get backed up, 'restore stock adrenaline' undoes it).",
            "you'll have to REBOOT the vita after.",
            "x = install bubble support     o = skip"))
        install_booter();

    int sel = 0;
    SceCtrlData pad, old;
    memset(&old, 0, sizeof old);

    for (;;) {
        int shown = nlines < 6 ? nlines : 6;
        int total = M_FIXED + shown;
        draw_bg();
        draw_header("liberty family vita helper  v1.8");
        text(COLS - 21, 0, C_DIM, "now with more chairs");

        const char *items[M_FIXED] = { "install everything", "make lcs bubble (your art)", "get lcs as iso (pkgj)", "share game files (wifi)", "text mode",
                                       "also scan 8-bit text", "save settings", "view plugin log",
                                       "restore stock adrenaline", "exit" };
        for (int i = 0; i < M_FIXED; i++) {
            uint32_t c = i == sel ? C_SEL : C_TEXT;
            if (i == sel) sel_bar(2 + i);
            text(2, 2 + i, c, "%s %s", i == sel ? ">" : " ", items[i]);
            if (i == M_MODE) text(30, 2 + i, c, "< %s >", modes[mode]);
            if (i == M_SCAN8) text(30, 2 + i, c, "< %s >", scan8 ? "on" : "off");
            if (i == M_BUBBLE) text(30, 2 + i, booter_state == BOOTER_OK ? C_GOOD : C_BAD, "%s",
                                    booter_state == BOOTER_OK ? "booter ready" : "no booter");
        }

        text(2, 12, C_TITLE, "plugins in game.txt (x = on/off):");
        if (!nlines) text(4, 13, C_DIM, "none yet, pick install everything");
        for (int i = 0; i < nlines && i < 6; i++) {
            int idx = M_FIXED + i;
            uint32_t c = idx == sel ? C_SEL : C_TEXT;
            if (idx == sel) sel_bar(13 + i);
            text(2, 13 + i, c, "%s %-24s", idx == sel ? ">" : " ", line_name(i));
            text(30, 13 + i, line_on(i) ? C_GOOD : C_BAD, "%s", line_on(i) ? "on" : "off");
        }

        text(2, 19, C_DIM, "chair: fuck->SEAT, longer->CHAIR | nativeres needs high memory OFF");
        text(2, 21, status_color, "%s", status);
        screen_flip();

        sceCtrlPeekBufferPositive(0, &pad, 1);
        unsigned press = pad.buttons & ~old.buttons;
        old = pad;

        if (press & SCE_CTRL_UP) sel = (sel + total - 1) % total;
        if (press & SCE_CTRL_DOWN) sel = (sel + 1) % total;
        if (press & (SCE_CTRL_LEFT | SCE_CTRL_RIGHT)) {
            int d = (press & SCE_CTRL_RIGHT) ? 1 : 2;
            if (sel == M_MODE) mode = (mode + d) % 3;
            if (sel == M_SCAN8) scan8 = !scan8;
        }
        if (press & SCE_CTRL_CIRCLE) break;
        if (press & SCE_CTRL_CROSS) {
            if (sel == M_INSTALL) { set_status(C_DIM, "installing..."); install_all(); }
            if (sel == M_MODE) mode = (mode + 1) % 3;
            if (sel == M_SCAN8) scan8 = !scan8;
            if (sel == M_SAVE) config_save();
            if (sel == M_LOG) show_log();
            if (sel == M_BUBBLE) make_bubble();
            if (sel == M_SHARE) web_run();
            if (sel == M_GETISO) get_iso();
            if (sel == M_RESTORE) restore_adrenaline();
            if (sel == M_EXIT) break;
            if (sel >= M_FIXED && sel - M_FIXED < shown) {
                line_toggle(sel - M_FIXED);
                gametxt_save();
                set_status(C_GOOD, "saved game.txt, restart lcs");
            }
        }
    }

    sceKernelExitProcess(0);
    return 0;
}
