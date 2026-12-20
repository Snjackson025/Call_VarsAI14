package com.snjackson.callvars;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** v4.9.8: pure helpers for Square / PayPal / Cash App / Venmo / Chime payment links and offline QR codes. */
final class PaymentLinks {
    private PaymentLinks() {}

    static String clean(String s) { return s == null ? "" : s.trim(); }

    static String cleanAmount(String amount) {
        String a = clean(amount).replace("$", "").replace(",", "");
        if (a.isEmpty()) return "";
        try {
            double d = Double.parseDouble(a);
            if (d <= 0) return "";
            return String.format(Locale.US, d == Math.floor(d) ? "%.0f" : "%.2f", d);
        } catch (Exception e) {
            return "";
        }
    }

    /** "$Tag", "Tag", "https://cash.app/$Tag" -> "Tag" */
    static String cashTag(String raw) {
        String t = clean(raw);
        t = t.replaceFirst("(?i)^https?://", "").replaceFirst("(?i)^(www\\.)?cash\\.app/", "");
        int slash = t.indexOf('/');
        if (slash >= 0) t = t.substring(0, slash);
        while (t.startsWith("$")) t = t.substring(1);
        return t.replaceAll("[^A-Za-z0-9_]", "");
    }

    static String cashAppUrl(String raw, String amount) {
        String tag = cashTag(raw);
        if (tag.isEmpty()) return "";
        String a = cleanAmount(amount);
        return "https://cash.app/$" + tag + (a.isEmpty() ? "" : "/" + a);
    }

    /** "@Handle", "Handle", "https://venmo.com/u/Handle" -> "Handle" */
    static String venmoHandle(String raw) {
        String t = clean(raw);
        t = t.replaceFirst("(?i)^https?://", "").replaceFirst("(?i)^(www\\.)?venmo\\.com/", "").replaceFirst("(?i)^u/", "");
        int slash = t.indexOf('/');
        if (slash >= 0) t = t.substring(0, slash);
        int q = t.indexOf('?');
        if (q >= 0) t = t.substring(0, q);
        while (t.startsWith("@")) t = t.substring(1);
        return t.replaceAll("[^A-Za-z0-9_\\-]", "");
    }

    static String venmoUrl(String raw, String amount, String note) {
        String h = venmoHandle(raw);
        if (h.isEmpty()) return "";
        String url = "https://venmo.com/u/" + h;
        String a = cleanAmount(amount);
        StringBuilder q = new StringBuilder();
        if (!a.isEmpty()) q.append("txn=pay&amount=").append(a);
        String n = clean(note);
        if (!n.isEmpty()) q.append(q.length() > 0 ? "&" : "").append("note=").append(urlEncode(n));
        return q.length() > 0 ? url + "?" + q : url;
    }

    /** "Name", "paypal.me/Name", "https://www.paypal.com/paypalme/Name" -> "Name" */
    static String paypalHandle(String raw) {
        String t = clean(raw);
        t = t.replaceFirst("(?i)^https?://", "").replaceFirst("(?i)^www\\.", "");
        t = t.replaceFirst("(?i)^paypal\\.me/", "").replaceFirst("(?i)^paypal\\.com/paypalme/", "");
        int slash = t.indexOf('/');
        if (slash >= 0) t = t.substring(0, slash);
        while (t.startsWith("@")) t = t.substring(1);
        return t.replaceAll("[^A-Za-z0-9]", "");
    }

    static String paypalMeUrl(String raw, String amount) {
        String h = paypalHandle(raw);
        if (h.isEmpty()) return "";
        String a = cleanAmount(amount);
        return "https://paypal.me/" + h + (a.isEmpty() ? "" : "/" + a);
    }

    /** "$Sign" or full link -> payment URL */
    static String chimeUrl(String raw) {
        String t = clean(raw);
        if (t.isEmpty()) return "";
        if (t.toLowerCase(Locale.ROOT).startsWith("http://") || t.toLowerCase(Locale.ROOT).startsWith("https://")) return t;
        if (t.toLowerCase(Locale.ROOT).startsWith("chime.com/")) return "https://" + t;
        while (t.startsWith("$")) t = t.substring(1);
        t = t.replaceAll("[^A-Za-z0-9_\\-]", "");
        return t.isEmpty() ? "" : "https://www.chime.com/pay/$" + t;
    }

    static String squarePayUrl(String raw) {
        String t = clean(raw);
        if (t.isEmpty()) return "";
        if (!t.toLowerCase(Locale.ROOT).startsWith("http")) t = "https://" + t;
        return t;
    }

    static String urlEncode(String s) {
        try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    /** ABA routing checksum: 3(d1+d4+d7) + 7(d2+d5+d8) + (d3+d6+d9) must be divisible by 10. */
    static boolean validAbaRouting(String routing) {
        String r = clean(routing).replaceAll("[^0-9]", "");
        if (r.length() != 9) return false;
        int[] d = new int[9];
        for (int i = 0; i < 9; i++) d[i] = r.charAt(i) - '0';
        int sum = 3 * (d[0] + d[3] + d[6]) + 7 * (d[1] + d[4] + d[7]) + (d[2] + d[5] + d[8]);
        return sum % 10 == 0;
    }

    static String maskLast4(String acct) {
        String a = clean(acct);
        if (a.isEmpty()) return "";
        return "\u2022\u2022\u2022\u2022" + (a.length() <= 4 ? a : a.substring(a.length() - 4));
    }

    /** Offline QR matrix. Returns null if encoding fails. */
    static BitMatrix qrMatrix(String text, int sizePx) {
        if (text == null || text.isEmpty()) return null;
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 2);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
        } catch (Exception e) {
            return null;
        }
    }
}
