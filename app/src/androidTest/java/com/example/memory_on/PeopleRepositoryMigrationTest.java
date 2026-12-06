package com.example.memory_on;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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

import java.util.Collections;

// people.db version 1 -> 2 migration(scan_log 추가)과 최근 10줄 제한을 확인함. 진짜 people.db와 진짜 key는 건드리지 않고 시험용 DB 이름과 alias만 씀.
// `-e peopleMigrationTest 1`을 줄 때만 실행됨. 실행: adb shell am instrument -w -e peopleMigrationTest 1 -e class com.example.memory_on.PeopleRepositoryMigrationTest
// com.example.memory_on.test/androidx.test.runner.AndroidJUnitRunner
@RunWith(AndroidJUnit4.class)
public class PeopleRepositoryMigrationTest {
    private static final String TEST_DB = "people_migration_test.db";
    private static final String MEMO_DB = "memos_people_migration_test.db";
    private static final String FACE_ALIAS = "memory_on_face_key_migration_test";
    private static final String MEMO_ALIAS = "memory_on_memo_key_migration_test";
    private static final String PERSON = "11111111-1111-4111-8111-111111111111";
    private static final byte[] THUMB = {9, 8, 7, 6, 5};

    private Context context;
    private KeystoreCrypto faceCrypto;
    private KeystoreCrypto memoCrypto;
    private float[] embedding;
    private PeopleRepository repository;

    @Before
    public void setUp() {
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("peopleMigrationTest=1 인자가 없어서 건너뜀",
                "1".equals(args.getString("peopleMigrationTest")));
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        faceCrypto = new KeystoreCrypto(FACE_ALIAS);
        faceCrypto.deleteKey();
        memoCrypto = new KeystoreCrypto(MEMO_ALIAS);
        memoCrypto.deleteKey();
        context.deleteDatabase(TEST_DB);
        context.deleteDatabase(MEMO_DB);
    }

    @After
    public void tearDown() {
        if (repository != null) {
            repository.close();
        }
        if (context != null) {
            context.deleteDatabase(TEST_DB);
            context.deleteDatabase(MEMO_DB);
        }
        if (faceCrypto != null) {
            faceCrypto.deleteKey();
        }
        if (memoCrypto != null) {
            memoCrypto.deleteKey();
        }
    }

    private void createVersion1() throws Exception {
        embedding = new float[192];
        embedding[0] = 1f;
        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        db.execSQL("CREATE TABLE people (id TEXT PRIMARY KEY, name TEXT NOT NULL, honorific TEXT NOT NULL, "
                + "relation TEXT NOT NULL, honorific_key TEXT NOT NULL, birth_iv BLOB, birth_cipher BLOB, "
                + "thumb_iv BLOB, thumb_cipher BLOB, align_ver TEXT NOT NULL, model_ver TEXT NOT NULL, "
                + "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE UNIQUE INDEX idx_people_honorific ON people (honorific_key)");
        db.execSQL("CREATE TABLE person_faces (id TEXT PRIMARY KEY, person_id TEXT NOT NULL, "
                + "iv BLOB NOT NULL, cipher BLOB NOT NULL, created_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX idx_faces_person ON person_faces (person_id)");

        KeystoreCrypto.Sealed birth = faceCrypto.encrypt("1950".getBytes("UTF-8"), PERSON + ":birth");
        KeystoreCrypto.Sealed thumb = faceCrypto.encrypt(THUMB, PERSON + ":thumb");
        ContentValues person = new ContentValues();
        person.put("id", PERSON);
        person.put("name", "시험");
        person.put("honorific", "딸");
        person.put("relation", "딸");
        person.put("honorific_key", "딸");
        person.put("birth_iv", birth.iv);
        person.put("birth_cipher", birth.cipher);
        person.put("thumb_iv", thumb.iv);
        person.put("thumb_cipher", thumb.cipher);
        person.put("align_ver", PeopleRepository.ALIGN_VERSION);
        person.put("model_ver", PeopleRepository.MODEL_VERSION);
        person.put("created_at", 1000L);
        db.insert("people", null, person);

        KeystoreCrypto.Sealed face = faceCrypto.encrypt(KeystoreCrypto.floatsToBytes(embedding),
                PERSON + ":face:f1");
        ContentValues faceRow = new ContentValues();
        faceRow.put("id", "f1");
        faceRow.put("person_id", PERSON);
        faceRow.put("iv", face.iv);
        faceRow.put("cipher", face.cipher);
        faceRow.put("created_at", 1000L);
        db.insert("person_faces", null, faceRow);
        db.setVersion(1);
        db.close();
    }

    private PeopleRepository open() {
        repository = new PeopleRepository(context, TEST_DB, faceCrypto);
        return repository;
    }

    @Test
    public void upgrade_keepsPeopleFacesAndEncryptedData() throws Exception {
        createVersion1();
        byte[] thumbBefore = rawBlob("people", "thumb_cipher");
        byte[] faceBefore = rawBlob("person_faces", "cipher");

        PeopleRepository people = open();
        assertEquals(1, people.getAll().size());
        assertEquals("딸 시험", people.getAll().get(0).getDisplayName());
        assertEquals(Integer.valueOf(1950), people.getBirthYear(PERSON));
        assertArrayEquals(THUMB, people.getThumbnail(PERSON));
        PeopleRepository.Centroids centroids = people.loadCentroids();
        assertEquals(0, centroids.unreadable);
        assertEquals(0, centroids.outdated);
        assertArrayEquals(FaceMatcher.centroid(Collections.singletonList(embedding)),
                centroids.byPersonId.get(PERSON), 1e-6f);
        assertNull(people.getLatestScan());

        assertArrayEquals(thumbBefore, rawBlob("people", "thumb_cipher"));
        assertArrayEquals(faceBefore, rawBlob("person_faces", "cipher"));
        assertTrue(tableExists("scan_log"));
    }

    @Test
    public void recordScan_keepsLatestTen_andLatestScanIsNewest() throws Exception {
        createVersion1();
        PeopleRepository people = open();
        for (int i = 1; i <= 12; i++) {
            assertTrue(people.recordScan(PERSON, 1000L * i));
        }
        assertEquals(PeopleRepository.SCAN_LOG_KEEP, rowCount("scan_log"));
        PeopleRepository.RecentScan latest = people.getLatestScan();
        assertNotNull(latest);
        assertEquals(PERSON, latest.person.getId());
        assertEquals(12000L, latest.seenAtMillis);
        assertEquals(3000L, minSeenAt());
    }

    @Test
    public void deletePerson_removesScanLog() throws Exception {
        createVersion1();
        PeopleRepository people = open();
        MemoRepository memos = MemoRepository.forTest(context, MEMO_DB, new SecretBox(memoCrypto));
        assertTrue(people.recordScan(PERSON, 5000L));
        assertTrue(people.recordScan("other-person", 6000L));
        assertEquals(2, rowCount("scan_log"));

        assertTrue(people.deletePerson(PERSON, memos));

        assertNull(people.getById(PERSON));
        assertNull(people.getLatestScan());
        assertEquals(0, rowCount("person_faces"));
        assertEquals(1, rowCount("scan_log"));
    }

    @Test
    public void latestScan_ofMissingPerson_isNull() throws Exception {
        createVersion1();
        PeopleRepository people = open();
        assertTrue(people.recordScan("ghost", 1000L));
        assertNull(people.getLatestScan());
    }

    private boolean tableExists(String name) {
        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        try (Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                new String[]{name})) {
            return c.moveToFirst();
        } finally {
            db.close();
        }
    }

    private int rowCount(String table) {
        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + table, null)) {
            c.moveToFirst();
            return c.getInt(0);
        } finally {
            db.close();
        }
    }

    private long minSeenAt() {
        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        try (Cursor c = db.rawQuery("SELECT MIN(seen_at) FROM scan_log", null)) {
            c.moveToFirst();
            return c.getLong(0);
        } finally {
            db.close();
        }
    }

    private byte[] rawBlob(String table, String column) {
        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        try (Cursor c = db.rawQuery("SELECT " + column + " FROM " + table + " LIMIT 1", null)) {
            c.moveToFirst();
            return c.getBlob(0);
        } finally {
            db.close();
        }
    }
}
