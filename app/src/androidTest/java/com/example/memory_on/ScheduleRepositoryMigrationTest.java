package com.example.memory_on;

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

import java.util.List;

// schedules.db version 2 -> 3 migration(person_id, created_at, updated_at, deleted 칸 추가)을 확인함. 진짜 schedules.db는 건드리지 않고 시험용 DB 이름만 씀.
// `-e scheduleTest 1`을 줄 때만 실행됨. 실행: adb shell am instrument -w -e scheduleTest 1 -e class com.example.memory_on.ScheduleRepositoryMigrationTest
// com.example.memory_on.test/androidx.test.runner.AndroidJUnitRunner
@RunWith(AndroidJUnit4.class)
public class ScheduleRepositoryMigrationTest {
    private static final String TEST_DB = "schedules_test.db";

    private Context context;

    @Before
    public void setUp() {
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("scheduleTest=1 인자가 없어서 건너뜀", "1".equals(args.getString("scheduleTest")));
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        context.deleteDatabase(TEST_DB);
    }

    @After
    public void tearDown() {
        if (context != null) {
            context.deleteDatabase(TEST_DB);
        }
    }

    private void createVersion2() {
        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        db.execSQL("CREATE TABLE schedules (id TEXT PRIMARY KEY, year INTEGER NOT NULL, month INTEGER NOT NULL, "
                + "day INTEGER NOT NULL, start_hour INTEGER NOT NULL, start_minute INTEGER NOT NULL, "
                + "title TEXT NOT NULL, place TEXT, person_name TEXT, ai_memo TEXT, secret_memo TEXT)");
        db.execSQL("CREATE INDEX idx_schedules_date ON schedules (year, month, day)");
        insertOld(db, "a", 2026, 11, 30, 15, 0, "병원", "지은", "ai a", "secret a");
        insertOld(db, "b", 2026, 12, 1, 9, 30, "시장", null, null, null);
        db.setVersion(2);
        db.close();
    }

    private void insertOld(SQLiteDatabase db, String id, int y, int m, int d, int h, int min,
                           String title, String person, String ai, String secret) {
        ContentValues v = new ContentValues();
        v.put("id", id);
        v.put("year", y);
        v.put("month", m);
        v.put("day", d);
        v.put("start_hour", h);
        v.put("start_minute", min);
        v.put("title", title);
        v.put("person_name", person);
        v.put("ai_memo", ai);
        v.put("secret_memo", secret);
        db.insert("schedules", null, v);
    }

    @Test
    public void upgrade_keepsOldRows_andFillsNewColumns() {
        createVersion2();
        long before = System.currentTimeMillis();
        ScheduleRepository repository = ScheduleRepository.forTest(context, TEST_DB);

        List<ScheduleItem> all = repository.getAll();
        assertEquals(2, all.size());
        ScheduleItem a = all.get(0);
        assertEquals("a", a.getId());
        assertEquals("병원", a.getTitle());
        assertEquals("지은", a.getPersonName());
        assertEquals("secret a", a.getSecretMemo());
        assertNull(a.getPersonId());
        assertTrue(a.getCreatedAt() >= before);
        assertEquals(a.getCreatedAt(), a.getUpdatedAt());
        assertEquals(15, a.getStartHour());

        for (ScheduleItem item : repository.getAllForAi()) {
            assertNull(item.getSecretMemo());
        }
    }

    @Test
    public void afterUpgrade_insertStoresPersonId_andDeletedRowsAreHidden() {
        createVersion2();
        ScheduleRepository repository = ScheduleRepository.forTest(context, TEST_DB);
        assertTrue(repository.insert(new ScheduleItem("c", 2026, 12, 5, 10, 30, "미용실", null,
                "딸 이지은", "메모", null, "p1", 0L, 0L)));

        List<ScheduleItem> mine = repository.getUpcomingForPerson("p1", 2026, 11, 29);
        assertEquals(1, mine.size());
        assertEquals("c", mine.get(0).getId());
        assertNotNull(mine.get(0).getPersonId());
        assertEquals(0, repository.getUpcomingForPerson("p1", 2026, 12, 6).size());
        assertEquals(0, repository.getUpcomingForPerson("p2", 2026, 11, 29).size());

        SQLiteDatabase db = context.openOrCreateDatabase(TEST_DB, Context.MODE_PRIVATE, null);
        db.execSQL("UPDATE schedules SET deleted = 1 WHERE id = 'c'");
        try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM schedules", null)) {
            cursor.moveToFirst();
            assertEquals(3, cursor.getInt(0));
        }
        db.close();
        assertEquals(2, repository.getAll().size());
        assertEquals(2, repository.getAllForAi().size());
        assertEquals(0, repository.getItemsFor(2026, 12, 5).size());
        assertEquals(0, repository.getUpcomingForPerson("p1", 2026, 11, 29).size());
    }
}
