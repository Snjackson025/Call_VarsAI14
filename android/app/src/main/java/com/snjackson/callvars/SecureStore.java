package com.snjackson.callvars;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

/** Secrets for the new features (SSH passwords and keys, the Replicate token), encrypted with the Android Keystore. */
final class SecureStore {
    private static SharedPreferences prefs;

    private SecureStore() {}

    static synchronized SharedPreferences get(Context c) {
        if (prefs != null) return prefs;
        try {
            MasterKey key = new MasterKey.Builder(c.getApplicationContext())
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            prefs = EncryptedSharedPreferences.create(c.getApplicationContext(), "callvars_secure", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (Exception e) {
            // A broken keystore (rare, after a device restore) must not crash the app: start a fresh encrypted file.
            c.getApplicationContext().deleteSharedPreferences("callvars_secure");
            try {
                MasterKey key = new MasterKey.Builder(c.getApplicationContext())
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
                prefs = EncryptedSharedPreferences.create(c.getApplicationContext(), "callvars_secure", key,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
            } catch (Exception again) {
                throw new RuntimeException("Secure storage is unavailable on this phone", again);
            }
        }
        return prefs;
    }

    static String replicateToken(Context c) { return get(c).getString("replicate_token", "").trim(); }
}
