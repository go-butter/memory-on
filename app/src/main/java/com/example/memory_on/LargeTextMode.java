package com.example.memory_on;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

// 어르신 홈의 "큰글씨 모드" 켬/끔을 SharedPreferences("large_text")에 저장하고, 켜져 있으면 글자 배율을 1.5로 고정함 (시스템 배율이 더 크면 그대로).
// 어르신 Activity마다 attachBaseContext에서 wrap을 불러야 적용됨. 기기 안 설정 한 칸이고 서버로 나가지 않음.
public final class LargeTextMode {

    private static final String PREFS = "large_text";
    private static final String KEY_ON = "on";
    private static final float LARGE_SCALE = 1.5f;

    private LargeTextMode() {
    }

    public static boolean isOn(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false);
    }

    public static void setOn(Context context, boolean on) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_ON, on).apply();
    }

    public static Context wrap(Context base) {
        if (!isOn(base)) {
            return base;
        }
        Configuration config = new Configuration(base.getResources().getConfiguration());
        if (config.fontScale >= LARGE_SCALE) {
            return base;
        }
        config.fontScale = LARGE_SCALE;
        return base.createConfigurationContext(config);
    }
}
