package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

// 보호자 요청을 폰 DB에 반영할 때 비밀 메모가 그대로인지, 올리는 읽기에 비밀 칸이 없는지 확인함. 진짜 DB와 진짜 key는 건드리지 않고 시험용 이름만 씀.
// `-e syncTest 1`을 줄 때만 실행됨. 실행: adb shell am instrument -w -e syncTest 1 -e class com.example.memory_on.SyncApplyTest
// com.example.memory_on.test/androidx.test.runner.AndroidJUnitRunner
@RunWith(AndroidJUnit4.class)
public class SyncApplyTest {
    private static final String TEST_ALIAS = "memory_on_memo_key_test";
    private static final String MEMO_DB = "memos_sync_test.db";
    private static final String SCHEDULE_DB = "schedules_sync_test.db";
    private static final String PEOPLE_DB = "people_sync_test.db";
    private static final String PERSON = "123e4567-e89b-42d3-a456-426614174000";
    private static final String SECRET = "marker sync secret";

    private Context context;
    private KeystoreCrypto crypto;
    private MemoRepository memos;
    private ScheduleRepository schedules;
    private PeopleRepository people;

    @Before
    public void setUp() {
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("syncTest=1 인자가 없어서 건너뜀", "1".equals(args.getString("syncTest")));
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        crypto = new KeystoreCrypto(TEST_ALIAS);
        crypto.deleteKey();
        context.deleteDatabase(MEMO_DB);
        context.deleteDatabase(SCHEDULE_DB);
        context.deleteDatabase(PEOPLE_DB);
        people = new PeopleRepository(context, PEOPLE_DB, crypto);
        SecretBox box = new SecretBox(crypto);
        memos = MemoRepository.forTest(context, MEMO_DB, box);
        schedules = ScheduleRepository.forTest(context, SCHEDULE_DB, box);
    }

    @After
    public void tearDown() {
        if (people != null) {
            people.close();
        }
        if (context != null) {
            context.deleteDatabase(PEOPLE_DB);
            context.deleteDatabase(MEMO_DB);
            context.deleteDatabase(SCHEDULE_DB);
        }
        if (crypto != null) {
            crypto.deleteKey();
        }
    }

    private InboxApplier applier() {
        return new InboxApplier(memos, schedules, people, context,
                new HashSet<>(Collections.singleton(PERSON)));
    }

    private String register(String name, String honorific) throws Exception {
        List<float[]> embeddings = new ArrayList<>();
        embeddings.add(new float[]{0.1f, 0.2f});
        return people.register(name, honorific, honorific, null, embeddings, null, 1L);
    }

    private InboxApplier applierFor(String... personIds) {
        return new InboxApplier(memos, schedules, people, context,
                new HashSet<>(java.util.Arrays.asList(personIds)));
    }

    private static JSONArray requests(String... jsonObjects) throws Exception {
        JSONArray array = new JSONArray();
        for (String json : jsonObjects) {
            array.put(new JSONObject(json));
        }
        return array;
    }

    private String storedSecret(String dbName, String table, String id) {
        SQLiteDatabase db = SQLiteDatabase.openDatabase(context.getDatabasePath(dbName).getPath(),
                null, SQLiteDatabase.OPEN_READONLY);
        try (Cursor c = db.rawQuery("SELECT secret_memo FROM " + table + " WHERE id = ?", new String[]{id})) {
            return c.moveToFirst() ? c.getString(0) : null;
        } finally {
            db.close();
        }
    }

    @Test
    public void memoEdit_keepsStoredSecretBytesIdentical() throws Exception {
        assertTrue(memos.insert(new MemoItem("m1", PERSON, 2026, 11, 29, "원래 글", SECRET, 1L, null)));
        String before = storedSecret(MEMO_DB, "memos", "m1");
        assertNotNull(before);

        InboxApplier.Result r = applier().apply(requests(
                "{\"id\":\"req1\",\"kind\":\"memo\",\"op\":\"edit\",\"record\":{\"id\":\"m1\",\"content\":\"고친 글\"}}"));

        assertEquals(1, r.applied);
        assertEquals(Collections.singletonList("req1"), r.ackIds);
        assertEquals("고친 글", memos.getById("m1").getContent());
        assertEquals(before, storedSecret(MEMO_DB, "memos", "m1"));
        assertEquals(SECRET, memos.revealSecret(memos.getById("m1")));
    }

    @Test
    public void scheduleEdit_keepsStoredSecretBytesIdentical() throws Exception {
        assertTrue(schedules.insert(new ScheduleItem("s1", 2026, 12, 4, 10, 30, "병원", "서울", null,
                "AI", SECRET, PERSON, 0L, 0L)));
        String before = storedSecret(SCHEDULE_DB, "schedules", "s1");
        assertNotNull(before);

        InboxApplier.Result r = applier().apply(requests(
                "{\"id\":\"req2\",\"kind\":\"schedule\",\"op\":\"edit\",\"record\":{\"id\":\"s1\",\"personId\":\""
                        + PERSON + "\",\"year\":2026,\"month\":12,\"day\":5,\"hour\":9,\"minute\":0,"
                        + "\"title\":\"치과\"}}"));

        assertEquals(1, r.applied);
        ScheduleItem after = schedules.getAllForSync().get(0);
        assertEquals("치과", after.getTitle());
        assertEquals(5, after.getDay());
        assertNull(after.getPlace());
        assertEquals(before, storedSecret(SCHEDULE_DB, "schedules", "s1"));
    }

    @Test
    public void add_isSkippedWhenExistingOrPersonUnknown_andSafeToReplay() throws Exception {
        String addMemo = "{\"id\":\"req3\",\"kind\":\"memo\",\"op\":\"add\",\"record\":{\"id\":\"m2\",\"personId\":\""
                + PERSON + "\",\"year\":2026,\"month\":11,\"day\":29,\"content\":\"새 글\",\"createdAt\":5}}";
        String unknownPerson = "{\"id\":\"req4\",\"kind\":\"memo\",\"op\":\"add\",\"record\":{\"id\":\"m3\",\"personId\":"
                + "\"523e4567-e89b-42d3-a456-426614174004\",\"year\":2026,\"month\":11,\"day\":29,\"content\":\"x\"}}";

        InboxApplier.Result first = applier().apply(requests(addMemo, unknownPerson));
        assertEquals(1, first.applied);
        assertEquals(2, first.ackIds.size());
        assertNull(memos.getById("m3"));

        assertTrue(memos.insert(new MemoItem("m2", PERSON, 2026, 11, 29, "새 글", SECRET, 5L, null)));
        InboxApplier.Result replay = applier().apply(requests(addMemo));
        assertEquals(0, replay.applied);
        assertEquals(SECRET, memos.revealSecret(memos.getById("m2")));
    }

    @Test
    public void deleteOfMissingId_isIgnored() throws Exception {
        InboxApplier.Result r = applier().apply(requests(
                "{\"id\":\"req5\",\"kind\":\"memo\",\"op\":\"delete\",\"record\":{\"id\":\"nope\"}}",
                "{\"id\":\"req6\",\"kind\":\"schedule\",\"op\":\"delete\",\"record\":{\"id\":\"nope\"}}"));
        assertEquals(0, r.applied);
        assertEquals(2, r.ackIds.size());
    }

    @Test
    public void syncReads_neverSelectSecretColumns() {
        assertTrue(memos.insert(new MemoItem("m4", PERSON, 2026, 11, 29, "글", SECRET, 1L, null)));
        assertTrue(schedules.insert(new ScheduleItem("s4", 2026, 12, 4, 10, 30, "병원", null, null,
                null, SECRET, PERSON, 0L, 0L)));
        List<MemoItem> memoRows = memos.getAllForAi();
        List<ScheduleItem> scheduleRows = schedules.getAllForSync();
        assertFalse(memoRows.isEmpty());
        assertFalse(scheduleRows.isEmpty());
        assertNull(memoRows.get(0).getSecretMemo());
        assertNull(scheduleRows.get(0).getSecretMemo());
        assertTrue(memos.getAiNotesForAi().isEmpty()
                || memos.getAiNotesForAi().get(0).getSecretNote() == null);
    }

    @Test
    public void personEdit_changesNameAndHonorific_andSkipsClash() throws Exception {
        String daughter = register("이지은", "딸");
        String son = register("김민수", "아들");

        InboxApplier.Result ok = applierFor(daughter, son).apply(requests(
                "{\"id\":\"req7\",\"kind\":\"person\",\"op\":\"edit\",\"record\":{\"id\":\"" + daughter
                        + "\",\"name\":\"이지우\",\"relation\":\" 큰  딸 \"}}"));
        assertEquals(1, ok.applied);
        assertEquals("이지우", people.getById(daughter).getName());
        assertEquals("큰 딸", people.getById(daughter).getHonorific());

        InboxApplier.Result clash = applierFor(daughter, son).apply(requests(
                "{\"id\":\"req8\",\"kind\":\"person\",\"op\":\"edit\",\"record\":{\"id\":\"" + son
                        + "\",\"name\":\"김민수\",\"relation\":\"큰딸\"}}"));
        assertEquals(0, clash.applied);
        assertEquals(Collections.singletonList("req8"), clash.ackIds);
        assertEquals("아들", people.getById(son).getHonorific());
    }

    @Test
    public void personDelete_removesPersonAndMemos_keepsSchedules() throws Exception {
        String daughter = register("이지은", "딸");
        assertTrue(memos.insert(new MemoItem("m5", daughter, 2026, 11, 29, "글", SECRET, 1L, null)));
        assertTrue(schedules.insert(new ScheduleItem("s5", 2026, 12, 4, 10, 30, "병원", null, null,
                null, null, daughter, 0L, 0L)));
        HashSet<String> ids = new HashSet<>(Collections.singleton(daughter));
        InboxApplier applier = new InboxApplier(memos, schedules, people, context, ids);

        String del = "{\"id\":\"req9\",\"kind\":\"person\",\"op\":\"delete\",\"record\":{\"id\":\""
                + daughter + "\"}}";
        InboxApplier.Result r = applier.apply(requests(del));
        assertEquals(1, r.applied);
        assertNull(people.getById(daughter));
        assertNull(memos.getById("m5"));
        assertFalse(ids.contains(daughter));
        assertEquals(1, schedules.getAllForSync().size());

        InboxApplier.Result again = applier.apply(requests(del));
        assertEquals(0, again.applied);
        assertEquals(1, again.ackIds.size());
    }
}
