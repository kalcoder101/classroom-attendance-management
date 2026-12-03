package com.kal.classattendance;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.kal.classattendance.data.AttendanceDao;
import com.kal.classattendance.data.AttendanceDao.StudentRosterStat;
import com.kal.classattendance.data.StudentDao;
import com.kal.classattendance.model.Student;
import com.kal.classattendance.util.AttendanceNotifier;
import com.kal.classattendance.util.Dates;
import com.kal.classattendance.util.Logout;

import java.util.Calendar;
import android.widget.PopupMenu;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

public class TakeAttendanceActivity extends AppCompatActivity {

    private StudentDao studentDao;
    private AttendanceDao attendanceDao;
    private LayoutInflater inflater;

    private long classId;
    private long teacherId;
    private String classLabel;

    public static final String EXTRA_SESSION_DATE = "session_date";

    /** Sent after a successful save so listening screens can refresh their data. */
    public static final String ACTION_ATTENDANCE_SAVED =
            "com.kal.classattendance.action.ATTENDANCE_SAVED";

    private static final int REQUEST_NOTIFICATIONS = 101;

    // The date this session belongs to; changing it reloads saved marks
    private Calendar sessionDate = Calendar.getInstance();

    // student _id -> "P" / "A" / "L", kept in sync with the radio buttons
    private final Map<Long, String> statuses = new HashMap<>();
    // Keep track of what is currently saved in the DB for the current date
    private final Map<Long, String> savedStatuses = new HashMap<>();
    private List<Student> students;

    private LinearLayout listStudents;
    private TextView emptyView;
    private TextView chipPresent;
    private TextView chipAbsent;
    private TextView chipLate;
    private MaterialButton btnDate;
    private MaterialButton btnSave;
    private boolean showStudentId = true;
    private boolean sortByName = true;
    // The roster is loaded in onCreate; later resumes only refresh it
    private boolean firstResume = true;

    // User preferences from Settings (status defaults / save confirmation)
    private String defaultStatus = AttendanceDao.STATUS_PRESENT;
    private boolean confirmBeforeSave = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.attendance);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        studentDao = new StudentDao(this);
        attendanceDao = new AttendanceDao(this);
        inflater = LayoutInflater.from(this);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        defaultStatus = prefs.getString("pref_default_status", AttendanceDao.STATUS_PRESENT);
        if (!AttendanceDao.STATUS_PRESENT.equals(defaultStatus)
                && !AttendanceDao.STATUS_ABSENT.equals(defaultStatus)
                && !AttendanceDao.STATUS_LATE.equals(defaultStatus)) {
            defaultStatus = AttendanceDao.STATUS_PRESENT;
        }
        confirmBeforeSave = prefs.getBoolean("pref_confirm_save", true);
        ClassAttendanceApp.applyMinAttendanceThreshold(prefs);

        classId = getIntent().getLongExtra(ClassListActivity.EXTRA_CLASS_ID, -1);
        teacherId = getIntent().getLongExtra(LoginActivity.EXTRA_TEACHER_ID, -1);
        classLabel = getIntent().getStringExtra(ClassListActivity.EXTRA_CLASS_NAME);
        if (classLabel == null || classLabel.isEmpty()) {
            classLabel = getString(R.string.take_attendance);
        }

        String initialDateStr = getIntent().getStringExtra(EXTRA_SESSION_DATE);
        if (initialDateStr != null && !initialDateStr.isEmpty()) {
            java.util.Date parsed = Dates.parseDbKey(initialDateStr);
            if (parsed != null) {
                sessionDate.setTime(parsed);
            }
        }

        TextView tvClassName = findViewById(R.id.tvClassName);
        tvClassName.setText(classLabel);

        listStudents = findViewById(R.id.listStudents);
        emptyView = findViewById(R.id.tvEmptyStudents);
        chipPresent = findViewById(R.id.tvChipPresent);
        chipAbsent = findViewById(R.id.tvChipAbsent);
        chipLate = findViewById(R.id.tvChipLate);
        btnDate = findViewById(R.id.btnDate);
        btnSave = findViewById(R.id.btnSaveAttendance);

        // The toolbar declares its own menu in XML (app:menu), so item clicks
        // arrive through this listener, handling Options Menu actions
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.menu_logout) {
                Logout.go(this);
                return true;
            } else if (id == R.id.menu_mark_all_present) {
                markAllPresent();
                Toast.makeText(this, R.string.marked_all_present, Toast.LENGTH_SHORT).show();
                return true;
            } else if (id == R.id.menu_mark_all_absent) {
                markAllStatus(AttendanceDao.STATUS_ABSENT);
                Toast.makeText(this, R.string.marked_all_absent, Toast.LENGTH_SHORT).show();
                return true;
            } else if (id == R.id.menu_sort_name) {
                item.setChecked(true);
                sortByName = true;
                sortAndRenderStudents();
                return true;
            } else if (id == R.id.menu_sort_id) {
                item.setChecked(true);
                sortByName = false;
                sortAndRenderStudents();
                return true;
            } else if (id == R.id.menu_show_id) {
                showStudentId = !item.isChecked();
                item.setChecked(showStudentId);
                sortAndRenderStudents();
                return true;
            }
            return false;
        });

        // Back arrow returns to the previous screen, warning about unsaved marks
        toolbar.setNavigationOnClickListener(v -> confirmDiscardThen(this::finish));

        // Date button opens a date picker; picking a date reloads that day's marks
        btnDate.setOnClickListener(v -> openDatePicker());

        // Everyone present in one tap
        findViewById(R.id.btnMarkAllPresent).setOnClickListener(v -> markAllPresent());

        // Save creates/updates the session for this class + date
        btnSave.setOnClickListener(v -> saveAttendance());

        refreshDateLabel();

        // Load the roster once, when the screen opens. onResume must not reload
        // from scratch, so a phone call or an app switch keeps every mark.
        loadStudents(false);

        // The saved-session notification needs POST_NOTIFICATIONS on API 33+
        requestNotificationPermissionIfNeeded();

        // System back should also ask before throwing unsaved marks away
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                confirmDiscardThen(TakeAttendanceActivity.this::finish);
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong("session_date", sessionDate.getTimeInMillis());
        outState.putSerializable("statuses", (java.io.Serializable) statuses);
        outState.putSerializable("saved_statuses", (java.io.Serializable) savedStatuses);
        outState.putBoolean("show_id", showStudentId);
        outState.putBoolean("sort_name", sortByName);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);

        long restoredDate = savedInstanceState.getLong("session_date", 0L);
        if (restoredDate > 0L) {
            sessionDate.setTimeInMillis(restoredDate);
        }

        Map<Long, String> restoredStatuses =
                (Map<Long, String>) savedInstanceState.getSerializable("statuses");
        if (restoredStatuses != null) {
            statuses.clear();
            statuses.putAll(restoredStatuses);
        }

        Map<Long, String> restoredSaved =
                (Map<Long, String>) savedInstanceState.getSerializable("saved_statuses");
        if (restoredSaved != null) {
            savedStatuses.clear();
            savedStatuses.putAll(restoredSaved);
        }

        showStudentId = savedInstanceState.getBoolean("show_id", showStudentId);
        sortByName = savedInstanceState.getBoolean("sort_name", sortByName);
        refreshDateLabel();

        // Rebuild the rows so the restored marks replace the ones read from the DB
        sortAndRenderStudents();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back to this screen: pick up roster changes (students added or
        // removed elsewhere) but keep the marks already on screen.
        if (firstResume) {
            firstResume = false;
        } else {
            loadStudents(true);
        }
    }

    private void openDatePicker() {
        // MaterialDatePicker measures dates in UTC, so build the selection
        // from the session date read through the UTC timezone
        Calendar utcSelection = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utcSelection.clear();
        utcSelection.set(sessionDate.get(Calendar.YEAR),
                sessionDate.get(Calendar.MONTH),
                sessionDate.get(Calendar.DAY_OF_MONTH));

        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.select_date)
                .setTheme(R.style.ThemeOverlay_App_DatePicker)
                .setSelection(utcSelection.getTimeInMillis())
                .setCalendarConstraints(buildConstraints())
                .build();

        picker.addOnPositiveButtonClickListener(selection -> {
            // Read the picked date back in UTC to avoid off-by-one days
            Calendar picked = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            picked.setTimeInMillis((Long) selection);

            Calendar newDate = (Calendar) sessionDate.clone();
            newDate.set(picked.get(Calendar.YEAR),
                    picked.get(Calendar.MONTH),
                    picked.get(Calendar.DAY_OF_MONTH));

            if (isSameDay(newDate, sessionDate)) {
                return; // same day, nothing to reload
            }

            // Switching days starts from that day's saved marks, so any unsaved
            // marks on the current date would be lost
            confirmDiscardThen(
                    getString(R.string.unsaved_marks_switch,
                            Dates.display(sessionDate.getTime()),
                            Dates.display(newDate.getTime())),
                    () -> {
                        sessionDate.setTimeInMillis(newDate.getTimeInMillis());
                        refreshDateLabel();
                        loadStudents(false); // marks may differ on another day
                    });
        });

        picker.show(getSupportFragmentManager(), "date_picker");
    }

    /** Only today and earlier can be picked — attendance cannot be taken for the future. */
    private CalendarConstraints buildConstraints() {
        return new CalendarConstraints.Builder()
                .setValidator(DateValidatorPointBackward.now())
                .build();
    }

    private void refreshDateLabel() {
        boolean isToday = isSameDay(Calendar.getInstance(), sessionDate);

        if (isToday) {
            btnDate.setText(getString(R.string.today) + ", " + Dates.display(sessionDate.getTime()));
        } else {
            btnDate.setText(Dates.display(sessionDate.getTime()));
        }
    }

    private static boolean isSameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /**
     * Loads the class roster and the marks saved for the current date.
     * When {@code keepUnsavedMarks} is true, marks already on screen win over
     * the database, so refreshing the roster cannot wipe the teacher's work.
     */
    private void loadStudents(boolean keepUnsavedMarks) {
        Map<Long, String> previousMarks = new HashMap<>(statuses);
        students = studentDao.listForClass(classId);

        String dateKey = Dates.dbKey(sessionDate.getTime());
        savedStatuses.clear();
        long sessionId = attendanceDao.findSessionId(classId, dateKey);
        if (sessionId != -1) {
            savedStatuses.putAll(attendanceDao.loadRecords(sessionId));
        }

        statuses.clear();
        for (Student student : students) {
            String status;
            if (keepUnsavedMarks && previousMarks.containsKey(student.getId())) {
                status = previousMarks.get(student.getId());
            } else if (savedStatuses.containsKey(student.getId())) {
                status = savedStatuses.get(student.getId());
            } else {
                // Unmarked students use the default status chosen in Settings
                status = defaultStatus;
            }
            statuses.put(student.getId(), status);
        }

        sortAndRenderStudents();
    }

    /** true when a mark on screen differs from what is stored for this date. */
    private boolean hasUnsavedMarks() {
        if (students == null || students.isEmpty()) return false;
        for (Student student : students) {
            String saved = savedStatuses.get(student.getId());
            if (saved == null) saved = defaultStatus;
            String current = statuses.get(student.getId());
            if (!saved.equals(current)) return true;
        }
        return false;
    }

    /** Runs the action immediately, or asks first when marks are unsaved. */
    private void confirmDiscardThen(Runnable action) {
        confirmDiscardThen(getString(R.string.unsaved_marks_leave), action);
    }

    /** Runs the action immediately, or asks first with the given message. */
    private void confirmDiscardThen(String message, Runnable action) {
        if (!hasUnsavedMarks()) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.unsaved_marks_title)
                .setMessage(message)
                .setPositiveButton(R.string.action_discard, (dialog, which) -> action.run())
                .setNegativeButton(R.string.keep_marking, null)
                .show();
    }

    private void sortAndRenderStudents() {
        if (students == null) return;

        if (sortByName) {
            Collections.sort(students, (a, b) -> a.getFullName().compareToIgnoreCase(b.getFullName()));
        } else {
            Collections.sort(students, (a, b) -> a.getStudentCode().compareToIgnoreCase(b.getStudentCode()));
        }

        listStudents.removeAllViews();
        for (Student student : students) {
            String status = statuses.get(student.getId());
            if (status == null) status = AttendanceDao.STATUS_PRESENT;
            listStudents.addView(buildStudentRow(student, status));
        }

        boolean empty = students.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        findViewById(R.id.cardStudents).setVisibility(empty ? View.GONE : View.VISIBLE);
        btnSave.setEnabled(!empty);
        updateChips();
    }

    private View buildStudentRow(Student student, String status) {
        View row = inflater.inflate(R.layout.item_attendance_row, listStudents, false);

        TextView tvName = row.findViewById(R.id.tvStudentName);
        TextView tvId = row.findViewById(R.id.tvStudentId);
        RadioGroup rgStatus = row.findViewById(R.id.rgStatus);
        RadioButton rbPresent = row.findViewById(R.id.rbPresent);
        RadioButton rbAbsent = row.findViewById(R.id.rbAbsent);
        RadioButton rbLate = row.findViewById(R.id.rbLate);
        ImageView btnPopup = row.findViewById(R.id.btnStudentPopup);

        tvName.setText(student.getFullName());
        tvId.setText(student.getStudentCode());
        tvId.setVisibility(showStudentId ? View.VISIBLE : View.GONE);

        // Apply the current status without triggering the change listener yet
        if (AttendanceDao.STATUS_ABSENT.equals(status)) {
            rbAbsent.setChecked(true);
        } else if (AttendanceDao.STATUS_LATE.equals(status)) {
            rbLate.setChecked(true);
        } else {
            rbPresent.setChecked(true);
        }

        // Keep the map and the summary chips in sync as marks change
        rgStatus.setOnCheckedChangeListener((group, checkedId) -> {
            String newStatus;
            if (checkedId == R.id.rbAbsent) {
                newStatus = AttendanceDao.STATUS_ABSENT;
            } else if (checkedId == R.id.rbLate) {
                newStatus = AttendanceDao.STATUS_LATE;
            } else {
                newStatus = AttendanceDao.STATUS_PRESENT;
            }
            statuses.put(student.getId(), newStatus);
            updateChips();
        });

        // Popup Menu anchored to the 3-dot overflow button on this student row
        btnPopup.setOnClickListener(v -> showStudentPopupMenu(v, student, rbPresent, rbAbsent, rbLate));

        return row;
    }

    /**
     * Demonstrates PopupMenu: Shows a contextual dropdown anchored directly
     * to the student's 3-dot icon button.
     */
    private void showStudentPopupMenu(View anchor, Student student,
                                      RadioButton rbPresent, RadioButton rbAbsent, RadioButton rbLate) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.menu_student_popup, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_mark_present) {
                rbPresent.setChecked(true);
                return true;
            } else if (id == R.id.action_mark_absent) {
                rbAbsent.setChecked(true);
                return true;
            } else if (id == R.id.action_mark_late) {
                rbLate.setChecked(true);
                return true;
            } else if (id == R.id.action_student_details) {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.student_info)
                        .setMessage(getString(R.string.student_info_format,
                                student.getFullName(), student.getStudentCode(), classLabel,
                                statusLabel(statuses.get(student.getId()))))
                        .setPositiveButton(R.string.action_ok, null)
                        .show();
                return true;
            }
            return false;
        });
        popup.show();
    }

    /** "P" / "A" / "L" as the words teachers see in the summary chips. */
    private String statusLabel(String status) {
        if (AttendanceDao.STATUS_ABSENT.equals(status)) {
            return getString(R.string.status_absent);
        }
        if (AttendanceDao.STATUS_LATE.equals(status)) {
            return getString(R.string.status_late);
        }
        return getString(R.string.status_present);
    }

    /** Sets every student to a specified status and refreshes the rows + chips. */
    private void markAllStatus(String targetStatus) {
        if (students == null) return;
        for (Student student : students) {
            statuses.put(student.getId(), targetStatus);
        }
        sortAndRenderStudents();
    }

    /** Sets every student to Present and refreshes the rows + chips. */
    private void markAllPresent() {
        markAllStatus(AttendanceDao.STATUS_PRESENT);
    }

    /** POST_NOTIFICATIONS is a runtime permission; ask once when the screen opens. */
    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }

    /** Present / Absent / Late totals for the marks currently on screen. */
    private int[] statusCounts() {
        int present = 0;
        int absent = 0;
        int late = 0;
        for (String status : statuses.values()) {
            switch (status) {
                case AttendanceDao.STATUS_ABSENT:
                    absent++;
                    break;
                case AttendanceDao.STATUS_LATE:
                    late++;
                    break;
                default:
                    present++;
                    break;
            }
        }
        return new int[]{present, absent, late};
    }

    /** Present / Absent / Late counters under the class name. */
    private void updateChips() {
        int[] counts = statusCounts();
        chipPresent.setText(getString(R.string.chip_present_count, counts[0]));
        chipAbsent.setText(getString(R.string.chip_absent_count, counts[1]));
        chipLate.setText(getString(R.string.chip_late_count, counts[2]));
    }

    /** Saves the session and every mark, then returns to the previous screen. */
    /** Asks for confirmation (when enabled in Settings), then saves the marks. */
    private void saveAttendance() {
        if (!confirmBeforeSave) {
            performSave();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.confirm_save_title)
                .setMessage(getString(R.string.confirm_save_message, classLabel))
                .setPositiveButton(android.R.string.ok, (dialog, which) -> performSave())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void performSave() {
        if (students == null || students.isEmpty()) {
            Toast.makeText(this, R.string.no_students_in_class, Toast.LENGTH_SHORT).show();
            return;
        }

        String dateKey = Dates.dbKey(sessionDate.getTime());
        long sessionId = attendanceDao.getOrCreateSession(classId, dateKey);
        if (sessionId == -1) {
            // The session row could not be created (e.g. a race on the
            // UNIQUE(class, date) constraint), so there is nothing to save into.
            Toast.makeText(this, "Could not save attendance, try again",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        boolean saved = attendanceDao.saveRecords(sessionId, statuses);

        if (saved) {
            int[] counts = statusCounts();

            // Summary notification; tapping it opens the class's report
            AttendanceNotifier.notifySaved(this, teacherId, classId, classLabel,
                    counts[0], counts[1], counts[2]);

            // Alert when this save left any student below the at-risk threshold
            notifyAtRiskStudents();

            // Tell screens that may be open behind this one that data changed
            sendBroadcast(new Intent(ACTION_ATTENDANCE_SAVED).setPackage(getPackageName()));

            Toast.makeText(this,
                    getResources().getQuantityString(R.plurals.attendance_saved_students,
                            students.size(), students.size()),
                    Toast.LENGTH_SHORT).show();
            finish();
        } else {
            Toast.makeText(this, R.string.save_failed_attendance, Toast.LENGTH_SHORT).show();
        }
    }

    /** Posts a low-attendance alert if any student in this class is below the at-risk threshold. */
    private void notifyAtRiskStudents() {
        List<StudentRosterStat> roster = attendanceDao.getStudentRosterStats(teacherId, classId);
        int atRisk = 0;
        for (StudentRosterStat stat : roster) {
            if (stat.isAtRisk()) {
                atRisk++;
            }
        }
        String label = classLabel != null ? classLabel : "";
        AttendanceNotifier.notifyAtRisk(this, teacherId, classId, label, atRisk);
    }
}
