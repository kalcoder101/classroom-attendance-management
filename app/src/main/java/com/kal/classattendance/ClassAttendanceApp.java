package com.kal.classattendance;

import android.app.Application;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

/**
 * Applies the saved Dark Theme preference before any activity is created so
 * the choice survives app restarts. When the user has never touched the
 * switch we follow the system setting (the theme is DayNight).
 */
public class ClassAttendanceApp extends Application {

    public static final String KEY_DARK_MODE = "pref_dark_mode";
    public static final String KEY_MIN_ATTENDANCE_PCT = "pref_min_attendance_pct";

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        if (prefs.contains(KEY_DARK_MODE)) {
            boolean dark = prefs.getBoolean(KEY_DARK_MODE, false);
            AppCompatDelegate.setDefaultNightMode(
                    dark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        }
        applyMinAttendanceThreshold(prefs);
    }

    /** Pushes the configured at-risk threshold into AttendanceDao. */
    public static void applyMinAttendanceThreshold(SharedPreferences prefs) {
        String raw = prefs.getString(KEY_MIN_ATTENDANCE_PCT, "75");
        try {
            com.kal.classattendance.data.AttendanceDao.setAtRiskThreshold(Float.parseFloat(raw));
        } catch (NumberFormatException | NullPointerException ignored) {
            // Keep the default when the stored value is not a number
        }
    }
}
