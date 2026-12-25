package com.jhu7600codes.hexdirect;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;

/**
 * passes connections on. runs in the root helper, and only for whoever knows the key.
 * a connection starts with three lines: key, network number, address. the answer is one line, "ok" or what went wrong.
 */
class Relay {
    interface Out { Socket open(long network, InetAddress to, int timeout) throws Exception; }
    final ServerSocket server; final byte[] key; final Out out;

    Relay(String key, Out out) throws IOException { this.key = key.getBytes("UTF-8"); this.out = out; server = new ServerSocket(0, 50, InetAddress.getByAddress(new byte[]{127, 0, 0, 1})); }
    int port() { return server.getLocalPort(); }

    void run() throws IOException {
        while (true) { Socket s = server.accept(); go(() -> one(s)); }
    }
    static void go(Runnable r) { Thread t = new Thread(r, "relay"); t.setDaemon(true); t.start(); }

    void one(Socket a) {
        Socket b = null;
        try {
            a.setSoTimeout(5000); a.setTcpNoDelay(true); InputStream in = a.getInputStream();
            if (!MessageDigest.isEqual(line(in).getBytes("UTF-8"), key)) return;
            long net = Long.parseLong(line(in)); String ip = line(in); if (!ip.matches("[0-9.]{7,15}")) return;
            try { b = out.open(net, InetAddress.getByName(ip), 4000); }
            catch (Throwable e) { a.getOutputStream().write((String.valueOf(e).replaceAll("[\\r\\n]", " ") + "\n").getBytes("UTF-8")); return; }
            b.setTcpNoDelay(true); a.setSoTimeout(60000); b.setSoTimeout(60000); a.getOutputStream().write("ok\n".getBytes()); a.getOutputStream().flush();
            final Socket to = b; Thread t = new Thread(() -> pump(a, to), "relay up"); t.setDaemon(true); t.start(); pump(b, a); t.join(1000);
        } catch (Exception ignored) {
        } finally { shut(a); if (b != null) shut(b); }
    }
    static void pump(Socket a, Socket b) {
        try { InputStream i = a.getInputStream(); OutputStream o = b.getOutputStream(); byte[] x = new byte[16384]; int n; while ((n = i.read(x)) > 0) { o.write(x, 0, n); o.flush(); } b.shutdownOutput(); }
        catch (IOException e) { shut(a); shut(b); }
    }
    static void shut(Socket s) { try { s.close(); } catch (IOException ignored) { } }
    static String line(InputStream in) throws IOException { StringBuilder b = new StringBuilder(); int c; while ((c = in.read()) != '\n') { if (c < 0 || b.length() > 300) throw new IOException("bad line"); b.append((char) c); } return b.toString(); }

    /** the app's side */
    static Socket ask(int port, String key, long network, InetAddress to, int timeout) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), port), 2000); s.setSoTimeout(timeout + 1500); s.setTcpNoDelay(true);
            s.getOutputStream().write((key + "\n" + network + "\n" + to.getHostAddress() + "\n").getBytes("UTF-8")); s.getOutputStream().flush();
            String a = line(s.getInputStream()); if (!a.equals("ok")) throw new IOException(a); return s;
        } catch (IOException e) { shut(s); throw e; }
    }
}
