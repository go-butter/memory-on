package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CalendarView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Calendar;
import java.util.List;

// 보호자가 보는 어르신 일정 달력임. 어르신 달력 layout(fragment_calendar)을 쓰지만 서버에서 받은 사본(GuardianCopy)만 보여 주고 어르신 폰 DB는 쓰지 않음.
// 날짜를 누르면 그날의 일정이 아래에 보이고, 위 오른쪽 "목록으로 보기"는 GuardianScheduleActivity로 감.
public class GuardianCalendarActivity extends AppCompatActivity {

    private static final String KEY_YEAR = "selected_year";
    private static final String KEY_MONTH = "selected_month";
    private static final String KEY_DAY = "selected_day";

    public static Intent newIntent(Context context, String linkId) {
        Intent intent = new Intent(context, GuardianCalendarActivity.class);
        intent.putExtra(GuardianElderActivity.EXTRA_LINK_ID, linkId);
        return intent;
    }

    private String linkId;
    private GuardianCopy copy;
    private int selectedYear;
    private int selectedMonth;
    private int selectedDay;

    private TextView selectedDayText;
    private LinearLayout scheduleList;
    private TextView emptyText;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        linkId = getIntent().getStringExtra(GuardianElderActivity.EXTRA_LINK_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_calendar);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        Calendar today = Calendar.getInstance();
        selectedYear = today.get(Calendar.YEAR);
        selectedMonth = today.get(Calendar.MONTH) + 1;
        selectedDay = today.get(Calendar.DAY_OF_MONTH);
        if (savedInstanceState != null) {
            selectedYear = savedInstanceState.getInt(KEY_YEAR, selectedYear);
            selectedMonth = savedInstanceState.getInt(KEY_MONTH, selectedMonth);
            selectedDay = savedInstanceState.getInt(KEY_DAY, selectedDay);
        }

        selectedDayText = findViewById(R.id.text_selected_day);
        scheduleList = findViewById(R.id.list_schedule);
        emptyText = findViewById(R.id.text_empty);
        progress = findViewById(R.id.progress);

        findViewById(R.id.layout_calendar_header).setVisibility(View.GONE);
        View content = findViewById(R.id.layout_calendar_content);
        content.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(),
                Math.round(24 * getResources().getDisplayMetrics().density));

        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_toggle_view).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(GuardianScheduleActivity.newIntent(GuardianCalendarActivity.this, linkId));
            }
        });
        findViewById(R.id.btn_add_schedule).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(
                    GuardianScheduleEditActivity.newIntentForDate(GuardianCalendarActivity.this, linkId, selectedYear, selectedMonth,
                            selectedDay));
            }
        });

        CalendarView calendarView = findViewById(R.id.calendar_view);
        calendarView.setDate(toMillis(selectedYear, selectedMonth, selectedDay), false, true);
        calendarView.setOnDateChangeListener(new CalendarView.OnDateChangeListener() {
            @Override
            public void onSelectedDayChange(CalendarView view, int year, int month, int dayOfMonth) {
                selectedYear = year;
                selectedMonth = month + 1;
                selectedDay = dayOfMonth;
                showSelectedDay();
            }
        });
        showSelectedDay();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        findViewById(R.id.btn_add_schedule).setEnabled(false);
        GuardianCopy.load(this, linkId, new GuardianCopy.Callback() {
            @Override
            public void onLoaded(GuardianCopy loaded) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                copy = loaded;
                findViewById(R.id.btn_add_schedule).setEnabled(true);
                showSelectedDay();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                AppSnackbar.show(findViewById(android.R.id.content), message,
                        R.string.guardian_retry, GuardianCalendarActivity.this::load);
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_YEAR, selectedYear);
        outState.putInt(KEY_MONTH, selectedMonth);
        outState.putInt(KEY_DAY, selectedDay);
    }

    private void showSelectedDay() {
        selectedDayText.setText(getString(R.string.calendar_selected_day, selectedMonth, selectedDay,
                GuardianScheduleRows.weekdayName(this, selectedYear, selectedMonth, selectedDay)));
        scheduleList.removeAllViews();
        if (copy == null) {
            emptyText.setVisibility(View.GONE);
            return;
        }
        List<GuardianCopy.Schedule> items = GuardianScheduleRows.onDay(copy.schedules, selectedYear,
                selectedMonth, selectedDay);
        emptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                inflater.inflate(R.layout.view_schedule_divider, scheduleList, true);
            }
            final GuardianCopy.Schedule schedule = items.get(i);
            scheduleList.addView(GuardianScheduleRows.inflateRow(this, scheduleList, copy, schedule,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            startActivity(GuardianScheduleEditActivity.newIntent(GuardianCalendarActivity.this, linkId, schedule.id));
                        }
                    }));
        }
    }

    private long toMillis(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        return calendar.getTimeInMillis();
    }
}
