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
#include <psp2/ctrl.h>
#include <psp2/display.h>
#include <psp2/io/dirent.h>
#include <psp2/io/fcntl.h>
#include <psp2/io/stat.h>
#include <psp2/kernel/processmgr.h>
#include <psp2/kernel/sysmem.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "font.h"

#define SCREEN_W 960
#define SCREEN_H 544
#define COLS (SCREEN_W / FONT_W)

#define PSPEMU    "ux0:pspemu"
#define SEPLUGINS PSPEMU "/seplugins"
#define GAME_TXT  SEPLUGINS "/game.txt"
#define LFH_DIR   PSPEMU "/LFH"
#define FILES     "app0:files"

/* colors are ABGR */
#define C_BG     0xFF1A1410
#define C_TEXT   0xFFFFFFFF
#define C_DIM    0xFF9A9A9A
#define C_TITLE  0xFFFFCC00
#define C_SEL    0xFF00FFFF
#define C_GOOD   0xFF66FF66
#define C_BAD    0xFF6666FF
#define C_BAR    0xFF3A2C22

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

/* text at a column/row grid position */
static void text(int col, int row, uint32_t color, const char *fmt, ...)
{
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(buf, sizeof buf, fmt, ap);
    va_end(ap);
    int x0 = col * FONT_W, y0 = row * FONT_H;
    for (int k = 0; buf[k] && col + k < COLS; k++) {
        int c = (unsigned char)buf[k];
        if (c < 32 || c > 126) c = '?';
        const uint16_t *g = font_data[c - 32];
        for (int y = 0; y < FONT_H; y++)
            for (int x = 0; x < FONT_W; x++)
                if (g[y] & (1 << (FONT_W - 1 - x)))
                    fb[cur][(y0 + y) * SCREEN_W + x0 + k * FONT_W + x] = color;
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

static int copy_tree(const char *src, const char *dst)
{
    SceUID d = sceIoDopen(src);
    if (d < 0) return -1;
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
        snprintf(what, sizeof what, "cheat device %08X", (unsigned)last_err);
        note_fail(what);
    }
    if (!exists(LFH_DIR "/words.txt")) copy_file(FILES "/words.txt", LFH_DIR "/words.txt");

    /* bubble art for adrenaline bubbles manager: it reads ux0:ABM/<game id>/ */
    sceIoMkdir("ux0:ABM", 0777);
    /* never overwrite art that's already there (like your own custom art) */
    if (!exists("ux0:ABM/ULUS10041/icon0.png") &&
        copy_tree(FILES "/abm/ULUS10041", "ux0:ABM/ULUS10041") <= 0) note_fail("bubble art");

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
        set_status(C_GOOD, "all installed! bubble art is in ux0:ABM, make the bubble in ABM");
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
        fill(0, 0, SCREEN_W, SCREEN_H, C_BG);
        text(1, 0, C_TITLE, "lcsfamily log (last %d lines)", n > 19 ? 19 : n);
        int start = n > 19 ? n - 19 : 0;
        if (!n) text(2, 2, C_DIM, "no log yet. play lcs with the plugin on first");
        for (int i = start; i < n; i++) text(2, 1 + i - start, C_TEXT, "%s", l[i]);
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

enum { M_INSTALL, M_MODE, M_SCAN8, M_SAVE, M_LOG, M_EXIT, M_FIXED };

int main(void)
{
    sceCtrlSetSamplingMode(SCE_CTRL_MODE_DIGITAL);
    screen_init();
    config_load();
    gametxt_load();

    int sel = 0;
    SceCtrlData pad, old;
    memset(&old, 0, sizeof old);

    for (;;) {
        int total = M_FIXED + nlines;
        fill(0, 0, SCREEN_W, SCREEN_H, C_BG);
        fill(0, 0, SCREEN_W, FONT_H + 4, C_BAR);
        text(1, 0, C_TITLE, "LFVitaH  -  liberty family vita helper  v1.1");
        text(COLS - 22, 0, C_DIM, "now with more chairs");

        const char *items[M_FIXED] = { "install everything", "text mode", "also scan 8-bit text",
                                       "save settings", "view plugin log", "exit" };
        for (int i = 0; i < M_FIXED; i++) {
            uint32_t c = i == sel ? C_SEL : C_TEXT;
            text(2, 2 + i, c, "%s %s", i == sel ? ">" : " ", items[i]);
            if (i == M_MODE) text(30, 2 + i, c, "< %s >", modes[mode]);
            if (i == M_SCAN8) text(30, 2 + i, c, "< %s >", scan8 ? "on" : "off");
        }

        text(2, 9, C_DIM, "plugins in game.txt (x = on/off):");
        if (!nlines) text(4, 10, C_DIM, "none yet, pick install everything");
        for (int i = 0; i < nlines && i < 8; i++) {
            int idx = M_FIXED + i;
            uint32_t c = idx == sel ? C_SEL : C_TEXT;
            text(2, 10 + i, c, "%s %-24s", idx == sel ? ">" : " ", line_name(i));
            text(30, 10 + i, line_on(i) ? C_GOOD : C_BAD, "%s", line_on(i) ? "on" : "off");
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
            if (sel == M_EXIT) break;
            if (sel >= M_FIXED && sel - M_FIXED < nlines) {
                line_toggle(sel - M_FIXED);
                gametxt_save();
                set_status(C_GOOD, "saved game.txt, restart lcs");
            }
        }
    }

    sceKernelExitProcess(0);
    return 0;
}
