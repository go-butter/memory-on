package com.example.memory_on;

// 보호자 연결 코드의 모양임. QR에는 "memoryon:link:" 뒤에 같은 6자리를 넣어서 다른 앱의 QR을 잘못 읽어도 연결을 시도하지 않음. android 객체를 안 써서 JVM test 가능.
public final class LinkCode {

    private static final String PREFIX = "memoryon:link:";

    private LinkCode() {
    }

    public static boolean isValid(String code) {
        if (code == null || code.length() != 6) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            char c = code.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static String toQrText(String code) {
        return PREFIX + code;
    }

    public static String fromQrText(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (!trimmed.startsWith(PREFIX)) {
            return null;
        }
        String code = trimmed.substring(PREFIX.length());
        return isValid(code) ? code : null;
    }

    public static String display(String code) {
        if (!isValid(code)) {
            return code;
        }
        return code.substring(0, 3) + " " + code.substring(3);
    }
}
