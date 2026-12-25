package com.jhu7600codes.hexdirect;

import android.net.Network;
import java.io.*;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** started as root by the app. android lets root pick the network, whatever the vpn says. ends when the app does */
public class Helper {
    public static void main(String[] a) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)); String key = in.readLine();
        if (key == null || key.length() < 32) System.exit(2);
        Relay r = new Relay(key, Helper::open); System.out.println("port " + r.port()); System.out.flush();
        Relay.go(() -> { try { while (in.readLine() != null) { } } catch (IOException ignored) { } System.exit(0); });
        r.run();
    }
    static Socket open(long handle, InetAddress to, int timeout) throws Exception {
        Socket s = new Socket();
        try { Network.fromNetworkHandle(handle).bindSocket(s); s.connect(new InetSocketAddress(to, 443), timeout); return s; }
        catch (Throwable e) { s.close(); throw e instanceof Exception ? (Exception) e : new IOException(e.toString()); }
    }
}
