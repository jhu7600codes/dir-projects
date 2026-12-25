package com.jhu7600codes.hexdirect;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.net.*;
import android.os.Bundle;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.SSLSocketFactory;
import org.json.JSONObject;

public class Main extends Activity {
    static final String[] SITES = {"hxagon.xyz", "hexagon.pw"};
    static final String[] SPARE = {"104.21.12.167", "172.67.152.208"}; // both sites live behind cloudflare, any of its doors works
    static int crashes;
    final ExecutorService pool = Executors.newFixedThreadPool(4);
    String site, hook, agent; WebView web; TextView status; ProgressBar bar;
    volatile Network real; volatile boolean refused; volatile String details = ""; volatile Direct direct;
    ConnectivityManager cm;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        cm = getSystemService(ConnectivityManager.class); site = getPreferences(0).getString("site", SITES[0]);
        if (!Arrays.asList(SITES).contains(site)) site = SITES[0];
        try (InputStream in = getAssets().open("hook.js")) { hook = new String(all(in), StandardCharsets.UTF_8); } catch (IOException e) { throw new RuntimeException(e); }
        float d = getResources().getDisplayMetrics().density; int p = (int) (12 * d);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(0xff16181d); root.setFitsSystemWindows(true);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(p, p / 2, p / 2, p / 2);
        status = new TextView(this); status.setTextColor(Color.WHITE); status.setTextSize(14); status.setOnClickListener(v -> info()); top.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(button("site", v -> pick())); top.addView(button("retry", v -> start())); root.addView(top);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); bar.setIndeterminate(true); root.addView(bar, new LinearLayout.LayoutParams(-1, (int) (4 * d)));
        web = new WebView(this); web.setBackgroundColor(0xff16181d); root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(root);
        WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setSupportMultipleWindows(false); agent = s.getUserAgentString();
        CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.addJavascriptInterface(new Bridge(), "HexDirect"); web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (!r.isForMainFrame() || ours(r.getUrl())) return false;
                String sc = r.getUrl().getScheme();
                if ("https".equals(sc) || "http".equals(sc)) try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl()).addCategory(Intent.CATEGORY_BROWSABLE)); } catch (ActivityNotFoundException ignored) { }
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail g) { if (++crashes < 3) recreate(); else finish(); return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return ours(r.getUrl()) ? serve(r) : null; }
        });
        start();
    }

    Button button(String t, View.OnClickListener l) { Button b = new Button(this, null, android.R.attr.borderlessButtonStyle); b.setText(t); b.setAllCaps(false); b.setTextColor(0xff8fb4ff); b.setMinWidth(0); b.setMinimumWidth(0); b.setOnClickListener(l); return b; }
    boolean ours(Uri u) { return "https".equals(u.getScheme()) && site.equals(u.getHost()) && (u.getPort() == -1 || u.getPort() == 443); }
    void say(String t) { runOnUiThread(() -> status.setText(t)); }

    // ---- finding the way around the vpn
    void start() {
        web.stopLoading(); bar.setVisibility(View.VISIBLE); say("finding a way to " + site + ".."); final String host = site;
        pool.execute(() -> {
            StringBuilder log = new StringBuilder(); refused = false; Network n = under(); real = n; boolean vpn = vpnOn(); Map<String, String> me = null;
            log.append("vpn: ").append(vpn ? "on" : "off").append('\n');
            if (n == null) log.append("no wifi or mobile network found\n");
            else {
                Direct d = new Direct(this::open, (SSLSocketFactory) SSLSocketFactory.getDefault());
                if (!vpn || free(n)) me = d.probe(host, log);
                if (me == null && vpn) { // the vpn is strict, so ask root for help
                    if (refused) log.append("the vpn doesn't let apps around it\n");
                    say("asking for root.."); if (help(log)) { say("finding a way to " + host + ".."); me = d.probe(host, log); }
                }
                direct = d;
            }
            if (me != null) log.append("the site sees: ").append(me.get("ip")).append(", ").append(me.get("loc")).append('\n');
            details = log.toString(); final Map<String, String> m = me;
            runOnUiThread(() -> {
                if (isDestroyed() || !host.equals(site)) return;
                bar.setVisibility(View.GONE);
                if (m != null) {
                    status.setText("connected as " + new Locale("", String.valueOf(m.get("loc"))).getDisplayCountry(Locale.ENGLISH).toLowerCase(Locale.ENGLISH) + (vpn ? ", around the vpn" : ". turn the vpn on if the page looks broken")); web.loadUrl("https://" + host + "/");
                } else { status.setText("couldn't get through, tap here"); web.loadDataWithBaseURL(null, page(refused && relay == 0 ? "your vpn is strict, so i need root to go around it. tap retry and allow hex direct in your root app (magisk, kernelsu..). if it doesn't ask, turn it on for hex direct in there." : n == null ? "no internet. connect and tap retry." : "every way got blocked on this network. try mobile data instead of wifi (or the other way), then tap retry."), "text/html", "utf-8", null); }
            });
        });
    }

    boolean vpnOn() { for (Network n : cm.getAllNetworks()) { NetworkCapabilities c = cm.getNetworkCapabilities(n); if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true; } return false; }
    /** the wifi or mobile network under the vpn */
    Network under() {
        Network best = null; int top = -1;
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c == null || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue;
            int v = (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? 2 : 0) + (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? 0 : 1);
            if (v > top) { top = v; best = n; }
        }
        return best;
    }
    Socket open(String host, int port, int timeout) throws IOException {
        Network n = real; if (n == null) throw new IOException("no network");
        LinkedHashSet<InetAddress> to = new LinkedHashSet<>(); for (String s : SPARE) to.add(InetAddress.getByAddress(host, InetAddress.getByName(s).getAddress()));
        try { for (InetAddress a : n.getAllByName(host)) if (a instanceof Inet4Address) to.add(a); } catch (IOException ignored) { }
        IOException last = null;
        for (InetAddress a : to) {
            if (relay != 0) try { return Relay.ask(relay, key, n.getNetworkHandle(), a, Math.min(timeout, 4000)); } catch (IOException e) { last = e; continue; }
            Socket s = new Socket();
            try { n.bindSocket(s); s.connect(new InetSocketAddress(a, port), Math.min(timeout, 4000)); return s; }
            catch (IOException e) { last = e; if (String.valueOf(e.getMessage()).contains("EPERM") || String.valueOf(e.getCause()).contains("EPERM")) refused = true; try { s.close(); } catch (IOException ignored) { } }
        }
        throw last;
    }

    /** does the vpn let us pick the network ourselves? */
    boolean free(Network n) {
        try (Socket s = new Socket()) { n.bindSocket(s); return true; } catch (IOException e) { refused = true; return false; }
    }

    // ---- the root helper
    volatile int relay; volatile Process helper; String key;
    synchronized boolean help(StringBuilder log) {
        Process old = helper; if (old != null && old.isAlive() && relay != 0) return true;
        stopHelp(); byte[] k = new byte[24]; new java.security.SecureRandom().nextBytes(k); key = Base64.encodeToString(k, Base64.NO_WRAP | Base64.URL_SAFE);
        String cmd = "CLASSPATH='" + getApplicationInfo().sourceDir + "' exec app_process /system/bin " + Helper.class.getName();
        try {
            final Process p = new ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start(); helper = p;
            p.getOutputStream().write((key + "\n").getBytes(StandardCharsets.UTF_8)); p.getOutputStream().flush();
            Future<Integer> f = pool.submit(() -> {
                BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)); String l;
                while ((l = in.readLine()) != null) { if (l.startsWith("port ")) return Integer.parseInt(l.substring(5).trim()); synchronized (log) { log.append("root: ").append(l).append('\n'); } }
                return 0;
            });
            relay = f.get(45, TimeUnit.SECONDS); log.append(relay == 0 ? "no root\n" : "root helper works\n");
        } catch (TimeoutException e) { log.append("root didn't answer\n"); }
        catch (Exception e) { log.append("no root: ").append(e.getMessage()).append('\n'); }
        if (relay == 0) stopHelp(); return relay != 0;
    }
    void stopHelp() { relay = 0; Process p = helper; helper = null; if (p != null) { try { p.getOutputStream().close(); } catch (IOException ignored) { } p.destroy(); } }

    // ---- answering the page
    static boolean big(String path) { return path.startsWith("/_app/immutable/") || path.matches(".*\\.(js|css|png|jpe?g|gif|webp|svg|ico|woff2?|ttf|mp3|webm|mp4)$"); }

    WebResourceResponse serve(WebResourceRequest r) {
        Uri u = r.getUrl(); String path = u.getEncodedPath() == null || u.getEncodedPath().isEmpty() ? "/" : u.getEncodedPath(); if (u.getEncodedQuery() != null) path += "?" + u.getEncodedQuery();
        if (!r.getMethod().equals("GET")) return make(409, "Wait", "text/html", new HashMap<>(), page("the page wasn't ready yet. go back and press the button again.").getBytes(StandardCharsets.UTF_8));
        try {
            if (big(u.getPath() == null ? "" : u.getPath())) return heavy(u);
            Map<String, String> h = new LinkedHashMap<>(); for (Map.Entry<String, String> e : r.getRequestHeaders().entrySet()) if (!skip(e.getKey())) h.put(e.getKey(), e.getValue());
            Direct.Answer a = ask("GET", path, h, null); String to = a.get("Location");
            if (a.code >= 300 && a.code < 400 && to != null) {
                URI next = URI.create("https://" + site + path).resolve(to);
                if (r.isForMainFrame()) return make(200, "OK", "text/html", new HashMap<>(), ("<script>location.replace(" + JSONObject.quote(next.toString()).replace("<", "\\u003c") + ")</script>").getBytes(StandardCharsets.UTF_8));
                if (!site.equals(next.getHost())) throw new IOException("sent elsewhere"); a = ask("GET", next.getRawPath() + (next.getRawQuery() == null ? "" : "?" + next.getRawQuery()), h, null);
                if (a.code >= 300 && a.code < 400) throw new IOException("sent around too much");
            }
            byte[] body = a.body; String type = a.get("Content-Type"); if (type == null) type = "application/octet-stream";
            if (type.startsWith("text/html")) body = hooked(new String(body, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
            return make(a.code == 304 ? 200 : a.code, a.reason, type, flat(a), body);
        } catch (Exception e) {
            details += r.getMethod() + " " + u.getPath() + ": " + e + "\n";
            return make(502, "Blocked", "text/html", new HashMap<>(), r.isForMainFrame() ? page("this page got cut off. tap retry.").getBytes(StandardCharsets.UTF_8) : new byte[0]);
        }
    }
    static boolean skip(String k) { return k.matches("(?i)host|connection|content-length|accept-encoding|cookie|origin|referer|x-requested-with|if-.*|range"); }

    Direct.Answer ask(String method, String path, Map<String, String> h, byte[] body) throws IOException {
        Direct d = direct; if (d == null) throw new IOException("not connected"); String url = "https://" + site + "/";
        String c = CookieManager.getInstance().getCookie("https://" + site + path); if (c != null) h.put("Cookie", c);
        if (!method.equals("GET")) { h.put("Origin", "https://" + site); h.put("Referer", url); }
        if (!h.containsKey("User-Agent")) h.put("User-Agent", agent);
        Direct.Answer a = null; IOException last = null;
        for (int i = 0; i < (method.equals("GET") ? 2 : 1) && a == null; i++) try { a = d.once(method, site, path, h, body, 15000); } catch (IOException e) { last = e; } // a form is only ever sent once
        if (a == null) throw last;
        List<String> set = a.head.get("Set-Cookie"); if (set != null) { for (String x : set) CookieManager.getInstance().setCookie("https://" + site + path, x); CookieManager.getInstance().flush(); }
        return a;
    }

    /** pictures, scripts and styles: the usual way, so through the vpn when it's on. no cookies go along */
    WebResourceResponse heavy(Uri u) throws IOException {
        File f = null;
        if (u.getPath().startsWith("/_app/immutable/")) { f = new File(getCacheDir(), site + u.getPath().replace('/', '_')); if (f.isFile()) try (InputStream in = new FileInputStream(f)) { return make(200, "OK", kind(u.getPath()), new HashMap<>(), all(in)); } }
        HttpURLConnection c = (HttpURLConnection) new URL(u.toString()).openConnection(); c.setConnectTimeout(8000); c.setReadTimeout(12000); c.setRequestProperty("User-Agent", agent); c.setInstanceFollowRedirects(false);
        try {
            if (c.getResponseCode() != 200) return make(404, "Not found", "text/plain", new HashMap<>(), new byte[0]);
            byte[] b; try (InputStream in = c.getInputStream()) { b = all(in); }
            if (f != null) { File t = File.createTempFile("get", null, getCacheDir()); try (OutputStream o = new FileOutputStream(t)) { o.write(b); } if (!t.renameTo(f)) t.delete(); }
            return make(200, "OK", kind(u.getPath()), new HashMap<>(), b);
        } finally { c.disconnect(); }
    }
    static String kind(String p) { if (p.endsWith(".js")) return "text/javascript"; if (p.endsWith(".css")) return "text/css"; if (p.endsWith(".svg")) return "image/svg+xml"; if (p.endsWith(".woff2")) return "font/woff2"; String k = URLConnection.guessContentTypeFromName(p); return k == null ? "application/octet-stream" : k; }
    static byte[] all(InputStream in) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] x = new byte[16384]; int n; while ((n = in.read(x)) > 0) { o.write(x, 0, n); if (o.size() > 30 << 20) throw new IOException("too big"); } return o.toByteArray(); }
    static Map<String, String> flat(Direct.Answer a) { Map<String, String> m = new HashMap<>(); for (Map.Entry<String, List<String>> e : a.head.entrySet()) if (!e.getKey().matches("(?i)set-cookie|connection|content-type|alt-svc|nel|report-to")) m.put(e.getKey(), String.join(", ", e.getValue())); return m; }
    static WebResourceResponse make(int code, String reason, String type, Map<String, String> h, byte[] b) { return new WebResourceResponse(type.split(";")[0].trim(), type.startsWith("text/") || type.contains("json") ? "utf-8" : null, code, reason.isEmpty() ? "OK" : reason, h, new ByteArrayInputStream(b)); }
    String hooked(String t) { String s = "<script>" + hook + "</script>"; int i = t.toLowerCase(Locale.ROOT).indexOf("<head>"); return i < 0 ? s + t : t.substring(0, i + 6) + s + t.substring(i + 6); }
    static String page(String t) { return "<!doctype html><meta name=viewport content='width=device-width'><body style='background:#16181d;color:#ddd;font:18px sans-serif;padding:24px'>" + t; }

    class Bridge {
        @JavascriptInterface public void send(int id, String method, String url, String head, String body) {
            pool.execute(() -> {
                String js;
                try {
                    Uri u = Uri.parse(url); if (!ours(u)) throw new IOException("wrong site");
                    if (!method.matches("POST|PUT|PATCH|DELETE")) throw new IOException("wrong method");
                    JSONObject j = new JSONObject(head); Map<String, String> h = new LinkedHashMap<>(); for (Iterator<String> i = j.keys(); i.hasNext(); ) { String k = i.next(); if (!skip(k)) h.put(k, j.getString(k)); }
                    Direct.Answer a = ask(method, u.getEncodedPath() + (u.getEncodedQuery() == null ? "" : "?" + u.getEncodedQuery()), h, Base64.decode(body, Base64.DEFAULT));
                    Map<String, String> f = flat(a); String type = a.get("Content-Type"); if (type != null) f.put("content-type", type); int code = a.code;
                    if (code >= 300 && code < 400 && a.get("Location") != null) { f.put("x-hx-location", URI.create(url).resolve(a.get("Location")).toString()); code = 200; }
                    byte[] b = type != null && type.startsWith("text/html") ? hooked(new String(a.body, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8) : a.body;
                    js = "__hxDone(" + id + "," + code + "," + new JSONObject(f) + ",'" + Base64.encodeToString(b, Base64.NO_WRAP) + "',null)";
                } catch (Exception e) { details += method + ": " + e + "\n"; js = "__hxDone(" + id + ",0,{},''," + JSONObject.quote("the connection got cut. check if it was sent before you try again") + ")"; }
                final String out = js; runOnUiThread(() -> { if (!isDestroyed()) web.evaluateJavascript(out, null); });
            });
        }
    }

    // ---- small windows
    void pick() { new AlertDialog.Builder(this).setTitle("which hexagon?").setItems(new String[]{"hxagon.xyz (open, has the application)", "hexagon.pw (the original)"}, (d, i) -> { site = SITES[i]; getPreferences(0).edit().putString("site", site).apply(); start(); }).show(); }
    void info() {
        new AlertDialog.Builder(this).setTitle("details").setMessage(details.isEmpty() ? "nothing yet" : details).setPositiveButton("ok", null)
            .setNeutralButton("copy without ip", (d, i) -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("log", details.replaceAll("the site sees: [^,\\n]+", "the site sees: (hidden)")))).show();
    }
    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy() { pool.shutdownNow(); stopHelp(); web.destroy(); super.onDestroy(); }
}
