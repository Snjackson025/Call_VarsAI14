package com.snjackson.callvars;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** v4.9.8: parses the text decoded from a payment QR picture into a provider + saved value. */
final class PaymentQrParser {
    static final class Parsed {
        final String provider;   // square | paypal | cashapp | venmo | chime | "" if unknown
        final String value;      // value to save (handle or URL)
        final String url;        // payment URL
        Parsed(String provider, String value, String url) { this.provider = provider; this.value = value; this.url = url; }
        boolean known() { return !provider.isEmpty(); }
    }

    private PaymentQrParser() {}

    static String providerName(String p) {
        switch (p == null ? "" : p) {
            case "square": return "Square";
            case "paypal": return "PayPal";
            case "cashapp": return "Cash App";
            case "venmo": return "Venmo";
            case "chime": return "Chime";
            default: return "payment";
        }
    }

    static Parsed parse(String raw, String hint) {
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) return new Parsed("", "", "");
        String low = t.toLowerCase(Locale.ROOT);

        if ("chime".equals(hint) && t.startsWith("$") && !t.contains(" ") && t.length() > 1) {
            return new Parsed("chime", t, PaymentLinks.chimeUrl(t));
        }
        if (low.contains("cash.app/") || low.contains("cash.me/") || (t.startsWith("$") && t.length() > 1 && !t.contains(" "))) {
            String tag = PaymentLinks.cashTag(t.replace("cash.me/", "cash.app/"));
            if (!tag.isEmpty()) return new Parsed("cashapp", tag, PaymentLinks.cashAppUrl(tag, ""));
        }
        if (low.contains("venmo.com/code")) {
            String u = t.startsWith("http") ? t : "https://" + t;
            return new Parsed("venmo", "", u);
        }
        if (low.contains("venmo.com/")) {
            String h = PaymentLinks.venmoHandle(t);
            if (h.isEmpty()) {
                Matcher m = Pattern.compile("(?i)[?&]user_id=([A-Za-z0-9_\\-]+)").matcher(t);
                if (m.find()) return new Parsed("venmo", "", t.startsWith("http") ? t : "https://" + t);
            }
            if (!h.isEmpty()) return new Parsed("venmo", h, PaymentLinks.venmoUrl(h, "", ""));
            return new Parsed("venmo", "", t);
        }
        if (low.contains("paypal.me/") || low.contains("paypal.com/paypalme/") || low.contains("paypal.com/qrcodes") || low.contains("paypal.com/myaccount/transfer") || low.contains("paypal.com/")) {
            if (low.contains("paypal.me/") || low.contains("paypal.com/paypalme/")) {
                String h = PaymentLinks.paypalHandle(t);
                if (!h.isEmpty()) return new Parsed("paypal", h, PaymentLinks.paypalMeUrl(h, ""));
            }
            return new Parsed("paypal", "", t.startsWith("http") ? t : "https://" + t);
        }
        if (low.contains("chime.com/")) {
            return new Parsed("chime", t.startsWith("http") ? t : "https://" + t, PaymentLinks.chimeUrl(t));
        }
        if (low.contains("square.link/") || low.contains("squareup.com/") || low.contains("square.site/") || low.contains("square.link")) {
            String u = t.startsWith("http") ? t : "https://" + t;
            return new Parsed("square", u, u);
        }
        // Custom / bank QR: if it is an https link and the user picked a specific card, attach it to that card.
        if ((low.startsWith("https://") || low.startsWith("http://")) && hint != null && !hint.isEmpty()) {
            return new Parsed(hint, t, t);
        }
        if (hint != null && "chime".equals(hint) && t.startsWith("$")) {
            return new Parsed("chime", t, PaymentLinks.chimeUrl(t));
        }
        return new Parsed("", "", t);
    }
}
