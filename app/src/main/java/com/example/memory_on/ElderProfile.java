package com.example.memory_on;

import android.content.Context;
import android.content.SharedPreferences;

// 이 폰에 저장한 어르신 이름(elder_profile.xml, 평문)임. 폰 밖으로는 보호자와 처음 연결된 뒤 SyncManager가 올리는 snapshot으로만 나가고 로그아웃해도 남음.
// elder_profile.xml은 backup/기기 이전에서 제외함. 이름을 로그에 찍지 않음.
public final class ElderProfile {

    private static final String PREFS = "elder_profile";
    private static final String KEY_NAME = "name";

    private ElderProfile() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String getName(Context context) {
        return prefs(context).getString(KEY_NAME, null);
    }

    public static boolean hasName(Context context) {
        return getName(context) != null;
    }

    public static String save(Context context, String rawName) {
        String name = ElderNameRules.normalize(rawName);
        if (name == null) {
            return null;
        }
        prefs(context).edit().putString(KEY_NAME, name).commit();
        return name;
    }
}
