package com.example.memory_on;

import android.content.Context;

import java.util.Calendar;

// 홈 "최근 알아 본 사람"과 그 전체 목록의 시각 글("오늘 오후 3:12", "어제", "N일 전")을 고르는 계산임. 글 자체는 strings.xml에 있으니 참고.
public final class RecentScanTime {

    private RecentScanTime() {
    }

    public static int daysAgo(long seenMillis, long nowMillis) {
        Calendar seen = Calendar.getInstance();
        seen.setTimeInMillis(seenMillis);
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMillis);
        startOfDay(seen);
        startOfDay(now);
        long days = Math.round((now.getTimeInMillis() - seen.getTimeInMillis()) / 86400000.0);
        return days < 0 ? 0 : (int) days;
    }

    public static String whenText(Context context, long seenMillis) {
        int days = daysAgo(seenMillis, System.currentTimeMillis());
        if (days == 0) {
            Calendar seen = Calendar.getInstance();
            seen.setTimeInMillis(seenMillis);
            int hour = seen.get(Calendar.HOUR_OF_DAY);
            String period = context.getString(isPm(hour)
                    ? R.string.home_recent_scan_pm : R.string.home_recent_scan_am);
            return context.getString(R.string.home_recent_scan_today, period,
                    hour12(hour), seen.get(Calendar.MINUTE));
        }
        if (days == 1) {
            return context.getString(R.string.home_recent_scan_yesterday);
        }
        return context.getString(R.string.home_recent_scan_days_ago, days);
    }

    public static int hour12(int hour24) {
        int h = hour24 % 12;
        return h == 0 ? 12 : h;
    }

    public static boolean isPm(int hour24) {
        return hour24 >= 12;
    }

    private static void startOfDay(Calendar c) {
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
    }
}
