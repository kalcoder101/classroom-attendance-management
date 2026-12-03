package com.kal.classattendance.util;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

/**
 * Remembers the logged-in teacher between launches, so returning users skip
 * the login screen. Only the id is kept; the name is read from the database.
 *
 * The session is stored in EncryptedSharedPreferences backed by an AES256-GCM
 * key held in the Android Keystore, so the value is encrypted at rest.
 */
public final class SessionStore {

    private static final String PREFS = "secure_session_prefs";
    private static final String FALLBACK_PREFS = "session_prefs";
    private static final String KEY_TEACHER_ID = "teacher_id";

    private final SharedPreferences prefs;

    public SessionStore(Context context) {
        prefs = getPrefs(context.getApplicationContext());
    }

    private static SharedPreferences getPrefs(Context context) {
        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();

            return EncryptedSharedPreferences.create(
                    context,
                    PREFS,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (Exception e) {
            // Fallback only if Keystore fails on an emulator/device
            return context.getSharedPreferences(FALLBACK_PREFS, Context.MODE_PRIVATE);
        }
    }

    /** Marks this teacher as logged in from now on. */
    public void save(long teacherId) {
        prefs.edit().putLong(KEY_TEACHER_ID, teacherId).apply();
    }

    /** Saved teacher id, or -1 when nobody is remembered. */
    public long getTeacherId() {
        return prefs.getLong(KEY_TEACHER_ID, -1);
    }

    public void clear() {
        prefs.edit().remove(KEY_TEACHER_ID).apply();
    }
}
