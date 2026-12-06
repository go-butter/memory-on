package com.example.memory_on;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.Calendar;

// "메모에서 찾은 일정" 확인 팝업임. 메모를 저장할 때 규칙(MemoScheduleExtractor)이 찾은 초안을 보여 주고, 날짜나 오전/오후가 정해지지 않았으면 고르기 전에는 "이대로 저장"을 못 누르게 함.
// 메모 글과 이름을 로그에 찍지 않음.
public class ScheduleSuggestDialog {

    public interface Listener {
        void onSave(ScheduleDraft draft);
        void onEdit(ScheduleDraft draft);
        void onMemoOnly();
    }

    private static final float DIM = 0.2f;

    private final Context context;
    private final Listener listener;
    private final View content;
    private final TextView textDate;
    private final TextView hintDate;
    private final TextView textTime;
    private final TextView hintTime;
    private final View boxPeriod;
    private final View btnSave;
    private AlertDialog dialog;
    private ScheduleDraft draft;

    public ScheduleSuggestDialog(Context context, ScheduleDraft draft, Listener listener) {
        this.context = context;
        this.draft = draft;
        this.listener = listener;
        content = LayoutInflater.from(context).inflate(R.layout.dialog_schedule_suggest, null);
        textDate = content.findViewById(R.id.text_date);
        hintDate = content.findViewById(R.id.hint_date);
        textTime = content.findViewById(R.id.text_time);
        hintTime = content.findViewById(R.id.hint_time);
        boxPeriod = content.findViewById(R.id.box_period);
        btnSave = content.findViewById(R.id.btn_suggest_save);
    }

    public void show(Runnable onDismissed) {
        showStaticRows();

        content.findViewById(R.id.row_date).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickDate();
            }
        });
        content.findViewById(R.id.row_time).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (draft.getTimeState() != ScheduleDraft.TIME_NEED_PERIOD) {
                    pickTime();
                }
            }
        });
        refresh();
        content.findViewById(R.id.btn_am).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choosePeriod(false);
            }
        });
        content.findViewById(R.id.btn_pm).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choosePeriod(true);
            }
        });
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (draft.isComplete()) {
                    dialog.dismiss();
                    listener.onSave(draft);
                }
            }
        });
        content.findViewById(R.id.btn_suggest_edit).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                listener.onEdit(draft);
            }
        });
        content.findViewById(R.id.btn_suggest_memo_only).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                listener.onMemoOnly();
            }
        });

        dialog = new AlertDialog.Builder(context).setView(content).create();
        dialog.setOnDismissListener(d -> onDismissed.run());
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(DIM);
        }
        dialog.show();
    }

    public void dismiss() {
        if (dialog != null) {
            dialog.dismiss();
        }
    }

    private void showStaticRows() {
        showOrHide(R.id.row_place, R.id.text_place, draft.getPlace());
        showOrHide(R.id.row_person, R.id.text_person, draft.getPersonName());
        showOrHide(R.id.row_title, R.id.text_title, draft.getTitle());
    }

    private void showOrHide(int rowId, int textId, String text) {
        boolean has = text != null && !text.isEmpty();
        content.findViewById(rowId).setVisibility(has ? View.VISIBLE : View.GONE);
        if (has) {
            ((TextView) content.findViewById(textId)).setText(text);
        }
    }

    private void refresh() {
        if (draft.hasDate()) {
            textDate.setText(formatDate(draft.getYear(), draft.getMonth(), draft.getDay()));
            textDate.setVisibility(View.VISIBLE);
        } else {
            textDate.setVisibility(View.GONE);
        }
        hintDate.setVisibility(draft.needsDateChoice() ? View.VISIBLE : View.GONE);

        int state = draft.getTimeState();
        boxPeriod.setVisibility(state == ScheduleDraft.TIME_NEED_PERIOD ? View.VISIBLE : View.GONE);
        content.findViewById(R.id.row_time).setClickable(state != ScheduleDraft.TIME_NEED_PERIOD);
        if (state == ScheduleDraft.TIME_OK) {
            textTime.setText(formatTime(draft.getHour(), draft.getMinute()));
            textTime.setVisibility(View.VISIBLE);
            hintTime.setVisibility(View.GONE);
        } else if (state == ScheduleDraft.TIME_NEED_PERIOD) {
            textTime.setText(formatWrittenTime(draft.getHour(), draft.getMinute()));
            textTime.setVisibility(View.VISIBLE);
            hintTime.setText(R.string.memo_suggest_pick_period);
            hintTime.setVisibility(View.VISIBLE);
        } else {
            textTime.setVisibility(View.GONE);
            hintTime.setText(R.string.memo_suggest_pick_time);
            hintTime.setVisibility(View.VISIBLE);
        }

        boolean ok = draft.isComplete();
        btnSave.setEnabled(ok);
        btnSave.setAlpha(ok ? 1f : 0.4f);
    }

    private void choosePeriod(boolean pm) {
        draft = draft.withPeriod(pm);
        refresh();
    }

    private void pickDate() {
        Calendar now = Calendar.getInstance();
        int y = draft.hasDate() ? draft.getYear() : now.get(Calendar.YEAR);
        int m = draft.hasDate() ? draft.getMonth() : now.get(Calendar.MONTH) + 1;
        int d = draft.hasDate() ? draft.getDay() : now.get(Calendar.DAY_OF_MONTH);
        new DatePickerDialog(context, (view, py, pm, pd) -> {
            draft = draft.withDate(py, pm + 1, pd);
            refresh();
        }, y, m - 1, d).show();
    }

    private void pickTime() {
        int h = draft.getTimeState() == ScheduleDraft.TIME_OK ? draft.getHour() : 9;
        int min = draft.getTimeState() == ScheduleDraft.TIME_OK ? draft.getMinute() : 0;
        new TimePickerDialog(context, (view, ph, pmin) -> {
            draft = draft.withTime(ph, pmin);
            refresh();
        }, h, min, false).show();
    }

    private String formatDate(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d);
        String[] weekdays = context.getResources().getStringArray(R.array.weekday_short);
        return context.getString(R.string.add_schedule_date_format, y, m, d,
                weekdays[c.get(Calendar.DAY_OF_WEEK) - 1]);
    }

    private String formatTime(int hour24, int minute) {
        String period = context.getString(hour24 < 12 ? R.string.calendar_period_am : R.string.calendar_period_pm);
        return formatClock(period + " ", hour24 % 12 == 0 ? 12 : hour24 % 12, minute);
    }

    private String formatWrittenTime(int writtenHour, int minute) {
        return formatClock("", writtenHour, minute);
    }

    private String formatClock(String prefix, int hour, int minute) {
        if (minute == 0) {
            return prefix + context.getString(R.string.memo_suggest_hour, hour);
        }
        return prefix + context.getString(R.string.memo_suggest_hour_minute, hour, minute);
    }
}
