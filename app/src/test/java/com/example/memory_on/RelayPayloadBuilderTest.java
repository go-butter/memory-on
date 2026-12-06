package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

// AI로 보낼 내용에 비밀 메모가 없는지, 이름이 호칭으로 바뀌는지, 개수 한도를 지키는지 확인함. 오늘은 2026-11-29로 고정함.
public class RelayPayloadBuilderTest {

    private static final String SECRET = "SECRET_SENTINEL_XYZ";

    private static FamilyPerson person(String id, String name, String honorific) {
        return new FamilyPerson(id, name, honorific, honorific, "5pt", "m", 0L);
    }

    private static final List<FamilyPerson> PEOPLE = Arrays.asList(
            person("p1", "이지은", "딸"), person("p2", "김민준", "아들"),
            person("p3", "박서연", "며느리"), person("p4", "최도윤", "손자"),
            person("p5", "정하은", "손녀"));

    private static MemoItem memo(String id, String personId, int y, int m, int d, String text, String secret) {
        return new MemoItem(id, personId, y, m, d, text, secret, 1000L + id.hashCode(), null);
    }

    private static ScheduleItem schedule(String id, int y, int m, int d, int h, int min, String title,
                                         String place, String personName, String aiMemo, String secret,
                                         String personId) {
        return new ScheduleItem(id, y, m, d, h, min, title, place, personName, aiMemo, secret,
                personId, 0L, 0L);
    }

    private static RelayPayload build(String q, List<MemoItem> memos, List<PersonNote> notes,
                                      List<ScheduleItem> schedules) {
        return RelayPayloadBuilder.build(q, memos, notes, schedules, PEOPLE, 2026, 11, 29);
    }

    @Test
    public void secretFieldsNeverAppear() {
        List<MemoItem> memos = Arrays.asList(
                memo("m1", "p1", 2026, 11, 27, "해산물을 먹었음", SECRET + "_memo"));
        List<PersonNote> notes = Arrays.asList(
                new PersonNote("p2", "매운 것을 좋아함", SECRET + "_note", 1764374400000L));
        List<ScheduleItem> schedules = Arrays.asList(
                schedule("s1", 2026, 12, 1, 9, 5, "병원", "서울병원", null, "약 챙기기", SECRET + "_sched", "p1"));
        String json = build("뭐 먹었지?", memos, notes, schedules).toJson();
        assertFalse(json.contains(SECRET));
        assertTrue(json.contains("해산물"));
        assertTrue(json.contains("매운 것"));
        assertTrue(json.contains("약 챙기기"));
    }

    @Test
    public void payloadClassesHaveNoSecretField() {
        for (Class<?> c : new Class<?>[]{RelayPayload.class, RelayPayload.Memo.class,
                RelayPayload.Schedule.class}) {
            for (Field f : c.getDeclaredFields()) {
                assertFalse(f.getName(), f.getName().toLowerCase().contains("secret"));
            }
        }
    }

    @Test
    public void labelsAreRelationsNeverNames() {
        List<MemoItem> memos = new ArrayList<>();
        String[] ids = {"p1", "p2", "p3", "p4", "p5"};
        for (int i = 0; i < ids.length; i++) {
            memos.add(memo("m" + i, ids[i], 2026, 11, 20 + i, "안부 메모 " + i, null));
        }
        RelayPayload payload = build("안부", memos, null, null);
        assertEquals(5, payload.memos.size());
        List<String> labels = new ArrayList<>();
        for (RelayPayload.Memo m : payload.memos) {
            labels.add(m.label);
        }
        assertTrue(labels.containsAll(Arrays.asList("딸", "아들", "며느리", "손자", "손녀")));
        String json = payload.toJson();
        for (FamilyPerson p : PEOPLE) {
            assertFalse(json.contains(p.getName()));
        }
    }

    @Test
    public void namesInQuestionMemoAndScheduleAreReplaced() {
        List<MemoItem> memos = Arrays.asList(memo("m1", "p1", 2026, 11, 27, "지은이가 민준이랑 해산물을 먹었음", null));
        List<ScheduleItem> schedules = Arrays.asList(
                schedule("s1", 2026, 12, 2, 15, 0, "도윤이 병원", "하은이네 집 근처", "서연이", "김민준 데려가기", null, null));
        RelayPayload payload = build("지은이랑 뭐 먹었지?", memos, null, schedules);
        String json = payload.toJson();
        assertEquals("[딸]랑 뭐 먹었지?", payload.question);
        assertEquals("[딸]가 [아들]랑 해산물을 먹었음", payload.memos.get(0).text);
        assertEquals("[손자] 병원", payload.schedules.get(0).title);
        assertEquals("[손녀]네 집 근처", payload.schedules.get(0).place);
        assertNull(payload.schedules.get(0).label);
        assertEquals("[아들] 데려가기", payload.schedules.get(0).memo);
        for (String name : new String[]{"지은", "민준", "도윤", "하은", "서연"}) {
            assertFalse(name, json.contains(name));
        }
    }

    @Test
    public void scheduleLabelFromRegisteredPersonId() {
        List<ScheduleItem> schedules = Arrays.asList(
                schedule("s1", 2026, 12, 2, 15, 0, "점심", null, "이지은", null, null, "p1"));
        RelayPayload payload = build("일정", null, null, schedules);
        assertEquals("딸", payload.schedules.get(0).label);
    }

    @Test
    public void scheduleOfDeletedPersonDoesNotSendTheStoredDisplayName() {
        List<ScheduleItem> schedules = Arrays.asList(
                schedule("s1", 2026, 12, 2, 15, 0, "점심", null, "아들 홍길동", null, null, "gone"),
                schedule("s2", 2026, 12, 3, 15, 0, "산책", null, "병원", null, null, null));
        RelayPayload payload = build("일정", null, null, schedules);
        assertEquals(null, payload.schedules.get(0).label);
        assertFalse(payload.toJson().contains("홍길동"));
        assertNull(payload.schedules.get(1).label);
    }

    @Test
    public void questionNamingTwoPeopleSendsBothMemosWithTheirLabels() {
        List<PersonNote> none = Collections.emptyList();
        List<FamilyPerson> people = Arrays.asList(person("a", "이지은", "딸"), person("b", "박지은", "며느리"),
                person("c", "김철수", "아들"));
        List<MemoItem> memos = new ArrayList<>();
        memos.add(memo("m1", "a", 2026, 11, 1, "딸 이야기", null));
        memos.add(memo("m2", "b", 2026, 11, 2, "며느리 이야기", null));
        for (int i = 0; i < 25; i++) {
            memos.add(memo("x" + i, "c", 2026, 10, 1, "다른 메모 " + i, null));
        }
        RelayPayload payload = RelayPayloadBuilder.build("지은이는 어땠어?", memos, none, null, people,
                2026, 11, 29);
        assertEquals(20, payload.memos.size());
        boolean hasDaughter = false;
        boolean hasInLaw = false;
        for (RelayPayload.Memo m : payload.memos) {
            hasDaughter |= m.label.equals("딸") && m.text.equals("딸 이야기");
            hasInLaw |= m.label.equals("며느리") && m.text.equals("며느리 이야기");
        }
        assertTrue(hasDaughter && hasInLaw);
    }

    @Test
    public void memosOfUnregisteredPeopleAreDropped() {
        List<MemoItem> memos = Arrays.asList(memo("m1", "sample-1", 2026, 11, 1, "샘플 메모", null),
                memo("m2", "p1", 2026, 11, 2, "진짜 메모", null));
        RelayPayload payload = build("메모", memos, null, null);
        assertEquals(1, payload.memos.size());
        assertEquals("진짜 메모", payload.memos.get(0).text);
    }

    @Test
    public void leftoverSampleFamilyMemosAndNotesAreDropped() {
        List<MemoItem> memos = Arrays.asList(memo("m1", "sample_family_3", 2026, 11, 1, "옛 샘플 메모", null),
                memo("m2", "p1", 2026, 11, 2, "진짜 메모", null));
        List<PersonNote> notes = Arrays.asList(
                new PersonNote("sample_family_3", "옛 샘플 통합 메모", null, 5000L),
                new PersonNote("p1", "진짜 통합 메모", null, 6000L));
        RelayPayload payload = build("메모", memos, notes, null);
        assertEquals(2, payload.memos.size());
        for (RelayPayload.Memo m : payload.memos) {
            assertFalse(m.text.contains("샘플"));
            assertEquals("딸", m.label);
        }
    }

    @Test
    public void memoTextAndScheduleMemoAreCut() {
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 700; i++) {
            longText.append('가');
        }
        RelayPayload payload = build("안부",
                Arrays.asList(memo("m1", "p1", 2026, 11, 1, longText.toString(), null)), null, null);
        assertEquals(500, payload.memos.get(0).text.length());
        RelayPayload s = build("일정", null, null, Arrays.asList(
                schedule("s1", 2026, 12, 2, 9, 0, "제목", null, null, longText.toString(), null, null)));
        assertEquals(300, s.schedules.get(0).memo.length());
    }

    @Test
    public void aiNoteDateIsUpdatedDay() {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.NOVEMBER, 3, 12, 0);
        RelayPayload payload = build("노트", null,
                Arrays.asList(new PersonNote("p1", "산책을 좋아함", null, c.getTimeInMillis())), null);
        assertEquals("2026-11-03", payload.memos.get(0).date);
        assertEquals("딸", payload.memos.get(0).label);
    }

    @Test
    public void scheduleDateAndTimeFormatAndWindow() {
        List<ScheduleItem> schedules = Arrays.asList(
                schedule("a", 2026, 1, 5, 9, 5, "너무 오래전", null, null, null, null, null),
                schedule("b", 2026, 11, 15, 9, 5, "범위 안 14일 전", null, null, null, null, null),
                schedule("c", 2026, 11, 14, 9, 5, "범위 밖 15일 전", null, null, null, null, null),
                schedule("d", 2027, 2, 27, 23, 59, "90일 뒤", null, null, null, null, null),
                schedule("e", 2027, 2, 28, 0, 0, "91일 뒤", null, null, null, null, null));
        RelayPayload payload = build("일정", null, null, schedules);
        assertEquals(2, payload.schedules.size());
        assertEquals("2026-11-15", payload.schedules.get(0).date);
        assertEquals("09:05", payload.schedules.get(0).time);
        assertEquals("2027-02-27", payload.schedules.get(1).date);
        assertEquals("23:59", payload.schedules.get(1).time);
        assertTrue(payload.toJson().contains("\"date\":\"2026-11-15\",\"time\":\"09:05\""));
    }

    @Test
    public void scheduleCapKeepsNearestToToday() {
        List<ScheduleItem> schedules = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            schedules.add(schedule("s" + i, 2026, 11, 29, 8, i, "일정 " + i, null, null, null, null, null));
        }
        schedules.add(schedule("far", 2027, 2, 20, 8, 0, "먼 일정", null, null, null, null, null));
        RelayPayload payload = build("일정", null, null, schedules);
        assertEquals(20, payload.schedules.size());
        for (RelayPayload.Schedule s : payload.schedules) {
            assertEquals("2026-11-29", s.date);
        }
    }

    @Test
    public void jsonIsEscaped() {
        RelayPayload payload = build("\"인용\" \\ 줄\n바꿈\t탭", null, null, null);
        assertEquals("{\"question\":\"\\\"인용\\\" \\\\ 줄\\n바꿈\\t탭\",\"memos\":[],\"schedules\":[]}",
                payload.toJson());
    }

    @Test
    public void personMemosKeepsOnlyThatPersonNewestFirstWithAiNote() {
        List<MemoItem> memos = Arrays.asList(
                memo("a", "p1", 2026, 11, 20, "예전 메모", null),
                new MemoItem("b", "p1", 2026, 11, 28, "최근 메모", 5000L),
                new MemoItem("c", "p2", 2026, 11, 29, "다른 사람 메모", 9000L),
                new MemoItem("d", "p1", 2026, 11, 25, "   ", 7000L));
        List<PersonNote> notes = Arrays.asList(
                new PersonNote("p1", "통합 AI 메모", SECRET + "_note", 6000L),
                new PersonNote("p2", "다른 사람 노트", null, 9500L));
        List<MemoItem> mine = RelayPayloadBuilder.personMemos("p1", memos, notes);
        assertEquals(3, mine.size());
        assertEquals("통합 AI 메모", mine.get(0).getContent());
        assertEquals("최근 메모", mine.get(1).getContent());
        assertEquals("예전 메모", mine.get(2).getContent());
        for (MemoItem m : mine) {
            assertEquals("p1", m.getPersonId());
            assertNull(m.getSecretMemo());
        }
    }

    @Test
    public void personMemosCapsAtTwenty() {
        List<MemoItem> memos = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            memos.add(new MemoItem("m" + i, "p1", 2026, 11, 1 + (i % 28), "메모 " + i, 1000L + i));
        }
        List<MemoItem> mine = RelayPayloadBuilder.personMemos("p1", memos, null);
        assertEquals(20, mine.size());
        assertEquals("메모 29", mine.get(0).getContent());
    }

    @Test
    public void summaryPayloadHasOnlyMemosWithRelationLabels() {
        List<MemoItem> mine = Arrays.asList(
                memo("a", "p1", 2026, 11, 28, "지은이랑 이지은 파스타를 먹었음", SECRET + "_memo"));
        RelayPayload payload = RelayPayloadBuilder.buildSummary("p1", mine, PEOPLE);
        String json = payload.toSummaryJson();
        assertFalse(json.contains(SECRET));
        assertFalse(json.contains("question"));
        assertFalse(json.contains("schedules"));
        assertFalse(json.contains("이지은"));
        assertFalse(json.contains("지은"));
        assertTrue(json.contains("\"label\":\"딸\""));
        assertTrue(json.contains("[딸]랑 [딸] 파스타를 먹었음"));
        assertTrue(json.startsWith("{\"memos\":[{\"date\":\"2026-11-28\""));
    }

    @Test
    public void summaryPayloadIsEmptyForUnregisteredPerson() {
        List<MemoItem> mine = Arrays.asList(memo("a", "gone", 2026, 11, 28, "메모", null));
        RelayPayload payload = RelayPayloadBuilder.buildSummary("gone", mine, PEOPLE);
        assertEquals(0, payload.memos.size());
        assertEquals("{\"memos\":[]}", payload.toSummaryJson());
    }

    @Test
    public void elderNameIsReplacedInQuestionMemosAndSchedules() {
        List<MemoItem> memos = Arrays.asList(memo("m1", "p1", 2026, 11, 27, "김갑순 병원 감", null));
        List<ScheduleItem> schedules = Arrays.asList(
                schedule("s1", 2026, 12, 1, 9, 5, "갑순이 미용실", "김갑순 집", null, "갑순 약", null, "p1"));
        String json = RelayPayloadBuilder.build("갑순이가 약을 먹었나?", memos, Collections.emptyList(),
                schedules, PEOPLE, 2026, 11, 29, "김갑순").toJson();
        assertFalse(json, json.contains("갑순"));
        assertTrue(json.contains("[어르신]가 약을 먹었나?"));
        assertTrue(json.contains("[어르신] 병원 감"));
        assertTrue(json.contains("[어르신] 미용실"));
    }

    @Test
    public void withoutElderNameTheOldBuildKeepsTheText() {
        List<MemoItem> memos = Arrays.asList(memo("m1", "p1", 2026, 11, 27, "김갑순 병원 감", null));
        String json = RelayPayloadBuilder.build("어디 갔지?", memos, Collections.emptyList(),
                Collections.emptyList(), PEOPLE, 2026, 11, 29).toJson();
        assertTrue(json.contains("김갑순 병원 감"));
    }

    @Test
    public void summaryReplacesElderNameToo() {
        List<MemoItem> mine = Arrays.asList(
                memo("a", "p1", 2026, 11, 28, "갑순이랑 이지은 점심을 먹었음", null));
        String json = RelayPayloadBuilder.buildSummary("p1", mine, PEOPLE, "김갑순").toSummaryJson();
        assertFalse(json.contains("갑순"));
        assertFalse(json.contains("지은"));
        assertTrue(json.contains("[어르신]랑 [딸] 점심을 먹었음"));
    }
}
