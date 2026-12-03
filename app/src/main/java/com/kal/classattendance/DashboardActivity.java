package com.kal.classattendance;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.kal.classattendance.data.AttendanceDao;
import com.kal.classattendance.data.AttendanceDao.AttendanceOverviewStats;
import com.kal.classattendance.data.AttendanceDao.SessionSummary;
import com.kal.classattendance.data.ClassDao;
import com.kal.classattendance.data.StudentDao;
import com.kal.classattendance.data.TeacherDao;
import com.kal.classattendance.model.Teacher;
import com.kal.classattendance.util.AttendanceNotifier;
import com.kal.classattendance.util.Dates;
import com.kal.classattendance.util.Logout;
import com.kal.classattendance.util.NotificationPrefs;
import com.kal.classattendance.util.ReminderScheduler;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class DashboardActivity extends AppCompatActivity {

    private long teacherId;
    private String teacherName;

    private ClassDao classDao;
    private StudentDao studentDao;
    private AttendanceDao attendanceDao;

    private TextView tvTodayDate;
    private TextView tvGreetingSalutation;
    private TextView tvTeacherName;
    private TextView tvManageClassesCount;
    private TextView tvManageStudentsCount;
    private TextView tvReportsHint;

    private TextView tvLastClass;
    private TextView tvLastRate;
    private TextView tvLastDate;
    private TextView tvLastChipPresent;
    private TextView tvLastChipAbsent;
    private TextView tvLastChipLate;
    private TextView activeBlockedHint;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (activeBlockedHint != null) {
                    activeBlockedHint.setVisibility(
                            AttendanceNotifier.canPost(this) ? View.GONE : View.VISIBLE);
                }
            });

    /** Refreshes the dashboard as soon as attendance is saved anywhere in the app. */
    private final BroadcastReceiver attendanceSavedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshDashboardData();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.dashboard);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        teacherId = getIntent().getLongExtra(LoginActivity.EXTRA_TEACHER_ID, -1);
        teacherName = getIntent().getStringExtra(LoginActivity.EXTRA_TEACHER_NAME);

        classDao = new ClassDao(this);
        studentDao = new StudentDao(this);
        attendanceDao = new AttendanceDao(this);

        // Fallback: If teacherName was not passed in intent, query from DB
        if (teacherName == null || teacherName.isEmpty()) {
            Teacher teacher = new TeacherDao(this).getById(teacherId);
            if (teacher != null) teacherName = teacher.getFullName();
        }

        tvTodayDate = findViewById(R.id.tvTodayDate);
        tvGreetingSalutation = findViewById(R.id.tvGreetingSalutation);
        tvTeacherName = findViewById(R.id.tvTeacherName);
        tvManageClassesCount = findViewById(R.id.tvManageClassesCount);
        tvManageStudentsCount = findViewById(R.id.tvManageStudentsCount);
        tvReportsHint = findViewById(R.id.tvReportsHint);

        tvLastClass = findViewById(R.id.tvLastClass);
        tvLastRate = findViewById(R.id.tvLastRate);
        tvLastDate = findViewById(R.id.tvLastDate);
        tvLastChipPresent = findViewById(R.id.tvLastChipPresent);
        tvLastChipAbsent = findViewById(R.id.tvLastChipAbsent);
        tvLastChipLate = findViewById(R.id.tvLastChipLate);

        // Registered for the activity's whole life: the dashboard usually sits
        // in the back stack while attendance is taken, so it is already current
        // when the teacher comes back to it.
        ContextCompat.registerReceiver(this, attendanceSavedReceiver,
                new IntentFilter(TakeAttendanceActivity.ACTION_ATTENDANCE_SAVED),
                ContextCompat.RECEIVER_NOT_EXPORTED);

        setupTopGreetings();

        // 1. Manage Classes
        findViewById(R.id.cardManageClasses).setOnClickListener(v -> {
            Intent intent = new Intent(DashboardActivity.this, ClassListActivity.class);
            intent.putExtra(LoginActivity.EXTRA_TEACHER_ID, teacherId);
            startActivity(intent);
        });

        // 2. Manage Students
        findViewById(R.id.cardManageStudents).setOnClickListener(v -> {
            Intent intent = new Intent(DashboardActivity.this, ManageStudentsActivity.class);
            intent.putExtra(LoginActivity.EXTRA_TEACHER_ID, teacherId);
            startActivity(intent);
        });

        // 3. Take Attendance
        findViewById(R.id.cardTakeAttendance).setOnClickListener(v -> {
            Intent intent = new Intent(DashboardActivity.this, ClassListActivity.class);
            intent.putExtra(LoginActivity.EXTRA_TEACHER_ID, teacherId);
            intent.putExtra(ClassListActivity.EXTRA_MODE, ClassListActivity.MODE_ATTENDANCE);
            startActivity(intent);
        });

        // 4. Reports & Analytics
        findViewById(R.id.cardReports).setOnClickListener(v -> {
            Intent intent = new Intent(DashboardActivity.this, ReportsActivity.class);
            intent.putExtra(ReportsActivity.EXTRA_TEACHER_ID, teacherId);
            startActivity(intent);
        });

        // Logout
        findViewById(R.id.btnLogout).setOnClickListener(v -> Logout.go(this));

        // Notification settings (reminder time / on-off)
        findViewById(R.id.btnOverflow).setOnClickListener(this::showOverflowMenu);

        // App settings (dark theme, attendance defaults, DB backup, policy)
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // Keep the recurring reminder + weekly digest scheduled for this teacher
        if (teacherId != -1) {
            ReminderScheduler.scheduleAll(this);
            requestNotificationPermissionIfNeeded(false);
        }
    }

    private void requestNotificationPermissionIfNeeded(boolean forceAsk) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationPrefs prefs = new NotificationPrefs(this);
        if (!forceAsk && (!prefs.isReminderEnabled() && !prefs.isDigestEnabled()
                || prefs.hasRequestedPermission())) {
            return;
        }
        prefs.setPermissionRequested();
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    /** Small overflow menu in the app bar; currently only notification settings. */
    private void showOverflowMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, R.string.notification_settings);
        popup.setOnMenuItemClickListener(item -> {
            showNotificationSettingsDialog();
            return true;
        });
        popup.show();
    }

    /** Lets the teacher turn the daily reminder on/off and pick its time. */
    private void showNotificationSettingsDialog() {
        NotificationPrefs prefs = new NotificationPrefs(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_notification_settings, null);

        SwitchCompat toggle = view.findViewById(R.id.swReminderEnabled);
        TextView tvTime = view.findViewById(R.id.tvReminderTime);
        MaterialButton btnChangeTime = view.findViewById(R.id.btnChangeTime);
        TextView tvBlockedHint = view.findViewById(R.id.tvBlockedHint);

        toggle.setChecked(prefs.isReminderEnabled());
        updateReminderTimeLabel(tvTime, prefs);
        updateReminderControls(prefs, tvTime, btnChangeTime);

        activeBlockedHint = tvBlockedHint;
        if (!AttendanceNotifier.canPost(this)) {
            tvBlockedHint.setVisibility(View.VISIBLE);
            requestNotificationPermissionIfNeeded(false);
        }

        toggle.setOnCheckedChangeListener((button, checked) -> {
            prefs.setReminderEnabled(checked);
            updateReminderControls(prefs, tvTime, btnChangeTime);
            if (checked) {
                ReminderScheduler.scheduleDailyReminder(this,
                        prefs.reminderHour(), prefs.reminderMinute());
                requestNotificationPermissionIfNeeded(true);
            } else {
                ReminderScheduler.cancelReminder(this);
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(view)
                .setPositiveButton(R.string.btn_done, null)
                .create();
        dialog.setOnDismissListener(d -> activeBlockedHint = null);
        dialog.show();

        btnChangeTime.setOnClickListener(v -> {
            // A plain TimePickerDialog works with any theme and needs no fragment
            new TimePickerDialog(this, (picker, hour, minute) -> {
                prefs.setReminderTime(hour, minute);
                updateReminderTimeLabel(tvTime, prefs);
                if (prefs.isReminderEnabled()) {
                    ReminderScheduler.scheduleDailyReminder(this,
                            prefs.reminderHour(), prefs.reminderMinute());
                }
            }, prefs.reminderHour(), prefs.reminderMinute(),
                    DateFormat.is24HourFormat(this)).show();
        });
    }

    private void updateReminderTimeLabel(TextView view, NotificationPrefs prefs) {
        java.util.Calendar time = java.util.Calendar.getInstance();
        time.set(java.util.Calendar.HOUR_OF_DAY, prefs.reminderHour());
        time.set(java.util.Calendar.MINUTE, prefs.reminderMinute());
        String formatted = DateFormat.getTimeFormat(this).format(time.getTime());
        view.setText(getString(R.string.reminder_time_label, formatted));
    }

    private void updateReminderControls(NotificationPrefs prefs,
                                        TextView tvTime, MaterialButton btnChangeTime) {
        boolean enabled = prefs.isReminderEnabled();
        tvTime.setAlpha(enabled ? 1f : 0.5f);
        btnChangeTime.setEnabled(enabled);
        btnChangeTime.setAlpha(enabled ? 1f : 0.5f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshDashboardData();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(attendanceSavedReceiver);
        } catch (IllegalArgumentException ignored) {
            // Already unregistered
        }
        super.onDestroy();
    }

    private void setupTopGreetings() {
        // Formatted Today Date: e.g. "TODAY · 12 NOV 2026"
        SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMM", Locale.US);
        tvTodayDate.setText(dateFmt.format(new Date()).toUpperCase(Locale.US));

        // Time-aware greeting
        Calendar calendar = Calendar.getInstance();
        int hour = calendar.get(Calendar.HOUR_OF_DAY);

        String salutation;
        if (hour < 12) {
            salutation = getString(R.string.good_morning) + ",";
        } else if (hour < 17) {
            salutation = getString(R.string.good_afternoon) + ",";
        } else {
            salutation = getString(R.string.good_evening) + ",";
        }

        tvGreetingSalutation.setText(salutation);
        tvTeacherName.setText(teacherName != null && !teacherName.isEmpty()
                ? teacherName : getString(R.string.teacher_fallback));
    }

    private void refreshDashboardData() {
        // Dynamic Class count
        int classCount = classDao.countForTeacher(teacherId);
        tvManageClassesCount.setText(getResources().getQuantityString(
                R.plurals.dashboard_classes_count, classCount, classCount));

        // Dynamic Student count across all classes
        int studentCount = studentDao.countForTeacher(teacherId);
        tvManageStudentsCount.setText(getResources().getQuantityString(
                R.plurals.dashboard_students_count, studentCount, studentCount));

        // Dynamic Sessions count for Reports hint
        AttendanceOverviewStats stats = attendanceDao.getOverviewStats(teacherId, -1);
        if (stats.totalSessions > 0) {
            tvReportsHint.setText(getResources().getQuantityString(
                    R.plurals.sessions_recorded, stats.totalSessions, stats.totalSessions));
        } else {
            tvReportsHint.setText(R.string.reports_hint);
        }

        updateLastAttendanceCard();
    }

    private void updateLastAttendanceCard() {
        SessionSummary last = attendanceDao.getLatestSessionForTeacher(teacherId);

        if (last != null) {
            tvLastClass.setText(last.getClassLabel());

            // Attendance Rate pill
            tvLastRate.setVisibility(View.VISIBLE);
            tvLastRate.setText(Math.round(last.getAttendanceRate()) + "% attendance");

            // Formatted date
            String formattedDate = last.getSessionDate();
            Date d = Dates.parseDbKey(last.getSessionDate());
            if (d != null) {
                formattedDate = Dates.display(d);
            }

            tvLastDate.setText(formattedDate);

            // Mini chips
            tvLastChipPresent.setVisibility(View.VISIBLE);
            tvLastChipPresent.setText("P " + last.getPresentCount());

            tvLastChipAbsent.setVisibility(View.VISIBLE);
            tvLastChipAbsent.setText("A " + last.getAbsentCount());

            tvLastChipLate.setVisibility(View.VISIBLE);
            tvLastChipLate.setText("L " + last.getLateCount());

            // Tap to view/edit this session
            findViewById(R.id.cardLastAttendance).setOnClickListener(v -> {
                Intent intent = new Intent(DashboardActivity.this, TakeAttendanceActivity.class);
                intent.putExtra(ClassListActivity.EXTRA_CLASS_ID, last.getClassId());
                intent.putExtra(ClassListActivity.EXTRA_CLASS_NAME, last.getClassLabel());
                intent.putExtra(TakeAttendanceActivity.EXTRA_SESSION_DATE, last.getSessionDate());
                intent.putExtra(LoginActivity.EXTRA_TEACHER_ID, teacherId);
                startActivity(intent);
            });
        } else {
            tvLastClass.setText(R.string.take_attendance);
            tvLastRate.setVisibility(View.GONE);
            tvLastDate.setText(R.string.no_sessions_yet_hint);
            tvLastChipPresent.setVisibility(View.GONE);
            tvLastChipAbsent.setVisibility(View.GONE);
            tvLastChipLate.setVisibility(View.GONE);

            // Tap opens class list in attendance mode
            findViewById(R.id.cardLastAttendance).setOnClickListener(v -> {
                Intent intent = new Intent(DashboardActivity.this, ClassListActivity.class);
                intent.putExtra(LoginActivity.EXTRA_TEACHER_ID, teacherId);
                intent.putExtra(ClassListActivity.EXTRA_MODE, ClassListActivity.MODE_ATTENDANCE);
                startActivity(intent);
            });
        }
    }
}
