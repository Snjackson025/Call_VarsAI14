package com.snjackson.callvars;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;

import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 4.3: a car through a Bluetooth OBD-II adapter (ELM327 and clones, classic Bluetooth serial / SPP). Reads the VIN, live
 * data (PIDs) and stored / pending trouble codes. Clearing codes is the only write and the caller must get the user's
 * authorization and confirmation first.
 */
final class ObdLink implements Closeable {
    static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private final BluetoothSocket socket;
    private final InputStream in;
    private final OutputStream out;
    private boolean can = true;

    private ObdLink(BluetoothSocket s) throws Exception {
        socket = s;
        in = s.getInputStream();
        out = s.getOutputStream();
    }

    /** Paired Bluetooth devices: {name, address}. */
    @SuppressLint("MissingPermission")
    static List<String[]> paired(Context c) {
        List<String[]> out = new ArrayList<>();
        try {
            BluetoothAdapter ad = ((BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE)).getAdapter();
            if (ad == null) return out;
            for (BluetoothDevice d : ad.getBondedDevices()) out.add(new String[]{String.valueOf(d.getName()), d.getAddress()});
        } catch (SecurityException ignored) {
        }
        return out;
    }

    @SuppressLint("MissingPermission")
    static ObdLink open(Context c, String address) throws Exception {
        BluetoothAdapter ad = ((BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE)).getAdapter();
        if (ad == null || !ad.isEnabled()) throw new Exception("Bluetooth is off. Turn it on and pair the OBD adapter in Android's Bluetooth settings.");
        BluetoothDevice d = ad.getRemoteDevice(address);
        try { ad.cancelDiscovery(); } catch (Exception ignored) { }
        BluetoothSocket s;
        try {
            s = d.createRfcommSocketToServiceRecord(SPP);
            s.connect();
        } catch (Exception first) {
            s = d.createInsecureRfcommSocketToServiceRecord(SPP);
            s.connect();
        }
        ObdLink l = new ObdLink(s);
        l.init();
        return l;
    }

    private void init() throws Exception {
        cmd("ATZ", 3000);
        cmd("ATE0", 1500);
        cmd("ATL0", 1500);
        cmd("ATS0", 1500);
        cmd("ATH0", 1500);
        cmd("ATSP0", 1500);
        String r = cmd("0100", 12000);   // lets the adapter find the car's protocol
        if (r.contains("UNABLE TO CONNECT") || r.contains("NO DATA") && !r.contains("41"))
            throw new Exception("The adapter is connected, but the car didn't answer. Turn the ignition on (engine running or key in ON), then try again.");
        String p = cmd("ATDPN", 1500).replace("A", "").trim();
        can = p.isEmpty() || p.matches(".*[6789].*");
    }

    /** Sends one command and reads up to the '>' prompt. */
    synchronized String cmd(String c, long timeoutMs) throws Exception {
        while (in.available() > 0) in.read();
        out.write((c + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder sb = new StringBuilder();
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            if (in.available() > 0) {
                int b = in.read();
                if (b < 0) break;
                if (b == '>') break;
                sb.append((char) b);
            } else Thread.sleep(10);
        }
        return sb.toString().replace("SEARCHING...", "").replace("\r", "\n").trim().toUpperCase(Locale.ROOT);
    }

    /** All hex digits of a response, with multi-frame line prefixes ("0:", "1:") and byte-count lines removed. */
    static String hex(String r) {
        StringBuilder sb = new StringBuilder();
        for (String line : r.split("\n")) {
            String l = line.trim().replace(" ", "");
            if (l.matches("^[0-9A-F]{3}$")) continue;            // ISO-TP total length line
            l = l.replaceFirst("^[0-9A-F]:", "");
            if (l.matches("^[0-9A-F]+$")) sb.append(l);
        }
        return sb.toString();
    }

    String vin() throws Exception {
        String h = hex(cmd("0902", 6000));
        int i = h.indexOf("4902");
        if (i < 0) return "The car didn't report a VIN (older cars before about 2005 may not).";
        String data = h.substring(i + 4);
        if (data.length() >= 2) data = data.substring(2);    // message count byte
        StringBuilder vin = new StringBuilder();
        for (int k = 0; k + 1 < data.length(); k += 2) {
            int v = Integer.parseInt(data.substring(k, k + 2), 16);
            if (v >= '0' && v <= 'Z' && Character.isLetterOrDigit(v)) vin.append((char) v);
            else if (v == 0x49 && k + 3 < data.length() && data.startsWith("02", k + 2)) k += 4;   // repeated header in some clones
        }
        String s = vin.toString();
        if (s.length() > 17) s = s.substring(s.length() - 17);
        return s.length() == 17 ? s : "Partial VIN read: " + s;
    }

    /** Live data, PID name -> value with units ("NO DATA" PIDs left out). */
    String live() throws Exception {
        String[][] pids = {{"0C", "Engine speed"}, {"0D", "Vehicle speed"}, {"05", "Coolant temperature"}, {"04", "Engine load"},
                {"11", "Throttle position"}, {"0F", "Intake air temperature"}, {"0B", "Intake manifold pressure"}, {"10", "Air flow (MAF)"},
                {"06", "Short-term fuel trim bank 1"}, {"07", "Long-term fuel trim bank 1"}, {"2F", "Fuel level"},
                {"42", "Control module voltage"}, {"5C", "Oil temperature"}, {"1F", "Run time since start"}};
        StringBuilder sb = new StringBuilder();
        for (String[] p : pids) {
            String v = pid(p[0]);
            if (v != null) sb.append(p[1]).append(": ").append(v).append('\n');
        }
        return sb.length() == 0 ? "The car didn't return live data." : sb.toString().trim();
    }

    String pid(String pid) throws Exception {
        String h = hex(cmd("01" + pid, 2500));
        int i = h.indexOf("41" + pid);
        if (i < 0) return null;
        String d = h.substring(i + 4);
        if (d.length() < 2) return null;
        int A = Integer.parseInt(d.substring(0, 2), 16);
        int B = d.length() >= 4 ? Integer.parseInt(d.substring(2, 4), 16) : 0;
        switch (pid) {
            case "0C": return ((A * 256 + B) / 4) + " rpm";
            case "0D": return A + " km/h (" + Math.round(A * 0.621371) + " mph)";
            case "05": case "0F": case "5C": return (A - 40) + " \u00B0C (" + Math.round((A - 40) * 9 / 5.0 + 32) + " \u00B0F)";
            case "04": case "11": case "2F": return Math.round(A * 100 / 255.0) + " %";
            case "0B": return A + " kPa";
            case "10": return String.format(Locale.US, "%.1f g/s", (A * 256 + B) / 100.0);
            case "06": case "07": return String.format(Locale.US, "%.1f %%", (A - 128) * 100 / 128.0);
            case "42": return String.format(Locale.US, "%.2f V", (A * 256 + B) / 1000.0);
            case "1F": return (A * 256 + B) + " s";
            default: return d;
        }
    }

    /** Stored (mode 03) and pending (mode 07) trouble codes. */
    String codes() throws Exception {
        List<String> stored = dtcs("03", "43"), pending = dtcs("07", "47");
        String mil = "";
        String h = hex(cmd("0101", 2500));
        int i = h.indexOf("4101");
        if (i >= 0 && h.length() >= i + 6) {
            int A = Integer.parseInt(h.substring(i + 4, i + 6), 16);
            mil = "Check-engine light: " + ((A & 0x80) != 0 ? "ON" : "off") + ". ";
        }
        return mil + "Stored codes: " + (stored.isEmpty() ? "none" : String.join(", ", stored))
                + ". Pending codes: " + (pending.isEmpty() ? "none" : String.join(", ", pending)) + ".";
    }

    private List<String> dtcs(String mode, String answer) throws Exception {
        String h = hex(cmd(mode, 6000));
        List<String> out = new ArrayList<>();
        int i = 0;
        while ((i = h.indexOf(answer, i)) >= 0) {
            int p = i + 2;
            if (can && p + 2 <= h.length()) p += 2;   // CAN: count byte
            int next = h.indexOf(answer, p);
            String body = h.substring(p, next < 0 ? h.length() : next);
            for (int k = 0; k + 4 <= body.length(); k += 4) {
                String code = decode(body.substring(k, k + 4));
                if (code != null && !out.contains(code)) out.add(code);
            }
            if (next < 0) break;
            i = next;
        }
        return out;
    }

    static String decode(String four) {
        if (four.equals("0000")) return null;
        int v = Integer.parseInt(four, 16);
        char sys = "PCBU".charAt((v >> 14) & 3);
        return sys + Integer.toString((v >> 12) & 3) + String.format(Locale.US, "%03X", v & 0xFFF);
    }

    /** Mode 04: clears codes and turns the check-engine light off. Caller confirms first. */
    String clearCodes() throws Exception {
        String r = cmd("04", 6000);
        return hex(r).contains("44") ? "Codes cleared. The check-engine light should go off; readiness monitors reset and need a drive cycle."
                : "The car didn't confirm the clear (" + r + "). Some cars need the engine off with the key ON.";
    }

    @Override
    public void close() {
        try { socket.close(); } catch (Exception ignored) { }
    }
}
