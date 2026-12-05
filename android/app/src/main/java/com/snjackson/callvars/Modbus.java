package com.snjackson.callvars;

import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 4.3: the Modbus protocol written out directly: Modbus TCP over Wi-Fi/Ethernet sockets and Modbus RTU over a USB
 * RS232/RS485 adapter. Reads coils, discrete inputs, holding and input registers; writes a single coil or register only
 * when the caller has the user's authorization and confirmation.
 */
final class Modbus {
    static final int COILS = 1, DISCRETE = 2, HOLDING = 3, INPUT = 4, WRITE_COIL = 5, WRITE_REGISTER = 6;

    private Modbus() {}

    static int function(String what) {
        String w = what == null ? "" : what.toLowerCase(Locale.ROOT);
        if (w.startsWith("coil")) return COILS;
        if (w.startsWith("discrete")) return DISCRETE;
        if (w.startsWith("input")) return INPUT;
        return HOLDING;
    }

    /** Accepts 0-based addresses, or the 5-digit style (40001 = holding 0, 30001 = input 0, 10001 = discrete 0). */
    static int address(int fn, int a) {
        if (fn == HOLDING && a >= 40001 && a <= 49999) return a - 40001;
        if (fn == INPUT && a >= 30001 && a <= 39999) return a - 30001;
        if (fn == DISCRETE && a >= 10001 && a <= 19999) return a - 10001;
        return a;
    }

    static byte[] readPdu(int fn, int addr, int count) {
        return new byte[]{(byte) fn, (byte) (addr >> 8), (byte) addr, (byte) (count >> 8), (byte) count};
    }

    static byte[] writePdu(int fn, int addr, int value) {
        int v = fn == WRITE_COIL ? (value != 0 ? 0xFF00 : 0x0000) : value;
        return new byte[]{(byte) fn, (byte) (addr >> 8), (byte) addr, (byte) (v >> 8), (byte) v};
    }

    static String exception(int code) {
        switch (code) {
            case 1: return "illegal function (the device doesn't support that kind of read/write)";
            case 2: return "illegal data address (that register or coil doesn't exist on this device)";
            case 3: return "illegal data value";
            case 4: return "device failure";
            case 5: return "acknowledged, still processing";
            case 6: return "device busy";
            case 10: return "gateway path unavailable";
            case 11: return "gateway target didn't respond (check the unit id)";
            default: return "exception " + code;
        }
    }

    /** Human-readable result of a read response PDU (function byte first). */
    static String describe(byte[] pdu, int fn, int addr, int count) throws Exception {
        if ((pdu[0] & 0x80) != 0) throw new Exception("The device answered with an error: " + exception(pdu[1] & 0xFF));
        int bytes = pdu[1] & 0xFF;
        StringBuilder sb = new StringBuilder();
        if (fn == COILS || fn == DISCRETE) {
            for (int i = 0; i < count; i++) {
                int b = pdu[2 + i / 8] & 0xFF;
                sb.append(fn == COILS ? "Coil " : "Input ").append(addr + i).append(": ").append(((b >> (i % 8)) & 1) == 1 ? "ON" : "off").append('\n');
            }
        } else {
            int n = Math.min(count, bytes / 2);
            int base = fn == HOLDING ? 40001 : 30001;
            for (int i = 0; i < n; i++) {
                int v = ((pdu[2 + i * 2] & 0xFF) << 8) | (pdu[3 + i * 2] & 0xFF);
                sb.append(fn == HOLDING ? "Holding " : "Input reg ").append(addr + i).append(" (").append(base + addr + i).append("): ")
                  .append(v).append(v > 32767 ? " (signed " + (v - 65536) + ")" : "")
                  .append(String.format(Locale.US, "  0x%04X", v)).append('\n');
            }
            if (n >= 2) {
                int hi = ((pdu[2] & 0xFF) << 8) | (pdu[3] & 0xFF), lo = ((pdu[4] & 0xFF) << 8) | (pdu[5] & 0xFF);
                float f = Float.intBitsToFloat((hi << 16) | lo);
                if (!Float.isNaN(f) && Math.abs(f) < 1e9 && Math.abs(f) > 1e-6)
                    sb.append(String.format(Locale.US, "(First two registers read as a 32-bit float: %.4g; many devices store values that way)\n", f));
            }
        }
        return sb.toString().trim();
    }

    // ---------- TCP ----------

    private static int tid;

    static byte[] tcp(String host, int port, int unit, byte[] pdu) throws Exception {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 4000);
            s.setSoTimeout(4000);
            int t = (++tid) & 0xFFFF;
            byte[] req = new byte[7 + pdu.length];
            req[0] = (byte) (t >> 8); req[1] = (byte) t;
            req[2] = 0; req[3] = 0;
            req[4] = (byte) ((pdu.length + 1) >> 8); req[5] = (byte) (pdu.length + 1);
            req[6] = (byte) unit;
            System.arraycopy(pdu, 0, req, 7, pdu.length);
            OutputStream o = s.getOutputStream();
            o.write(req);
            o.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            byte[] head = new byte[7];
            in.readFully(head);
            int len = ((head[4] & 0xFF) << 8) | (head[5] & 0xFF);
            if (len < 2 || len > 260) throw new Exception("Not a Modbus TCP answer.");
            byte[] body = new byte[len - 1];
            in.readFully(body);
            return body;
        }
    }

    // ---------- RTU ----------

    static int crc(byte[] b, int len) {
        int crc = 0xFFFF;
        for (int i = 0; i < len; i++) {
            crc ^= b[i] & 0xFF;
            for (int k = 0; k < 8; k++) crc = (crc & 1) != 0 ? (crc >> 1) ^ 0xA001 : crc >> 1;
        }
        return crc;
    }

    static byte[] rtu(UsbSerial port, int unit, byte[] pdu, int baud) throws Exception {
        byte[] f = new byte[pdu.length + 3];
        f[0] = (byte) unit;
        System.arraycopy(pdu, 0, f, 1, pdu.length);
        int c = crc(f, f.length - 2);
        f[f.length - 2] = (byte) c;
        f[f.length - 1] = (byte) (c >> 8);
        port.drain();
        Thread.sleep(Math.max(2, 40000 / Math.max(1200, baud)));   // 3.5-character quiet time
        port.write(f);
        int fn = pdu[0] & 0xFF;
        byte[] r = port.read(256, 1500, got -> {
            if (got.length >= 5 && (got[1] & 0x80) != 0) return true;
            if (got.length >= 3 && (fn == COILS || fn == DISCRETE || fn == HOLDING || fn == INPUT)) return got.length >= 5 + (got[2] & 0xFF);
            return got.length >= 8;
        });
        if (r.length < 5) throw new Exception("No answer from unit " + unit + ". Check wiring (A/B), baud rate, parity and the unit id.");
        int n = (r[1] & 0x80) != 0 ? 5 : (fn <= 4 ? 5 + (r[2] & 0xFF) : 8);
        if (r.length < n) throw new Exception("The answer was cut short.");
        int got = (r[n - 2] & 0xFF) | ((r[n - 1] & 0xFF) << 8);
        if (got != crc(r, n - 2)) throw new Exception("The answer was garbled (CRC mismatch): check baud rate, parity and wiring.");
        if ((r[0] & 0xFF) != unit) throw new Exception("A different unit (" + (r[0] & 0xFF) + ") answered.");
        byte[] out = new byte[n - 3];
        System.arraycopy(r, 1, out, 0, out.length);
        return out;
    }

    // ---------- OPC UA reachability (Hello / Acknowledge only) ----------

    /** Sends the OPC UA binary Hello and reads the answer. Reading tags needs a full OPC UA client, which this app doesn't have. */
    static String opcUaHello(String host, int port) throws Exception {
        String url = "opc.tcp://" + host + ":" + port;
        byte[] u = url.getBytes(StandardCharsets.UTF_8);
        int size = 8 + 20 + 4 + u.length;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 'H').put((byte) 'E').put((byte) 'L').put((byte) 'F').putInt(size)
         .putInt(0).putInt(65536).putInt(65536).putInt(0).putInt(0).putInt(u.length).put(u);
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 4000);
            s.setSoTimeout(4000);
            s.getOutputStream().write(b.array());
            DataInputStream in = new DataInputStream(s.getInputStream());
            byte[] head = new byte[8];
            in.readFully(head);
            String type = new String(head, 0, 3, StandardCharsets.US_ASCII);
            int len = java.nio.ByteBuffer.wrap(head, 4, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt();
            byte[] body = new byte[Math.max(0, Math.min(4096, len - 8))];
            in.readFully(body);
            java.nio.ByteBuffer r = java.nio.ByteBuffer.wrap(body).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            if ("ACK".equals(type) && body.length >= 20)
                return "OPC UA server found at " + url + " (protocol version " + r.getInt() + ", buffers " + r.getInt() + "/" + r.getInt() + " bytes).";
            if ("ERR".equals(type) && body.length >= 4) {
                int code = r.getInt();
                return "The OPC UA server at " + url + " answered with an error " + String.format(Locale.US, "0x%08X", code) + ".";
            }
            return "Something answered at " + url + ", but not like an OPC UA server (" + type + ").";
        }
    }
}
