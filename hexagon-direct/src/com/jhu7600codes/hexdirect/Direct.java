package com.jhu7600codes.hexdirect;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import javax.net.ssl.*;

/**
 * a tiny https client for connections that get cut after about 16 kb.
 * every request gets its own connection and asks for packed answers, so pages stay small.
 * the hello message (which has the site's name in it) can be sent in parts.
 */
public class Direct {
    /** opens a plain connection on the phone's real network */
    public interface Opener { Socket open(String host, int port, int timeout) throws IOException; }

    public static class Answer {
        public int code; public String reason = "OK";
        public Map<String, List<String>> head = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        public byte[] body = new byte[0];
        public String get(String k) { List<String> l = head.get(k); return l == null ? null : l.get(0); }
    }

    /** 0 sends the hello normally, 1 in two packets, 2 in two tls records, 3 in both ways */
    public static final int WAYS = 4;
    static final int MAX = 8 << 20;
    public volatile int way = 0;
    final Opener opener;
    final SSLSocketFactory tls;

    public Direct(Opener o, SSLSocketFactory f) { opener = o; tls = f; }

    /** finds a way that gets through. returns the site's own view of us (ip, country) or null */
    public Map<String, String> probe(String host, StringBuilder log) {
        for (int w = 0; w < WAYS; w++) {
            way = w;
            try {
                Answer a = once("GET", host, "/cdn-cgi/trace", new LinkedHashMap<>(), null, 6000);
                Map<String, String> m = new HashMap<>();
                for (String l : new String(a.body, "UTF-8").split("\n")) { int i = l.indexOf('='); if (i > 0) m.put(l.substring(0, i), l.substring(i + 1).trim()); }
                if (a.code == 200 && m.containsKey("ip")) { log.append("way ").append(w).append(": works\n"); return m; }
                log.append("way ").append(w).append(": answer ").append(a.code).append('\n');
            } catch (Exception e) { log.append("way ").append(w).append(": ").append(e.getClass().getSimpleName()).append(' ').append(e.getMessage()).append('\n'); }
        }
        return null;
    }

    /** one request on one connection. never repeated here, so a form can't be sent twice */
    public Answer once(String method, String host, String path, Map<String, String> h, byte[] body, int timeout) throws IOException {
        for (Map.Entry<String, String> e : h.entrySet()) if ((e.getKey() + e.getValue()).matches("(?s).*[\\r\\n].*")) throw new IOException("bad header");
        if ((method + path).matches("(?s).*[\\r\\n ].*")) throw new IOException("bad address");
        Socket raw = opener.open(host, 443, timeout);
        try {
            raw.setSoTimeout(timeout); raw.setTcpNoDelay(true);
            Socket c = way == 0 ? raw : new Split(raw, way, host);
            SSLSocket s = (SSLSocket) tls.createSocket(c, host, 443, true);
            SSLParameters p = s.getSSLParameters(); p.setEndpointIdentificationAlgorithm("HTTPS"); p.setServerNames(Collections.singletonList(new SNIHostName(host))); s.setSSLParameters(p);
            s.startHandshake();
            StringBuilder b = new StringBuilder(method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n");
            if (!h.containsKey("Accept-Encoding")) b.append("Accept-Encoding: gzip\r\n");
            for (Map.Entry<String, String> e : h.entrySet()) b.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            if (body != null) b.append("Content-Length: ").append(body.length).append("\r\n");
            OutputStream o = s.getOutputStream(); o.write(b.append("\r\n").toString().getBytes("UTF-8"));
            if (body != null) o.write(body);
            o.flush();
            return read(new BufferedInputStream(s.getInputStream()), method);
        } finally { try { raw.close(); } catch (IOException ignored) { } }
    }

    static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); int c;
        while ((c = in.read()) != '\n') { if (c < 0) throw new EOFException("cut off"); if (b.size() > 65536) throw new IOException("long line"); if (c != '\r') b.write(c); }
        return b.toString("UTF-8");
    }

    static Answer read(InputStream in, String method) throws IOException {
        Answer a = new Answer(); String l;
        do {
            String[] f = line(in).split(" ", 3); if (f.length < 2) throw new IOException("bad answer");
            a.code = Integer.parseInt(f[1]); a.reason = f.length > 2 && !f[2].isEmpty() ? f[2] : "OK"; a.head.clear();
            while (!(l = line(in)).isEmpty()) { int i = l.indexOf(':'); if (i > 0) a.head.computeIfAbsent(l.substring(0, i).trim(), k -> new ArrayList<>()).add(l.substring(i + 1).trim()); }
        } while (a.code >= 100 && a.code < 200);
        if (method.equals("HEAD") || a.code == 204 || a.code == 304) return a;
        ByteArrayOutputStream b = new ByteArrayOutputStream(); String te = a.get("Transfer-Encoding"), cl = a.get("Content-Length");
        if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
            int n;
            while ((n = Integer.parseInt(line(in).split(";")[0].trim(), 16)) > 0) { copy(in, b, n); line(in); }
        } else if (cl != null) copy(in, b, Long.parseLong(cl));
        else { byte[] x = new byte[8192]; int n; while ((n = in.read(x)) > 0) { b.write(x, 0, n); if (b.size() > MAX) throw new IOException("too big"); } }
        a.body = b.toByteArray();
        if ("gzip".equalsIgnoreCase(a.get("Content-Encoding"))) {
            GZIPInputStream g = new GZIPInputStream(new ByteArrayInputStream(a.body)); b.reset(); byte[] x = new byte[8192]; int n;
            while ((n = g.read(x)) > 0) { b.write(x, 0, n); if (b.size() > MAX) throw new IOException("too big"); }
            a.body = b.toByteArray(); a.head.remove("Content-Encoding");
        }
        a.head.remove("Transfer-Encoding"); a.head.remove("Content-Length");
        return a;
    }

    static void copy(InputStream in, ByteArrayOutputStream b, long n) throws IOException {
        if (n < 0 || b.size() + n > MAX) throw new IOException("too big");
        byte[] x = new byte[8192];
        while (n > 0) { int r = in.read(x, 0, (int) Math.min(x.length, n)); if (r < 0) throw new EOFException("cut off"); b.write(x, 0, r); n -= r; }
    }

    /** a socket that sends the first message in parts, cut in the middle of the site's name */
    static class Split extends Socket {
        final Socket s; final OutputStream out;
        Split(Socket s, int way, String host) throws IOException {
            this.s = s; final OutputStream o = s.getOutputStream();
            out = new OutputStream() {
                boolean done;
                @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }
                @Override public void write(byte[] b, int off, int len) throws IOException {
                    if (done || len < 6 || b[off] != 22) { o.write(b, off, len); return; }
                    done = true; byte[] m = Arrays.copyOfRange(b, off, off + len); int at = find(m, host.getBytes("US-ASCII"));
                    int cut = at < 0 ? 40 : at + host.length() / 2; int rec = ((m[3] & 255) << 8 | m[4] & 255) + 5;
                    if (cut >= len || rec > len) { o.write(m); return; }
                    if ((way & 2) != 0) { // two tls records instead of one
                        ByteArrayOutputStream n = new ByteArrayOutputStream(); int a = cut - 5, c = rec - cut;
                        n.write(m, 0, 3); n.write(a >> 8); n.write(a); n.write(m, 5, a); int first = n.size();
                        n.write(m, 0, 3); n.write(c >> 8); n.write(c); n.write(m, cut, len - cut); m = n.toByteArray(); cut = first;
                    }
                    if ((way & 1) == 0) { o.write(m); o.flush(); return; }
                    o.write(m, 0, cut); o.flush();
                    try { Thread.sleep(60); } catch (InterruptedException e) { throw new InterruptedIOException(); }
                    o.write(m, cut, m.length - cut); o.flush();
                }
                @Override public void flush() throws IOException { o.flush(); }
                @Override public void close() throws IOException { s.close(); }
            };
        }
        static int find(byte[] a, byte[] b) {
            outer: for (int i = 0; i + b.length <= a.length; i++) { for (int j = 0; j < b.length; j++) if (a[i + j] != b[j]) continue outer; return i; }
            return -1;
        }
        @Override public OutputStream getOutputStream() { return out; }
        @Override public InputStream getInputStream() throws IOException { return s.getInputStream(); }
        @Override public void close() throws IOException { s.close(); }
        @Override public boolean isConnected() { return s.isConnected(); }
        @Override public boolean isClosed() { return s.isClosed(); }
        @Override public boolean isBound() { return s.isBound(); }
        @Override public boolean isInputShutdown() { return s.isInputShutdown(); }
        @Override public boolean isOutputShutdown() { return s.isOutputShutdown(); }
        @Override public void shutdownInput() throws IOException { s.shutdownInput(); }
        @Override public void shutdownOutput() throws IOException { s.shutdownOutput(); }
        @Override public InetAddress getInetAddress() { return s.getInetAddress(); }
        @Override public InetAddress getLocalAddress() { return s.getLocalAddress(); }
        @Override public int getPort() { return s.getPort(); }
        @Override public int getLocalPort() { return s.getLocalPort(); }
        @Override public SocketAddress getRemoteSocketAddress() { return s.getRemoteSocketAddress(); }
        @Override public SocketAddress getLocalSocketAddress() { return s.getLocalSocketAddress(); }
        @Override public void setSoTimeout(int t) throws SocketException { s.setSoTimeout(t); }
        @Override public int getSoTimeout() throws SocketException { return s.getSoTimeout(); }
        @Override public void setTcpNoDelay(boolean b) throws SocketException { s.setTcpNoDelay(b); }
        @Override public boolean getTcpNoDelay() throws SocketException { return s.getTcpNoDelay(); }
    }
}
