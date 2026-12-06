package com.example.memory_on;

// 한 번의 scan 세션에서 "모르겠음"이 연속으로 몇 번 나왔는지 셈. 얼굴 없음, 여러 명, 오류, 등록된 사람 없음은 세지도 지우지도 않고 이름을 말하면 0으로 돌아감.
public class UnsureStreak {
    public static final int LIMIT = 3;

    private int count = 0;

    public boolean onUnsure() {
        count++;
        if (count >= LIMIT) {
            count = 0;
            return true;
        }
        return false;
    }

    public void onMatch() {
        count = 0;
    }
}