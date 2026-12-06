package com.example.memory_on;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CalendarView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 캘린더 탭임. CalendarView로 날짜를 고르면 그날의 일정을 ScheduleRepository에서 읽어 목록으로 보임.
// DB는 background thread 하나에서만 읽고 씀.
public class CalendarFragment extends Fragment {

    private static final String KEY_YEAR = "selected_year";
    private static final String KEY_MONTH = "selected_month";
    private static final String KEY_DAY = "selected_day";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int requestId = 0;

    private int selectedYear;
    private int selectedMonth;
    private int selectedDay;

    private TextView selectedDayText;
    private LinearLayout scheduleList;
    private TextView emptyText;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Calendar today = Calendar.getInstance();
        selectedYear = today.get(Calendar.YEAR);
        selectedMonth = today.get(Calendar.MONTH) + 1;
        selectedDay = today.get(Calendar.DAY_OF_MONTH);
        if (savedInstanceState != null) {
            selectedYear = savedInstanceState.getInt(KEY_YEAR, selectedYear);
            selectedMonth = savedInstanceState.getInt(KEY_MONTH, selectedMonth);
            selectedDay = savedInstanceState.getInt(KEY_DAY, selectedDay);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                              @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_calendar, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        selectedDayText = view.findViewById(R.id.text_selected_day);
        scheduleList = view.findViewById(R.id.list_schedule);
        emptyText = view.findViewById(R.id.text_empty);

        View addButton = view.findViewById(R.id.btn_add_schedule);
        addButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(AddScheduleActivity.newIntent(
                    requireContext(), selectedYear, selectedMonth, selectedDay));
            }
        });
        setUpCalendarView(view.findViewById(R.id.calendar_view));
        showSelectedDayText();
    }

    @Override
    public void onResume() {
        super.onResume();
        showSchedules();
        SyncManager.addListener(onSynced);
    }

    @Override
    public void onPause() {
        super.onPause();
        SyncManager.removeListener(onSynced);
    }

    private final Runnable onSynced = () -> {
        if (isAdded() && getView() != null) {
            showSchedules();
        }
    };

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_YEAR, selectedYear);
        outState.putInt(KEY_MONTH, selectedMonth);
        outState.putInt(KEY_DAY, selectedDay);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdown();
    }

    private void setUpCalendarView(CalendarView calendarView) {
        calendarView.setDate(toMillis(selectedYear, selectedMonth, selectedDay), false, true);
        calendarView.setOnDateChangeListener(new CalendarView.OnDateChangeListener() {
            @Override
            public void onSelectedDayChange(CalendarView view, int year, int month, int dayOfMonth) {
                selectedYear = year;
                selectedMonth = month + 1;
                selectedDay = dayOfMonth;
                showSelectedDayText();
                showSchedules();
            }
        });
    }

    private void showSelectedDayText() {
        selectedDayText.setText(getString(R.string.calendar_selected_day,
                selectedMonth, selectedDay, weekdayName(selectedYear, selectedMonth, selectedDay)));
    }

    private void showSchedules() {
        int request = ++requestId;
        int year = selectedYear;
        int month = selectedMonth;
        int day = selectedDay;
        ScheduleRepository repository = ScheduleRepository.getInstance(requireContext());
        executor.execute(() -> {
            List<ScheduleItem> items = repository.getItemsFor(year, month, day);
            mainHandler.post(() -> {
                if (request == requestId && getView() != null) {
                    showItems(items);
                }
            });
        });
    }

    private void showItems(List<ScheduleItem> items) {
        scheduleList.removeAllViews();
        emptyText.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                inflater.inflate(R.layout.view_schedule_divider, scheduleList, true);
            }
            addRow(inflater, items.get(i));
        }
    }

    private void addRow(LayoutInflater inflater, ScheduleItem item) {
        View row = inflater.inflate(R.layout.item_schedule, scheduleList, false);
        int hour = item.getStartHour();
        int hour12 = hour % 12 == 0 ? 12 : hour % 12;
        ((TextView) row.findViewById(R.id.text_period)).setText(
                hour < 12 ? R.string.calendar_period_am : R.string.calendar_period_pm);
        ((TextView) row.findViewById(R.id.text_time)).setText(
                getString(R.string.calendar_time_format, hour12, item.getStartMinute()));
        ((TextView) row.findViewById(R.id.text_title)).setText(item.getTitle());
        row.findViewById(R.id.layout_time_badge).setBackgroundResource(
                isPast(item) ? R.drawable.bg_time_badge_gray : R.drawable.bg_time_badge_pink);

        String place = item.getPlace();
        if (place == null || place.isEmpty()) {
            row.findViewById(R.id.layout_place).setVisibility(View.GONE);
        } else {
            ((TextView) row.findViewById(R.id.text_place)).setText(place);
        }
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(
                    AddScheduleActivity.newEditIntent(requireContext(), item.getId()));
            }
        });
        scheduleList.addView(row);
    }

    private boolean isPast(ScheduleItem item) {
        Calendar start = Calendar.getInstance();
        start.clear();
        start.set(item.getYear(), item.getMonth() - 1, item.getDay(),
                item.getStartHour(), item.getStartMinute());
        return start.getTimeInMillis() < System.currentTimeMillis();
    }

    private String weekdayName(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        String[] names = getResources().getStringArray(R.array.weekday_short);
        return names[calendar.get(Calendar.DAY_OF_WEEK) - 1];
    }

    private long toMillis(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        return calendar.getTimeInMillis();
    }
}
