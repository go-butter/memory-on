package com.example.memory_on;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

// 보호자 일정 화면이 그날 일정과 "오늘부터" 일정을 거르는 규칙(해가 바뀌는 경우 포함)을 확인함.
public class GuardianScheduleRowsTest {

    private static GuardianCopy.Schedule schedule(String id, int year, int month, int day, int hour) {
        return new GuardianCopy.Schedule(id, null, null, year, month, day, hour, 0, "제목", null, null);
    }

    private final List<GuardianCopy.Schedule> all = Arrays.asList(
            schedule("past", 2026, 11, 28, 9),
            schedule("today-early", 2026, 11, 29, 8),
            schedule("today-late", 2026, 11, 29, 18),
            schedule("next", 2026, 12, 4, 10),
            schedule("new-year", 2027, 1, 2, 10));

    @Test
    public void upcoming_includesWholeToday_andDropsPastDays() {
        List<GuardianCopy.Schedule> result = GuardianScheduleRows.upcoming(all, GuardianCopy.dateKey(2026, 11, 29));
        assertEquals(4, result.size());
        assertEquals("today-early", result.get(0).id);
        assertEquals("new-year", result.get(3).id);
    }

    @Test
    public void upcoming_acrossYearEnd() {
        List<GuardianCopy.Schedule> result = GuardianScheduleRows.upcoming(all, GuardianCopy.dateKey(2026, 12, 31));
        assertEquals(1, result.size());
        assertEquals("new-year", result.get(0).id);
    }

    @Test
    public void upcoming_nothingLeft_isEmpty() {
        assertEquals(0, GuardianScheduleRows.upcoming(all, GuardianCopy.dateKey(2027, 2, 1)).size());
    }

    @Test
    public void onDay_keepsOrderAndOnlyThatDay() {
        List<GuardianCopy.Schedule> result = GuardianScheduleRows.onDay(all, 2026, 11, 29);
        assertEquals(2, result.size());
        assertEquals("today-early", result.get(0).id);
        assertEquals("today-late", result.get(1).id);
        assertEquals(0, GuardianScheduleRows.onDay(all, 2026, 11, 30).size());
        assertEquals(0, GuardianScheduleRows.onDay(all, 2025, 11, 29).size());
    }
}
