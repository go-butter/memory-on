package com.example.memory_on;

import java.util.ArrayList;
import java.util.List;

// 홈 "오늘의 일정" 카드에 보일 줄을 고름: 오늘 일정 중 앞으로 올 것을 먼저 최대 max개, 모자라면 가장 늦게 지난 것으로 채우고 시간 순서로 줌.
// 지난 일정(시작 시각이 지금보다 앞)은 화면에서 흐리게만 보임. android import 없음 (JVM test 가능).
public final class HomeTodayPick {

    private HomeTodayPick() {
    }

    public static boolean isPast(ScheduleItem item, int nowMinutes) {
        return item.getStartHour() * 60 + item.getStartMinute() < nowMinutes;
    }

    // todayItems는 시간 순서여야 함 (ScheduleRepository.getItemsFor)
    public static List<ScheduleItem> rows(List<ScheduleItem> todayItems, int nowMinutes, int max) {
        List<ScheduleItem> past = new ArrayList<>();
        List<ScheduleItem> upcoming = new ArrayList<>();
        if (todayItems != null) {
            for (ScheduleItem item : todayItems) {
                if (isPast(item, nowMinutes)) {
                    past.add(item);
                } else if (upcoming.size() < max) {
                    upcoming.add(item);
                }
            }
        }
        int fill = Math.min(max - upcoming.size(), past.size());
        List<ScheduleItem> result = new ArrayList<>(past.subList(past.size() - fill, past.size()));
        result.addAll(upcoming);
        return result;
    }
}
