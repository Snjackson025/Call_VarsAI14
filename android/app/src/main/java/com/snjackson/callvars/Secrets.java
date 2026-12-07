package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 4.4.3: the main AI keys, the GitHub token and the email app password live in the encrypted store (SecureStore:
 * EncryptedSharedPreferences, AES-256-GCM with an Android Keystore master key) instead of the plain settings file.
 * Values found in the plain file (an older version, a restored backup, an imported list) are moved over on the next read
 * and removed from the plain file.
 */
final class Secrets {
    static final String OPENAI_KEY = "key", GEMINI_KEY = "gemini_key", GITHUB_TOKEN = "github_token", MAIL_PASS = "mail_pass";
    static final String[] MOVED = {OPENAI_KEY, GEMINI_KEY, GITHUB_TOKEN, MAIL_PASS};

    /** The application context, set by CallVarsApp before any activity, service or worker runs. */
    static volatile Context app;

    private Secrets() {}

    static void init(Context c) { app = c.getApplicationContext(); migrate(app); }

    /** For code that only has the settings file: the encrypted value (or the plain one if the app context isn't set yet). */
    static String read(SharedPreferences plainPrefs, String k) {
        Context c = app;
        if (c != null) return get(c, k);
        String v = plainPrefs.getString(k, "");
        return v == null ? "" : v;
    }

    private static SharedPreferences plain(Context c) { return c.getSharedPreferences("callvars", Context.MODE_PRIVATE); }

    /** Moves any of the four secrets still in the plain settings into the encrypted store. Cheap when there's nothing to move. */
    static synchronized void migrate(Context c) {
        SharedPreferences p = plain(c);
        boolean any = false;
        for (String k : MOVED) if (p.contains(k)) { any = true; break; }
        if (!any) return;
        SharedPreferences s = SecureStore.get(c);
        SharedPreferences.Editor se = s.edit();
        SharedPreferences.Editor pe = p.edit();
        for (String k : MOVED) {
            if (!p.contains(k)) continue;
            String v = "";
            try { v = p.getString(k, ""); } catch (Exception ignored) { }
            if (v != null && !v.trim().isEmpty()) se.putString(k, v.trim());
            pe.remove(k);
        }
        if (se.commit()) pe.commit();
        MicDoctor.log("Moved the AI keys, GitHub token and email password to encrypted storage");
    }

    static String get(Context c, String k) {
        migrate(c);
        String v = SecureStore.get(c).getString(k, "");
        return v == null ? "" : v;
    }

    static void put(Context c, String k, String v) {
        migrate(c);
        SharedPreferences.Editor e = SecureStore.get(c).edit();
        if (v == null || v.trim().isEmpty()) e.remove(k); else e.putString(k, v.trim());
        e.apply();
    }
}
