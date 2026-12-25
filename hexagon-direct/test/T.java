import com.jhu7600codes.hexdirect.Direct;
import java.net.*; import java.util.*;
public class T {
    static void check(boolean b, String t) { System.out.println((b ? "ok   " : "FAIL ") + t); }
    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[0]);
        Direct d = new Direct((h, p, t) -> { Socket s = new Socket(); s.connect(new InetSocketAddress("127.0.0.1", port), t); s.getOutputStream().write((h + "\n").getBytes()); s.getOutputStream().flush(); try { Thread.sleep(30); } catch (InterruptedException e) { } return s; }, (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault());
        StringBuilder l = new StringBuilder(); Map<String, String> m = d.probe("hxagon.xyz", l); System.out.print(l); check(m != null, "got through with way " + d.way);
        if (m == null) return;
        for (String x : new String[]{"/", "/login", "/applications", "/legal/terms"}) { Direct.Answer p = d.once("GET", "hxagon.xyz", x, new LinkedHashMap<>(), null, 8000); check(p.code == 200 && new String(p.body).contains("</html>"), "page " + x + " " + p.body.length + " csp " + p.get("Content-Security-Policy")); }
        // an empty login: shows that forms arrive, without making anything
        Map<String, String> h = new LinkedHashMap<>(); h.put("Origin", "https://hxagon.xyz"); h.put("Content-Type", "application/x-www-form-urlencoded"); h.put("x-sveltekit-action", "true"); h.put("Accept", "application/json");
        Direct.Answer p = d.once("POST", "hxagon.xyz", a[2], h, "username=&password=".getBytes(), 8000); String b = new String(p.body); check(p.code == 200 && b.contains("\"failure\""), "form answer " + p.code + " " + b.substring(0, Math.min(140, b.length())));
        try { d.once("GET", "hxagon.xyz", a[1], new LinkedHashMap<>(), null, 4000); check(false, "the fake block did nothing"); } catch (Exception e) { check(true, "big files really are blocked: " + e.getMessage()); }
    }
}
