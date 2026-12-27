package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Secrets for the newer features (stream keys, SSH, Replicate, store platforms, cameras), encrypted with the Android
 * Keystore.
 *
 * 4.4.1, update-safe: before this, any error opening the encrypted file (a Keystore hiccup after an update or restore)
 * DELETED it, so every stream key and token was gone and had to be typed again. Now it retries, and if the file really
 * can't be opened it is kept aside untouched (callvars_secure.broken-*.xml) and a fresh file is started under a new name,
 * so nothing is ever deleted and Restore my keys can fill the new one. Every read and write is also wrapped so a value
 * that can't be decrypted reads as empty instead of crashing the app.
 */
final class SecureStore {
    private static SharedPreferences prefs;
    private static volatile String health = "not opened yet";
    private static volatile boolean startedFresh;
    static final String BASE = "callvars_secure";

    private SecureStore() {}

    /** One line for diagnostics. */
    static String health() { return health; }

    /** True when the old encrypted file couldn't be opened this launch and a fresh one was started (Restore my keys helps). */
    static boolean startedFresh() { return startedFresh; }

    private static String activeName(Context app) {
        return app.getSharedPreferences("callvars", Context.MODE_PRIVATE).getString("secure_store_name", BASE);
    }

    private static SharedPreferences open(Context app, String name) throws Exception {
        MasterKey key = new MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
        SharedPreferences p = EncryptedSharedPreferences.create(app, name, key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        return p;   // a single value that won't decrypt later reads as empty (Safe), it doesn't throw away the file
    }

    static synchronized SharedPreferences get(Context c) {
        if (prefs != null) return prefs;
        Context app = c.getApplicationContext();
        String name = activeName(app);
        Exception last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                prefs = new Safe(app, open(app, name));
                health = "ok";
                return prefs;
            } catch (Exception e) {
                last = e;
                try { Thread.sleep(150L * (attempt + 1)); } catch (InterruptedException ignored) { }
            }
        }
        // It really won't open. Keep a copy of the old file (never delete it), then start a fresh file under a new name.
        String why = last == null ? "unknown" : last.getClass().getSimpleName();
        try {
            File dir = new File(app.getApplicationInfo().dataDir, "shared_prefs");
            File old = new File(dir, name + ".xml");
            if (old.isFile()) copy(old, new File(dir, BASE + ".broken-" + System.currentTimeMillis() + ".xml"));
        } catch (Exception ignored) { }
        String fresh = BASE + "_" + System.currentTimeMillis();
        try {
            prefs = new Safe(app, open(app, fresh));
            app.getSharedPreferences("callvars", Context.MODE_PRIVATE).edit().putString("secure_store_name", fresh).apply();
            startedFresh = true;
            health = "old encrypted file couldn't be opened (" + why + "); kept aside, started a fresh one";
        } catch (Exception again) {
            // The Keystore is unusable on this phone right now. Keep the app working with app-private storage
            // (the same protection as the main AI key) rather than crashing or losing what he types next.
            prefs = new Safe(app, app.getSharedPreferences(BASE + "_fallback", Context.MODE_PRIVATE));
            startedFresh = true;
            health = "Android Keystore unavailable (" + why + "); using app-private storage";
        }
        MicDoctor.log("Secure storage: " + health);
        return prefs;
    }

    private static void copy(File from, File to) throws Exception {
        try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
        }
    }

    static String replicateToken(Context c) {
        SharedPreferences s = get(c);
        String v = s.getString("replicate_token", "").trim();
        if (!v.isEmpty()) return v;
        return s.getString("replicate_key", "").trim();
    }

    /** Never throws on a value it can't decrypt; tells KeyVault when a secret changed so the key backup stays current. */
    private static final class Safe implements SharedPreferences {
        private final Context app;
        private final SharedPreferences p;
        Safe(Context app, SharedPreferences p) { this.app = app; this.p = p; }

        @Override public Map<String, ?> getAll() { try { return p.getAll(); } catch (Exception e) { return new HashMap<>(); } }
        @Override public String getString(String k, String d) { try { return p.getString(k, d); } catch (Exception e) { return d; } }
        @Override public Set<String> getStringSet(String k, Set<String> d) { try { return p.getStringSet(k, d); } catch (Exception e) { return d; } }
        @Override public int getInt(String k, int d) { try { return p.getInt(k, d); } catch (Exception e) { return d; } }
        @Override public long getLong(String k, long d) { try { return p.getLong(k, d); } catch (Exception e) { return d; } }
        @Override public float getFloat(String k, float d) { try { return p.getFloat(k, d); } catch (Exception e) { return d; } }
        @Override public boolean getBoolean(String k, boolean d) { try { return p.getBoolean(k, d); } catch (Exception e) { return d; } }
        @Override public boolean contains(String k) { try { return p.contains(k); } catch (Exception e) { return false; } }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { p.registerOnSharedPreferenceChangeListener(l); }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { p.unregisterOnSharedPreferenceChangeListener(l); }

        @Override public Editor edit() {
            Editor e = p.edit();
            return new Editor() {
                boolean secretTouched;
                final java.util.Set<String> written = new java.util.HashSet<>();
                @Override public Editor putString(String k, String v) { mark(k); written.add(k); e.putString(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { mark(k); e.putStringSet(k, v); return this; }
                @Override public Editor putInt(String k, int v) { e.putInt(k, v); return this; }
                @Override public Editor putLong(String k, long v) { e.putLong(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { e.putFloat(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { e.putBoolean(k, v); return this; }
                @Override public Editor remove(String k) { mark(k); written.add(k); e.remove(k); return this; }
                @Override public Editor clear() { secretTouched = true; e.clear(); return this; }
                @Override public boolean commit() {
                    boolean ok;
                    try { ok = e.commit(); } catch (Exception ex) { MicDoctor.log("Secure storage: a save failed"); ok = false; }
                    if (secretTouched) KeyVault.changed(app);
                    if (ok && !written.isEmpty()) KeyInventory.onSecureWrite(app, written);
                    return ok;
                }
                @Override public void apply() {
                    try { e.apply(); } catch (Exception ex) { MicDoctor.log("Secure storage: a save failed"); }
                    if (secretTouched) KeyVault.changed(app);
                    if (!written.isEmpty()) KeyInventory.onSecureWrite(app, written);
                }
                private void mark(String k) { if (k != null && !k.startsWith(KeyVault.INTERNAL)) secretTouched = true; }
            };
        }
    }
}
