package com.snjackson.callvars;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLSocketFactory;

/**
 * 3.8: finds ONVIF cameras on the local Wi-Fi (WS-Discovery probe to 239.255.255.250:3702) and asks a camera for
 * its RTSP address (GetCapabilities, GetProfiles, GetStreamUri with a WS-Security password digest). Talks plain
 * SOAP over a socket to the camera on the user's own network; nothing leaves the network.
 */
final class Onvif {
    static final class Found {
        String name, host, xaddr;
        @Override public String toString() { return name + " · " + host; }
    }

    private Onvif() {}

    /** Probes the local network for a few seconds. Needs Wi-Fi; never call it on the main thread. */
    static List<Found> discover(Context c, int millis) throws Exception {
        WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = wm == null ? null : wm.createMulticastLock("callvars-onvif");
        Map<String, Found> found = new LinkedHashMap<>();
        try {
            if (lock != null) { lock.setReferenceCounted(false); lock.acquire(); }
            try (DatagramSocket s = new DatagramSocket()) {
                s.setSoTimeout(400);
                byte[] probe = probe().getBytes(StandardCharsets.UTF_8);
                InetAddress group = InetAddress.getByName("239.255.255.250");
                long end = System.currentTimeMillis() + millis;
                long nextSend = 0;
                byte[] buf = new byte[16384];
                while (System.currentTimeMillis() < end) {
                    if (System.currentTimeMillis() >= nextSend) {
                        s.send(new DatagramPacket(probe, probe.length, group, 3702));
                        nextSend = System.currentTimeMillis() + 1200;
                    }
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    try {
                        s.receive(p);
                    } catch (SocketTimeoutException e) {
                        continue;
                    }
                    String xml = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                    String xaddrs = first(xml, "XAddrs>([^<]+)<");
                    if (xaddrs == null) continue;
                    String xaddr = null;
                    for (String x : xaddrs.trim().split("\\s+")) {
                        if (xaddr == null || (x.contains(p.getAddress().getHostAddress()) && !xaddr.contains(p.getAddress().getHostAddress()))) xaddr = x;
                    }
                    Found f = new Found();
                    f.host = p.getAddress().getHostAddress();
                    f.xaddr = xaddr;
                    String scopes = first(xml, "Scopes[^>]*>([^<]+)<");
                    String name = scopes == null ? null : first(scopes, "onvif://www\\.onvif\\.org/name/(\\S+)");
                    String hw = scopes == null ? null : first(scopes, "onvif://www\\.onvif\\.org/hardware/(\\S+)");
                    f.name = name != null ? decode(name) : hw != null ? decode(hw) : "ONVIF camera";
                    found.put(f.host, f);
                }
            }
        } finally {
            if (lock != null && lock.isHeld()) lock.release();
        }
        return new ArrayList<>(found.values());
    }

    /** The camera's main RTSP address from its ONVIF device service (xaddr), using its user name and password. */
    static String streamUri(String xaddr, String user, String pass) throws Exception {
        String media = null;
        try {
            String caps = soap(xaddr, "<GetCapabilities xmlns=\"http://www.onvif.org/ver10/device/wsdl\"><Category>Media</Category></GetCapabilities>", user, pass);
            media = first(caps, "Media>\\s*<[^>]*XAddr>([^<]+)<");
        } catch (Exception ignored) {
        }
        if (media == null) media = xaddr.replace("device_service", "media_service");
        String profiles;
        try {
            profiles = soap(media, "<GetProfiles xmlns=\"http://www.onvif.org/ver10/media/wsdl\"/>", user, pass);
        } catch (Exception e) {
            media = xaddr;
            profiles = soap(media, "<GetProfiles xmlns=\"http://www.onvif.org/ver10/media/wsdl\"/>", user, pass);
        }
        String token = first(profiles, "Profiles[^>]*token=\"([^\"]+)\"");
        if (token == null) throw new Exception("The camera listed no video profiles");
        String r = soap(media, "<GetStreamUri xmlns=\"http://www.onvif.org/ver10/media/wsdl\"><StreamSetup>"
                + "<Stream xmlns=\"http://www.onvif.org/ver10/schema\">RTP-Unicast</Stream>"
                + "<Transport xmlns=\"http://www.onvif.org/ver10/schema\"><Protocol>RTSP</Protocol></Transport></StreamSetup>"
                + "<ProfileToken>" + esc(token) + "</ProfileToken></GetStreamUri>", user, pass);
        String uri = first(r, "Uri>\\s*([^<\\s]+)\\s*<");
        if (uri == null) throw new Exception("The camera didn't give a stream address");
        return uri.replace("&amp;", "&");
    }

    // ---------- SOAP ----------

    private static String soap(String url, String body, String user, String pass) throws Exception {
        String header = "";
        if (user != null && !user.isEmpty()) {
            byte[] nonce = new byte[16];
            new SecureRandom().nextBytes(nonce);
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            String created = f.format(new Date());
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            sha1.update(nonce);
            sha1.update(created.getBytes(StandardCharsets.UTF_8));
            sha1.update((pass == null ? "" : pass).getBytes(StandardCharsets.UTF_8));
            String digest = Base64.encodeToString(sha1.digest(), Base64.NO_WRAP);
            header = "<s:Header><Security s:mustUnderstand=\"1\" xmlns=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd\">"
                    + "<UsernameToken><Username>" + esc(user) + "</Username>"
                    + "<Password Type=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest\">" + digest + "</Password>"
                    + "<Nonce EncodingType=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary\">"
                    + Base64.encodeToString(nonce, Base64.NO_WRAP) + "</Nonce>"
                    + "<Created xmlns=\"http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd\">" + created + "</Created>"
                    + "</UsernameToken></Security></s:Header>";
        }
        String env = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><s:Envelope xmlns:s=\"http://www.w3.org/2003/05/soap-envelope\">"
                + header + "<s:Body>" + body + "</s:Body></s:Envelope>";
        return post(url, env);
    }

    /** A minimal HTTP/1.1 POST over a socket (camera on the local network). */
    private static String post(String url, String xml) throws Exception {
        URI u = new URI(url.trim());
        boolean tls = "https".equalsIgnoreCase(u.getScheme());
        int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
        String path = (u.getRawPath() == null || u.getRawPath().isEmpty() ? "/" : u.getRawPath()) + (u.getRawQuery() == null ? "" : "?" + u.getRawQuery());
        byte[] data = xml.getBytes(StandardCharsets.UTF_8);
        Socket s = tls ? SSLSocketFactory.getDefault().createSocket() : new Socket();
        try {
            s.connect(new InetSocketAddress(u.getHost(), port), 5000);
            s.setSoTimeout(8000);
            OutputStream out = s.getOutputStream();
            String req = "POST " + path + " HTTP/1.1\r\nHost: " + u.getHost() + (u.getPort() > 0 ? ":" + port : "") + "\r\n"
                    + "Content-Type: application/soap+xml; charset=utf-8\r\nContent-Length: " + data.length + "\r\nConnection: close\r\n\r\n";
            out.write(req.getBytes(StandardCharsets.ISO_8859_1));
            out.write(data);
            out.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                all.write(buf, 0, n);
                if (all.size() > 2_000_000) break;
            }
            String resp = all.toString("UTF-8");
            int split = resp.indexOf("\r\n\r\n");
            if (split < 0) throw new Exception("No reply from the camera");
            String head = resp.substring(0, split), payload = resp.substring(split + 4);
            if (head.toLowerCase(Locale.ROOT).contains("transfer-encoding: chunked")) payload = dechunk(payload);
            int code = 0;
            Matcher m = Pattern.compile("^HTTP/\\S+\\s+(\\d+)").matcher(head);
            if (m.find()) code = Integer.parseInt(m.group(1));
            if (code == 401 || payload.contains("NotAuthorized")) throw new Exception("Wrong user name or password (or the camera's clock is far off)");
            if (code >= 400 && !payload.contains("Envelope")) throw new Exception("The camera answered HTTP " + code);
            if (payload.contains("Fault>")) {
                String reason = first(payload, "Text[^>]*>([^<]+)<");
                throw new Exception("The camera refused: " + (reason == null ? "SOAP fault" : reason));
            }
            return payload;
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private static String dechunk(String body) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < body.length()) {
            int eol = body.indexOf("\r\n", i);
            if (eol < 0) break;
            int size;
            try {
                size = Integer.parseInt(body.substring(i, eol).split(";")[0].trim(), 16);
            } catch (NumberFormatException e) {
                break;
            }
            if (size == 0) break;
            int start = eol + 2, end = Math.min(body.length(), start + size);
            out.append(body, start, end);
            i = end + 2;
        }
        return out.length() == 0 ? body : out.toString();
    }

    private static String probe() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<e:Envelope xmlns:e=\"http://www.w3.org/2003/05/soap-envelope\" xmlns:w=\"http://schemas.xmlsoap.org/ws/2004/08/addressing\" "
                + "xmlns:d=\"http://schemas.xmlsoap.org/ws/2005/04/discovery\" xmlns:dn=\"http://www.onvif.org/ver10/network/wsdl\">"
                + "<e:Header><w:MessageID>uuid:" + UUID.randomUUID() + "</w:MessageID>"
                + "<w:To e:mustUnderstand=\"true\">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>"
                + "<w:Action e:mustUnderstand=\"true\">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action></e:Header>"
                + "<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body></e:Envelope>";
    }

    private static String first(String text, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static String decode(String s) {
        try { return java.net.URLDecoder.decode(s, "UTF-8").replace('_', ' '); } catch (Exception e) { return s; }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
