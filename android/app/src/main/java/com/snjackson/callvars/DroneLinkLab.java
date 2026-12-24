package com.snjackson.callvars;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** v4.9.29 Pack 3: Camera Drone Link. DJI Tello SDK 2.0 over UDP (192.168.10.1:8889) and saved Wi-Fi camera drone stream profiles. */
final class DroneLinkLab {
    private DroneLinkLab() {}

    static final String TELLO_HOST = "192.168.10.1";
    static final int TELLO_PORT = 8889;
    static final String TELLO_STREAM = "udp://0.0.0.0:11111";

    static final List<String> ALLOWED = Arrays.asList("command", "battery?", "streamon", "streamoff", "takeoff", "land", "emergency",
            "up", "down", "left", "right", "forward", "back", "cw", "cw 90", "ccw 90", "speed?", "time?", "wifi?");

    /** Normalizes and validates a Tello SDK command. */
    static String telloCommand(String cmd) {
        String c = cmd == null ? "" : cmd.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (c.isEmpty()) throw new IllegalArgumentException("Empty drone command.");
        if (ALLOWED.contains(c)) return c;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(up|down|left|right|forward|back) (\\d{1,3})$").matcher(c);
        if (m.matches()) {
            int x = Integer.parseInt(m.group(2));
            if (x < 20 || x > 500) throw new IllegalArgumentException("Move distance must be 20-500 cm.");
            return c;
        }
        m = java.util.regex.Pattern.compile("^(cw|ccw) (\\d{1,3})$").matcher(c);
        if (m.matches()) {
            int x = Integer.parseInt(m.group(2));
            if (x < 1 || x > 360) throw new IllegalArgumentException("Turn must be 1-360 degrees.");
            return c;
        }
        throw new IllegalArgumentException("Unsupported Tello command: " + cmd);
    }

    static boolean needsConfirmation(String cmd) { return "takeoff".equals(telloCommand(cmd)); }

    static String describeReply(String cmd, String reply) {
        String r = reply == null ? "" : reply.trim();
        if (r.isEmpty()) return cmd + ": no reply (is the phone joined to the drone's Wi-Fi?)";
        if (cmd.equals("battery?") && r.matches("\\d+")) return "Battery: " + r + "%";
        return cmd + " -> " + r;
    }

    /** Sends one SDK command over UDP and waits for the reply. Must run off the main thread. */
    static String sendTello(String cmd, int timeoutMs) throws Exception {
        String c = telloCommand(cmd);
        try (DatagramSocket s = new DatagramSocket()) {
            s.setSoTimeout(timeoutMs);
            byte[] data = c.getBytes(StandardCharsets.US_ASCII);
            s.send(new DatagramPacket(data, data.length, InetAddress.getByName(TELLO_HOST), TELLO_PORT));
            byte[] buf = new byte[1024];
            DatagramPacket p = new DatagramPacket(buf, buf.length);
            try { s.receive(p); } catch (java.net.SocketTimeoutException e) { return ""; }
            return new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).trim();
        }
    }

    // ---------------- saved drone profiles ----------------

    static File file(File ws) { File d = new File(ws, "drones"); d.mkdirs(); return new File(d, "drone-profiles.json"); }

    static JSONArray load(File ws) {
        try { File f = file(ws); if (f.exists()) return new JSONArray(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        return new JSONArray();
    }

    static void addProfile(File ws, String name, String model, String streamUrl) throws Exception {
        String u = streamUrl == null ? "" : streamUrl.trim();
        if (!u.isEmpty() && !(u.startsWith("http://") || u.startsWith("https://") || u.startsWith("rtsp://"))) throw new IllegalArgumentException("Stream URL must start with http://, https:// or rtsp://");
        JSONArray a = load(ws);
        a.put(new JSONObject().put("name", name == null || name.trim().isEmpty() ? "Drone" : name.trim()).put("model", model == null ? "" : model.trim()).put("url", u));
        Files.write(file(ws).toPath(), a.toString(1).getBytes(StandardCharsets.UTF_8));
    }

    static void removeProfile(File ws, int i) throws Exception {
        JSONArray a = load(ws), b = new JSONArray();
        for (int k = 0; k < a.length(); k++) if (k != i) b.put(a.get(k));
        Files.write(file(ws).toPath(), b.toString(1).getBytes(StandardCharsets.UTF_8));
    }
}
