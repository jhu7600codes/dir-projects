/*
 * liberty family helper - psp homebrew that sets up lcs family edition
 *
 * - installs lcsfamily.prx into ms0:/seplugins and adds it to game.txt
 * - lets you pick the text mode (chair / bleep / off)
 * - makes the folders for радио стул (zemfira) and chair voice lines
 * - shows the plugin's log so you can see if it's working
 */
#include <pspkernel.h>
#include <pspdebug.h>
#include <pspctrl.h>
#include <pspdisplay.h>
#include <stdio.h>
#include <string.h>
#include <dirent.h>
#include <sys/stat.h>

PSP_MODULE_INFO("LibertyFamilyHelper", 0, 1, 0);
PSP_MAIN_THREAD_ATTR(THREAD_ATTR_USER);

#define printf pspDebugScreenPrintf
#define PLUGIN_LINE "ms0:/seplugins/lcsfamily.prx 1"

static const char *modes[] = { "chair", "bleep", "off" };
static int mode = 0, scan8 = 1;
static char status[128] = "";
static char appdir[256] = "";

static void native_last(void);

static int exists(const char *p) { struct stat st; return stat(p, &st) == 0; }

static int count_files(const char *dir)
{
    DIR *d = opendir(dir);
    if (!d) return 0;
    int n = 0;
    struct dirent *e;
    while ((e = readdir(d))) if (e->d_name[0] != '.') n++;
    closedir(d);
    return n;
}

static void load_config(void)
{
    FILE *f = fopen("ms0:/LFH/config.txt", "r");
    if (!f) return;
    char line[64];
    while (fgets(line, sizeof line, f)) {
        for (int i = 0; i < 3; i++) {
            char want[32];
            snprintf(want, sizeof want, "text=%s", modes[i]);
            if (!strncmp(line, want, strlen(want))) mode = i;
        }
        if (!strncmp(line, "scan8=1", 7)) scan8 = 1;
        if (!strncmp(line, "scan8=0", 7)) scan8 = 0;
    }
    fclose(f);
}

static void save_config(void)
{
    FILE *f = fopen("ms0:/LFH/config.txt", "w");
    if (!f) { strcpy(status, "couldn't save config :("); return; }
    fprintf(f, "text=%s\nscan8=%d\n", modes[mode], scan8);
    fclose(f);
    strcpy(status, "saved! restart lcs to use it");
}

static void setup_folders(void)
{
    mkdir("ms0:/LFH", 0777);
    mkdir("ms0:/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS", 0777);  /* радио стул: lcs custom tracks */
    mkdir("ms0:/LFH/chair", 0777);  /* chair voice lines go here */
    mkdir("ms0:/seplugins", 0777);
    if (!exists("ms0:/LFH/words.txt")) {
        FILE *f = fopen("ms0:/LFH/words.txt", "w");
        if (f) {
            fputs("# words to replace, one per line. word* = anything starting with it\n"
                  "# mild stuff like shit, damn, hell, crap is left alone on purpose\n"
                  "fuck*\nmotherfuck*\ncunt*\nbitch*\nwhore*\nslut*\nbastard*\n"
                  "cock\ncocks\ncocksuck*\ndick\ndicks\npussy\ntwat*\nwank*\n"
                  "# renames: word=new word (new word can't be longer)\n"
                  "drugs=candy\ndrug=cake\ncocaine=sugar\nheroin=candy\ncrack=cake\n"
                  "dealer=baker\ndealers=bakers\njunkie=gamer\njunkies=gamers\n"
                  "spank=candy\nweed=tea\nstoned=sleepy\n", f);
            fclose(f);
        }
    }
}

static int plugin_in_gametxt(void)
{
    FILE *f = fopen("ms0:/seplugins/game.txt", "r");
    if (!f) return 0;
    char line[256];
    int found = 0;
    while (fgets(line, sizeof line, f))
        if (strstr(line, "lcsfamily.prx")) found = 1;
    fclose(f);
    return found;
}

static void install_plugin(void)
{
    char src[300];
    snprintf(src, sizeof src, "%slcsfamily.prx", appdir);
    FILE *in = fopen(src, "rb");
    if (!in) { strcpy(status, "lcsfamily.prx missing next to EBOOT.PBP"); return; }
    FILE *out = fopen("ms0:/seplugins/lcsfamily.prx", "wb");
    if (!out) { fclose(in); strcpy(status, "couldn't write to seplugins"); return; }
    char buf[4096];
    size_t n;
    while ((n = fread(buf, 1, sizeof buf, in)) > 0) fwrite(buf, 1, n, out);
    fclose(in);
    fclose(out);

    if (!plugin_in_gametxt()) {
        /* make sure we start on a new line if game.txt doesn't end with one */
        int need_nl = 0;
        FILE *g = fopen("ms0:/seplugins/game.txt", "rb");
        if (g) {
            if (fseek(g, -1, SEEK_END) == 0 && fgetc(g) != '\n') need_nl = 1;
            fclose(g);
        }
        g = fopen("ms0:/seplugins/game.txt", "a");
        if (!g) { strcpy(status, "couldn't edit game.txt"); return; }
        fprintf(g, "%s%s\n", need_nl ? "\n" : "", PLUGIN_LINE);
        fclose(g);
    }
    native_last();
    strcpy(status, "plugin installed! check it's on in adrenaline");
}

/* copies every file in folder src to folder dst (no subfolders, psp saves are flat) */
static int copy_dir(const char *src, const char *dst)
{
    DIR *d = opendir(src);
    if (!d) return -1;
    mkdir(dst, 0777);
    struct dirent *e;
    int n = 0;
    while ((e = readdir(d))) {
        if (e->d_name[0] == '.') continue;
        char a[512], b[512];
        snprintf(a, sizeof a, "%s/%s", src, e->d_name);
        snprintf(b, sizeof b, "%s/%s", dst, e->d_name);
        FILE *in = fopen(a, "rb");
        if (!in) continue;
        FILE *out = fopen(b, "wb");
        if (!out) { fclose(in); continue; }
        char buf[4096];
        size_t k;
        while ((k = fread(buf, 1, sizeof buf, in)) > 0) fwrite(buf, 1, k, out);
        fclose(in);
        fclose(out);
        n++;
    }
    closedir(d);
    return n;
}

/* every folder inside LFH/save/ gets installed to PSP/SAVEDATA/,
 * an existing save with the same name is backed up to ms0:/LFH/backup/ first */
static void install_save(void)
{
    char dir[300];
    snprintf(dir, sizeof dir, "%ssave", appdir);
    DIR *d = opendir(dir);
    if (!d) { strcpy(status, "no save folder: put it in LFH/save/"); return; }
    mkdir("ms0:/PSP/SAVEDATA", 0777);
    mkdir("ms0:/LFH/backup", 0777);
    struct dirent *e;
    int saves = 0;
    while ((e = readdir(d))) {
        if (e->d_name[0] == '.') continue;
        char src[512], dst[512], bak[512];
        snprintf(src, sizeof src, "%s/%s", dir, e->d_name);
        snprintf(dst, sizeof dst, "ms0:/PSP/SAVEDATA/%s", e->d_name);
        snprintf(bak, sizeof bak, "ms0:/LFH/backup/%s", e->d_name);
        DIR *isdir = opendir(src);
        if (!isdir) continue; /* skip plain files */
        closedir(isdir);
        if (exists(dst)) copy_dir(dst, bak);
        if (copy_dir(src, dst) > 0) saves++;
    }
    closedir(d);
    if (saves) snprintf(status, sizeof status, "installed %d save(s)! old ones are in LFH/backup", saves);
    else strcpy(status, "LFH/save/ is empty, put the save folder in there");
}

#define CDR_LINE "ms0:PSP/PLUGINS/cheatdevice_remastered/cdr_compat_loader.prx 1"

static int line_in_gametxt(const char *needle)
{
    FILE *f = fopen("ms0:/seplugins/game.txt", "r");
    if (!f) return 0;
    char line[256];
    int found = 0;
    while (fgets(line, sizeof line, f))
        if (strstr(line, needle)) found = 1;
    fclose(f);
    return found;
}

static void add_gametxt_line(const char *line)
{
    int need_nl = 0;
    FILE *g = fopen("ms0:/seplugins/game.txt", "rb");
    if (g) {
        if (fseek(g, -1, SEEK_END) == 0 && fgetc(g) != '\n') need_nl = 1;
        fclose(g);
    }
    g = fopen("ms0:/seplugins/game.txt", "a");
    if (!g) return;
    fprintf(g, "%s%s\n", need_nl ? "\n" : "", line);
    fclose(g);
}

/* copies a folder tree (cheat device has subfolders) */
static int copy_tree(const char *src, const char *dst)
{
    DIR *d = opendir(src);
    if (!d) return -1;
    mkdir(dst, 0777);
    struct dirent *e;
    int n = 0;
    while ((e = readdir(d))) {
        if (e->d_name[0] == '.') continue;
        char a[512], b[512];
        snprintf(a, sizeof a, "%s/%s", src, e->d_name);
        snprintf(b, sizeof b, "%s/%s", dst, e->d_name);
        DIR *sub = opendir(a);
        if (sub) { closedir(sub); n += copy_tree(a, b); continue; }
        FILE *in = fopen(a, "rb");
        if (!in) continue;
        FILE *out = fopen(b, "wb");
        if (!out) { fclose(in); continue; }
        char buf[4096];
        size_t k;
        while ((k = fread(buf, 1, sizeof buf, in)) > 0) fwrite(buf, 1, k, out);
        fclose(in);
        fclose(out);
        n++;
    }
    closedir(d);
    return n;
}

#define NATIVE_LINE "ms0:/seplugins/gta_native.prx 1"

/* cheat device has to load before nativeres, so nativeres always goes last */
static void native_last(void)
{
    static char keep[4096], native[256];
    keep[0] = native[0] = 0;
    FILE *f = fopen("ms0:/seplugins/game.txt", "r");
    if (!f) return;
    char line[256];
    while (fgets(line, sizeof line, f)) {
        if (strstr(line, "gta_native.prx")) { strncpy(native, line, sizeof native - 1); continue; }
        if (strlen(keep) + strlen(line) + 2 < sizeof keep) strcat(keep, line);
    }
    fclose(f);
    if (!native[0]) return;
    size_t k = strlen(keep);
    if (k && keep[k - 1] != '\n') strcat(keep, "\n");
    native[strcspn(native, "\r\n")] = 0;
    f = fopen("ms0:/seplugins/game.txt", "w");
    if (!f) return;
    fprintf(f, "%s%s\n", keep, native);
    fclose(f);
}

/* copies a prx from the LFH folder into seplugins and adds it to game.txt */
static int install_seplugin(const char *file, const char *line)
{
    char src[300], dst[300];
    snprintf(src, sizeof src, "%s%s", appdir, file);
    snprintf(dst, sizeof dst, "ms0:/seplugins/%s", file);
    FILE *in = fopen(src, "rb");
    if (!in) { snprintf(status, sizeof status, "%s missing in LFH folder", file); return 0; }
    FILE *out = fopen(dst, "wb");
    if (!out) { fclose(in); strcpy(status, "couldn't write to seplugins"); return 0; }
    char buf[4096];
    size_t n;
    while ((n = fread(buf, 1, sizeof buf, in)) > 0) fwrite(buf, 1, n, out);
    fclose(in);
    fclose(out);
    if (!line_in_gametxt(file)) add_gametxt_line(line);
    native_last();
    return 1;
}

static void install_nativeres(void)
{
    if (install_seplugin("gta_native.prx", NATIVE_LINE))
        strcpy(status, "nativeres in! force high memory must be OFF");
}

static void install_controls(void)
{
    if (install_seplugin("gta_remastered.prx", "ms0:/seplugins/gta_remastered.prx 1"))
        strcpy(status, "controls in! unmap right stick in vita settings");
}

static void install_cheatdevice(void)
{
    char src[300];
    snprintf(src, sizeof src, "%scheatdevice_remastered", appdir);
    mkdir("ms0:/PSP/PLUGINS", 0777);
    int n = copy_tree(src, "ms0:/PSP/PLUGINS/cheatdevice_remastered");
    if (n <= 0) { strcpy(status, "cheat device files missing in LFH folder"); return; }
    if (!line_in_gametxt("cdr_compat_loader.prx")) add_gametxt_line(CDR_LINE);
    native_last();
    strcpy(status, "cheat device in! turn on force high memory, then L+UP");
}

static void last_log_lines(char out[3][64])
{
    for (int i = 0; i < 3; i++) out[i][0] = 0;
    FILE *f = fopen("ms0:/LFH/log.txt", "r");
    if (!f) return;
    char line[64];
    while (fgets(line, sizeof line, f)) {
        line[strcspn(line, "\r\n")] = 0;
        strcpy(out[0], out[1]);
        strcpy(out[1], out[2]);
        strcpy(out[2], line);
    }
    fclose(f);
}

static void draw(int sel)
{
    static const char *items[] = { "text mode", "also scan 8-bit text", "install plugin",
                                   "install save (free roam)", "install cheat device", "install nativeres (hd)",
                                   "install remastered controls",
                                   "save settings",
                                   "clear log", "exit" };
    char log[3][64];
    last_log_lines(log);

    pspDebugScreenSetXY(0, 0);
    pspDebugScreenSetTextColor(0xFF00CCFF);
    printf("  liberty family helper  v1.0\n");
    pspDebugScreenSetTextColor(0xFFAAAAAA);
    printf("  lcs family edition, now with chairs\n\n");

    for (int i = 0; i < 10; i++) {
        pspDebugScreenSetTextColor(i == sel ? 0xFF00FFFF : 0xFFFFFFFF);
        printf(" %s %-22s", i == sel ? ">" : " ", items[i]);
        if (i == 0) printf("< %-5s >", modes[mode]);
        if (i == 1) printf("< %-5s >", scan8 ? "on" : "off");
        printf("            \n");
    }

    pspDebugScreenSetTextColor(0xFFAAAAAA);
    printf("\n  plugin in game.txt : %-3s\n", plugin_in_gametxt() ? "yes" : "no");
    printf("  cheat device       : %-3s   (in-game: L + UP)\n", line_in_gametxt("cdr_compat_loader.prx") ? "yes" : "no");
    printf("  nativeres (hd)     : %-3s   (force high memory OFF)\n", line_in_gametxt("gta_native.prx") ? "yes" : "no");
    printf("  radio stul songs   : %d   (SAVEDATA/ULUS10041CUSTOMTRACKS)\n", count_files("ms0:/PSP/SAVEDATA/ULUS10041CUSTOMTRACKS"));
    printf("  remastered controls: %-3s   (right stick camera)\n", line_in_gametxt("gta_remastered.prx") ? "yes" : "no");
    printf("\n  chair = fuck -> SEAT, longer swears -> CHAIR\n");
    printf("  bleep = fuck -> f***\n");

    printf("\n  plugin log:\n");
    for (int i = 0; i < 3; i++) printf("    %-58s\n", log[i][0] ? log[i] : "-");

    pspDebugScreenSetTextColor(0xFF66FF66);
    printf("\n  %-60s\n", status);
    pspDebugScreenSetTextColor(0xFF777777);
    printf("\n  up/down move   left/right change   x select\n");
}

int main(int argc, char *argv[])
{
    if (argc > 0) {
        strncpy(appdir, argv[0], sizeof appdir - 1);
        char *slash = strrchr(appdir, '/');
        if (slash) slash[1] = 0; else appdir[0] = 0;
    }

    pspDebugScreenInit();
    sceCtrlSetSamplingCycle(0);
    sceCtrlSetSamplingMode(PSP_CTRL_MODE_DIGITAL);

    setup_folders();
    load_config();

    int sel = 0;
    unsigned int old = 0;
    SceCtrlData pad;
    for (;;) {
        draw(sel);
        sceDisplayWaitVblankStart();
        sceCtrlReadBufferPositive(&pad, 1);
        unsigned int press = pad.Buttons & ~old;
        old = pad.Buttons;

        if (press & PSP_CTRL_UP) sel = (sel + 9) % 10;
        if (press & PSP_CTRL_DOWN) sel = (sel + 1) % 10;
        if (press & (PSP_CTRL_LEFT | PSP_CTRL_RIGHT)) {
            int d = (press & PSP_CTRL_RIGHT) ? 1 : 2;
            if (sel == 0) mode = (mode + d) % 3;
            if (sel == 1) scan8 = !scan8;
        }
        if (press & PSP_CTRL_CROSS) {
            if (sel == 0) mode = (mode + 1) % 3;
            if (sel == 1) scan8 = !scan8;
            if (sel == 2) install_plugin();
            if (sel == 3) install_save();
            if (sel == 4) install_cheatdevice();
            if (sel == 5) install_nativeres();
            if (sel == 6) install_controls();
            if (sel == 7) save_config();
            if (sel == 8) { sceIoRemove("ms0:/LFH/log.txt"); strcpy(status, "log cleared"); }
            if (sel == 9) break;
        }
    }
    sceKernelExitGame();
    return 0;
}
