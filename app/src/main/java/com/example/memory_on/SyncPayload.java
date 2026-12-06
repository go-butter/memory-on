package com.example.memory_on;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

// 어르신 폰이 서버 사본으로 올릴 전체 목록임. 여기 있는 칸이 기기 밖으로 나가는 전부임: 사람(id, 이름, 호칭, AI 메모), 메모(AI 메모), 일정(제목, 장소, 날짜, 시간, AI 메모, 사람 id/글).
// 비밀 메모 칸, 얼굴 썸네일, embedding, 태어난 해는 이 class에 없음. 어르신 이름은 서버가 처음 연결된 뒤의 snapshot에만 실림. android import 없음 (JVM test 가능).
// 한도(300개, 1MB)는 임의로 정한 값임. 서버(relay-server/syncRules.js)와 같은 값이어야 함
public final class SyncPayload {

    static final int MAX_MEMOS = 300;
    static final int MAX_SCHEDULES = 300;
    static final int MAX_BYTES = 900 * 1024;

    private static final Pattern UUID = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    public static final class Person {
        final String id;
        final String name;
        final String relation;
        final String aiNote;

        public Person(String id, String name, String relation, String aiNote) {
            this.id = id;
            this.name = name;
            this.relation = relation;
            this.aiNote = aiNote;
        }
    }

    private SyncPayload() {
    }

    public static String snapshotJson(List<String> ackIds, List<Person> people,
                                      List<MemoItem> memos, List<ScheduleItem> schedules) {
        return snapshotJson(ackIds, people, memos, schedules, null);
    }

    public static String snapshotJson(List<String> ackIds, List<Person> people,
                                      List<MemoItem> memos, List<ScheduleItem> schedules,
                                      String elderName) {
        String name = ElderNameRules.normalize(elderName);
        Set<String> personIds = new HashSet<>();
        List<Person> validPeople = new ArrayList<>();
        for (Person p : people) {
            if (UUID.matcher(p.id).matches()) {
                validPeople.add(p);
                personIds.add(p.id);
            }
        }
        List<MemoItem> sentMemos = new ArrayList<>();
        for (MemoItem m : memos) {
            if (personIds.contains(m.getPersonId()) && !m.getContent().trim().isEmpty()
                    && sentMemos.size() < MAX_MEMOS) {
                sentMemos.add(m);
            }
        }
        List<ScheduleItem> sentSchedules = new ArrayList<>(
                schedules.subList(0, Math.min(schedules.size(), MAX_SCHEDULES)));

        String json = build(ackIds, validPeople, sentMemos, sentSchedules, name);
        while (json.length() > MAX_BYTES && (!sentMemos.isEmpty() || !sentSchedules.isEmpty())) {
            if (sentMemos.size() >= sentSchedules.size()) {
                sentMemos.remove(sentMemos.size() - 1);
            } else {
                sentSchedules.remove(sentSchedules.size() - 1);
            }
            json = build(ackIds, validPeople, sentMemos, sentSchedules, name);
        }
        return json;
    }

    private static String build(List<String> ackIds, List<Person> people,
                                List<MemoItem> memos, List<ScheduleItem> schedules, String elderName) {
        StringBuilder sb = new StringBuilder("{\"ack\":[");
        for (int i = 0; i < ackIds.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(RelayPayload.quote(ackIds.get(i)));
        }
        sb.append("],\"people\":[");
        for (int i = 0; i < people.size(); i++) {
            Person p = people.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"id\":").append(RelayPayload.quote(p.id))
                    .append(",\"name\":").append(RelayPayload.quote(p.name))
                    .append(",\"relation\":").append(RelayPayload.quote(p.relation));
            appendOptional(sb, "aiNote", p.aiNote);
            sb.append('}');
        }
        sb.append("],\"memos\":[");
        for (int i = 0; i < memos.size(); i++) {
            MemoItem m = memos.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"id\":").append(RelayPayload.quote(m.getId()))
                    .append(",\"personId\":").append(RelayPayload.quote(m.getPersonId()))
                    .append(",\"year\":").append(m.getYear())
                    .append(",\"month\":").append(m.getMonth())
                    .append(",\"day\":").append(m.getDay())
                    .append(",\"content\":").append(RelayPayload.quote(m.getContent()))
                    .append(",\"createdAt\":").append(m.getCreatedAtMillis()).append('}');
        }
        sb.append("],\"schedules\":[");
        for (int i = 0; i < schedules.size(); i++) {
            ScheduleItem s = schedules.get(i);
            if (i > 0) {
                sb.append(',');
            }
            sb.append(scheduleJson(s));
        }
        sb.append(']');
        if (elderName != null) {
            sb.append(",\"elderName\":").append(RelayPayload.quote(elderName));
        }
        return sb.append('}').toString();
    }

    static String scheduleJson(ScheduleItem s) {
        StringBuilder sb = new StringBuilder("{\"id\":").append(RelayPayload.quote(s.getId()));
        if (s.getPersonId() != null && UUID.matcher(s.getPersonId()).matches()) {
            sb.append(",\"personId\":").append(RelayPayload.quote(s.getPersonId()));
        }
        appendOptional(sb, "personName", s.getPersonName());
        sb.append(",\"year\":").append(s.getYear())
                .append(",\"month\":").append(s.getMonth())
                .append(",\"day\":").append(s.getDay())
                .append(",\"hour\":").append(s.getStartHour())
                .append(",\"minute\":").append(s.getStartMinute())
                .append(",\"title\":").append(RelayPayload.quote(s.getTitle()));
        appendOptional(sb, "place", s.getPlace());
        appendOptional(sb, "aiMemo", s.getAiMemo());
        return sb.append('}').toString();
    }

    static String changeJson(String kind, String op, String recordJson) {
        return "{\"kind\":" + RelayPayload.quote(kind) + ",\"op\":" + RelayPayload.quote(op)
                + ",\"record\":" + recordJson + "}";
    }

    static String memoJson(String id, String personId, int year, int month, int day, String content) {
        return "{\"id\":" + RelayPayload.quote(id) + ",\"personId\":" + RelayPayload.quote(personId)
                + ",\"year\":" + year + ",\"month\":" + month + ",\"day\":" + day
                + ",\"content\":" + RelayPayload.quote(content) + "}";
    }

    static String memoEditJson(String id, String content) {
        return "{\"id\":" + RelayPayload.quote(id) + ",\"content\":" + RelayPayload.quote(content) + "}";
    }

    static String personEditJson(String id, String name, String relation) {
        return "{\"id\":" + RelayPayload.quote(id) + ",\"name\":" + RelayPayload.quote(name)
                + ",\"relation\":" + RelayPayload.quote(relation) + "}";
    }

    static String idJson(String id) {
        return "{\"id\":" + RelayPayload.quote(id) + "}";
    }

    private static void appendOptional(StringBuilder sb, String key, String value) {
        if (value != null && !value.trim().isEmpty()) {
            sb.append(",\"").append(key).append("\":").append(RelayPayload.quote(value));
        }
    }
}
