package com.example.memory_on;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 사람별 전체 요약(읽기 전용)의 두 칸 글을 만듦. 같은 코드로 AI 메모 칸과 비밀 메모 칸을 만들되 Field로 어느 글을 읽을지 고르고 두 칸의 글은 섞지 않음.
// 오래된 것부터 "(11/23) 내용"으로 쓰고 올해가 아니면 연도를 붙이며 빈 글은 건너뜀. android import 없음 (JVM test 가능).
public class MemoCollectionFormatter {

    public enum Field {
        AI,
        SECRET
    }

    private MemoCollectionFormatter() {
    }

    public static List<String> toLines(List<MemoItem> memos, int currentYear, Field field) {
        List<MemoItem> sorted = new ArrayList<>(memos);
        Collections.sort(sorted, (a, b) -> {
            int keyA = a.getYear() * 10000 + a.getMonth() * 100 + a.getDay();
            int keyB = b.getYear() * 10000 + b.getMonth() * 100 + b.getDay();
            if (keyA != keyB) {
                return Integer.compare(keyA, keyB);
            }
            return Long.compare(a.getCreatedAtMillis(), b.getCreatedAtMillis());
        });

        List<String> lines = new ArrayList<>();
        for (MemoItem memo : sorted) {
            String text = field == Field.SECRET ? memo.getSecretMemo() : memo.getContent();
            if (isBlank(text)) {
                continue;
            }
            lines.add(dateTag(memo, currentYear) + " " + text.trim());
        }
        return lines;
    }

    public static String join(String personNote, List<MemoItem> memos, int currentYear,
                              Field field, String emptyText) {
        List<String> lines = new ArrayList<>();
        if (!isBlank(personNote)) {
            lines.add(personNote.trim());
        }
        lines.addAll(toLines(memos, currentYear, field));
        if (lines.isEmpty()) {
            return emptyText;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                builder.append('\n');
            }
            builder.append(lines.get(i));
        }
        return builder.toString();
    }

    private static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }

    private static String dateTag(MemoItem memo, int currentYear) {
        if (memo.getYear() == currentYear) {
            return "(" + memo.getMonth() + "/" + memo.getDay() + ")";
        }
        return "(" + memo.getYear() + "/" + memo.getMonth() + "/" + memo.getDay() + ")";
    }
}
