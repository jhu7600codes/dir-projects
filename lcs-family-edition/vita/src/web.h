/*
 * the little lfvitah website: shares the lcs iso that pkgj made
 * (install_psp_as_pbp 0) over wifi, so a phone or laptop can grab single
 * files or the whole iso. it only reads the iso, nothing gets decrypted here.
 *
 * included from main.c after the drawing helpers.
 */
#include <psp2/net/net.h>
#include <psp2/net/netctl.h>

#define ISO_DIR   PSPEMU "/ISO"
#define WEB_PORT  8080
#define MAX_FILES 3000

typedef struct { char path[96]; uint32_t lba, size; } IsoFile;
static IsoFile iso_files[MAX_FILES];
static int iso_nfiles;
static char iso_path[256];
static SceOff iso_size;

static int iso_read(SceUID fd, uint32_t lba, void *buf, int len)
{
    return sceIoPread(fd, buf, len, (SceOff)lba * 2048);
}

static void iso_walk(SceUID fd, uint32_t lba, uint32_t size, const char *prefix, int depth)
{
    static uint8_t sec[2048];
    if (depth > 8) return;
    for (uint32_t off = 0; off < size; off += 2048) {
        if (iso_read(fd, lba + off / 2048, sec, 2048) != 2048) return;
        for (int p = 0; p < 2048;) {
            int len = sec[p];
            if (!len) break; /* rest of this sector is padding */
            uint32_t ext = sec[p + 2] | sec[p + 3] << 8 | sec[p + 4] << 16 | (uint32_t)sec[p + 5] << 24;
            uint32_t sz = sec[p + 10] | sec[p + 11] << 8 | sec[p + 12] << 16 | (uint32_t)sec[p + 13] << 24;
            int dir = sec[p + 25] & 2, nl = sec[p + 32];
            if (p + 33 + nl > 2048) break;
            if (!(nl == 1 && sec[p + 33] <= 1)) {
                char name[64];
                int n = 0;
                for (int i = 0; i < nl && n < 63; i++) {
                    if (sec[p + 33 + i] == ';') break;
                    name[n++] = sec[p + 33 + i];
                }
                name[n] = 0;
                char full[96];
                snprintf(full, sizeof full, "%s%s%s", prefix, prefix[0] ? "/" : "", name);
                if (dir) iso_walk(fd, ext, sz, full, depth + 1);
                else if (iso_nfiles < MAX_FILES) {
                    IsoFile *f = &iso_files[iso_nfiles++];
                    snprintf(f->path, sizeof f->path, "%s", full);
                    f->lba = ext;
                    f->size = sz;
                }
            }
            p += len;
        }
    }
}

static int iso_is_lcs(void)
{
    for (int i = 0; i < iso_nfiles; i++)
        if (!strcmp(iso_files[i].path, "UMD_DATA.BIN")) {
            char id[16] = {0};
            SceUID fd = sceIoOpen(iso_path, SCE_O_RDONLY, 0);
            if (fd < 0) return 0;
            iso_read(fd, iso_files[i].lba, id, 10);
            sceIoClose(fd);
            return !strncmp(id, "ULUS-10041", 10) || !strncmp(id, "ULES-00151", 10) || !strncmp(id, "ULES-00182", 10);
        }
    return 0;
}

/* finds the lcs iso in ux0:pspemu/ISO */
static int iso_find(void)
{
    iso_nfiles = 0;
    SceUID d = sceIoDopen(ISO_DIR);
    if (d < 0) return 0;
    SceIoDirent e;
    while (sceIoDread(d, &e) > 0) {
        int l = strlen(e.d_name);
        if (l < 5 || strcasecmp(e.d_name + l - 4, ".iso")) continue;
        snprintf(iso_path, sizeof iso_path, ISO_DIR "/%s", e.d_name);
        SceUID fd = sceIoOpen(iso_path, SCE_O_RDONLY, 0);
        if (fd < 0) continue;
        uint8_t pvd[2048];
        iso_nfiles = 0;
        if (iso_read(fd, 16, pvd, 2048) == 2048 && !memcmp(pvd + 1, "CD001", 5)) {
            uint8_t *r = pvd + 156; /* root directory record */
            uint32_t lba = r[2] | r[3] << 8 | r[4] << 16 | (uint32_t)r[5] << 24;
            uint32_t sz = r[10] | r[11] << 8 | r[12] << 16 | (uint32_t)r[13] << 24;
            iso_walk(fd, lba, sz, "", 0);
        }
        sceIoClose(fd);
        if (iso_is_lcs()) { sceIoDclose(d); iso_size = file_size(iso_path); return 1; }
    }
    sceIoDclose(d);
    iso_nfiles = 0;
    return 0;
}

/* ------------------------------------------------------------------ http */

static const char *const quick[][2] = {
    /* label, extensions */
    { "text files", "gxt" },
    { "models & textures", "img dir txd mdl chk wrld col2 dff" },
    { "audio & voices", "raw sdt at3 sfx bnk vag lst" },
    { "videos", "pmf pss" },
    { "everything", "" },
};

static int ext_in(const char *path, const char *list)
{
    if (!list[0]) return 1;
    const char *dot = strrchr(path, '.');
    if (!dot) return 0;
    char ext[8];
    int n = 0;
    for (const char *c = dot + 1; *c && n < 7; c++) ext[n++] = (*c >= 'A' && *c <= 'Z') ? *c + 32 : *c;
    ext[n] = 0;
    for (const char *w = list; *w;) {
        int l = strcspn(w, " ");
        if (l == n && !strncmp(w, ext, n)) return 1;
        w += l;
        while (*w == ' ') w++;
    }
    return 0;
}

static int send_all(int s, const void *buf, int len)
{
    const char *p = buf;
    while (len > 0) {
        int n = sceNetSend(s, p, len, 0);
        if (n <= 0) return -1;
        p += n;
        len -= n;
    }
    return 0;
}

static void send_str(int s, const char *str) { send_all(s, str, strlen(str)); }

static void send_range(int s, uint32_t lba, SceOff size)
{
    static char buf[128 * 1024];
    SceUID fd = sceIoOpen(iso_path, SCE_O_RDONLY, 0);
    if (fd < 0) return;
    SceOff pos = (SceOff)lba * 2048, left = size;
    while (left > 0) {
        int n = left > (SceOff)sizeof buf ? (int)sizeof buf : (int)left;
        n = sceIoPread(fd, buf, n, pos);
        if (n <= 0 || send_all(s, buf, n) < 0) break;
        pos += n;
        left -= n;
    }
    sceIoClose(fd);
}

static int web_served;

static void web_page(int s, int q)
{
    static char page[512 * 1024];
    int n = 0;
#define OUT(...) n += snprintf(page + n, sizeof page - n > 0 ? sizeof page - n : 0, __VA_ARGS__)
    OUT("<!doctype html><html><head><meta charset=utf-8>"
        "<meta name=viewport content='width=device-width,initial-scale=1'><title>LFVitaH</title><style>"
        "body{margin:0;font-family:monospace;color:#fff;background:linear-gradient(#0e0822,#4e2850 70%%,#c85a3c);min-height:100vh}"
        "h1{margin:0;padding:12px 16px;background:#000;color:#ffc830;border-bottom:3px solid #e82890;text-shadow:2px 2px #000}"
        ".b{display:inline-block;margin:6px;padding:10px 14px;background:#000;color:#fff;border:2px solid #e82890;text-decoration:none}"
        ".b.on,.b:hover{background:#e82890}.iso{border-color:#ffc830;color:#ffc830}"
        "table{margin:8px;border-collapse:collapse}td{padding:4px 10px;border-bottom:1px solid #fff3}a{color:#ffc830}"
        "</style></head><body><h1>LFVitaH &middot; liberty family game files</h1><div style='padding:8px'>");
    if (!iso_nfiles) {
        OUT("<p>no lcs iso found in ux0:pspemu/ISO.</p><p>in vitashell set <b>install_psp_as_pbp 0</b> in "
            "ux0:pkgj/config.txt, download lcs again in pkgj, then press share again in LFVitaH.</p></div></body></html>");
    } else {
        for (int i = 0; i < (int)(sizeof quick / sizeof quick[0]); i++)
            OUT("<a class='b%s' href='/?q=%d'>%s</a>", i == q ? " on" : "", i, quick[i][0]);
        OUT("<a class='b iso' href='/iso'>download whole iso (%d mb)</a>", (int)(iso_size >> 20));
        OUT("<a class='b' href='/ls.txt'>file list (txt)</a>");
        OUT("<table><tr><td><b>file</b></td><td><b>size</b></td></tr>");
        int shown = 0;
        for (int i = 0; i < iso_nfiles && n < (int)sizeof page - 512; i++) {
            if (!ext_in(iso_files[i].path, quick[q][1])) continue;
            OUT("<tr><td><a href='/f/%d'>%s</a></td><td>%u kb</td></tr>", i, iso_files[i].path,
                (unsigned)((iso_files[i].size + 1023) / 1024));
            shown++;
        }
        if (!shown) OUT("<tr><td>nothing in this group</td><td></td></tr>");
        OUT("</table></div></body></html>");
    }
    char head[160];
    snprintf(head, sizeof head, "HTTP/1.0 200 OK\r\nContent-Type: text/html\r\nContent-Length: %d\r\n\r\n", n);
    send_str(s, head);
    send_all(s, page, n);
#undef OUT
}

static void web_request(int s)
{
    char req[2048];
    int n = sceNetRecv(s, req, sizeof req - 1, 0);
    if (n <= 0) return;
    req[n] = 0;
    char path[256] = "/";
    sscanf(req, "GET %255s", path);
    web_served++;

    if (!strcmp(path, "/iso") && iso_nfiles) {
        const char *name = strrchr(iso_path, '/');
        char head[384];
        snprintf(head, sizeof head, "HTTP/1.0 200 OK\r\nContent-Type: application/octet-stream\r\n"
                 "Content-Length: %lld\r\nContent-Disposition: attachment; filename=\"%s\"\r\n\r\n",
                 (long long)iso_size, name ? name + 1 : "lcs.iso");
        send_str(s, head);
        send_range(s, 0, iso_size);
    } else if (!strncmp(path, "/f/", 3) && iso_nfiles) {
        int i = atoi(path + 3);
        if (i < 0 || i >= iso_nfiles) { send_str(s, "HTTP/1.0 404 Not Found\r\n\r\n"); return; }
        const char *name = strrchr(iso_files[i].path, '/');
        char head[384];
        snprintf(head, sizeof head, "HTTP/1.0 200 OK\r\nContent-Type: application/octet-stream\r\n"
                 "Content-Length: %u\r\nContent-Disposition: attachment; filename=\"%s\"\r\n\r\n",
                 (unsigned)iso_files[i].size, name ? name + 1 : iso_files[i].path);
        send_str(s, head);
        send_range(s, iso_files[i].lba, iso_files[i].size);
    } else if (!strcmp(path, "/ls.txt")) {
        static char list[MAX_FILES * 120];
        int l = 0;
        for (int i = 0; i < iso_nfiles && l < (int)sizeof list - 128; i++)
            l += snprintf(list + l, sizeof list - l, "%d\t%u\t%s\n", i, (unsigned)iso_files[i].size, iso_files[i].path);
        char head[128];
        snprintf(head, sizeof head, "HTTP/1.0 200 OK\r\nContent-Type: text/plain\r\nContent-Length: %d\r\n\r\n", l);
        send_str(s, head);
        send_all(s, list, l);
    } else {
        int q = 0;
        char *qs = strstr(path, "q=");
        if (qs) q = atoi(qs + 2);
        if (q < 0 || q >= (int)(sizeof quick / sizeof quick[0])) q = 0;
        web_page(s, q);
    }
}

static void web_screen(const char *l1, const char *l2, const char *l3)
{
    draw_bg();
    draw_header("game file sharing");
    text(3, 4, C_TITLE, "%s", l1);
    if (l2) text(3, 6, C_TEXT, "%s", l2);
    if (l3) text(3, 8, C_DIM, "%s", l3);
    text(3, 20, C_SEL, "o = stop sharing");
    screen_flip();
}

static void web_run(void)
{
    busy("looking for the lcs iso...");
    iso_find();

    static char netmem[1024 * 1024];
    sceSysmoduleLoadModule(SCE_SYSMODULE_NET);
    SceNetInitParam np = { netmem, sizeof netmem, 0 };
    sceNetInit(&np);
    sceNetCtlInit();
    SceNetCtlInfo info;
    memset(&info, 0, sizeof info);
    if (sceNetCtlInetGetInfo(SCE_NETCTL_INFO_GET_IP_ADDRESS, &info) < 0 || !info.ip_address[0]) {
        set_status(C_BAD, "no wifi. connect the vita to wifi first");
        sceNetCtlTerm();
        sceNetTerm();
        return;
    }

    int srv = sceNetSocket("lfvitah", SCE_NET_AF_INET, SCE_NET_SOCK_STREAM, 0);
    int one = 1;
    sceNetSetsockopt(srv, SCE_NET_SOL_SOCKET, SCE_NET_SO_REUSEADDR, &one, sizeof one);
    SceNetSockaddrIn a;
    memset(&a, 0, sizeof a);
    a.sin_len = sizeof a;
    a.sin_family = SCE_NET_AF_INET;
    a.sin_port = sceNetHtons(WEB_PORT);
    a.sin_addr.s_addr = SCE_NET_INADDR_ANY;
    if (srv < 0 || sceNetBind(srv, (SceNetSockaddr *)&a, sizeof a) < 0 || sceNetListen(srv, 4) < 0) {
        set_status(C_BAD, "couldn't start the website");
        if (srv >= 0) sceNetSocketClose(srv);
        sceNetCtlTerm();
        sceNetTerm();
        return;
    }
    sceNetSetsockopt(srv, SCE_NET_SOL_SOCKET, SCE_NET_SO_NBIO, &one, sizeof one);

    char url[64], l3[96];
    snprintf(url, sizeof url, "open  http://%s:%d  on your phone or laptop", info.ip_address, WEB_PORT);
    SceCtrlData pad, old;
    sceCtrlPeekBufferPositive(0, &old, 1);
    for (;;) {
        if (iso_nfiles) snprintf(l3, sizeof l3, "sharing %s (%d files), %d requests", strrchr(iso_path, '/') + 1, iso_nfiles, web_served);
        else snprintf(l3, sizeof l3, "no lcs iso yet, the page tells you how to get one");
        web_screen("game file sharing is ON", url, l3);
        sceCtrlPeekBufferPositive(0, &pad, 1);
        unsigned press = pad.buttons & ~old.buttons;
        old = pad;
        if (press & SCE_CTRL_CIRCLE) break;

        SceNetSockaddrIn ca;
        unsigned int cl = sizeof ca;
        int c = sceNetAccept(srv, (SceNetSockaddr *)&ca, &cl);
        if (c >= 0) {
            int zero = 0;
            sceNetSetsockopt(c, SCE_NET_SOL_SOCKET, SCE_NET_SO_NBIO, &zero, sizeof zero);
            web_screen("sending...", url, "big files take a while, keep the vita awake");
            web_request(c);
            sceNetSocketClose(c);
        }
    }
    sceNetSocketClose(srv);
    sceNetCtlTerm();
    sceNetTerm();
    sceSysmoduleUnloadModule(SCE_SYSMODULE_NET);
    set_status(C_GOOD, "sharing stopped");
}
