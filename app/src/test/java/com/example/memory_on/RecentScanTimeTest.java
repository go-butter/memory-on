package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;

// 홈 "최근 알아 본 사람"의 날짜 차이 계산(오늘, 어제, 달이 바뀌는 N일 전, 미래 시각)을 확인함.
public class RecentScanTimeTest {

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void sameDay_isZero() {
        assertEquals(0, RecentScanTime.daysAgo(at(2026, 11, 29, 0, 5), at(2026, 11, 29, 23, 59)));
    }

    @Test
    public void justAfterMidnight_isYesterday() {
        assertEquals(1, RecentScanTime.daysAgo(at(2026, 11, 28, 23, 59), at(2026, 11, 29, 0, 1)));
    }

    @Test
    public void threeDaysAcrossMonthEnd() {
        assertEquals(3, RecentScanTime.daysAgo(at(2026, 11, 28, 9, 0), at(2026, 12, 1, 8, 0)));
    }

    @Test
    public void seenInFuture_isZero() {
        assertEquals(0, RecentScanTime.daysAgo(at(2026, 11, 30, 9, 0), at(2026, 11, 29, 9, 0)));
    }

    @Test
    public void hour12AndPeriod() {
        assertEquals(12, RecentScanTime.hour12(0));
        assertEquals(12, RecentScanTime.hour12(12));
        assertEquals(3, RecentScanTime.hour12(15));
        assertEquals(11, RecentScanTime.hour12(23));
        assertFalse(RecentScanTime.isPm(11));
        assertTrue(RecentScanTime.isPm(12));
    }
}
