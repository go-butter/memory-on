package com.example.memory_on;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

// 보호자 일정 화면(달력의 그날 목록, 목록 보기)이 같이 쓰는 줄 모양과 거르는 규칙임.
// 서버 사본(GuardianCopy)만 읽고 어르신 폰의 DB class는 쓰지 않음.
final class GuardianScheduleRows {

    private GuardianScheduleRows() {
    }

    static List<GuardianCopy.Schedule> onDay(List<GuardianCopy.Schedule> all, int year, int month, int day) {
        List<GuardianCopy.Schedule> result = new ArrayList<>();
        for (GuardianCopy.Schedule s : all) {
            if (s.year == year && s.month == month && s.day == day) {
                result.add(s);
            }
        }
        return result;
    }

    static List<GuardianCopy.Schedule> upcoming(List<GuardianCopy.Schedule> all, int todayKey) {
        List<GuardianCopy.Schedule> result = new ArrayList<>();
        for (GuardianCopy.Schedule s : all) {
            if (GuardianCopy.dateKey(s.year, s.month, s.day) >= todayKey) {
                result.add(s);
            }
        }
        return result;
    }

    static int todayKey() {
        Calendar today = Calendar.getInstance();
        return GuardianCopy.dateKey(today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1,
                today.get(Calendar.DAY_OF_MONTH));
    }

    private static boolean hasText(String text) {
        return text != null && !text.trim().isEmpty();
    }

    static String personLabel(GuardianCopy copy, GuardianCopy.Schedule schedule) {
        GuardianCopy.Person person = schedule.personId == null ? null : copy.findPerson(schedule.personId);
        return person != null ? person.getDisplayName() : schedule.personName;
    }

    static boolean isPast(GuardianCopy.Schedule schedule) {
        Calendar start = Calendar.getInstance();
        start.clear();
        start.set(schedule.year, schedule.month - 1, schedule.day, schedule.hour, schedule.minute);
        return start.getTimeInMillis() < System.currentTimeMillis();
    }

    static String weekdayName(Context context, int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        String[] names = context.getResources().getStringArray(R.array.weekday_short);
        return names[calendar.get(Calendar.DAY_OF_WEEK) - 1];
    }

    static View inflateRow(Context context, ViewGroup parent, GuardianCopy copy,
                           GuardianCopy.Schedule schedule, View.OnClickListener onClick) {
        View row = LayoutInflater.from(context).inflate(R.layout.item_guardian_schedule, parent, false);
        int hour12 = schedule.hour % 12 == 0 ? 12 : schedule.hour % 12;
        ((TextView) row.findViewById(R.id.text_period)).setText(
                schedule.hour < 12 ? R.string.calendar_period_am : R.string.calendar_period_pm);
        ((TextView) row.findViewById(R.id.text_time)).setText(
                context.getString(R.string.calendar_time_format, hour12, schedule.minute));
        ((TextView) row.findViewById(R.id.text_title)).setText(schedule.title);
        row.findViewById(R.id.layout_time_badge).setBackgroundResource(
                isPast(schedule) ? R.drawable.bg_time_badge_gray : R.drawable.bg_time_badge_pink);
        TextView meta = row.findViewById(R.id.text_meta);
        String person = personLabel(copy, schedule);
        if (hasText(person) && hasText(schedule.place)) {
            meta.setText(context.getString(R.string.guardian_schedule_meta, person, schedule.place));
        } else if (hasText(person)) {
            meta.setText(person);
        } else if (hasText(schedule.place)) {
            meta.setText(schedule.place);
        } else {
            meta.setVisibility(View.GONE);
        }
        row.setOnClickListener(onClick);
        return row;
    }
}
