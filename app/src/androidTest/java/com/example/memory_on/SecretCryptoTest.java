package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

// 비밀 메모 암호화를 확인함: 암호문 저장, 읽기 query의 비밀 칸, migration. 진짜 memos.db / schedules.db / key는 건드리지 않고 시험용 DB 이름과 key alias만 씀.
// `-e secretTest 1`을 줄 때만 실행됨. 실행: adb shell am instrument -w -e secretTest 1 -e class com.example.memory_on.SecretCryptoTest
// com.example.memory_on.test/androidx.test.runner.AndroidJUnitRunner (connected*AndroidTest로 돌리지 않음)
@RunWith(AndroidJUnit4.class)
public class SecretCryptoTest {
    private static final String TEST_ALIAS = "memory_on_memo_key_test";
    private static final String MEMO_DB = "memos_secret_test.db";
    private static final String SCHEDULE_DB = "schedules_secret_test.db";

    private static final String SECRET_A = "marker alpha secret";
    private static final String SECRET_B = "marker bravo secret";

    private Context context;
    private KeystoreCrypto crypto;
    private SecretBox box;
    private MemoRepository memos;
    private ScheduleRepository schedules;

    @Before
    public void setUp() {
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("secretTest=1 인자가 없어서 건너뜀", "1".equals(args.getString("secretTest")));
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        crypto = new KeystoreCrypto(TEST_ALIAS);
        crypto.deleteKey();
        context.deleteDatabase(MEMO_DB);
        context.deleteDatabase(SCHEDULE_DB);
        box = new SecretBox(crypto);
        memos = MemoRepository.forTest(context, MEMO_DB, box);
        schedules = ScheduleRepository.forTest(context, SCHEDULE_DB, box);
    }

    @After
    public void tearDown() {
        if (context != null) {
            context.deleteDatabase(MEMO_DB);
            context.deleteDatabase(SCHEDULE_DB);
        }
        if (crypto != null) {
            crypto.deleteKey();
        }
    }

    private MemoItem memo(String id, String personId, String content, String secret) {
        return new MemoItem(id, personId, 2026, 11, 29, content, secret, 1000L, null);
    }

    private ScheduleItem schedule(String id, String secret) {
        return new ScheduleItem(id, 2026, 12, 1, 10, 0, "제목", null, null, "ai", secret, null, 0L, 0L);
    }

    private String raw(String dbName, String table, String idColumn, String id, String column) {
        SQLiteDatabase db = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null);
        try (Cursor cursor = db.query(table, new String[]{column}, idColumn + " = ?",
                new String[]{id}, null, null, null)) {
            assertTrue("행이 있어야 함", cursor.moveToFirst());
            return cursor.isNull(0) ? null : cursor.getString(0);
        } finally {
            db.close();
        }
    }

    private void rawExec(String dbName, String sql, Object... args) {
        SQLiteDatabase db = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null);
        try {
            String[] strings = new String[args.length];
            for (int i = 0; i < args.length; i++) {
                strings[i] = String.valueOf(args[i]);
            }
            db.execSQL(sql, strings);
        } finally {
            db.close();
        }
    }

    private void assertEncrypted(String stored, String plain) {
        assertNotNull(stored);
        assertTrue(stored.startsWith("enc1:"));
        assertFalse(stored.contains(plain));
    }

    private void assertUnreadable(MemoItem item) {
        try {
            memos.revealSecret(item);
            fail("못 풀어야 함");
        } catch (KeystoreCrypto.CryptoException expected) {
            // 기대한 결과
        }
    }

    @Test
    public void memo_roundTrip_storesCiphertext() throws Exception {
        assertTrue(memos.insert(memo("m1", "p1", "ai text", SECRET_A)));
        String stored = raw(MEMO_DB, "memos", "id", "m1", "secret_memo");
        assertEncrypted(stored, SECRET_A);
        MemoItem loaded = memos.getById("m1");
        assertEquals("ai text", loaded.getContent());
        assertEquals(SECRET_A, memos.revealSecret(loaded));
    }

    @Test
    public void samePlaintextTwice_storesDifferentValues() {
        assertTrue(memos.insert(memo("m1", "p1", "a", SECRET_A)));
        assertTrue(memos.insert(memo("m2", "p1", "a", SECRET_A)));
        assertNotEquals(raw(MEMO_DB, "memos", "id", "m1", "secret_memo"),
                raw(MEMO_DB, "memos", "id", "m2", "secret_memo"));
    }

    @Test
    public void emptySecret_isStoredAsNull_notEncrypted() throws Exception {
        assertTrue(memos.insert(memo("m1", "p1", "a", null)));
        assertTrue(memos.insert(memo("m2", "p1", "a", "   ")));
        assertNull(raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
        assertNull(raw(MEMO_DB, "memos", "id", "m2", "secret_memo"));
        assertNull(memos.revealSecret(memos.getById("m1")));
        assertTrue(schedules.insert(schedule("s1", null)));
        assertNull(raw(SCHEDULE_DB, "schedules", "id", "s1", "secret_memo"));
        assertTrue(memos.savePersonNote("p1", "ai", ""));
        assertNull(raw(MEMO_DB, "person_notes", "person_id", "p1", "secret_note"));
    }

    @Test
    public void update_unchangedIsNoOp_changedWrites_emptyBecomesNull() throws Exception {
        assertTrue(memos.insert(memo("m1", "p1", "ai", SECRET_A)));
        String before = raw(MEMO_DB, "memos", "id", "m1", "secret_memo");

        assertFalse(memos.update("m1", "ai", SECRET_A));
        assertEquals(before, raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
        assertNull(memos.getById("m1").getUpdatedAtMillis());

        assertTrue(memos.update("m1", "ai", SECRET_B));
        MemoItem changed = memos.getById("m1");
        assertEncrypted(raw(MEMO_DB, "memos", "id", "m1", "secret_memo"), SECRET_B);
        assertEquals(SECRET_B, memos.revealSecret(changed));
        assertNotNull(changed.getUpdatedAtMillis());

        assertTrue(memos.update("m1", "ai", ""));
        assertNull(raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
    }

    @Test
    public void updateContentOnly_keepsStoredSecret() throws Exception {
        assertTrue(memos.insert(memo("m1", "p1", "ai", SECRET_A)));
        String before = raw(MEMO_DB, "memos", "id", "m1", "secret_memo");
        assertTrue(memos.updateContentOnly("m1", "new ai"));
        assertEquals(before, raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
        MemoItem loaded = memos.getById("m1");
        assertEquals("new ai", loaded.getContent());
        assertEquals(SECRET_A, memos.revealSecret(loaded));
    }

    @Test
    public void personNote_roundTrip() throws Exception {
        assertTrue(memos.savePersonNote("p1", "ai note", SECRET_A));
        assertEncrypted(raw(MEMO_DB, "person_notes", "person_id", "p1", "secret_note"), SECRET_A);
        PersonNote note = memos.getPersonNote("p1");
        assertEquals("ai note", note.getAiNote());
        assertEquals(SECRET_A, memos.revealSecretNote(note));
    }

    @Test
    public void schedule_roundTrip() throws Exception {
        assertTrue(schedules.insert(schedule("s1", SECRET_A)));
        assertEncrypted(raw(SCHEDULE_DB, "schedules", "id", "s1", "secret_memo"), SECRET_A);
        ScheduleItem loaded = schedules.getAll().get(0);
        assertEquals(SECRET_A, schedules.revealSecret(loaded));
    }

    @Test
    public void movedCiphertext_isUnreadable() throws Exception {
        assertTrue(memos.insert(memo("m1", "p1", "a", SECRET_A)));
        assertTrue(memos.insert(memo("m2", "p1", "b", SECRET_B)));
        String stored = raw(MEMO_DB, "memos", "id", "m1", "secret_memo");
        rawExec(MEMO_DB, "UPDATE memos SET secret_memo = ? WHERE id = ?", stored, "m2");
        assertUnreadable(memos.getById("m2"));
        assertEquals(SECRET_A, memos.revealSecret(memos.getById("m1")));

        assertTrue(memos.savePersonNote("p1", "ai", SECRET_A));
        rawExec(MEMO_DB, "UPDATE person_notes SET secret_note = ? WHERE person_id = ?", stored, "p1");
        try {
            memos.revealSecretNote(memos.getPersonNote("p1"));
            fail("못 풀어야 함");
        } catch (KeystoreCrypto.CryptoException expected) {
            // 기대한 결과
        }
    }

    @Test
    public void malformedPayload_isUnreadable_notCrash() {
        assertTrue(memos.insert(memo("m1", "p1", "a", SECRET_A)));
        String[] broken = {"enc1:", "enc1:@@@not base64@@@", "enc1:QUJD"};
        for (String value : broken) {
            rawExec(MEMO_DB, "UPDATE memos SET secret_memo = ? WHERE id = ?", value, "m1");
            assertUnreadable(memos.getById("m1"));
            assertEquals(value, raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
        }
    }

    @Test
    public void keyDeleted_isUnreadable_rowStays_updateRefuses() {
        assertTrue(memos.insert(memo("m1", "p1", "ai", SECRET_A)));
        assertTrue(memos.savePersonNote("p1", "ai", SECRET_A));
        String before = raw(MEMO_DB, "memos", "id", "m1", "secret_memo");
        crypto.deleteKey();

        MemoItem loaded = memos.getById("m1");
        assertNotNull(loaded);
        assertEquals("ai", loaded.getContent());
        assertUnreadable(loaded);
        assertFalse(memos.update("m1", "ai", SECRET_B));
        assertEquals(before, raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
        assertTrue(memos.updateContentOnly("m1", "changed ai"));
        assertEquals(before, raw(MEMO_DB, "memos", "id", "m1", "secret_memo"));
        assertNotNull(memos.getPersonNote("p1"));
        assertFalse(crypto.hasKey());
    }

    @Test
    public void aiReads_neverReturnSecrets() {
        assertTrue(memos.insert(memo("m1", "p1", "ai text", SECRET_A)));
        assertTrue(memos.savePersonNote("p1", "ai note", SECRET_B));
        assertTrue(schedules.insert(schedule("s1", SECRET_A)));
        for (MemoItem item : memos.getAllForAi()) {
            assertNull(item.getSecretMemo());
        }
        for (PersonNote note : memos.getAiNotesForAi()) {
            assertNull(note.getSecretNote());
        }
        for (ScheduleItem item : schedules.getAllForAi()) {
            assertNull(item.getSecretMemo());
        }
        assertEquals(1, memos.getAllForAi().size());
        assertEquals(1, memos.getAiNotesForAi().size());
        assertEquals(1, schedules.getAllForAi().size());
    }

    private void insertLegacyMemo(String id, String secret, Long updatedAt) {
        memos.getById("none");
        SQLiteDatabase db = context.openOrCreateDatabase(MEMO_DB, Context.MODE_PRIVATE, null);
        try {
            ContentValues v = new ContentValues();
            v.put("id", id);
            v.put("person_id", "p1");
            v.put("year", 2026);
            v.put("month", 11);
            v.put("day", 1);
            v.put("content", "ai " + id);
            v.put("secret_memo", secret);
            v.put("created_at", 1000L);
            v.put("updated_at", updatedAt);
            db.insertOrThrow("memos", null, v);
        } finally {
            db.close();
        }
    }

    @Test
    public void migration_encryptsPlaintext_keepsUpdatedAt_isIdempotent() throws Exception {
        insertLegacyMemo("old1", SECRET_A, 5555L);
        insertLegacyMemo("old2", SECRET_B, null);
        insertLegacyMemo("none", null, null);
        insertLegacyMemo("blank", "   ", null);
        assertTrue(memos.insert(memo("new1", "p1", "ai", SECRET_A)));

        String newBefore = raw(MEMO_DB, "memos", "id", "new1", "secret_memo");
        assertEquals(2, memos.encryptLegacySecrets());

        assertEncrypted(raw(MEMO_DB, "memos", "id", "old1", "secret_memo"), SECRET_A);
        assertEncrypted(raw(MEMO_DB, "memos", "id", "old2", "secret_memo"), SECRET_B);
        assertEquals(SECRET_A, memos.revealSecret(memos.getById("old1")));
        assertEquals(SECRET_B, memos.revealSecret(memos.getById("old2")));
        assertEquals(Long.valueOf(5555L), memos.getById("old1").getUpdatedAtMillis());
        assertNull(memos.getById("old2").getUpdatedAtMillis());
        assertNull(raw(MEMO_DB, "memos", "id", "none", "secret_memo"));
        assertEquals("   ", raw(MEMO_DB, "memos", "id", "blank", "secret_memo"));
        assertEquals(newBefore, raw(MEMO_DB, "memos", "id", "new1", "secret_memo"));

        assertEquals(0, memos.encryptLegacySecrets());
    }

    @Test
    public void migration_personNotesAndSchedules() throws Exception {
        assertTrue(memos.savePersonNote("p9", "ai", "x"));
        rawExec(MEMO_DB, "UPDATE person_notes SET secret_note = ? WHERE person_id = ?", SECRET_A, "p9");
        assertTrue(schedules.insert(schedule("s1", "x")));
        rawExec(SCHEDULE_DB, "UPDATE schedules SET secret_memo = ? WHERE id = ?", SECRET_B, "s1");

        assertEquals(1, memos.encryptLegacyNoteSecrets());
        assertEquals(1, schedules.encryptLegacySecrets());
        assertEncrypted(raw(MEMO_DB, "person_notes", "person_id", "p9", "secret_note"), SECRET_A);
        assertEncrypted(raw(SCHEDULE_DB, "schedules", "id", "s1", "secret_memo"), SECRET_B);
        assertEquals(SECRET_A, memos.revealSecretNote(memos.getPersonNote("p9")));
        List<ScheduleItem> all = schedules.getAll();
        assertEquals(SECRET_B, schedules.revealSecret(all.get(0)));

        assertEquals(0, memos.encryptLegacyNoteSecrets());
        assertEquals(0, schedules.encryptLegacySecrets());
    }

    @Test
    public void legacyPlaintext_isStillReadableBeforeMigration() throws Exception {
        insertLegacyMemo("old1", SECRET_A, null);
        assertEquals(SECRET_A, memos.revealSecret(memos.getById("old1")));
    }
}
