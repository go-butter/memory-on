package com.example.memory_on;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseAuth;

// 이 폰의 역할(어르신/보호자)을 기억함. 화면 분기용 캐시이고 진짜 권한 확인은 relay-server가 토큰으로 함. 이메일, 이름, uid는 저장하지 않음.
// user_session.xml은 backup/기기 이전에서 제외함 (다른 폰에서 역할만 되살아나지 않게). 로그아웃은 Firebase 로그인과 저장한 역할만 지우고 기기 안 자료는 안 건드림.
public class UserSession {

    public static final String ROLE_ELDER = "elder";
    public static final String ROLE_GUARDIAN = "guardian";

    private static final String PREFS = "user_session";
    private static final String KEY_ROLE = "role";
    private static final String KEY_NO_ACCOUNT = "no_account";

    private UserSession() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void saveRole(Context context, String role) {
        prefs(context).edit().putString(KEY_ROLE, role).remove(KEY_NO_ACCOUNT).apply();
    }

    public static void saveNoAccountElder(Context context) {
        prefs(context).edit().putString(KEY_ROLE, ROLE_ELDER).putBoolean(KEY_NO_ACCOUNT, true).apply();
    }

    public static boolean isNoAccountElder(Context context) {
        return ROLE_ELDER.equals(getRole(context)) && prefs(context).getBoolean(KEY_NO_ACCOUNT, false);
    }

    public static String getRole(Context context) {
        return prefs(context).getString(KEY_ROLE, null);
    }

    public static void clear(Context context) {
        FirebaseAuth.getInstance().signOut();
        prefs(context).edit().clear().apply();
    }
}
