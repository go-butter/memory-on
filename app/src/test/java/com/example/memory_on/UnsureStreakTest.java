package com.example.memory_on;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// "모르겠음" 연속 횟수가 3번째에 알림이 되고 이름을 말하면 0으로 돌아가는지 확인함.
public class UnsureStreakTest {

    @Test
    public void thirdUnsureInARowTriggers() {
        UnsureStreak streak = new UnsureStreak();
        assertFalse(streak.onUnsure());
        assertFalse(streak.onUnsure());
        assertTrue(streak.onUnsure());
    }

    @Test
    public void matchResetsTheCount() {
        UnsureStreak streak = new UnsureStreak();
        streak.onUnsure();
        streak.onUnsure();
        streak.onMatch();
        assertFalse(streak.onUnsure());
        assertFalse(streak.onUnsure());
        assertTrue(streak.onUnsure());
    }

    @Test
    public void countStartsOverAfterTrigger() {
        UnsureStreak streak = new UnsureStreak();
        streak.onUnsure();
        streak.onUnsure();
        assertTrue(streak.onUnsure());
        assertFalse(streak.onUnsure());
        assertFalse(streak.onUnsure());
        assertTrue(streak.onUnsure());
    }
}