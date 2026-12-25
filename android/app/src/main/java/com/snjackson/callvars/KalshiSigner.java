package com.snjackson.callvars;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.PSSParameterSpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;

/**
 * v4.9.31: Kalshi request signing. Kalshi signs timestamp + METHOD + full path (no query string), e.g.
 * "1700000000000GET/trade-api/v2/portfolio/balance". RSA keys use RSA-PSS with SHA-256 (salt = digest length);
 * Ed25519 keys (RFC 8032) sign the text directly. Ed25519 is implemented in pure Java so it works on every
 * Android version (the platform Ed25519 provider only exists on Android 13+).
 */
final class KalshiSigner {
    private KalshiSigner() {}

    static final String API_PREFIX = "/trade-api/v2";

    /** Full path without the query string, always starting with /trade-api/v2. */
    static String signPath(String pathOrUrl) {
        String p = pathOrUrl == null ? "" : pathOrUrl.trim();
        int scheme = p.indexOf("://");
        if (scheme >= 0) {
            int slash = p.indexOf('/', scheme + 3);
            p = slash < 0 ? "/" : p.substring(slash);
        }
        int q = p.indexOf('?');
        if (q >= 0) p = p.substring(0, q);
        int h = p.indexOf('#');
        if (h >= 0) p = p.substring(0, h);
        if (!p.startsWith("/")) p = "/" + p;
        if (!p.startsWith(API_PREFIX + "/") && !p.equals(API_PREFIX)) p = API_PREFIX + p;
        return p;
    }

    static String preSign(String timestampMs, String method, String pathOrUrl) {
        return timestampMs + method.toUpperCase(Locale.ROOT) + signPath(pathOrUrl);
    }

    enum KeyType { RSA, ED25519 }

    static final class LoadedKey {
        final KeyType type;
        final PrivateKey rsa;
        final byte[] edSeed;
        LoadedKey(PrivateKey rsa) { this.type = KeyType.RSA; this.rsa = rsa; this.edSeed = null; }
        LoadedKey(byte[] seed) { this.type = KeyType.ED25519; this.rsa = null; this.edSeed = seed; }
    }

    static byte[] pemBytes(String pem) throws Exception {
        if (pem == null) throw new Exception("No private key.");
        String s = pem.replace("\\n", "\n").trim();
        if (s.contains("ENCRYPTED")) throw new Exception("This private key is encrypted with a passphrase. Use the unencrypted PEM Kalshi gives you.");
        String body = s.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s+", "");
        if (body.isEmpty()) throw new Exception("The private key is empty.");
        try { return Base64.getDecoder().decode(body); }
        catch (IllegalArgumentException e) { return Base64.getMimeDecoder().decode(body); }
    }

    static LoadedKey load(String pem) throws Exception {
        String s = pem == null ? "" : pem.replace("\\n", "\n");
        byte[] der = pemBytes(s);
        if (s.contains("BEGIN RSA PRIVATE KEY")) return new LoadedKey(rsaFromPkcs1(der));
        if (s.contains("OPENSSH")) throw new Exception("OpenSSH key format is not supported. Use the PEM private key Kalshi gives you.");
        // PKCS#8: look at the algorithm OID.
        Der d = new Der(der);
        Der seq = d.readSequence();
        seq.read();                       // version
        Der alg = seq.readSequence();
        byte[] oid = alg.readOid();
        String oidStr = oidString(oid);
        if (oidStr.equals("1.2.840.113549.1.1.1")) {
            return new LoadedKey(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der)));
        }
        if (oidStr.equals("1.3.101.112")) {
            Der inner = seq.read();       // OCTET STRING wrapping
            byte[] oct = inner.value;
            // contents is an OCTET STRING of the 32-byte seed
            if (oct.length >= 2 && (oct[0] & 0xFF) == 0x04) {
                int len = oct[1] & 0xFF, off = 2;
                if (len > 127) { int n = len & 0x7F; len = 0; for (int i = 0; i < n; i++) len = (len << 8) | (oct[off++] & 0xFF); }
                oct = Arrays.copyOfRange(oct, off, off + len);
            }
            if (oct.length != 32) throw new Exception("Ed25519 private key seed is not 32 bytes.");
            return new LoadedKey(oct);
        }
        throw new Exception("Unsupported private key type (OID " + oidStr + "). Use an RSA or Ed25519 PEM key from Kalshi.");
    }

    static PrivateKey rsaFromPkcs1(byte[] pkcs1) throws Exception {
        ByteArrayOutputStream alg = new ByteArrayOutputStream();
        alg.write(der(0x06, new byte[]{0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x01}));
        alg.write(der(0x05, new byte[0]));
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(der(0x02, new byte[]{0}));
        body.write(der(0x30, alg.toByteArray()));
        body.write(der(0x04, pkcs1));
        byte[] pkcs8 = der(0x30, body.toByteArray());
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
    }

    static byte[] der(int tag, byte[] v) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(tag);
        int n = v.length;
        if (n < 128) o.write(n);
        else if (n < 256) { o.write(0x81); o.write(n); }
        else if (n < 65536) { o.write(0x82); o.write(n >> 8); o.write(n & 0xFF); }
        else { o.write(0x83); o.write(n >> 16); o.write((n >> 8) & 0xFF); o.write(n & 0xFF); }
        o.write(v);
        return o.toByteArray();
    }

    static final class Der {
        final byte[] b; int p; final int end;
        Der(byte[] b) { this.b = b; this.p = 0; this.end = b.length; }
        Der(byte[] b, int p, int end) { this.b = b; this.p = p; this.end = end; }
        Der read() throws Exception {
            if (p >= end) throw new Exception("Bad key data.");
            int tag = b[p++] & 0xFF;
            int len = b[p++] & 0xFF;
            if (len > 127) { int n = len & 0x7F; len = 0; for (int i = 0; i < n; i++) len = (len << 8) | (b[p++] & 0xFF); }
            Der d = new Der(b, p, p + len);
            d.tag = tag;
            d.value = d.getValue();
            p += len;
            return d;
        }
        int tag;
        byte[] getValue() { return Arrays.copyOfRange(b, p, end); }
        byte[] value;
        Der readSequence() throws Exception { Der d = read(); if (d.tag != 0x30) throw new Exception("Bad key data (expected sequence)."); return d; }
        byte[] readOid() throws Exception { Der d = read(); if (d.tag != 0x06) throw new Exception("Bad key data (expected algorithm)."); return d.getValue(); }
    }

    static String oidString(byte[] o) {
        StringBuilder sb = new StringBuilder();
        long v = 0;
        boolean first = true;
        for (int i = 0; i < o.length; i++) {
            v = (v << 7) | (o[i] & 0x7F);
            if ((o[i] & 0x80) == 0) {
                if (first) { sb.append(v / 40).append('.').append(v % 40); first = false; }
                else sb.append('.').append(v);
                v = 0;
            }
        }
        return sb.toString();
    }

    /** Base64 signature of the pre-sign text. */
    static String sign(LoadedKey k, String message) throws Exception {
        byte[] msg = message.getBytes(StandardCharsets.UTF_8);
        byte[] sig;
        if (k.type == KeyType.RSA) {
            Signature s = Signature.getInstance("RSASSA-PSS");
            s.setParameter(new PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1));
            s.initSign(k.rsa);
            s.update(msg);
            sig = s.sign();
        } else {
            sig = Ed25519.sign(k.edSeed, msg);
        }
        return Base64.getEncoder().encodeToString(sig);
    }

    static boolean verify(PublicKey rsaPub, byte[] edPub, String message, String sigB64) throws Exception {
        byte[] sig = Base64.getDecoder().decode(sigB64);
        byte[] msg = message.getBytes(StandardCharsets.UTF_8);
        if (rsaPub != null) {
            Signature s = Signature.getInstance("RSASSA-PSS");
            s.setParameter(new PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1));
            s.initVerify(rsaPub);
            s.update(msg);
            return s.verify(sig);
        }
        return Ed25519.verify(edPub, msg, sig);
    }

    static String keyTypeName(String pem) {
        try { return load(pem).type == KeyType.RSA ? "RSA-PSS" : "Ed25519"; } catch (Exception e) { return "unknown"; }
    }

    // ------------------------------------------------------------------ pure-Java Ed25519 (RFC 8032)

    static final class Ed25519 {
        static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
        static final BigInteger L = BigInteger.ONE.shiftLeft(252).add(new BigInteger("27742317777372353535851937790883648493"));
        static final BigInteger D = BigInteger.valueOf(-121665).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P);
        static final BigInteger I = BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), P);

        // extended coordinates X, Y, Z, T
        static final class Pt { BigInteger x, y, z, t; Pt(BigInteger x, BigInteger y, BigInteger z, BigInteger t) { this.x = x; this.y = y; this.z = z; this.t = t; } }
        static final Pt NEUTRAL = new Pt(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO);

        static Pt base() {
            BigInteger by = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P);
            BigInteger bx = recoverX(by, 0);
            return new Pt(bx, by, BigInteger.ONE, bx.multiply(by).mod(P));
        }

        static BigInteger recoverX(BigInteger y, int sign) {
            BigInteger y2 = y.multiply(y).mod(P);
            BigInteger u = y2.subtract(BigInteger.ONE).mod(P);
            BigInteger v = D.multiply(y2).add(BigInteger.ONE).mod(P);
            BigInteger x = u.multiply(v.modInverse(P)).mod(P);
            x = x.modPow(P.add(BigInteger.valueOf(3)).divide(BigInteger.valueOf(8)), P);
            if (!x.multiply(x).subtract(u.multiply(v.modInverse(P))).mod(P).equals(BigInteger.ZERO)) x = x.multiply(I).mod(P);
            if (!x.multiply(x).multiply(v).subtract(u).mod(P).equals(BigInteger.ZERO)) return null;
            if (x.signum() == 0 && sign == 1) return null;
            if (x.testBit(0) != (sign == 1)) x = P.subtract(x);
            return x;
        }

        static Pt add(Pt p, Pt q) {
            BigInteger a = p.y.subtract(p.x).multiply(q.y.subtract(q.x)).mod(P);
            BigInteger b = p.y.add(p.x).multiply(q.y.add(q.x)).mod(P);
            BigInteger c = p.t.multiply(BigInteger.valueOf(2)).multiply(D).multiply(q.t).mod(P);
            BigInteger dd = p.z.multiply(BigInteger.valueOf(2)).multiply(q.z).mod(P);
            BigInteger e = b.subtract(a), f = dd.subtract(c), g = dd.add(c), h = b.add(a);
            return new Pt(e.multiply(f).mod(P), g.multiply(h).mod(P), f.multiply(g).mod(P), e.multiply(h).mod(P));
        }

        static Pt mul(BigInteger s, Pt p) {
            Pt q = NEUTRAL;
            for (int i = s.bitLength() - 1; i >= 0; i--) {
                q = add(q, q);
                if (s.testBit(i)) q = add(q, p);
            }
            return q;
        }

        static boolean eq(Pt p, Pt q) {
            if (!p.x.multiply(q.z).subtract(q.x.multiply(p.z)).mod(P).equals(BigInteger.ZERO)) return false;
            return p.y.multiply(q.z).subtract(q.y.multiply(p.z)).mod(P).equals(BigInteger.ZERO);
        }

        static byte[] encode(Pt p) {
            BigInteger zi = p.z.modInverse(P);
            BigInteger x = p.x.multiply(zi).mod(P);
            BigInteger y = p.y.multiply(zi).mod(P);
            if (x.testBit(0)) y = y.setBit(255);
            return le(y, 32);
        }

        static Pt decode(byte[] s) {
            byte[] c = s.clone();
            int sign = (c[31] >> 7) & 1;
            c[31] &= 0x7F;
            BigInteger y = fromLe(c);
            if (y.compareTo(P) >= 0) return null;
            BigInteger x = recoverX(y, sign);
            if (x == null) return null;
            return new Pt(x, y, BigInteger.ONE, x.multiply(y).mod(P));
        }

        static byte[] le(BigInteger v, int n) {
            byte[] out = new byte[n];
            byte[] be = v.toByteArray();
            for (int i = 0; i < be.length && i < n; i++) out[i] = be[be.length - 1 - i];
            return out;
        }

        static BigInteger fromLe(byte[] b) {
            byte[] be = new byte[b.length + 1];
            for (int i = 0; i < b.length; i++) be[b.length - i] = b[i];
            return new BigInteger(be);
        }

        static byte[] sha512(byte[]... parts) throws Exception {
            MessageDigest md = MessageDigest.getInstance("SHA-512");
            for (byte[] p : parts) md.update(p);
            return md.digest();
        }

        static byte[] publicKey(byte[] seed) throws Exception {
            byte[] h = sha512(seed);
            byte[] a = Arrays.copyOfRange(h, 0, 32);
            a[0] &= 248; a[31] &= 127; a[31] |= 64;
            return encode(mul(fromLe(a), base()));
        }

        static byte[] sign(byte[] seed, byte[] msg) throws Exception {
            byte[] h = sha512(seed);
            byte[] a = Arrays.copyOfRange(h, 0, 32);
            a[0] &= 248; a[31] &= 127; a[31] |= 64;
            BigInteger s = fromLe(a);
            byte[] prefix = Arrays.copyOfRange(h, 32, 64);
            Pt B = base();
            byte[] A = encode(mul(s, B));
            BigInteger r = fromLe(sha512(prefix, msg)).mod(L);
            byte[] R = encode(mul(r, B));
            BigInteger k = fromLe(sha512(R, A, msg)).mod(L);
            BigInteger S = r.add(k.multiply(s)).mod(L);
            byte[] sig = new byte[64];
            System.arraycopy(R, 0, sig, 0, 32);
            System.arraycopy(le(S, 32), 0, sig, 32, 32);
            return sig;
        }

        static boolean verify(byte[] pub, byte[] msg, byte[] sig) throws Exception {
            if (sig.length != 64 || pub.length != 32) return false;
            Pt A = decode(pub);
            Pt R = decode(Arrays.copyOfRange(sig, 0, 32));
            if (A == null || R == null) return false;
            BigInteger S = fromLe(Arrays.copyOfRange(sig, 32, 64));
            if (S.compareTo(L) >= 0) return false;
            BigInteger k = fromLe(sha512(Arrays.copyOfRange(sig, 0, 32), pub, msg)).mod(L);
            Pt lhs = mul(S, base());
            Pt rhs = add(R, mul(k, A));
            return eq(lhs, rhs);
        }
    }
}
