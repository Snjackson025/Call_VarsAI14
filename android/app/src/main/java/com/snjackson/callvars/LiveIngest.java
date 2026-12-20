package com.snjackson.callvars;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.Locale;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * v4.9.9: RTMP(S) server URL parsing, stream-key masking, and a REAL ingest preflight:
 * TCP connect (plus TLS handshake for rtmps://) and the RTMP C0/C1 -> S0/S1/S2 handshake.
 * Never sends the stream key, and never reports success unless the server answered the handshake.
 */
final class LiveIngest {
    private LiveIngest() {}

    static final class Parsed {
        final boolean valid;
        final String scheme, host, app, error;
        final int port;
        final boolean tls;
        Parsed(boolean valid, String scheme, String host, int port, String app, boolean tls, String error) {
            this.valid = valid; this.scheme = scheme; this.host = host; this.port = port; this.app = app; this.tls = tls; this.error = error;
        }
    }

    static final class Probe {
        final boolean ok;
        final String message;
        Probe(boolean ok, String message) { this.ok = ok; this.message = message; }
    }

    /** URL Go Live publishes to. YouTube RTMPS cert is for *.rtmps.youtube.com, so rtmps://a.rtmp.youtube.com fails verification. */
    static String publishUrl(String url) {
        if (url == null) return "";
        String u = url.trim();
        String low = u.toLowerCase(java.util.Locale.ROOT);
        String a1 = "rtmps://a.rtmp.youtube.com";
        String b1 = "rtmps://b.rtmp.youtube.com";
        if (low.startsWith(a1)) return "rtmps://a.rtmps.youtube.com" + u.substring(a1.length());
        if (low.startsWith(b1)) return "rtmps://b.rtmps.youtube.com" + u.substring(b1.length());
        return u;
    }

    /** Same server over TLS port 443 when port 1935 is blocked. Empty if no known TLS equivalent. */
    static String tlsFallback(String url) {
        if (url == null) return "";
        String t = url.trim();
        String low = t.toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("rtmp://a.rtmp.youtube.com/")) return "rtmps://a.rtmps.youtube.com/" + t.substring("rtmp://a.rtmp.youtube.com/".length());
        if (low.startsWith("rtmp://b.rtmp.youtube.com/")) return "rtmps://b.rtmps.youtube.com/" + t.substring("rtmp://b.rtmp.youtube.com/".length());
        if (low.startsWith("rtmp://live.twitch.tv/")) return "rtmps://ingest.global-contribute.live-video.net/" + t.substring("rtmp://live.twitch.tv/".length());
        return "";
    }

    static Parsed parse(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) return new Parsed(false, "", "", 0, "", false, "No server URL saved.");
        String low = t.toLowerCase(Locale.ROOT);
        if (!(low.startsWith("rtmp://") || low.startsWith("rtmps://")))
            return new Parsed(false, "", "", 0, "", false, "Server URL must start with rtmp:// or rtmps:// (saved value starts with something else).");
        try {
            URI u = new URI(t);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            String host = u.getHost();
            if (host == null || host.isEmpty())
                return new Parsed(false, scheme, "", 0, "", false, "Server URL has no host name.");
            boolean tls = "rtmps".equals(scheme);
            int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 1935);
            String app = u.getPath() == null ? "" : u.getPath();
            return new Parsed(true, scheme, host, port, app, tls, "");
        } catch (Exception e) {
            return new Parsed(false, "", "", 0, "", false, "Server URL is not a valid address: " + e.getMessage());
        }
    }

    /** If a full publish URL (server + "/" + key) was pasted as the server, split off the key when it matches the saved key or looks like a key tail. */
    static String stripTrailingKey(String url, String key) {
        if (url == null) return "";
        String u = url.trim();
        String k = key == null ? "" : key.trim();
        if (!k.isEmpty() && u.endsWith("/" + k)) return u.substring(0, u.length() - k.length() - 1);
        return u;
    }

    static String maskKey(String key) {
        String k = key == null ? "" : key.trim();
        if (k.isEmpty()) return "no key yet";
        return k.length() <= 4 ? "••••" : "••••" + k.substring(k.length() - 4);
    }

    /** Removes any occurrence of the stream key from a message before it is shown or logged. */
    static String redact(String message, String key) {
        if (message == null) return "";
        String k = key == null ? "" : key.trim();
        return k.isEmpty() ? message : message.replace(k, maskKey(k));
    }

    /** Real network preflight. Blocking; call off the UI thread. */
    static Probe probe(String url, String key, int timeoutMs) {
        Parsed p = parse(url);
        if (!p.valid) return new Probe(false, p.error);
        String where = p.host + ":" + p.port + (p.tls ? " (TLS)" : "");
        Socket sock = null;
        try {
            sock = new Socket();
            sock.connect(new InetSocketAddress(p.host, p.port), timeoutMs);
            if (p.tls) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(sock, p.host, p.port, true);
                sock = ssl;
                javax.net.ssl.SSLParameters sp = ssl.getSSLParameters();
                sp.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(sp);
                ssl.setSoTimeout(timeoutMs);
                ssl.startHandshake();
            }
            sock.setSoTimeout(timeoutMs);
            OutputStream out = sock.getOutputStream();
            byte[] c0c1 = new byte[1 + 1536];
            c0c1[0] = 0x03;
            int t = (int) (System.currentTimeMillis() / 1000);
            c0c1[1] = (byte) (t >> 24); c0c1[2] = (byte) (t >> 16); c0c1[3] = (byte) (t >> 8); c0c1[4] = (byte) t;
            byte[] rnd = new byte[1536 - 8];
            new java.util.Random().nextBytes(rnd);
            System.arraycopy(rnd, 0, c0c1, 9, rnd.length);
            out.write(c0c1);
            out.flush();
            InputStream in = sock.getInputStream();
            byte[] s0s1 = new byte[1 + 1536];
            int got = 0;
            while (got < s0s1.length) {
                int n = in.read(s0s1, got, s0s1.length - got);
                if (n < 0) break;
                got += n;
            }
            if (got < 1) return new Probe(false, "Reached " + where + " but the server closed the connection before the RTMP handshake.");
            if (s0s1[0] != 0x03) return new Probe(false, "Reached " + where + " but it did not answer as an RTMP server (version byte " + (s0s1[0] & 0xff) + ").");
            if (got < s0s1.length) return new Probe(false, "RTMP server at " + where + " answered only " + got + " of 1537 handshake bytes.");
            out.write(s0s1, 1, 1536); // C2 echoes S1
            out.flush();
            return new Probe(true, "RTMP handshake OK with " + where + ", app path [" + p.app + "]. The server is reachable"
                    + (key == null || key.trim().isEmpty() ? ", but no stream key is saved yet." : ". The stream key was not sent (it is only checked when you Go Live)."));
        } catch (java.net.UnknownHostException e) {
            return new Probe(false, "Could not find host " + p.host + ". Check the server URL or your internet connection.");
        } catch (java.net.SocketTimeoutException e) {
            return new Probe(false, "Timed out connecting to " + where + ".");
        } catch (javax.net.ssl.SSLException e) {
            return new Probe(false, "TLS handshake failed with " + where + ": " + redact(String.valueOf(e.getMessage()), key));
        } catch (Exception e) {
            return new Probe(false, "Could not connect to " + where + ": " + redact(e.getClass().getSimpleName() + " " + e.getMessage(), key));
        } finally {
            if (sock != null) try { sock.close(); } catch (Exception ignored) { }
        }
    }
}
