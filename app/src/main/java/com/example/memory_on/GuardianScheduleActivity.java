package com.example.memory_on;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;

// 보호자가 보는 어르신 일정의 목록 보기임. 달력(GuardianCalendarActivity)에서 열고 날짜별로 묶어 오늘부터의 일정만 보임 (지난 일정은 달력에서만).
public class GuardianScheduleActivity extends AppCompatActivity {

    public static Intent newIntent(Context context, String linkId) {
        Intent intent = new Intent(context, GuardianScheduleActivity.class);
        intent.putExtra(GuardianElderActivity.EXTRA_LINK_ID, linkId);
        return intent;
    }

    private String linkId;
    private LinearLayout list;
    private TextView tvEmpty;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        linkId = getIntent().getStringExtra(GuardianElderActivity.EXTRA_LINK_ID);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_guardian_schedule);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.layout_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        list = findViewById(R.id.list_schedules);
        tvEmpty = findViewById(R.id.tv_empty);
        progress = findViewById(R.id.progress);
        findViewById(R.id.btn_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_toggle_view).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_add).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(GuardianScheduleEditActivity.newIntent(GuardianScheduleActivity.this, linkId, null));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        progress.setVisibility(View.VISIBLE);
        findViewById(R.id.btn_add).setEnabled(false);
        GuardianCopy.load(this, linkId, new GuardianCopy.Callback() {
            @Override
            public void onLoaded(GuardianCopy copy) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                findViewById(R.id.btn_add).setEnabled(true);
                show(copy);
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                AppSnackbar.show(findViewById(android.R.id.content), message,
                        R.string.guardian_retry, GuardianScheduleActivity.this::load);
            }
        });
    }

    private void show(GuardianCopy copy) {
        list.removeAllViews();
        List<GuardianCopy.Schedule> upcoming = GuardianScheduleRows.upcoming(copy.schedules,
                GuardianScheduleRows.todayKey());
        tvEmpty.setText(copy.schedules.isEmpty() ? R.string.guardian_schedule_empty
                : R.string.guardian_schedule_no_upcoming);
        tvEmpty.setVisibility(upcoming.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);
        int lastKey = -1;
        boolean firstOfDay = true;
        for (final GuardianCopy.Schedule schedule : upcoming) {
            int key = GuardianCopy.dateKey(schedule.year, schedule.month, schedule.day);
            if (key != lastKey) {
                addDateHeader(inflater, schedule);
                lastKey = key;
                firstOfDay = true;
            }
            if (!firstOfDay) {
                inflater.inflate(R.layout.view_schedule_divider, list, true);
            }
            firstOfDay = false;
            list.addView(GuardianScheduleRows.inflateRow(this, list, copy, schedule,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            startActivity(GuardianScheduleEditActivity.newIntent(GuardianScheduleActivity.this, linkId, schedule.id));
                        }
                    }));
        }
    }

    private void addDateHeader(LayoutInflater inflater, GuardianCopy.Schedule schedule) {
        TextView header = (TextView) inflater.inflate(R.layout.item_memo_date, list, false);
        header.setText(getString(R.string.guardian_schedule_date_header, schedule.month, schedule.day,
                GuardianScheduleRows.weekdayName(this, schedule.year, schedule.month, schedule.day)));
        header.setTextSize(18);
        header.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        float density = getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) header.getLayoutParams();
        params.topMargin = Math.round(20 * density);
        params.bottomMargin = Math.round(6 * density);
        params.setMarginStart(0);
        list.addView(header);
    }
}
