package com.kal.classattendance;

import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.EditTextPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_settings);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        MaterialToolbar toolbar = findViewById(R.id.toolbarSettings);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        if (savedInstanceState == null) {
            getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.settings_container, new SettingsFragment())
                    .commit();
        }
    }

    public static class SettingsFragment extends PreferenceFragmentCompat {

        // Storage Access Framework (SAF) launcher for DB backup
        private final ActivityResultLauncher<Intent> backupDbLauncher =
                registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri destUri = result.getData().getData();
                        if (destUri != null) {
                            copyDatabaseToUri(destUri);
                        }
                    }
                });

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.root_preferences, rootKey);

            // 1. Dark Mode Toggle
            SwitchPreferenceCompat darkModePref = findPreference("pref_dark_mode");
            if (darkModePref != null) {
                // Before the user ever flips the switch we follow the system,
                // so show what is actually in effect instead of a hard false.
                if (!PreferenceManager.getDefaultSharedPreferences(requireContext())
                        .contains(ClassAttendanceApp.KEY_DARK_MODE)) {
                    int nightMode = requireContext().getResources().getConfiguration().uiMode
                            & Configuration.UI_MODE_NIGHT_MASK;
                    darkModePref.setChecked(nightMode == Configuration.UI_MODE_NIGHT_YES);
                }
                darkModePref.setOnPreferenceChangeListener((preference, newValue) -> {
                    boolean enabled = (Boolean) newValue;
                    AppCompatDelegate.setDefaultNightMode(
                            enabled ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO
                    );
                    return true;
                });
            }

            // 2. Numeric input for Minimum Attendance %
            EditTextPreference minPctPref = findPreference("pref_min_attendance_pct");
            if (minPctPref != null) {
                minPctPref.setOnBindEditTextListener(editText ->
                        editText.setInputType(InputType.TYPE_CLASS_NUMBER));
            }

            // 3. SAF Database Backup
            Preference backupPref = findPreference("pref_backup_db");
            if (backupPref != null) {
                backupPref.setOnPreferenceClickListener(p -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/octet-stream");
                    intent.putExtra(Intent.EXTRA_TITLE, "class_attendance_backup.db");
                    backupDbLauncher.launch(intent);
                    return true;
                });
            }

            // 4. Read Bundled Raw File (res/raw/attendance_policy.txt)
            Preference policyPref = findPreference("pref_view_policy");
            if (policyPref != null) {
                policyPref.setOnPreferenceClickListener(p -> {
                    String policyText = readRawTextFile(R.raw.attendance_policy);
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Attendance Policy")
                            .setMessage(policyText)
                            .setPositiveButton("Close", null)
                            .show();
                    return true;
                });
            }
        }

        private void copyDatabaseToUri(Uri destUri) {
            // Make sure "class_attendance.db" matches DATABASE_NAME in your DatabaseHelper.java
            File dbFile = requireContext().getDatabasePath("class_attendance.db");
            if (!dbFile.exists()) {
                Toast.makeText(getContext(), "Database file not found", Toast.LENGTH_SHORT).show();
                return;
            }
            try (InputStream in = new FileInputStream(dbFile);
                 OutputStream out = requireContext().getContentResolver().openOutputStream(destUri)) {
                if (out == null) return;
                byte[] buffer = new byte[4096];
                int len;
                while ((len = in.read(buffer)) > 0) {
                    out.write(buffer, 0, len);
                }
                Toast.makeText(getContext(), "Database backed up successfully", Toast.LENGTH_SHORT).show();
            } catch (IOException e) {
                Toast.makeText(getContext(), "Backup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }

        private String readRawTextFile(int resId) {
            StringBuilder sb = new StringBuilder();
            try (InputStream is = getResources().openRawResource(resId);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            } catch (IOException e) {
                return "Unable to load policy file.";
            }
            return sb.toString();
        }
    }
}
