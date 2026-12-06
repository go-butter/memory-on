package com.example.memory_on;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.UUID;

// 일정을 기기 안 SQLite(schedules.db)에 저장함. 화면은 이 class만 부름.
// 비밀 메모(secret_memo)는 "enc1:" 암호문으로 저장하고 암호화에 실패하면 평문으로 저장하지 않음. 읽기 query는 저장된 글 그대로 주고 revealSecret으로만 풂.
// AI와 서버 사본으로 가는 query(getAllForAi, getAllForSync)는 비밀 메모 칸을 아예 읽지 않음. 바뀐 뒤에는 SyncManager가 서버 사본 올리기를 요청함.
// 메서드는 DB를 쓰므로 main thread 밖에서 부를 것. 제목과 장소를 로그에 찍지 않음: Log 호출이 없음.
public class ScheduleRepository {

    private static final String DB_NAME = "schedules.db";
    private static final int DB_VERSION = 3;

    private static final String TABLE = "schedules";
    private static final String COL_ID = "id";
    private static final String COL_YEAR = "year";
    private static final String COL_MONTH = "month";
    private static final String COL_DAY = "day";
    private static final String COL_START_HOUR = "start_hour";
    private static final String COL_START_MINUTE = "start_minute";
    private static final String COL_TITLE = "title";
    private static final String COL_PLACE = "place";
    private static final String COL_PERSON_NAME = "person_name";
    private static final String COL_AI_MEMO = "ai_memo";
    private static final String COL_SECRET_MEMO = "secret_memo";
    private static final String COL_PERSON_ID = "person_id";
    private static final String COL_CREATED_AT = "created_at";
    private static final String COL_UPDATED_AT = "updated_at";
    private static final String COL_DELETED = "deleted";
    private static final String NOT_DELETED = COL_DELETED + " = 0";

    private static final String ORDER_BY_DATE_TIME = COL_YEAR + ", " + COL_MONTH + ", " + COL_DAY + ", "
            + COL_START_HOUR + ", " + COL_START_MINUTE + ", rowid";

    private static ScheduleRepository instance;

    private final DbHelper helper;

    private final SecretBox secretBox;
    private final Context syncContext;

    private ScheduleRepository(Context context) {
        this(context, DB_NAME, SecretBox.forMemos(), true);
    }

    private ScheduleRepository(Context context, String dbName, SecretBox secretBox, boolean syncOnChange) {
        helper = new DbHelper(context.getApplicationContext(), dbName);
        this.secretBox = secretBox;
        this.syncContext = syncOnChange ? context.getApplicationContext() : null;
    }

    private void requestSync() {
        if (syncContext != null) {
            SyncManager.requestSync(syncContext);
        }
    }

    public static synchronized ScheduleRepository getInstance(Context context) {
        if (instance == null) {
            instance = new ScheduleRepository(context);
        }
        return instance;
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public boolean insert(ScheduleItem item) {
        String storedSecret;
        try {
            storedSecret = secretBox.seal(TABLE, item.getId(), COL_SECRET_MEMO, item.getSecretMemo());
        } catch (KeystoreCrypto.CryptoException e) {
            return false;
        }
        ContentValues values = new ContentValues();
        values.put(COL_ID, item.getId());
        values.put(COL_YEAR, item.getYear());
        values.put(COL_MONTH, item.getMonth());
        values.put(COL_DAY, item.getDay());
        values.put(COL_START_HOUR, item.getStartHour());
        values.put(COL_START_MINUTE, item.getStartMinute());
        values.put(COL_TITLE, item.getTitle());
        values.put(COL_PLACE, item.getPlace());
        values.put(COL_PERSON_NAME, item.getPersonName());
        values.put(COL_AI_MEMO, item.getAiMemo());
        values.put(COL_SECRET_MEMO, storedSecret);
        values.put(COL_PERSON_ID, item.getPersonId());
        long now = System.currentTimeMillis();
        values.put(COL_CREATED_AT, now);
        values.put(COL_UPDATED_AT, now);
        values.put(COL_DELETED, 0);
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            boolean saved = db.insertWithOnConflict(TABLE, null, values,
                    SQLiteDatabase.CONFLICT_REPLACE) != -1;
            if (saved) {
                requestSync();
            }
            return saved;
        } catch (SQLiteException e) {
            return false;
        }
    }

    public boolean update(ScheduleItem item, boolean keepSecret) {
        ContentValues values = new ContentValues();
        values.put(COL_YEAR, item.getYear());
        values.put(COL_MONTH, item.getMonth());
        values.put(COL_DAY, item.getDay());
        values.put(COL_START_HOUR, item.getStartHour());
        values.put(COL_START_MINUTE, item.getStartMinute());
        values.put(COL_TITLE, item.getTitle());
        values.put(COL_PLACE, item.getPlace());
        values.put(COL_PERSON_NAME, item.getPersonName());
        values.put(COL_PERSON_ID, item.getPersonId());
        values.put(COL_AI_MEMO, item.getAiMemo());
        if (!keepSecret) {
            try {
                values.put(COL_SECRET_MEMO, secretBox.seal(TABLE, item.getId(), COL_SECRET_MEMO,
                        item.getSecretMemo()));
            } catch (KeystoreCrypto.CryptoException e) {
                return false;
            }
        }
        values.put(COL_UPDATED_AT, System.currentTimeMillis());
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            boolean changed = db.update(TABLE, values, COL_ID + " = ? AND " + NOT_DELETED,
                    new String[]{item.getId()}) > 0;
            if (changed) {
                requestSync();
            }
            return changed;
        } catch (SQLiteException e) {
            return false;
        }
    }

    public ScheduleItem getById(String id) {
        List<ScheduleItem> found = query(COL_ID + " = ? AND " + NOT_DELETED, new String[]{id}, null);
        return found.isEmpty() ? null : found.get(0);
    }

    public boolean delete(String id) {
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            boolean deleted = db.delete(TABLE, COL_ID + " = ?", new String[]{id}) > 0;
            if (deleted) {
                requestSync();
            }
            return deleted;
        } catch (SQLiteException e) {
            return false;
        }
    }

    public boolean exists(String id) {
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, new String[]{COL_ID}, COL_ID + " = ? AND " + NOT_DELETED,
                    new String[]{id}, null, null, null)) {
                return cursor.moveToFirst();
            }
        } catch (SQLiteException e) {
            return false;
        }
    }

    public boolean updateFromGuardian(ScheduleItem item) {
        ContentValues values = new ContentValues();
        values.put(COL_YEAR, item.getYear());
        values.put(COL_MONTH, item.getMonth());
        values.put(COL_DAY, item.getDay());
        values.put(COL_START_HOUR, item.getStartHour());
        values.put(COL_START_MINUTE, item.getStartMinute());
        values.put(COL_TITLE, item.getTitle());
        values.put(COL_PLACE, item.getPlace());
        values.put(COL_PERSON_NAME, item.getPersonName());
        values.put(COL_PERSON_ID, item.getPersonId());
        values.put(COL_AI_MEMO, item.getAiMemo());
        values.put(COL_UPDATED_AT, System.currentTimeMillis());
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            return db.update(TABLE, values, COL_ID + " = ? AND " + NOT_DELETED,
                    new String[]{item.getId()}) > 0;
        } catch (SQLiteException e) {
            return false;
        }
    }

    public List<ScheduleItem> getAllForSync() {
        List<ScheduleItem> items = new ArrayList<>();
        String[] columns = {COL_ID, COL_YEAR, COL_MONTH, COL_DAY, COL_START_HOUR, COL_START_MINUTE,
                COL_TITLE, COL_PLACE, COL_PERSON_NAME, COL_AI_MEMO, COL_PERSON_ID};
        String orderBy = COL_YEAR + " DESC, " + COL_MONTH + " DESC, " + COL_DAY + " DESC, "
                + COL_START_HOUR + " DESC, " + COL_START_MINUTE + " DESC, rowid DESC";
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, columns, NOT_DELETED, null, null, null, orderBy)) {
                while (cursor.moveToNext()) {
                    items.add(new ScheduleItem(
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_ID)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_YEAR)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_MONTH)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_DAY)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_START_HOUR)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_START_MINUTE)),
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_TITLE)),
                            stringOrNull(cursor, COL_PLACE),
                            stringOrNull(cursor, COL_PERSON_NAME),
                            stringOrNull(cursor, COL_AI_MEMO),
                            null,
                            stringOrNull(cursor, COL_PERSON_ID),
                            0L, 0L));
                }
            }
        } catch (SQLiteException e) {
            items.clear();
        }
        return items;
    }

    private static String stringOrNull(Cursor cursor, String column) {
        int index = cursor.getColumnIndexOrThrow(column);
        return cursor.isNull(index) ? null : cursor.getString(index);
    }

    public List<ScheduleItem> getItemsFor(int year, int month, int day) {
        String where = COL_YEAR + " = ? AND " + COL_MONTH + " = ? AND " + COL_DAY + " = ? AND "
                + NOT_DELETED;
        String[] args = {String.valueOf(year), String.valueOf(month), String.valueOf(day)};
        return query(where, args, COL_START_HOUR + ", " + COL_START_MINUTE + ", rowid");
    }

    public List<ScheduleItem> getAll() {
        return query(NOT_DELETED, null, ORDER_BY_DATE_TIME);
    }

    public List<ScheduleItem> getAllForAi() {
        List<ScheduleItem> items = new ArrayList<>();
        String[] columns = {COL_ID, COL_YEAR, COL_MONTH, COL_DAY, COL_START_HOUR, COL_START_MINUTE,
                COL_TITLE, COL_PLACE, COL_PERSON_NAME, COL_AI_MEMO};
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, columns, NOT_DELETED, null, null, null, ORDER_BY_DATE_TIME)) {
                while (cursor.moveToNext()) {
                    int placeIndex = cursor.getColumnIndexOrThrow(COL_PLACE);
                    int personIndex = cursor.getColumnIndexOrThrow(COL_PERSON_NAME);
                    int aiIndex = cursor.getColumnIndexOrThrow(COL_AI_MEMO);
                    items.add(new ScheduleItem(
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_ID)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_YEAR)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_MONTH)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_DAY)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_START_HOUR)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_START_MINUTE)),
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_TITLE)),
                            cursor.isNull(placeIndex) ? null : cursor.getString(placeIndex),
                            cursor.isNull(personIndex) ? null : cursor.getString(personIndex),
                            cursor.isNull(aiIndex) ? null : cursor.getString(aiIndex),
                            null));
                }
            }
        } catch (SQLiteException e) {
            items.clear();
        }
        return items;
    }

    public List<ScheduleItem> getUpcomingForPerson(String personId, int year, int month, int day) {
        int today = year * 10000 + month * 100 + day;
        String where = COL_PERSON_ID + " = ? AND " + NOT_DELETED + " AND ("
                + COL_YEAR + " * 10000 + " + COL_MONTH + " * 100 + " + COL_DAY + ") >= " + today;
        return query(where, new String[]{personId}, ORDER_BY_DATE_TIME);
    }

    public ScheduleItem getRecentPastForPerson(String personId, int year, int month, int day, int daysBack) {
        Calendar from = Calendar.getInstance();
        from.clear();
        from.set(year, month - 1, day);
        from.add(Calendar.DAY_OF_MONTH, -daysBack);
        int today = year * 10000 + month * 100 + day;
        int oldest = from.get(Calendar.YEAR) * 10000 + (from.get(Calendar.MONTH) + 1) * 100
                + from.get(Calendar.DAY_OF_MONTH);
        String dateExpr = "(" + COL_YEAR + " * 10000 + " + COL_MONTH + " * 100 + " + COL_DAY + ")";
        String where = COL_PERSON_ID + " = ? AND " + NOT_DELETED + " AND " + dateExpr + " < " + today
                + " AND " + dateExpr + " >= " + oldest;
        String orderBy = COL_YEAR + " DESC, " + COL_MONTH + " DESC, " + COL_DAY + " DESC, "
                + COL_START_HOUR + " DESC, " + COL_START_MINUTE + " DESC, rowid DESC";
        List<ScheduleItem> found = query(where, new String[]{personId}, orderBy);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<ScheduleItem> query(String where, String[] args, String orderBy) {
        List<ScheduleItem> items = new ArrayList<>();
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, null, where, args, null, null, orderBy)) {
                while (cursor.moveToNext()) {
                    items.add(readItem(cursor));
                }
            }
        } catch (SQLiteException e) {
            items.clear();
        }
        return items;
    }

    private ScheduleItem readItem(Cursor cursor) {
        int placeIndex = cursor.getColumnIndexOrThrow(COL_PLACE);
        int personIndex = cursor.getColumnIndexOrThrow(COL_PERSON_NAME);
        int aiIndex = cursor.getColumnIndexOrThrow(COL_AI_MEMO);
        int secretIndex = cursor.getColumnIndexOrThrow(COL_SECRET_MEMO);
        int personIdIndex = cursor.getColumnIndexOrThrow(COL_PERSON_ID);
        return new ScheduleItem(
                cursor.getString(cursor.getColumnIndexOrThrow(COL_ID)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_YEAR)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_MONTH)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_DAY)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_START_HOUR)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_START_MINUTE)),
                cursor.getString(cursor.getColumnIndexOrThrow(COL_TITLE)),
                cursor.isNull(placeIndex) ? null : cursor.getString(placeIndex),
                cursor.isNull(personIndex) ? null : cursor.getString(personIndex),
                cursor.isNull(aiIndex) ? null : cursor.getString(aiIndex),
                cursor.isNull(secretIndex) ? null : cursor.getString(secretIndex),
                cursor.isNull(personIdIndex) ? null : cursor.getString(personIdIndex),
                cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED_AT)),
                cursor.getLong(cursor.getColumnIndexOrThrow(COL_UPDATED_AT)));
    }

    public String revealSecret(ScheduleItem item) throws KeystoreCrypto.CryptoException {
        return secretBox.open(TABLE, item.getId(), COL_SECRET_MEMO, item.getSecretMemo());
    }

    public int encryptLegacySecrets() {
        return SecretMigration.encryptTable(helper, secretBox, TABLE, COL_ID, COL_SECRET_MEMO);
    }

    static ScheduleRepository forTest(Context context, String dbName) {
        return forTest(context, dbName, new SecretBox(new KeystoreCrypto("memory_on_memo_key_test")));
    }

    static ScheduleRepository forTest(Context context, String dbName, SecretBox secretBox) {
        return new ScheduleRepository(context, dbName, secretBox, false);
    }

    private static class DbHelper extends SQLiteOpenHelper {

        DbHelper(Context context, String dbName) {
            super(context, dbName, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE + " ("
                    + COL_ID + " TEXT PRIMARY KEY, "
                    + COL_YEAR + " INTEGER NOT NULL, "
                    + COL_MONTH + " INTEGER NOT NULL, "
                    + COL_DAY + " INTEGER NOT NULL, "
                    + COL_START_HOUR + " INTEGER NOT NULL, "
                    + COL_START_MINUTE + " INTEGER NOT NULL, "
                    + COL_TITLE + " TEXT NOT NULL, "
                    + COL_PLACE + " TEXT, "
                    + COL_PERSON_NAME + " TEXT, "
                    + COL_AI_MEMO + " TEXT, "
                    + COL_SECRET_MEMO + " TEXT, "
                    + COL_PERSON_ID + " TEXT, "
                    + COL_CREATED_AT + " INTEGER NOT NULL, "
                    + COL_UPDATED_AT + " INTEGER NOT NULL, "
                    + COL_DELETED + " INTEGER NOT NULL DEFAULT 0)");
            db.execSQL("CREATE INDEX idx_schedules_date ON " + TABLE + " ("
                    + COL_YEAR + ", " + COL_MONTH + ", " + COL_DAY + ")");
            createPersonIndex(db);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_AI_MEMO + " TEXT");
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_SECRET_MEMO + " TEXT");
            }
            if (oldVersion < 3) {
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_PERSON_ID + " TEXT");
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_CREATED_AT + " INTEGER");
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_UPDATED_AT + " INTEGER");
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_DELETED
                        + " INTEGER NOT NULL DEFAULT 0");
                long now = System.currentTimeMillis();
                db.execSQL("UPDATE " + TABLE + " SET " + COL_CREATED_AT + " = " + now + ", "
                        + COL_UPDATED_AT + " = " + now);
                createPersonIndex(db);
            }
        }

        private void createPersonIndex(SQLiteDatabase db) {
            db.execSQL("CREATE INDEX idx_schedules_person ON " + TABLE + " ("
                    + COL_PERSON_ID + ", " + COL_YEAR + ", " + COL_MONTH + ", " + COL_DAY + ")");
        }
    }
}
