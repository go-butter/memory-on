package com.example.memory_on;

// 안내 문장 끝의 조사를 받침에 맞춰 고름. Android 없이 JVM test로 확인함.
public class Josa {

    private Josa() {
    }

    public static String iga(String word) {
        int last = lastHangulState(word);
        if (last == NOT_HANGUL) {
            return "이(가)";
        }
        return last == WITH_BATCHIM ? "이" : "가";
    }

    private static final int NOT_HANGUL = 0;
    private static final int WITH_BATCHIM = 1;
    private static final int NO_BATCHIM = 2;

    private static int lastHangulState(String word) {
        if (word == null || word.isEmpty()) {
            return NOT_HANGUL;
        }
        char c = word.charAt(word.length() - 1);
        if (c < 0xAC00 || c > 0xD7A3) {
            return NOT_HANGUL;
        }
        return (c - 0xAC00) % 28 == 0 ? NO_BATCHIM : WITH_BATCHIM;
    }
}
