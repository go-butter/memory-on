package com.example.memory_on;

import java.util.Calendar;
import java.util.List;

// 누구예요 결과 화면의 일정/메모 카드 규칙임: 어떤 일정을 보일지, 메모 요약을 쓸 만한지 거름. android import 없음 (JVM test 가능).
// 요약 길이 한도(24자, 100자)와 지난 일정 기간(14일)은 측정한 값이 아니라 제안값임.
public final class ScanCardText {

    static final int MEMO_FIT_MAX = 24;

    public static final class Pick {
        public final ScheduleItem item;
        public final boolean past;

        Pick(ScheduleItem item, boolean past) {
            this.item = item;
            this.past = past;
        }
    }

    static final int SUMMARY_MAX = 100;

    private ScanCardText() {
    }

    public static boolean memoFitsTwoLines(String text) {
        if (text == null) {
            return true;
        }
        String t = text.trim();
        return t.length() <= MEMO_FIT_MAX && t.indexOf('\n') < 0;
    }

    public static Pick pick(List<ScheduleItem> upcoming, ScheduleItem recentPast,
                            int todayYear, int todayMonth, int todayDay, int nowMinutes) {
        ScheduleItem earlierToday = null;
        if (upcoming != null) {
            for (ScheduleItem s : upcoming) {
                boolean today = s.getYear() == todayYear && s.getMonth() == todayMonth && s.getDay() == todayDay;
                if (today && s.getStartHour() * 60 + s.getStartMinute() < nowMinutes) {
                    earlierToday = s;
                } else {
                    return new Pick(s, false);
                }
            }
        }
        if (earlierToday != null) {
            return new Pick(earlierToday, true);
        }
        return recentPast == null ? null : new Pick(recentPast, true);
    }

    public static String acceptSummary(String summary) {
        if (summary == null) {
            return null;
        }
        String t = summary.trim();
        if (t.isEmpty() || t.length() > SUMMARY_MAX || t.indexOf('[') >= 0 || t.indexOf(']') >= 0) {
            return null;
        }
        return t;
    }

    public static int weekdayIndex(int year, int month, int day) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day);
        return c.get(Calendar.DAY_OF_WEEK) - 1;
    }

    public static int hour12(int hour24) {
        int h = hour24 % 12;
        return h == 0 ? 12 : h;
    }

    public static String titleWithPlace(String title, String place) {
        String t = title == null ? "" : title.trim();
        String p = place == null ? "" : place.trim();
        return p.isEmpty() ? t : t + " (" + p + ")";
    }
}
