package com.example.memory_on;

// 어르신 이름 규칙임: 앞뒤 공백을 뺀 1~20자, 제어 문자 없음, 꼭 있어야 함. relay-server/syncRules.js의 cleanElderName과 같아야 함.
// android import 없음 (JVM test 가능). 이름을 로그에 찍지 않음.
public final class ElderNameRules {

    public static final int MAX_LENGTH = 20;

    private ElderNameRules() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        int start = 0;
        int end = raw.length();
        while (start < end && isBlank(raw.charAt(start))) {
            start++;
        }
        while (end > start && isBlank(raw.charAt(end - 1))) {
            end--;
        }
        String name = raw.substring(start, end);
        if (name.isEmpty() || name.codePointCount(0, name.length()) > MAX_LENGTH) {
            return null;
        }
        for (int i = 0; i < name.length(); ) {
            int cp = name.codePointAt(i);
            if (Character.isISOControl(cp)) {
                return null;
            }
            i += Character.charCount(cp);
        }
        return name;
    }

    public static boolean isValid(String raw) {
        return normalize(raw) != null;
    }

    private static boolean isBlank(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
