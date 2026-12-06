package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

// 누구예요 결과 화면의 일정/메모 카드 규칙(다가오는 일정, 지난 일정, 요약 길이)을 확인함. 오늘은 2026-11-29(일)로 고정함.
public class ScanCardTextTest {

    private static ScheduleItem item(String id, int y, int m, int d, int h, int min, String title, String place) {
        return new ScheduleItem(id, y, m, d, h, min, title, place, null, null, null, "p1", 0L, 0L);
    }

    private static String chars(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append('가');
        }
        return sb.toString();
    }

    @Test
    public void memoFitsAtLimitOnly() {
        assertTrue(ScanCardText.memoFitsTwoLines(chars(ScanCardText.MEMO_FIT_MAX)));
        assertFalse(ScanCardText.memoFitsTwoLines(chars(ScanCardText.MEMO_FIT_MAX + 1)));
        assertTrue(ScanCardText.memoFitsTwoLines("  " + chars(ScanCardText.MEMO_FIT_MAX) + "  "));
        assertFalse(ScanCardText.memoFitsTwoLines("짧은 글\n둘째 줄"));
        assertTrue(ScanCardText.memoFitsTwoLines(null));
    }

    @Test
    public void upcomingBeatsPast() {
        ScheduleItem next = item("n", 2026, 12, 5, 10, 30, "시장", null);
        ScheduleItem past = item("p", 2026, 11, 27, 9, 0, "병원", null);
        ScanCardText.Pick pick = ScanCardText.pick(Arrays.asList(next), past, 2026, 11, 29, 600);
        assertSame(next, pick.item);
        assertFalse(pick.past);
    }

    @Test
    public void recentPastWhenNoUpcoming() {
        ScheduleItem past = item("p", 2026, 11, 27, 9, 0, "병원", null);
        ScanCardText.Pick pick = ScanCardText.pick(new ArrayList<>(), past, 2026, 11, 29, 600);
        assertSame(past, pick.item);
        assertTrue(pick.past);
    }

    @Test
    public void nothingWhenNoSchedules() {
        assertNull(ScanCardText.pick(new ArrayList<>(), null, 2026, 11, 29, 600));
        assertNull(ScanCardText.pick(null, null, 2026, 11, 29, 600));
    }

    @Test
    public void earlierTodayCountsAsPastButLaterTodayIsUpcoming() {
        ScheduleItem morning = item("m", 2026, 11, 29, 8, 0, "약", null);
        ScheduleItem evening = item("e", 2026, 11, 29, 18, 0, "저녁", null);
        ScheduleItem older = item("o", 2026, 11, 20, 8, 0, "옛일", null);
        ScanCardText.Pick later = ScanCardText.pick(Arrays.asList(morning, evening), older, 2026, 11, 29, 15 * 60);
        assertSame(evening, later.item);
        assertFalse(later.past);
        ScanCardText.Pick night = ScanCardText.pick(Arrays.asList(morning, evening), older, 2026, 11, 29, 22 * 60);
        assertSame(evening, night.item);
        assertTrue(night.past);
    }

    @Test
    public void weekdayAndHour() {
        assertEquals(6, ScanCardText.weekdayIndex(2026, 12, 5));
        assertEquals(0, ScanCardText.weekdayIndex(2026, 11, 29));
        assertEquals(12, ScanCardText.hour12(0));
        assertEquals(12, ScanCardText.hour12(12));
        assertEquals(1, ScanCardText.hour12(13));
        assertEquals(9, ScanCardText.hour12(9));
    }

    @Test
    public void titleWithPlace() {
        assertEquals("시장", ScanCardText.titleWithPlace("시장", null));
        assertEquals("시장", ScanCardText.titleWithPlace(" 시장 ", "  "));
        assertEquals("점심 (서울식당)", ScanCardText.titleWithPlace("점심", "서울식당"));
    }

    @Test
    public void acceptSummaryRules() {
        assertEquals("딸이 11월 27일에 파스타를 드셨어요.", ScanCardText.acceptSummary(" 딸이 11월 27일에 파스타를 드셨어요. "));
        assertNull(ScanCardText.acceptSummary(null));
        assertNull(ScanCardText.acceptSummary("   "));
        assertNull(ScanCardText.acceptSummary("[딸]이 왔어요"));
        assertNull(ScanCardText.acceptSummary(chars(ScanCardText.SUMMARY_MAX + 1)));
        assertNotNull(ScanCardText.acceptSummary(chars(ScanCardText.SUMMARY_MAX)));
    }
}
