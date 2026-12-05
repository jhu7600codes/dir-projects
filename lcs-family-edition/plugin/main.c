/*
 * lcsfamily.prx - liberty family plugin for gta liberty city stories
 *
 * runs in the background while lcs plays, finds the game's text in memory
 * and replaces bad words. "fuck" -> "SEAT", "fucking" -> "CHAIR" (or bleeps
 * them, see config). no game files inside, it only touches what's in ram.
 *
 * reads:  ms0:/LFH/config.txt   (written by the liberty family helper app)
 *         ms0:/LFH/words.txt    (word list, falls back to the built in one)
 * writes: ms0:/LFH/log.txt      (what it did, send it to claude if stuff breaks)
 */
#include <pspkernel.h>
#include <pspiofilemgr.h>
#include <psputils.h>
#include <pspinit.h>
#include <pspsysmem_kernel.h>

PSP_MODULE_INFO("lcsfamily", PSP_MODULE_KERNEL, 1, 0);

#define MEM_START 0x08800000
#define MEM_END   0x0A000000   /* psp user memory, where the game lives */
#define MAX_WORDS 64
#define WORD_LEN  24
#define MAX_STR   2048

enum { MODE_OFF, MODE_BLEEP, MODE_CHAIR };

static int mode = MODE_CHAIR;
static int scan8 = 1; /* lcs text might be 8-bit, so scan both by default */
static int delay_s = 4;

static char words[MAX_WORDS][WORD_LEN];
static char prefix[MAX_WORDS];
static char repl[MAX_WORDS][WORD_LEN]; /* word=replacement renames, empty = swear */
static int nwords;
static int first_letter[26];

#define RENAMES \
    "drugs=candy\ndrug=cake\ncocaine=sugar\nheroin=candy\ncrack=cake\n" \
    "dealer=baker\ndealers=bakers\njunkie=gamer\njunkies=gamers\n" \
    "spank=candy\nweed=tea\nstoned=sleepy\n"

static const char *builtin =
    "fuck*\nmotherfuck*\ncunt*\nbitch*\nwhore*\nslut*\nbastard*\n"
    "cock\ncocks\ncocksuck*\ndick\ndicks\npussy\ntwat*\nwank*\n"
    RENAMES;

static const char *lcs_ids[] = { "ULUS10041", "ULES00151", "ULES00182", 0 };

/* ---------- tiny helpers, no libc in kernel mode ---------- */

static int lower(int c) { return (c >= 'A' && c <= 'Z') ? c + 32 : c; }
static int is_letter(int c) { c = lower(c); return c >= 'a' && c <= 'z'; }
static int printable(int c) { return c >= 0x20 && c < 0x7f; }

static int slen(const char *s) { int n = 0; while (s[n]) n++; return n; }

static int starts(const char *s, const char *p)
{
    while (*p) if (*s++ != *p++) return 0;
    return 1;
}

static int read_file(const char *path, char *buf, int max)
{
    SceUID fd = sceIoOpen(path, PSP_O_RDONLY, 0);
    if (fd < 0) return -1;
    int n = sceIoRead(fd, buf, max - 1);
    sceIoClose(fd);
    if (n < 0) n = 0;
    buf[n] = 0;
    return n;
}

static void log_line(const char *a, int num)
{
    char line[96];
    int p = 0;
    while (*a && p < 80) line[p++] = *a++;
    if (num >= 0) {
        char tmp[12]; int t = 0;
        line[p++] = ' ';
        do { tmp[t++] = '0' + num % 10; num /= 10; } while (num);
        while (t) line[p++] = tmp[--t];
    }
    line[p++] = '\n';
    SceUID fd = sceIoOpen("ms0:/LFH/log.txt", PSP_O_WRONLY | PSP_O_CREAT | PSP_O_APPEND, 0777);
    if (fd >= 0) { sceIoWrite(fd, line, p); sceIoClose(fd); }
}

/* ---------- config + word list ---------- */

static void load_words(const char *txt)
{
    nwords = 0;
    for (int i = 0; i < 26; i++) first_letter[i] = 0;
    while (*txt && nwords < MAX_WORDS) {
        const char *e = txt;
        while (*e && *e != '\n' && *e != '\r') e++;
        if (*txt != '#' && e > txt) {
            int n = 0;
            const char *s = txt;
            while (s < e && n < WORD_LEN - 1 && *s != '*' && *s != ' ' && *s != '=') words[nwords][n++] = lower(*s++);
            words[nwords][n] = 0;
            prefix[nwords] = (s < e && *s == '*');
            repl[nwords][0] = 0;
            if (s < e && *s == '=') {
                /* rename: can't be longer than the word, there's no room in memory */
                int r = 0; s++;
                while (s < e && r < n && *s != ' ') repl[nwords][r++] = lower(*s++);
                repl[nwords][r] = 0;
                prefix[nwords] = 0;
            }
            if (n >= 3 && is_letter(words[nwords][0])) {
                first_letter[words[nwords][0] - 'a'] = 1;
                nwords++;
            }
        }
        txt = e;
        while (*txt == '\n' || *txt == '\r') txt++;
    }
}

static void load_config(void)
{
    static char buf[4096];
    if (read_file("ms0:/LFH/config.txt", buf, sizeof(buf)) > 0) {
        char *s = buf;
        while (*s) {
            if (starts(s, "text=chair")) mode = MODE_CHAIR;
            else if (starts(s, "text=bleep")) mode = MODE_BLEEP;
            else if (starts(s, "text=off")) mode = MODE_OFF;
            else if (starts(s, "scan8=1")) scan8 = 1;
            else if (starts(s, "scan8=0")) scan8 = 0;
            while (*s && *s != '\n') s++;
            if (*s) s++;
        }
    }
    if (read_file("ms0:/LFH/words.txt", buf, sizeof(buf)) > 0) load_words(buf);
    if (nwords == 0) load_words(builtin);
}

/* ---------- the actual scanner ----------
 * written once for 8-bit and once for 16-bit text with a macro, so the
 * inner loop stays fast (psp cpu is 333mhz, we scan 24mb each pass) */

static int match(const char *w, int len)
{
    for (int k = 0; k < nwords; k++) {
        int wl = slen(words[k]);
        if (len < wl || (!prefix[k] && len != wl)) continue;
        int ok = 1;
        for (int i = 0; i < wl && ok; i++) if (w[i] != words[k][i]) ok = 0;
        if (ok) return k;
    }
    return -1;
}

#define DEFINE_SCAN(NAME, T)                                                  \
static int NAME(T *mem, int count)                                            \
{                                                                             \
    int hits = 0;                                                             \
    char w[32];                                                               \
    for (int i = 1; i < count - 8; i++) {                                     \
        int c = mem[i];                                                       \
        if (c >= 128 || !is_letter(c) || !first_letter[lower(c) - 'a']) continue; \
        if (mem[i - 1] < 128 && is_letter(mem[i - 1])) continue;             \
        int j = i, len = 0;                                                   \
        while (j < count && mem[j] < 128 && is_letter(mem[j]) && len < 31)    \
            w[len++] = lower(mem[j++]);                                       \
        w[len] = 0;                                                           \
        int k = len < 3 ? -1 : match(w, len);                                 \
        if (k < 0) { i = j; continue; }                   \
        /* make sure it's real text and not random game data */              \
        int run = len, a = i - 1, b = j;                                      \
        while (a > 0 && run < 8 && mem[a] < 128 && printable(mem[a])) { a--; run++; } \
        while (b < count && run < 8 && mem[b] < 128 && printable(mem[b])) { b++; run++; } \
        if (run < 8) { i = j; continue; }                                     \
        if (repl[k][0]) {                                                     \
            /* rename, copying the case style: DRUGS->CANDY, Drugs->Candy */ \
            int up1 = mem[i] >= 'A' && mem[i] <= 'Z';                        \
            int up2 = len > 1 && mem[i+1] >= 'A' && mem[i+1] <= 'Z';         \
            int rl = slen(repl[k]);                                          \
            for (int q = 0; q < rl; q++) {                                   \
                int c2 = repl[k][q];                                         \
                if ((q == 0 && up1) || up2) c2 -= 32;                        \
                mem[i + q] = c2;                                             \
            }                                                                \
            if (rl < len) {                                                  \
                int src = j, dst = i + rl, n = 0;                            \
                while (src < count && mem[src] != 0 && n < MAX_STR) { mem[dst++] = mem[src++]; n++; } \
                while (dst < src) mem[dst++] = 0;                            \
            }                                                                \
            j = i + rl;                                                      \
        } else if (mode == MODE_BLEEP || len < 4) {                                  \
            for (int k = i + 1; k < j; k++) mem[k] = '*';                     \
        } else if (len == 4) {                                                \
            mem[i] = 'S'; mem[i+1] = 'E'; mem[i+2] = 'A'; mem[i+3] = 'T';     \
        } else {                                                              \
            /* CHAIR, then pull the rest of the string left, pad with 0 */    \
            static const char ch[] = "CHAIR";                                 \
            for (int k = 0; k < 5; k++) mem[i + k] = ch[k];                   \
            int src = j, dst = i + 5, n = 0;                                  \
            while (src < count && mem[src] != 0 && n < MAX_STR) { mem[dst++] = mem[src++]; n++; } \
            while (dst < src) mem[dst++] = 0;                                 \
            j = i + 5;                                                        \
        }                                                                     \
        hits++;                                                               \
        i = j;                                                                \
    }                                                                         \
    return hits;                                                              \
}

DEFINE_SCAN(scan_16, unsigned short)


/* only touch real game text: the TDAT block of a loaded gxt (main text and
 * mission text). scanning all of memory hit game data that just looked like
 * letters (cutscene animations etc) and crashed the first cutscene. */
static int scan_tdat(unsigned int p)
{
    unsigned int size = *(unsigned int *)(p + 4);
    unsigned int start = p + 8, end = start + size;
    if (size < 64 || size > 0x400000 || end > MEM_END || (size & 1)) return 0;
    /* sanity: a real tdat is mostly utf-16 with a zero high byte */
    const unsigned short *t = (const unsigned short *)start;
    int ok = 0, n = size / 2 < 256 ? size / 2 : 256;
    for (int i = 0; i < n; i++) if (t[i] < 128) ok++;
    if (ok < n * 3 / 4) return 0;
    return scan_16((unsigned short *)start, size / 2);
}

static int tdats_seen;

static int scan_all(void)
{
    int hits = 0, found = 0;
    for (unsigned int p = MEM_START; p + 8 < MEM_END; p += 4) {
        const unsigned char *b = (const unsigned char *)p;
        if (b[0] == 'T' && b[1] == 'D' && b[2] == 'A' && b[3] == 'T') {
            found++;
            hits += scan_tdat(p);
        }
        if ((p & 0x3FFFF) == 0) sceKernelDelayThread(2000); /* let the game breathe */
    }
    if (found != tdats_seen) { tdats_seen = found; log_line("text blocks found:", found); }
    if (hits) sceKernelDcacheWritebackAll();
    return hits;
}

/* ---------- startup ---------- */

/* true if s contains an lcs id, with or without the dash (ULUS-10041 / ULUS10041) */
static int has_lcs_id(const char *s)
{
    if (!s) return 0;
    for (; *s; s++) {
        for (int k = 0; lcs_ids[k]; k++) {
            const char *a = s, *b = lcs_ids[k];
            int i = 0;
            while (b[i] && a[0]) {
                if (*a == '-' && i == 4) { a++; continue; }
                if (*a != b[i]) break;
                a++; i++;
            }
            if (!b[i]) return 1;
        }
    }
    return 0;
}

static void log_str(const char *label, const char *val)
{
    char line[96];
    int p = 0;
    while (*label && p < 40) line[p++] = *label++;
    line[p++] = ' ';
    for (int i = 0; val && val[i] && p < 94 && i < 60; i++) line[p++] = printable(val[i]) ? val[i] : '.';
    line[p] = 0;
    log_line(line, -1);
}

static int is_lcs(void)
{
    /* 1. the game's eboot path (pkgj installs to PSP/GAME/ULUS10041/) */
    char *fn = sceKernelInitFileName();
    log_str("game file:", fn);
    if (has_lcs_id(fn)) return 1;

    /* 2. the system's game info */
    SceGameInfo *gi = sceKernelGetGameInfo();
    if (gi) {
        log_str("game id:", gi->title_id);
        if (has_lcs_id(gi->title_id) || has_lcs_id(gi->umd_data_string)) return 1;
    }

    /* 3. umd_data.bin, for iso / umd */
    char id[16];
    for (int tries = 0; tries < 10; tries++) {
        if (read_file("disc0:/UMD_DATA.BIN", id, 11) >= 10) {
            log_str("umd data:", id);
            return has_lcs_id(id);
        }
        sceKernelDelayThread(1000000);
    }
    return 0;
}

/* debug: how often does "Toni" show up as 8-bit and as 16-bit text?
 * tells us which way lcs stores its text */
static void encoding_check(void)
{
    int c8 = 0, c16 = 0;
    for (unsigned int p = MEM_START; p + 8 < MEM_END; p += 2) {
        const unsigned char *b = (const unsigned char *)p;
        if (b[0] == 'T' && b[1] == 'o' && b[2] == 'n' && b[3] == 'i') c8++;
        if (b[1] == 'T' && b[2] == 'o' && b[3] == 'n' && b[4] == 'i') c8++;
        if (b[0] == 'T' && b[1] == 0 && b[2] == 'o' && b[3] == 0 && b[4] == 'n' && b[5] == 0 && b[6] == 'i') c16++;
        if ((p & 0xFFFF) == 0) sceKernelDelayThread(500);
    }
    log_line("toni as 8-bit text:", c8);
    log_line("toni as 16-bit text:", c16);
}

static int main_thread(SceSize args, void *argp)
{
    log_line("lcsfamily loaded", -1);
    if (!is_lcs()) { log_line("not lcs, sleeping", -1); return 0; } /* loads for every game */

    load_config();
    log_line("lcsfamily started, mode", mode);
    log_line("words loaded:", nwords);
    if (mode == MODE_OFF) return 0;

    sceKernelDelayThread(8 * 1000000); /* let the game load its text first */
    int total = 0, passes = 0;
    for (;;) {
        int h = scan_all();
        total += h;
        if (h) log_line("replaced words, total so far:", total);
        if (++passes == 1) { log_line("first scan done, hits:", h); encoding_check(); }
        sceKernelDelayThread(delay_s * 1000000);
    }
    return 0;
}

int module_start(SceSize args, void *argp)
{
    SceUID th = sceKernelCreateThread("lcsfamily", main_thread, 0x70, 0x4000, 0, NULL);
    if (th >= 0) sceKernelStartThread(th, args, argp);
    return 0;
}

int module_stop(SceSize args, void *argp)
{
    return 0;
}
