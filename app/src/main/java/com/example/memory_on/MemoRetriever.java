package com.example.memory_on;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// AI에 붙일 메모를 고름: 질문의 키워드(조사를 뗀 낱말)와 맞는 메모와 질문 속 사람의 메모를 앞에 두고 같으면 최근 순임.
// 서버 호출 없이 기기 안에서만 동작함. plain Java라 JVM test 가능. 메모 내용을 로그에 찍지 않음.
public final class MemoRetriever {

    private MemoRetriever() {
    }

    private static final String[] JOSA = {"에게서", "이랑", "에게", "한테", "에서", "으로", "이는", "이가",
            "랑", "는", "은", "가", "을", "를", "이", "와", "과", "도", "에", "로", "의"};

    public static List<MemoItem> selectForPrompt(List<MemoItem> all, String question,
                                                 String personId, int limit) {
        List<MemoItem> sorted = new ArrayList<>();
        if (all == null) {
            return sorted;
        }
        sorted.addAll(all);
        List<String> keys = keywords(all, question);
        Map<MemoItem, Integer> score = new HashMap<>();
        for (MemoItem m : sorted) {
            score.put(m, score(m, keys, personId));
        }
        sorted.sort((a, b) -> {
            int d = score.get(b) - score.get(a);
            if (d != 0) {
                return d;
            }
            int t = Long.compare(b.getCreatedAtMillis(), a.getCreatedAtMillis());
            return t != 0 ? t : compareId(a.getId(), b.getId());
        });
        return new ArrayList<>(sorted.subList(0, Math.min(Math.max(limit, 0), sorted.size())));
    }

    private static int score(MemoItem m, List<String> keys, String personId) {
        String content = contentOf(m);
        int s = 0;
        for (String k : keys) {
            if (content.contains(k)) {
                s += 2;
            }
        }
        if (personId != null && personId.equals(m.getPersonId())) {
            s += 1;
        }
        return s;
    }

    static List<String> keywords(List<MemoItem> all, String question) {
        List<String> out = new ArrayList<>();
        if (question == null) {
            return out;
        }
        for (String w : question.replaceAll("[?.!,~]", " ").trim().split("\\s+")) {
            if (w.length() < 2) {
                continue;
            }
            String key = pickInMemos(all, candidates(w));
            if (key != null && !out.contains(key)) {
                out.add(key);
            }
        }
        return out;
    }

    static List<String> candidates(String w) {
        List<String> out = new ArrayList<>();
        out.add(w);
        for (String j : JOSA) {
            if (w.length() >= j.length() + 2 && w.endsWith(j)) {
                out.add(w.substring(0, w.length() - j.length()));
            }
        }
        out.sort((a, b) -> b.length() - a.length());
        return out;
    }

    private static String pickInMemos(List<MemoItem> all, List<String> candidates) {
        for (String c : candidates) {
            for (MemoItem m : all) {
                if (contentOf(m).contains(c)) {
                    return c;
                }
            }
        }
        return null;
    }

    private static String contentOf(MemoItem m) {
        return m.getContent() == null ? "" : m.getContent();
    }

    private static int compareId(String a, String b) {
        if (a == null) {
            return b == null ? 0 : 1;
        }
        return b == null ? -1 : a.compareTo(b);
    }
}
