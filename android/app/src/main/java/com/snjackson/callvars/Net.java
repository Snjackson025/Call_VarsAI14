package com.snjackson.callvars;

import android.security.NetworkSecurityPolicy;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 4.4.3: cleartext HTTP is off app-wide (network_security_config.xml), so everything on the internet uses HTTPS. The one
 * exception is the user's own devices on their local network (machine HMIs, cameras, a local AI server like Ollama or
 * LM Studio at http://192.168.x.x), which usually have no HTTPS. For a plain http:// address that is a private, loopback or
 * link-local IP, {@link #open} returns a small socket-based HTTP/1.1 connection instead of the platform one. Public
 * hosts never get cleartext.
 */
final class Net {
    private Net() {}

    /** Use instead of (HttpURLConnection) new URL(url).openConnection(). Call off the main thread. */
    static HttpURLConnection open(String url) throws IOException {
        URL u = new URL(url);
        if (needsLocal(u)) return new LocalHttp(u);
        if (blocked(u)) u = new URL("https", u.getHost(), u.getPort(), u.getFile());   // public http:// is upgraded to https://
        return (HttpURLConnection) u.openConnection();
    }

    /** http:// to a public host, which the platform refuses: the https:// address to use instead. Other URLs unchanged. */
    static String upgrade(String url) {
        try {
            URL u = new URL(url);
            if (blocked(u) && !isLocalHost(u.getHost())) return new URL("https", u.getHost(), u.getPort(), u.getFile()).toString();
        } catch (Exception ignored) { }
        return url;
    }

    private static boolean blocked(URL u) {
        if (!"http".equalsIgnoreCase(u.getProtocol())) return false;
        try { return !NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(u.getHost()); } catch (Throwable t) { return false; }
    }

    /** True for http:// to a local-network address that the platform policy would refuse. */
    static boolean needsLocal(URL u) {
        if (!"http".equalsIgnoreCase(u.getProtocol())) return false;
        String host = u.getHost();
        try { if (NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(host)) return false; } catch (Throwable ignored) { }
        return isLocalHost(host);
    }

    /** Private (10/8, 172.16/12, 192.168/16, fc00::/7), loopback, link-local (169.254/16, fe80::/10) or CGNAT 100.64/10 (Tailscale). */
    static boolean isLocalHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        try {
            InetAddress[] all = InetAddress.getAllByName(h);
            if (all.length == 0) return false;
            for (InetAddress a : all) if (!isLocal(a)) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isLocal(InetAddress a) {
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) return (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64;
        if (a instanceof Inet6Address) return (b[0] & 0xFE) == 0xFC;
        return false;
    }

    /** Like {@link #isLocalHost} but never does a DNS lookup (safe on the main thread): IP literals and localhost only. */
    static boolean isLocalLiteral(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (h.equalsIgnoreCase("localhost")) return true;
        if (!h.matches("[0-9.]+") && !h.contains(":")) return false;
        try { return isLocal(InetAddress.getByName(h)); } catch (Exception e) { return false; }
    }

    /** For WebViews (main thread): http:// to a public host becomes https://; local devices and other URLs are unchanged. */
    static String upgradeForWeb(String url) {
        try {
            URL u = new URL(url);
            if (blocked(u) && !isLocalLiteral(u.getHost())) return new URL("https", u.getHost(), u.getPort(), u.getFile()).toString();
        } catch (Exception ignored) { }
        return url;
    }

    /**
     * For WebViewClient.shouldInterceptRequest: loads a GET for http:// on a local-network IP (a machine HMI or camera page)
     * over the local socket client, following redirects. Null for everything else (the WebView loads it normally).
     */
    static android.webkit.WebResourceResponse intercept(android.webkit.WebResourceRequest r) {
        try {
            if (r == null || r.getUrl() == null || !"GET".equalsIgnoreCase(r.getMethod())) return null;
            String url = r.getUrl().toString();
            URL u = new URL(url);
            if (!blocked(u) || !isLocalLiteral(u.getHost())) return null;
            for (int hop = 0; hop < 5; hop++) {
                LocalHttp c = new LocalHttp(u);
                c.setConnectTimeout(8000);
                c.setReadTimeout(20000);
                if (r.getRequestHeaders() != null) for (Map.Entry<String, String> e : r.getRequestHeaders().entrySet())
                    c.setRequestProperty(e.getKey(), e.getValue());
                String cookie = android.webkit.CookieManager.getInstance().getCookie(u.toString());
                if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
                int code = c.getResponseCode();
                String setCookie = c.getHeaderField("set-cookie");
                if (setCookie != null) android.webkit.CookieManager.getInstance().setCookie(u.toString(), setCookie);
                String loc = c.getHeaderField("location");
                if (code >= 300 && code < 400 && loc != null) {
                    c.disconnect();
                    u = new URL(u, loc);
                    if (!blocked(u) || !isLocalLiteral(u.getHost())) return null;
                    continue;
                }
                String ct = c.getContentType();
                String mime = ct == null ? guessMime(u.getPath()) : ct.split(";")[0].trim();
                String charset = null;
                if (ct != null && ct.toLowerCase(Locale.ROOT).contains("charset=")) charset = ct.substring(ct.toLowerCase(Locale.ROOT).indexOf("charset=") + 8).replace("\"", "").trim();
                Map<String, String> h = new HashMap<>(c.headerMap());
                h.remove("set-cookie"); h.remove("transfer-encoding"); h.remove("content-length"); h.remove("connection");
                String reason = c.getResponseMessage();
                InputStream body = code >= 400 ? c.getErrorStream() : c.getInputStream();
                if (body == null) body = new java.io.ByteArrayInputStream(new byte[0]);
                return new android.webkit.WebResourceResponse(mime, charset, code < 100 || code > 599 || (code >= 300 && code < 400) ? 200 : code,
                        reason == null || reason.trim().isEmpty() ? "OK" : reason, h, body);
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static String guessMime(String path) {
        String p = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".js")) return "application/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".gif")) return "image/gif";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".json")) return "application/json";
        return "text/html";
    }

    /** A minimal HTTP/1.1 client over a plain socket for local devices only (Content-Length and chunked responses). */
    static final class LocalHttp extends HttpURLConnection {
        private final ByteArrayOutputStream body = new ByteArrayOutputStream();
        private Socket socket;
        private InputStream in;
        private final Map<String, String> headers = new HashMap<>();
        private int code = -1;
        private String message = "";

        LocalHttp(URL u) throws IOException {
            super(u);
            if (!isLocalHost(u.getHost())) throw new IOException("Plain http is only allowed to devices on your own network");
        }

        @Override public OutputStream getOutputStream() { setDoOutput(true); return body; }
        @Override public boolean usingProxy() { return false; }
        @Override public void disconnect() { try { if (socket != null) socket.close(); } catch (Exception ignored) { } }

        @Override
        public void connect() throws IOException {
            if (connected) return;
            Map<String, List<String>> req = getRequestProperties();
            int port = url.getPort() > 0 ? url.getPort() : 80;
            String path = url.getFile() == null || url.getFile().isEmpty() ? "/" : url.getFile();
            socket = new Socket();
            socket.connect(new InetSocketAddress(url.getHost(), port), getConnectTimeout() > 0 ? getConnectTimeout() : 15000);
            socket.setSoTimeout(getReadTimeout() > 0 ? getReadTimeout() : 60000);
            byte[] data = body.toByteArray();
            String m = method == null ? (data.length > 0 ? "POST" : "GET") : method;
            if ("GET".equals(m) && data.length > 0) m = "POST";
            StringBuilder sb = new StringBuilder();
            sb.append(m).append(' ').append(path).append(" HTTP/1.1\r\n");
            sb.append("Host: ").append(url.getHost()).append(url.getPort() > 0 ? ":" + port : "").append("\r\n");
            boolean ua = false;
            for (Map.Entry<String, List<String>> e : req.entrySet()) {
                if (e.getKey() == null) continue;
                String k = e.getKey().toLowerCase(Locale.ROOT);
                if (k.equals("host") || k.equals("content-length") || k.equals("connection") || k.equals("accept-encoding")) continue;
                if (k.equals("user-agent")) ua = true;
                for (String v : e.getValue()) sb.append(e.getKey()).append(": ").append(v).append("\r\n");
            }
            if (!ua) sb.append("User-Agent: CallVarsAI14\r\n");
            if (data.length > 0 || "POST".equals(m) || "PUT".equals(m)) sb.append("Content-Length: ").append(data.length).append("\r\n");
            sb.append("Accept-Encoding: identity\r\nConnection: close\r\n\r\n");
            OutputStream o = socket.getOutputStream();
            o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            if (data.length > 0) o.write(data);
            o.flush();
            connected = true;
            InputStream raw = new java.io.BufferedInputStream(socket.getInputStream());
            String status = line(raw);
            while (status != null && status.isEmpty()) status = line(raw);
            if (status == null || !status.startsWith("HTTP/")) throw new IOException("Not an HTTP answer from " + url.getHost());
            String[] parts = status.split(" ", 3);
            try { code = Integer.parseInt(parts[1].trim()); } catch (Exception e) { throw new IOException("Bad HTTP status: " + status); }
            message = parts.length > 2 ? parts[2] : "";
            String h;
            while ((h = line(raw)) != null && !h.isEmpty()) {
                int c = h.indexOf(':');
                if (c > 0) headers.put(h.substring(0, c).trim().toLowerCase(Locale.ROOT), h.substring(c + 1).trim());
            }
            if ("chunked".equalsIgnoreCase(headers.get("transfer-encoding"))) in = new Chunked(raw);
            else if (headers.containsKey("content-length")) {
                long len;
                try { len = Long.parseLong(headers.get("content-length")); } catch (Exception e) { len = -1; }
                in = len >= 0 ? new Limited(raw, len) : raw;
            } else in = raw;
        }

        private static String line(InputStream in) throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            int c;
            while ((c = in.read()) >= 0) {
                if (c == '\n') break;
                if (c != '\r') b.write(c);
                if (b.size() > 16384) throw new IOException("HTTP header too long");
            }
            if (c < 0 && b.size() == 0) return null;
            return b.toString("ISO-8859-1");
        }

        @Override public int getResponseCode() throws IOException { connect(); return code; }
        @Override public String getResponseMessage() throws IOException { connect(); return message; }
        @Override public InputStream getInputStream() throws IOException {
            connect();
            if (code >= 400) throw new IOException("HTTP " + code);
            return in;
        }
        @Override public InputStream getErrorStream() { return code >= 400 ? in : null; }
        @Override public String getHeaderField(String name) {
            try { connect(); } catch (IOException e) { return null; }
            return name == null ? null : headers.get(name.toLowerCase(Locale.ROOT));
        }
        @Override public String getContentType() { return getHeaderField("content-type"); }
        Map<String, String> headerMap() { return headers; }
    }

    private static final class Limited extends FilterInputStream {
        private long left;
        Limited(InputStream in, long n) { super(in); left = n; }
        @Override public int read() throws IOException { if (left <= 0) return -1; int c = super.read(); if (c >= 0) left--; return c; }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = super.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }
    }

    private static final class Chunked extends InputStream {
        private final InputStream in;
        private long left = 0;
        private boolean done;
        Chunked(InputStream in) { this.in = in; }
        private boolean next() throws IOException {
            if (done) return false;
            if (left > 0) return true;
            String l = LocalHttp.line(in);
            if (l != null && l.isEmpty()) l = LocalHttp.line(in);   // the CRLF after the previous chunk
            if (l == null) { done = true; return false; }
            int semi = l.indexOf(';');
            try { left = Long.parseLong((semi >= 0 ? l.substring(0, semi) : l).trim(), 16); } catch (Exception e) { done = true; return false; }
            if (left == 0) { done = true; return false; }
            return true;
        }
        @Override public int read() throws IOException {
            if (!next()) return -1;
            int c = in.read();
            if (c >= 0) left--; else done = true;
            return c;
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (!next()) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n; else done = true;
            return n;
        }
        @Override public void close() throws IOException { in.close(); }
    }
}
