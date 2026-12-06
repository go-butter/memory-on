package com.example.memory_on;

import java.util.Locale;

// 어르신 아이디 규칙과 가짜 주소 만들기임. Firebase에는 "<아이디>@nuguyeyo.invalid"로 보내고 사용자에게는 가짜 주소를 보이지 않음.
// AUTH_DOMAIN은 계정이 생긴 뒤에는 바꿀 수 없고 relay-server/account.js의 ELDER_EMAIL_RE와 같아야 함. 메일을 받을 수 없어서 인증/재설정 메일은 보내지 않음.
// android 객체를 안 써서 JVM test 가능. 아이디와 가짜 주소를 로그에 찍지 않음.
public final class ElderUsername {

    public static final String AUTH_DOMAIN = "nuguyeyo.invalid";
    public static final int MIN_LENGTH = 4;
    public static final int MAX_LENGTH = 20;

    private ElderUsername() {
    }

    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String normalized) {
        if (normalized == null || normalized.length() < MIN_LENGTH || normalized.length() > MAX_LENGTH) {
            return false;
        }
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    public static String toAuthEmail(String normalized) {
        return normalized + "@" + AUTH_DOMAIN;
    }

    public static String fromAuthEmail(String email) {
        String suffix = "@" + AUTH_DOMAIN;
        if (email == null || !email.endsWith(suffix)) {
            return null;
        }
        String id = email.substring(0, email.length() - suffix.length());
        return isValid(id) ? id : null;
    }
}
