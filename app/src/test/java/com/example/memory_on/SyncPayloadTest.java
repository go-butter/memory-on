package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// 서버로 올라가는 글에 비밀 메모와 암호화한 칸이 없는지, 올리는 범위 규칙(등록되지 않은 사람, 한도, 어르신 이름)을 확인함.
public class SyncPayloadTest {

    private static final String PERSON_ID = "123e4567-e89b-42d3-a456-426614174000";
    private static final String MEMO_ID = "223e4567-e89b-42d3-a456-426614174001";
    private static final String SCHEDULE_ID = "323e4567-e89b-42d3-a456-426614174002";

    private static final String SECRET_MARK = "SECRETMARK_alpha";
    private static final String CIPHER_MARK = "enc1:QUJDREVGR0hJSktMTU5PUA==";

    private static SyncPayload.Person person(String id) {
        return new SyncPayload.Person(id, "이지은", "딸", "AI 통합 메모");
    }

    private static MemoItem memoWithSecret(String id, String personId, String secret) {
        return new MemoItem(id, personId, 2026, 11, 29, "병원에 가는 날", secret, 1000L, null);
    }

    private static ScheduleItem scheduleWithSecret(String secret) {
        return new ScheduleItem(SCHEDULE_ID, 2026, 12, 4, 10, 30, "병원", "서울병원", "딸 지은",
                "AI 메모", secret, PERSON_ID, 0L, 0L);
    }

    @Test
    public void snapshot_neverContainsSecretMemoOrKey() {
        String json = SyncPayload.snapshotJson(Collections.emptyList(),
                Collections.singletonList(person(PERSON_ID)),
                Collections.singletonList(memoWithSecret(MEMO_ID, PERSON_ID, SECRET_MARK)),
                Collections.singletonList(scheduleWithSecret(CIPHER_MARK)));
        assertFalse(json.contains(SECRET_MARK));
        assertFalse(json.contains(CIPHER_MARK));
        assertFalse(json.contains("enc1:"));
        assertFalse(json.toLowerCase().contains("secret"));
        assertTrue(json.contains("\"content\":\"병원에 가는 날\""));
        assertTrue(json.contains("\"aiNote\":\"AI 통합 메모\""));
        assertTrue(json.contains("\"title\":\"병원\""));
    }

    @Test
    public void snapshot_hasOnlyKnownKeys() {
        String json = SyncPayload.snapshotJson(Arrays.asList("abcdefghij0123456789"),
                Collections.singletonList(person(PERSON_ID)),
                Collections.singletonList(memoWithSecret(MEMO_ID, PERSON_ID, null)),
                Collections.singletonList(scheduleWithSecret(null)));
        for (String forbidden : new String[]{"thumb", "embedding", "birth", "photo", "year_of",
                "scan", "seen_at"}) {
            assertFalse(forbidden, json.toLowerCase().contains(forbidden));
        }
        assertTrue(json.startsWith("{\"ack\":[\"abcdefghij0123456789\"],\"people\":["));
    }

    @Test
    public void snapshot_dropsMemosOfUnregisteredPeople() {
        String sampleId = "sample_daughter";
        String json = SyncPayload.snapshotJson(Collections.emptyList(),
                Arrays.asList(person(PERSON_ID), person(sampleId)),
                Arrays.asList(memoWithSecret(MEMO_ID, sampleId, null),
                        memoWithSecret("423e4567-e89b-42d3-a456-426614174003",
                                "523e4567-e89b-42d3-a456-426614174004", null)),
                Collections.emptyList());
        assertFalse(json.contains(sampleId));
        assertFalse(json.contains(MEMO_ID));
        assertFalse(json.contains("\"memos\":[{"));
    }

    @Test
    public void snapshot_dropsLeftoverSampleFamilyMemos() {
        String json = SyncPayload.snapshotJson(Collections.emptyList(),
                Collections.singletonList(person(PERSON_ID)),
                Arrays.asList(new MemoItem("old-sample-memo", "sample_family_3", 2026, 11, 1,
                                "옛 샘플 메모", null, 900L, null),
                        memoWithSecret(MEMO_ID, PERSON_ID, null)),
                Collections.emptyList());
        assertFalse(json.contains("sample_family_3"));
        assertFalse(json.contains("옛 샘플 메모"));
        assertTrue(json.contains(MEMO_ID));
    }

    @Test
    public void snapshot_keepsFreeTextScheduleButNotBadPersonId() {
        ScheduleItem free = new ScheduleItem(SCHEDULE_ID, 2026, 12, 4, 10, 30, "점심", null,
                "동네 친구", null, null, "not-a-uuid", 0L, 0L);
        String json = SyncPayload.snapshotJson(Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), Collections.singletonList(free));
        assertTrue(json.contains("\"personName\":\"동네 친구\""));
        assertFalse(json.contains("personId"));
        assertFalse(json.contains("\"place\""));
    }

    @Test
    public void snapshot_capsCountsKeepingNewest() {
        List<MemoItem> memos = new ArrayList<>();
        for (int i = 0; i < SyncPayload.MAX_MEMOS + 20; i++) {
            memos.add(memoWithSecret(String.format("00000000-0000-4000-8000-%012d", i), PERSON_ID, null));
        }
        String json = SyncPayload.snapshotJson(Collections.emptyList(),
                Collections.singletonList(person(PERSON_ID)), memos, Collections.emptyList());
        assertEquals(SyncPayload.MAX_MEMOS, count(json, "\"personId\""));
        assertTrue(json.contains("00000000-0000-4000-8000-000000000000"));
        assertFalse(json.contains(String.format("00000000-0000-4000-8000-%012d", SyncPayload.MAX_MEMOS)));
    }

    @Test
    public void snapshot_escapesQuotesAndNewlines() {
        MemoItem memo = new MemoItem(MEMO_ID, PERSON_ID, 2026, 11, 29, "큰따옴표 \" 와\n줄바꿈", null, 1L, null);
        String json = SyncPayload.snapshotJson(Collections.emptyList(),
                Collections.singletonList(person(PERSON_ID)), Collections.singletonList(memo),
                Collections.emptyList());
        assertTrue(json.contains("큰따옴표 \\\" 와\\n줄바꿈"));
    }

    @Test
    public void changeJson_memoAndScheduleRecordsHaveNoSecretKey() {
        String add = SyncPayload.changeJson("memo", "add",
                SyncPayload.memoJson(MEMO_ID, PERSON_ID, 2026, 11, 29, "새 메모"));
        String edit = SyncPayload.changeJson("memo", "edit", SyncPayload.memoEditJson(MEMO_ID, "고친 글"));
        String delete = SyncPayload.changeJson("memo", "delete", SyncPayload.idJson(MEMO_ID));
        String schedule = SyncPayload.changeJson("schedule", "add",
                SyncPayload.scheduleJson(scheduleWithSecret(SECRET_MARK)));
        String personEdit = SyncPayload.changeJson("person", "edit",
                SyncPayload.personEditJson(PERSON_ID, "이지은", "큰 \"딸\""));
        String personDelete = SyncPayload.changeJson("person", "delete", SyncPayload.idJson(PERSON_ID));
        assertEquals("{\"kind\":\"person\",\"op\":\"edit\",\"record\":{\"id\":\"" + PERSON_ID
                + "\",\"name\":\"이지은\",\"relation\":\"큰 \\\"딸\\\"\"}}", personEdit);
        assertEquals("{\"kind\":\"person\",\"op\":\"delete\",\"record\":{\"id\":\"" + PERSON_ID + "\"}}",
                personDelete);
        for (String json : new String[]{add, edit, delete, schedule, personEdit, personDelete}) {
            assertFalse(json.toLowerCase().contains("secret"));
        }
        assertFalse(schedule.contains(SECRET_MARK));
        assertEquals("{\"kind\":\"memo\",\"op\":\"edit\",\"record\":{\"id\":\"" + MEMO_ID
                + "\",\"content\":\"고친 글\"}}", edit);
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            n++;
        }
        return n;
    }

    private static String snapshotWithName(String name) {
        return SyncPayload.snapshotJson(Collections.emptyList(),
                Collections.singletonList(person(PERSON_ID)),
                Collections.emptyList(), Collections.emptyList(), name);
    }

    @Test
    public void snapshot_carriesTrimmedElderNameAtTheEnd() {
        String json = snapshotWithName("  김갑순 ");
        assertTrue(json, json.endsWith(",\"elderName\":\"김갑순\"}"));
        assertTrue(json.startsWith("{\"ack\":[],\"people\":["));
    }

    @Test
    public void snapshot_leavesOutElderNameWhenMissingOrInvalid() {
        for (String bad : new String[]{null, "", "   ", "가".repeat(21), "김\n갑순"}) {
            assertFalse(String.valueOf(bad), snapshotWithName(bad).contains("elderName"));
        }
        assertFalse(SyncPayload.snapshotJson(Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList()).contains("elderName"));
    }
}
