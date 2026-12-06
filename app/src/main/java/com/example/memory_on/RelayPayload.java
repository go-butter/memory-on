package com.example.memory_on;

import java.util.List;

// relay 서버 /api/ask에 보낼 내용임. 여기 있는 칸이 기기 밖으로 나가는 전부임: 질문, 메모(날짜, 호칭, 글), 일정(날짜, 시간, 제목, 장소, 호칭, AI 메모).
// 비밀 메모 칸은 이 class에 없음. android import 없음 (JVM test 가능).
public final class RelayPayload {

    public static final class Memo {
        final String date;
        final String label;
        final String text;

        Memo(String date, String label, String text) {
            this.date = date;
            this.label = label;
            this.text = text;
        }
    }

    public static final class Schedule {
        final String date;
        final String time;
        final String title;
        final String place;
        final String label;
        final String memo;

        Schedule(String date, String time, String title, String place, String label, String memo) {
            this.date = date;
            this.time = time;
            this.title = title;
            this.place = place;
            this.label = label;
            this.memo = memo;
        }
    }

    final String question;
    final List<Memo> memos;
    final List<Schedule> schedules;

    RelayPayload(String question, List<Memo> memos, List<Schedule> schedules) {
        this.question = question;
        this.memos = memos;
        this.schedules = schedules;
    }

    public String toSummaryJson() {
        StringBuilder sb = new StringBuilder("{\"memos\":[");
        appendMemos(sb);
        return sb.append("]}").toString();
    }

    private void appendMemos(StringBuilder sb) {
        for (int i = 0; i < memos.size(); i++) {
            Memo m = memos.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"date\":").append(quote(m.date))
                    .append(",\"label\":").append(quote(m.label))
                    .append(",\"text\":").append(quote(m.text)).append('}');
        }
    }

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"question\":").append(quote(question)).append(",\"memos\":[");
        appendMemos(sb);
        sb.append("],\"schedules\":[");
        for (int i = 0; i < schedules.size(); i++) {
            Schedule s = schedules.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"date\":").append(quote(s.date))
                    .append(",\"time\":").append(quote(s.time))
                    .append(",\"title\":").append(quote(s.title));
            appendOptional(sb, "place", s.place);
            appendOptional(sb, "label", s.label);
            appendOptional(sb, "memo", s.memo);
            sb.append('}');
        }
        sb.append("]}");
        return sb.toString();
    }

    private static void appendOptional(StringBuilder sb, String key, String value) {
        if (value != null && !value.isEmpty()) {
            sb.append(",\"").append(key).append("\":").append(quote(value));
        }
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        String v = s == null ? "" : s;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}
