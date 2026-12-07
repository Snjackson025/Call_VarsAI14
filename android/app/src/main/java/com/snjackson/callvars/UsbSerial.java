package com.snjackson.callvars;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;

/**
 * 4.3: a USB serial adapter (USB-RS232 / USB-RS485) through Android's USB host API, with no extra library. Supports the
 * common chips: standard CDC-ACM, FTDI (FT232R / FT-X), WCH CH340/CH341 and Silicon Labs CP210x. Written from the chips'
 * public protocol notes; RS485 adapters are expected to switch transmit/receive on their own (most do).
 */
final class UsbSerial implements Closeable {
    static final String ACTION_PERMISSION = "com.snjackson.callvars.USB_PERMISSION";
    private static final int FTDI = 0x0403, WCH = 0x1A86, SILABS = 0x10C4;

    private final UsbDeviceConnection conn;
    private final UsbInterface iface;
    private final UsbEndpoint inEp, outEp;
    private final int vendor;
    private final int packet;

    private UsbSerial(UsbDeviceConnection conn, UsbInterface iface, UsbEndpoint in, UsbEndpoint out, int vendor) {
        this.conn = conn;
        this.iface = iface;
        this.inEp = in;
        this.outEp = out;
        this.vendor = vendor;
        this.packet = Math.max(8, in.getMaxPacketSize());
    }

    /** USB serial adapters plugged in now: "name (VID:PID)". */
    static String list(Context c) {
        UsbManager um = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        StringBuilder sb = new StringBuilder();
        for (UsbDevice d : um.getDeviceList().values())
            sb.append(chip(d)).append(" \u2013 ").append(d.getProductName() == null ? d.getDeviceName() : d.getProductName())
              .append(String.format(java.util.Locale.US, " (%04X:%04X)", d.getVendorId(), d.getProductId())).append('\n');
        return sb.length() == 0 ? "No USB devices are plugged in. Use a USB-OTG cable or adapter." : sb.toString().trim();
    }

    private static String chip(UsbDevice d) {
        switch (d.getVendorId()) {
            case FTDI: return "FTDI";
            case WCH: return "CH340/CH341";
            case SILABS: return "CP210x";
            default: return cdcData(d) != null ? "CDC serial" : "USB device";
        }
    }

    private static UsbInterface cdcData(UsbDevice d) {
        for (int i = 0; i < d.getInterfaceCount(); i++)
            if (d.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA) return d.getInterface(i);
        return null;
    }

    private static UsbDevice find(UsbManager um) {
        UsbDevice best = null;
        for (UsbDevice d : um.getDeviceList().values()) {
            int v = d.getVendorId();
            if (v == FTDI || v == WCH || v == SILABS || cdcData(d) != null) return d;
            if (best == null) best = d;
        }
        return best;
    }

    /** Opens the first adapter at the given settings. parity: 'N', 'E' or 'O'. */
    static UsbSerial open(Context c, int baud, char parity, int stopBits) throws Exception {
        UsbManager um = (UsbManager) c.getSystemService(Context.USB_SERVICE);
        UsbDevice d = find(um);
        if (d == null) throw new Exception("No USB serial adapter found. Plug it in with a USB-OTG cable.");
        if (!um.hasPermission(d)) {
            Intent i = new Intent(ACTION_PERMISSION).setPackage(c.getPackageName());
            int flags = android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
            um.requestPermission(d, PendingIntent.getBroadcast(c, 0, i, flags));
            throw new Exception("Android is asking to allow USB access to the adapter. Tap OK, then try again.");
        }
        UsbDeviceConnection conn = um.openDevice(d);
        if (conn == null) throw new Exception("Couldn't open the USB adapter.");
        int v = d.getVendorId();
        UsbInterface data = v == FTDI || v == WCH || v == SILABS ? d.getInterface(0) : cdcData(d);
        if (data == null) data = d.getInterface(0);
        UsbEndpoint in = null, out = null;
        for (int k = 0; k < data.getEndpointCount(); k++) {
            UsbEndpoint e = data.getEndpoint(k);
            if (e.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
            if (e.getDirection() == UsbConstants.USB_DIR_IN) in = e; else out = e;
        }
        if (in == null || out == null) { conn.close(); throw new Exception("This USB device isn't a serial adapter I know."); }
        if (!conn.claimInterface(data, true)) { conn.close(); throw new Exception("Another app is using the USB adapter."); }
        UsbSerial s = new UsbSerial(conn, data, in, out, v);
        if (v != FTDI && v != WCH && v != SILABS) {
            // CDC-ACM: the control interface is usually the one before the data interface.
            int ctl = 0;
            for (int i = 0; i < d.getInterfaceCount(); i++)
                if (d.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_COMM) { ctl = d.getInterface(i).getId(); conn.claimInterface(d.getInterface(i), true); break; }
            s.ctlIndex = ctl;
        }
        s.configure(baud, parity, stopBits);
        return s;
    }

    private int ctlIndex;

    private int ctl(int type, int req, int value, int index, byte[] buf) {
        return conn.controlTransfer(type, req, value, index, buf, buf == null ? 0 : buf.length, 1000);
    }

    private void configure(int baud, char parity, int stop) throws Exception {
        int par = parity == 'E' ? 2 : parity == 'O' ? 1 : 0;
        switch (vendor) {
            case FTDI: {
                ctl(0x40, 0, 0, 0, null);                      // reset
                ctl(0x40, 2, 0, 0, null);                      // no flow control
                int div8 = (int) ((3000000L * 8 + baud / 2) / baud);
                int whole = div8 >> 3, frac = div8 & 7;
                int[] code = {0, 3, 2, 4, 1, 5, 6, 7};
                int fc = code[frac];
                int value = (whole & 0x3FFF) | ((fc & 3) << 14);
                int index = fc >> 2;
                if (div8 == 8) value = 0;                       // 3 Mbaud
                ctl(0x40, 3, value, index, null);              // baud
                ctl(0x40, 4, 8 | (par << 8) | ((stop == 2 ? 2 : 0) << 11), 0, null);   // 8 data bits, parity, stop
                ctl(0x40, 9, 2, 0, null);                      // latency 2 ms
                ctl(0x40, 1, 0x0303, 0, null);                 // DTR + RTS on
                break;
            }
            case WCH: {
                byte[] two = new byte[2];
                ctl(0xC0, 0x5F, 0, 0, two);
                ctl(0x40, 0xA1, 0, 0, null);
                chBaud(baud);
                int lcr = 0x80 | 0x40 | 0x03 | (par == 2 ? 0x18 : par == 1 ? 0x08 : 0) | (stop == 2 ? 0x04 : 0);
                ctl(0x40, 0x9A, 0x2518, lcr, null);
                ctl(0x40, 0xA1, 0x501F, 0xD90A, null);
                chBaud(baud);
                ctl(0x40, 0xA4, ~((1 << 5) | (1 << 6)) & 0xFF, 0, null);   // DTR + RTS on (active low)
                break;
            }
            case SILABS: {
                ctl(0x41, 0x00, 1, iface.getId(), null);       // enable
                byte[] b = {(byte) baud, (byte) (baud >> 8), (byte) (baud >> 16), (byte) (baud >> 24)};
                ctl(0x41, 0x1E, 0, iface.getId(), b);           // baud
                ctl(0x41, 0x03, (8 << 8) | (par << 4) | (stop == 2 ? 2 : 0), iface.getId(), null);
                ctl(0x41, 0x07, 0x0303, iface.getId(), null);   // DTR + RTS
                break;
            }
            default: {
                byte[] lc = {(byte) baud, (byte) (baud >> 8), (byte) (baud >> 16), (byte) (baud >> 24),
                        (byte) (stop == 2 ? 2 : 0), (byte) par, 8};
                ctl(0x21, 0x20, 0, ctlIndex, lc);               // SET_LINE_CODING
                ctl(0x21, 0x22, 0x03, ctlIndex, null);          // SET_CONTROL_LINE_STATE: DTR + RTS
            }
        }
    }

    private void chBaud(int baud) {
        long factor = 1532620800L / baud;
        int divisor = 3;
        while (factor > 0xFFF0 && divisor > 0) { factor >>= 3; divisor--; }
        factor = 0x10000 - factor;
        divisor |= 0x0080;
        ctl(0x40, 0x9A, 0x1312, (int) ((factor & 0xFF00) | divisor), null);
        ctl(0x40, 0x9A, 0x0F2C, (int) (factor & 0xFF), null);
    }

    void write(byte[] b) throws Exception {
        int n = conn.bulkTransfer(outEp, b, b.length, 1000);
        if (n < b.length) throw new Exception("USB write failed");
    }

    /** Throws away anything waiting to be read. */
    void drain() {
        byte[] buf = new byte[packet];
        for (int i = 0; i < 20; i++) if (conn.bulkTransfer(inEp, buf, buf.length, 20) <= (vendor == FTDI ? 2 : 0)) break;
    }

    /** Reads until want bytes arrived (or the stop test passes) or the time runs out. */
    byte[] read(int want, int timeoutMs, java.util.function.Predicate<byte[]> done) {
        ByteArrayOutputStream acc = new ByteArrayOutputStream();
        byte[] buf = new byte[Math.max(packet, 64)];
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            int n = conn.bulkTransfer(inEp, buf, buf.length, 50);
            if (n <= 0) continue;
            if (vendor == FTDI) {
                // Every FTDI packet starts with 2 status bytes.
                for (int off = 0; off < n; off += packet) {
                    int len = Math.min(packet, n - off);
                    if (len > 2) acc.write(buf, off + 2, len - 2);
                }
            } else acc.write(buf, 0, n);
            byte[] now = acc.toByteArray();
            if (now.length >= want || (done != null && done.test(now))) return now;
        }
        return acc.toByteArray();
    }

    @Override
    public void close() {
        try { conn.releaseInterface(iface); } catch (Exception ignored) { }
        try { conn.close(); } catch (Exception ignored) { }
    }
}
