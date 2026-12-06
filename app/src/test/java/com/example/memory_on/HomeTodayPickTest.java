package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// 홈 "오늘의 일정" 카드에 보일 줄 고르기(앞으로 올 것 먼저, 모자라면 지난 것으로 채움, 시간 순서)와 지난 일정 판단을 확인함.
public class HomeTodayPickTest {

    private static ScheduleItem at(String id, int hour, int minute) {
        return new ScheduleItem(id, 2026, 11, 29, hour, minute, "제목", null, null, null, null, null, 0L, 0L);
    }

    private static String ids(List<ScheduleItem> items) {
        StringBuilder sb = new StringBuilder();
        for (ScheduleItem item : items) {
            sb.append(item.getId());
        }
        return sb.toString();
    }

    private final List<ScheduleItem> day = Arrays.asList(at("a", 9, 0), at("b", 14, 30), at("c", 19, 0));

    @Test
    public void everythingShownInTimeOrder_whenWithinMax() {
        assertEquals("abc", ids(HomeTodayPick.rows(day, 10 * 60, 3)));
        assertEquals("abc", ids(HomeTodayPick.rows(day, 23 * 60, 3)));
        assertEquals("abc", ids(HomeTodayPick.rows(day, 0, 3)));
    }

    @Test
    public void aScheduleStartingRightNowIsNotPast() {
        assertFalse(HomeTodayPick.isPast(day.get(1), 14 * 60 + 30));
        assertTrue(HomeTodayPick.isPast(day.get(1), 14 * 60 + 31));
    }

    @Test
    public void overMax_upcomingFirst_thenLatestPastFill() {
        List<ScheduleItem> five = Arrays.asList(at("a", 8, 0), at("b", 9, 0), at("c", 10, 0),
                at("d", 18, 30), at("e", 20, 0));
        assertEquals("cde", ids(HomeTodayPick.rows(five, 18 * 60, 3)));
        assertEquals("abc", ids(HomeTodayPick.rows(five, 0, 3)));
        assertEquals("cde", ids(HomeTodayPick.rows(five, 23 * 60, 3)));
    }

    @Test
    public void manyUpcoming_keepsTheEarliestThree_noPast() {
        List<ScheduleItem> five = Arrays.asList(at("a", 8, 0), at("b", 9, 0), at("c", 10, 0),
                at("d", 18, 30), at("e", 20, 0));
        assertEquals("abc", ids(HomeTodayPick.rows(five, 7 * 60, 3)));
    }

    @Test
    public void noSchedulesToday_isEmpty() {
        assertTrue(HomeTodayPick.rows(Collections.emptyList(), 600, 3).isEmpty());
        assertTrue(HomeTodayPick.rows(null, 600, 3).isEmpty());
    }
}
