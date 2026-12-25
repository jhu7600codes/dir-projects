package com.jhu7600codes.hexdirect;
import java.net.*;
/** the root helper's relay, going to the fake block instead of the phone's network */
public class R {
    final Relay r; static final String KEY = "a-test-key-that-is-long-enough-000";
    public R(int port) throws Exception {
        r = new Relay(KEY, (n, to, t) -> {
            if (n != 77) throw new java.io.IOException("wrong network"); Socket s = new Socket(); s.connect(new InetSocketAddress("127.0.0.1", port), t); s.getOutputStream().write("hxagon.xyz\n".getBytes()); s.getOutputStream().flush(); Thread.sleep(30); return s;
        }); Relay.go(() -> { try { r.run(); } catch (Exception e) { } });
    }
    public Socket open(int t) throws java.io.IOException { return Relay.ask(r.port(), KEY, 77, InetAddress.getByName("104.21.12.167"), t); }
    public void bad() throws Exception {
        try { Relay.ask(r.port(), "wrong key", 77, InetAddress.getByName("104.21.12.167"), 2000); System.out.println("FAIL a wrong key got in"); } catch (Exception e) { System.out.println("ok   wrong key: " + e.getMessage()); }
        try { Relay.ask(r.port(), KEY, 1, InetAddress.getByName("104.21.12.167"), 2000); System.out.println("FAIL"); } catch (Exception e) { System.out.println("ok   errors come back: " + e.getMessage()); }
    }
}
