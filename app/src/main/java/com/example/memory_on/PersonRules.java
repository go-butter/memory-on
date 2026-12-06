package com.example.memory_on;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

// 가족 등록 규칙임: 호칭 만들기(앞말 + 관계), 같은 호칭 확인(공백 무시), 같은 이름 안내. Android 없이 JVM test로 확인할 수 있게 순수 Java로 둠.
public class PersonRules {

    private PersonRules() {
    }

    public static String buildHonorific(String qualifier, String relation) {
        String q = squeeze(qualifier);
        String r = squeeze(relation);
        if (q.isEmpty()) {
            return r;
        }
        return q + " " + r;
    }

    public static String normalizeKey(String text) {
        if (text == null) {
            return "";
        }
        String nfc = Normalizer.normalize(text, Normalizer.Form.NFC);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nfc.length(); i++) {
            char c = nfc.charAt(i);
            if (!isSpace(c)) {
                sb.append(c);
            }
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    public static boolean isHonorificTaken(String honorific, List<String> existingHonorifics) {
        return containsKey(honorific, existingHonorifics);
    }

    public static boolean isNameTaken(String name, List<String> existingNames) {
        return containsKey(name, existingNames);
    }

    public static int birthYearFromAge(int age, int currentYear) {
        return currentYear - age;
    }

    public static int ageFromBirthYear(int birthYear, int currentYear) {
        return currentYear - birthYear;
    }

    private static boolean containsKey(String text, List<String> existing) {
        String key = normalizeKey(text);
        if (key.isEmpty()) {
            return false;
        }
        for (String other : existing) {
            if (key.equals(normalizeKey(other))) {
                return true;
            }
        }
        return false;
    }

    private static String squeeze(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        boolean pendingSpace = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isSpace(c)) {
                pendingSpace = sb.length() > 0;
            } else {
                if (pendingSpace) {
                    sb.append(' ');
                    pendingSpace = false;
                }
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
