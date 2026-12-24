package com.snjackson.callvars;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** v4.9.27 Pack 1: Own Key Generator. Cryptographically secure (SecureRandom). For the user's own servers and apps. */
final class OwnKeyGen {
    private OwnKeyGen() {}
    static final SecureRandom RNG = new SecureRandom();
    static final String NOTE = "This makes real keys for your own servers and apps. It cannot create keys for other companies' services.";

    static byte[] randomBytes(int n) { byte[] b = new byte[n]; RNG.nextBytes(b); return b; }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x)); return s.toString(); }

    static String base64url(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    static String cleanPrefix(String p) {
        String s = p == null ? "" : p.trim().replaceAll("[^A-Za-z0-9_\\-.]", "");
        return s;
    }

    /** Prefixed API key: prefix + 32 random bytes as base64url (43 chars) or hex (64 chars). */
    static String apiKey(String prefix, boolean hex) {
        String p = cleanPrefix(prefix);
        byte[] b = randomBytes(32);
        return p + (hex ? hex(b) : base64url(b));
    }

    /** 256-bit bearer token: 64 hex chars, same format as CALLVARS_BACKEND_TOKEN in infra/. */
    static String bearerToken() { return hex(randomBytes(32)); }

    static String uuidV4() { return UUID.randomUUID().toString(); }

    static boolean isUuidV4(String s) { return s != null && s.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"); }

    /** HMAC-SHA256 signing secret: 32 random bytes, hex. */
    static String hmacSecret() { return hex(randomBytes(32)); }

    static String hmacSha256Hex(String secret, String message) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(secret.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        return hex(m.doFinal(message.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}
