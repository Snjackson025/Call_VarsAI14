package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** v4.9.29 Pack 3: Internet Protocols Toolkit. Real HTTP/HTTPS inspection, DNS-over-HTTPS, RDAP, WebSocket, TLS certificate and TCP port checks. */
final class NetProtocolsLab {
    private NetProtocolsLab() {}

    static String normalizeUrl(String url) {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) throw new IllegalArgumentException("Enter a URL.");
        if (!u.matches("(?i)^https?://.*")) u = "https://" + u;
        return u;
    }

    static String hostOf(String input) {
        String h = input == null ? "" : input.trim().toLowerCase(Locale.ROOT);
        h = h.replaceFirst("^[a-z]+://", "");
        int slash = h.indexOf('/'); if (slash >= 0) h = h.substring(0, slash);
        int colon = h.indexOf(':'); if (colon >= 0) h = h.substring(0, colon);
        if (h.isEmpty() || !h.matches("[a-z0-9.\\-]+")) throw new IllegalArgumentException("Enter a domain like example.com.");
        return h;
    }

    static String readLimited(InputStream in, int max) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while (b.size() < max && (n = in.read(buf)) > 0) b.write(buf, 0, Math.min(n, max - b.size()));
        return b.toString("UTF-8");
    }

    static String httpInspect(String url) throws Exception {
        String u = normalizeUrl(url);
        long t0 = System.nanoTime();
        HttpURLConnection c = Net.open(u);
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", "CallVarsAI214 protocol inspector");
        int code = c.getResponseCode();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        StringBuilder b = new StringBuilder();
        b.append("URL: ").append(u).append("\nStatus: ").append(code).append(" ").append(c.getResponseMessage() == null ? "" : c.getResponseMessage())
         .append("\nResponse time: ").append(ms).append(" ms\n\nHEADERS\n");
        for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
            if (e.getKey() == null) continue;
            b.append(e.getKey()).append(": ").append(String.join(", ", e.getValue())).append("\n");
        }
        String body = readLimited(code >= 400 ? c.getErrorStream() : c.getInputStream(), 1500);
        c.disconnect();
        b.append("\nBODY PREVIEW\n").append(body.isEmpty() ? "(empty)" : body);
        return b.toString();
    }

    static final String[] DNS_TYPES = {"A", "AAAA", "MX", "TXT", "NS", "CNAME"};
    static final java.util.Map<Integer, String> DNS_NUM = new java.util.HashMap<>();
    static { DNS_NUM.put(1, "A"); DNS_NUM.put(28, "AAAA"); DNS_NUM.put(15, "MX"); DNS_NUM.put(16, "TXT"); DNS_NUM.put(2, "NS"); DNS_NUM.put(5, "CNAME"); DNS_NUM.put(6, "SOA"); }

    static String parseDoh(String type, String json) throws Exception {
        JSONObject o = new JSONObject(json);
        int status = o.optInt("Status", -1);
        StringBuilder b = new StringBuilder(type).append(": ");
        if (status == 3) return b.append("NXDOMAIN (domain does not exist)").toString();
        if (status != 0) return b.append("DNS status ").append(status).toString();
        JSONArray ans = o.optJSONArray("Answer");
        if (ans == null || ans.length() == 0) return b.append("no records").toString();
        b.append("\n");
        for (int i = 0; i < ans.length(); i++) {
            JSONObject a = ans.getJSONObject(i);
            String t = DNS_NUM.containsKey(a.optInt("type")) ? DNS_NUM.get(a.optInt("type")) : String.valueOf(a.optInt("type"));
            b.append("   ").append(t).append("  ").append(a.optString("data")).append("   (TTL ").append(a.optInt("TTL")).append(")\n");
        }
        return b.toString().trim();
    }

    static String doh(String domain, String type) throws Exception {
        String d = hostOf(domain);
        String url = "https://cloudflare-dns.com/dns-query?name=" + URLEncoder.encode(d, "UTF-8") + "&type=" + type;
        HttpURLConnection c = Net.open(url);
        c.setConnectTimeout(12000); c.setReadTimeout(15000);
        c.setRequestProperty("Accept", "application/dns-json");
        int code = c.getResponseCode();
        String body = readLimited(code >= 400 ? c.getErrorStream() : c.getInputStream(), 200000);
        c.disconnect();
        if (code != 200) throw new Exception("DNS-over-HTTPS HTTP " + code);
        return parseDoh(type, body);
    }

    static String dohAll(String domain) {
        StringBuilder b = new StringBuilder("DNS-over-HTTPS (cloudflare-dns.com) for ").append(hostOf(domain)).append("\n");
        for (String t : DNS_TYPES) {
            try { b.append("\n").append(doh(domain, t)).append("\n"); } catch (Exception e) { b.append("\n").append(t).append(": failed - ").append(e.getMessage()).append("\n"); }
        }
        return b.toString().trim();
    }

    static String rdapUrl(String d) {
        String t = d.substring(d.lastIndexOf('.') + 1);
        if (t.equals("com")) return "https://rdap.verisign.com/com/v1/domain/" + d;
        if (t.equals("net")) return "https://rdap.verisign.com/net/v1/domain/" + d;
        if (t.equals("org")) return "https://rdap.publicinterestregistry.org/rdap/domain/" + d;
        return "https://rdap.org/domain/" + d;
    }

    static String parseRdap(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        StringBuilder b = new StringBuilder();
        b.append("Domain: ").append(o.optString("ldhName", o.optString("unicodeName", "?"))).append("\n");
        JSONArray st = o.optJSONArray("status");
        if (st != null) { b.append("Status: "); for (int i = 0; i < st.length(); i++) b.append(i > 0 ? ", " : "").append(st.getString(i)); b.append("\n"); }
        JSONArray ev = o.optJSONArray("events");
        if (ev != null) for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.getJSONObject(i);
            b.append(e.optString("eventAction")).append(": ").append(e.optString("eventDate")).append("\n");
        }
        JSONArray ns = o.optJSONArray("nameservers");
        if (ns != null && ns.length() > 0) {
            b.append("Nameservers: ");
            for (int i = 0; i < ns.length(); i++) b.append(i > 0 ? ", " : "").append(ns.getJSONObject(i).optString("ldhName").toLowerCase(Locale.ROOT));
            b.append("\n");
        }
        JSONArray ents = o.optJSONArray("entities");
        if (ents != null) for (int i = 0; i < ents.length(); i++) {
            JSONObject en = ents.getJSONObject(i);
            JSONArray roles = en.optJSONArray("roles");
            if (roles == null) continue;
            for (int r = 0; r < roles.length(); r++) if ("registrar".equals(roles.getString(r))) {
                String name = "";
                JSONArray vc = en.optJSONArray("vcardArray");
                if (vc != null && vc.length() > 1) {
                    JSONArray props = vc.getJSONArray(1);
                    for (int p = 0; p < props.length(); p++) { JSONArray pr = props.getJSONArray(p); if ("fn".equals(pr.optString(0))) name = pr.optString(3); }
                }
                b.append("Registrar: ").append(name.isEmpty() ? en.optString("handle") : name).append("\n");
            }
        }
        return b.toString().trim();
    }

    static String rdap(String domain) throws Exception {
        String d = hostOf(domain);
        HttpURLConnection c = Net.open(rdapUrl(d));
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("Accept", "application/rdap+json");
        int code = c.getResponseCode();
        String body = readLimited(code >= 400 ? c.getErrorStream() : c.getInputStream(), 500000);
        c.disconnect();
        if (code == 404) return "RDAP: " + d + " is not registered (HTTP 404).";
        if (code != 200) throw new Exception("RDAP HTTP " + code);
        return "RDAP / WHOIS for " + d + "\n" + parseRdap(body);
    }

    // ---------------- TLS certificate & TCP port ----------------

    static String tlsCert(String host, int port) throws Exception {
        String h = hostOf(host);
        long t0 = System.nanoTime();
        SSLSocket s = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
        try {
            s.connect(new InetSocketAddress(h, port), 10000);
            s.setSoTimeout(10000);
            s.startHandshake();
            long ms = (System.nanoTime() - t0) / 1_000_000;
            javax.net.ssl.SSLSession ses = s.getSession();
            StringBuilder b = new StringBuilder("TLS connection to " + h + ":" + port + " OK (" + ms + " ms)\n");
            b.append("Protocol: ").append(ses.getProtocol()).append("\nCipher: ").append(ses.getCipherSuite()).append("\n");
            java.security.cert.Certificate[] chain = ses.getPeerCertificates();
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US);
            for (int i = 0; i < chain.length; i++) {
                if (!(chain[i] instanceof X509Certificate)) continue;
                X509Certificate x = (X509Certificate) chain[i];
                b.append("\n").append(i == 0 ? "Server certificate" : "Chain #" + i).append("\n  Subject: ").append(x.getSubjectX500Principal().getName())
                 .append("\n  Issuer: ").append(x.getIssuerX500Principal().getName())
                 .append("\n  Valid: ").append(f.format(x.getNotBefore())).append(" to ").append(f.format(x.getNotAfter()));
                if (i == 0) {
                    long days = (x.getNotAfter().getTime() - System.currentTimeMillis()) / 86400000L;
                    b.append("\n  Days until expiry: ").append(days);
                    try {
                        java.util.Collection<List<?>> san = x.getSubjectAlternativeNames();
                        if (san != null) { b.append("\n  Names: "); int k = 0; for (List<?> n : san) { if (k++ > 0) b.append(", "); b.append(n.get(1)); if (k >= 12) { b.append(", ..."); break; } } }
                    } catch (Exception ignored) { }
                }
                b.append("\n");
            }
            return b.toString().trim();
        } finally { try { s.close(); } catch (Exception ignored) { } }
    }

    static String tcpCheck(String host, int port) throws Exception {
        String h = hostOf(host);
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Port must be 1-65535.");
        long t0 = System.nanoTime();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(h, port), 6000);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            InetAddress a = s.getInetAddress();
            return "TCP " + h + ":" + port + " is OPEN (" + ms + " ms, address " + (a == null ? "?" : a.getHostAddress()) + ")";
        } catch (java.net.SocketTimeoutException e) {
            return "TCP " + h + ":" + port + " timed out (filtered or host unreachable)";
        } catch (java.io.IOException e) {
            return "TCP " + h + ":" + port + " is CLOSED or refused (" + e.getMessage() + ")";
        }
    }

    static String commonPorts(String host) throws Exception {
        int[] ports = {21, 22, 25, 53, 80, 110, 143, 443, 465, 587, 993, 995, 8080, 8443};
        StringBuilder b = new StringBuilder("Common TCP ports on ").append(hostOf(host)).append("\n");
        for (int p : ports) b.append(tcpCheck(host, p)).append("\n");
        return b.toString().trim();
    }

    // ---------------- WebSocket (RFC 6455) ----------------

    static final class WebSocketClient {
        Socket socket;
        InputStream in;
        OutputStream out;
        final SecureRandom rnd = new SecureRandom();

        String connect(String url, int timeoutMs) throws Exception {
            URI u = new URI(url.trim());
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            boolean tls = scheme.equals("wss") || scheme.equals("https");
            if (!(tls || scheme.equals("ws") || scheme.equals("http"))) throw new IllegalArgumentException("Use a ws:// or wss:// URL.");
            String host = u.getHost();
            if (host == null) throw new IllegalArgumentException("WebSocket URL has no host.");
            int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
            if (!tls && !Net.isLocalLiteral(host) && !host.equals("localhost")) throw new IllegalArgumentException("Plain ws:// is only allowed to local-network devices. Use wss:// for internet servers.");
            if (tls) {
                SSLSocket s = (SSLSocket) SSLSocketFactory.getDefault().createSocket();
                s.connect(new InetSocketAddress(host, port), timeoutMs);
                s.startHandshake();
                socket = s;
            } else {
                socket = new Socket();
                socket.connect(new InetSocketAddress(host, port), timeoutMs);
            }
            socket.setSoTimeout(timeoutMs);
            in = socket.getInputStream();
            out = socket.getOutputStream();
            byte[] key = new byte[16]; rnd.nextBytes(key);
            String path = (u.getRawPath() == null || u.getRawPath().isEmpty()) ? "/" : u.getRawPath();
            if (u.getRawQuery() != null) path += "?" + u.getRawQuery();
            String req = "GET " + path + " HTTP/1.1\r\nHost: " + host + (u.getPort() > 0 ? ":" + port : "") + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: " + Base64.getEncoder().encodeToString(key) + "\r\nSec-WebSocket-Version: 13\r\nUser-Agent: CallVarsAI214\r\n\r\n";
            out.write(req.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            StringBuilder hb = new StringBuilder();
            int prev = 0, c;
            while ((c = in.read()) != -1) {
                hb.append((char) c);
                if (hb.length() >= 4 && hb.substring(hb.length() - 4).equals("\r\n\r\n")) break;
                if (hb.length() > 16384) break;
                prev = c;
            }
            String resp = hb.toString();
            String status = resp.split("\r\n")[0];
            if (!status.contains(" 101")) { close(); throw new Exception("Server did not upgrade: " + status); }
            return status + "\n" + resp.substring(status.length()).trim();
        }

        void sendText(String text) throws Exception {
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            sendFrame(0x1, data);
        }

        synchronized void sendFrame(int opcode, byte[] data) throws Exception {
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(0x80 | opcode);
            int len = data.length;
            if (len < 126) f.write(0x80 | len);
            else if (len < 65536) { f.write(0x80 | 126); f.write(len >> 8); f.write(len & 0xff); }
            else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) ((long) len >> (8 * i)) & 0xff); }
            byte[] mask = new byte[4]; rnd.nextBytes(mask);
            f.write(mask);
            for (int i = 0; i < len; i++) f.write(data[i] ^ mask[i % 4]);
            out.write(f.toByteArray());
            out.flush();
        }

        /** Reads one message (text/binary described). Returns null on timeout. */
        String readMessage() throws Exception {
            DataInputStream d = new DataInputStream(in);
            ByteArrayOutputStream msg = new ByteArrayOutputStream();
            while (true) {
                int b0, b1;
                try { b0 = d.read(); } catch (java.net.SocketTimeoutException e) { return null; }
                if (b0 == -1) return "[connection closed by server]";
                b1 = d.readUnsignedByte();
                int opcode = b0 & 0x0f;
                boolean masked = (b1 & 0x80) != 0;
                long len = b1 & 0x7f;
                if (len == 126) len = d.readUnsignedShort();
                else if (len == 127) len = d.readLong();
                if (len > 4_000_000) throw new Exception("Frame too large");
                byte[] mask = null;
                if (masked) { mask = new byte[4]; d.readFully(mask); }
                byte[] payload = new byte[(int) len];
                d.readFully(payload);
                if (mask != null) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];
                if (opcode == 0x9) { sendFrame(0xA, payload); continue; }
                if (opcode == 0xA) continue;
                if (opcode == 0x8) { close(); return "[server closed the connection]"; }
                msg.write(payload);
                if ((b0 & 0x80) != 0) return opcode == 0x2 ? "[binary " + msg.size() + " bytes] " + hex(msg.toByteArray()) : msg.toString("UTF-8");
            }
        }

        static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (int i = 0; i < Math.min(b.length, 64); i++) s.append(String.format("%02x", b[i])); return s.toString(); }

        boolean isOpen() { return socket != null && !socket.isClosed(); }

        void close() {
            try { if (socket != null && !socket.isClosed() && out != null) sendFrame(0x8, new byte[]{0x03, (byte) 0xe8}); } catch (Exception ignored) { }
            try { if (socket != null) socket.close(); } catch (Exception ignored) { }
        }
    }
}
