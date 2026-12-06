package com.example.memory_on;

import java.util.ArrayList;
import java.util.List;

// TTS로 읽을 글을 다듬는 작은 함수들임: 이모지를 빼고 긴 글을 문장 끝에서 나눔 (android import 없음, JVM test 가능).
public class SpeechText {

    public static String forSpeech(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (!isEmoji(cp)) {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString().trim();
    }

    private static boolean isEmoji(int cp) {
        return cp >= 0x1F000 || (cp >= 0x2600 && cp <= 0x27BF) || cp == 0xFE0F || cp == 0x200D;
    }

    public static List<String> split(String text, int max) {
        List<String> parts = new ArrayList<>();
        String rest = text == null ? "" : text.trim();
        while (max > 0 && rest.length() > max) {
            int cut = cutPoint(rest, max);
            parts.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) {
            parts.add(rest);
        }
        return parts;
    }

    private static int cutPoint(String s, int max) {
        String head = s.substring(0, max);
        int cut = head.lastIndexOf('\n');
        if (cut <= 0) {
            cut = Math.max(head.lastIndexOf('.'), Math.max(head.lastIndexOf('?'), head.lastIndexOf('!'))) + 1;
        }
        if (cut <= 0) {
            cut = head.lastIndexOf(' ');
        }
        if (cut <= 0) {
            cut = max;
            if (Character.isHighSurrogate(s.charAt(max - 1))) {
                cut = max - 1;
            }
        }
        return cut;
    }
}
