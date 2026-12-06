package com.example.memory_on;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 기억 노트 메모와 사람별 전체 요약(person_notes)을 기기 안 SQLite(memos.db)에 저장함. 메모는 AI 메모(content)와 비밀 메모(secret_memo) 두 칸임.
// 비밀 메모(memos.secret_memo, person_notes.secret_note)는 "enc1:" 암호문으로 저장하고 암호화에 실패하면 평문으로 저장하지 않음. 읽기 query는 저장된 글 그대로 주고 revealSecret/revealSecretNote로만 풂.
// AI와 서버 사본으로 가는 query(getAiNotesForAi 등)는 비밀 메모 칸을 아예 읽지 않음. 바뀐 뒤에는 SyncManager가 서버 사본 올리기를 요청함.
// 메서드는 DB를 쓰므로 main thread 밖에서 부를 것. 메모 내용을 로그에 찍지 않음: Log 호출이 없음.
public class MemoRepository {

    private static final String DB_NAME = "memos.db";
    private static final int DB_VERSION = 3;

    private static final String TABLE = "memos";
    private static final String COL_ID = "id";
    private static final String COL_PERSON_ID = "person_id";
    private static final String COL_YEAR = "year";
    private static final String COL_MONTH = "month";
    private static final String COL_DAY = "day";
    private static final String COL_CONTENT = "content";
    private static final String COL_SECRET_MEMO = "secret_memo";
    private static final String COL_CREATED_AT = "created_at";
    private static final String COL_UPDATED_AT = "updated_at";

    private static final String NOTE_TABLE = "person_notes";
    private static final String NOTE_COL_PERSON_ID = "person_id";
    private static final String NOTE_COL_AI_NOTE = "ai_note";
    private static final String NOTE_COL_SECRET_NOTE = "secret_note";
    private static final String NOTE_COL_UPDATED_AT = "updated_at";

    private static MemoRepository instance;

    private final DbHelper helper;
    private final SecretBox secretBox;
    private final Context syncContext;

    private MemoRepository(Context context) {
        this(context, DB_NAME, SecretBox.forMemos(), true);
    }

    private MemoRepository(Context context, String dbName, SecretBox secretBox, boolean syncOnChange) {
        helper = new DbHelper(context.getApplicationContext(), dbName);
        this.secretBox = secretBox;
        this.syncContext = syncOnChange ? context.getApplicationContext() : null;
    }

    private void requestSync() {
        if (syncContext != null) {
            SyncManager.requestSync(syncContext);
        }
    }

    static MemoRepository forTest(Context context, String dbName, SecretBox secretBox) {
        return new MemoRepository(context, dbName, secretBox, false);
    }

    public static synchronized MemoRepository getInstance(Context context) {
        if (instance == null) {
            instance = new MemoRepository(context);
        }
        return instance;
    }

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public boolean insert(MemoItem item) {
        String storedSecret;
        try {
            storedSecret = secretBox.seal(TABLE, item.getId(), COL_SECRET_MEMO,
                    blankToNull(item.getSecretMemo()));
        } catch (KeystoreCrypto.CryptoException e) {
            return false;
        }
        ContentValues values = new ContentValues();
        values.put(COL_ID, item.getId());
        values.put(COL_PERSON_ID, item.getPersonId());
        values.put(COL_YEAR, item.getYear());
        values.put(COL_MONTH, item.getMonth());
        values.put(COL_DAY, item.getDay());
        values.put(COL_CONTENT, item.getContent());
        values.put(COL_SECRET_MEMO, storedSecret);
        values.put(COL_CREATED_AT, item.getCreatedAtMillis());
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

    public boolean update(String id, String content, String secretMemo) {
        String secret = blankToNull(secretMemo);
        SQLiteDatabase db;
        try {
            db = helper.getWritableDatabase();
            db.beginTransaction();
        } catch (SQLiteException e) {
            return false;
        }
        try {
            String oldContent;
            String oldStored;
            try (Cursor cursor = db.query(TABLE, new String[]{COL_CONTENT, COL_SECRET_MEMO},
                    COL_ID + " = ?", new String[]{id}, null, null, null)) {
                if (!cursor.moveToFirst()) {
                    return false;
                }
                oldContent = cursor.getString(0);
                oldStored = cursor.getString(1);
            }
            String oldSecret = secretBox.open(TABLE, id, COL_SECRET_MEMO, oldStored);
            if (content.equals(oldContent) && nullToEmpty(oldSecret).equals(nullToEmpty(secret))) {
                return false;
            }
            ContentValues values = new ContentValues();
            values.put(COL_CONTENT, content);
            values.put(COL_SECRET_MEMO, secretBox.seal(TABLE, id, COL_SECRET_MEMO, secret));
            values.put(COL_UPDATED_AT, System.currentTimeMillis());
            boolean changed = db.update(TABLE, values, COL_ID + " = ?", new String[]{id}) > 0;
            db.setTransactionSuccessful();
            if (changed) {
                requestSync();
            }
            return changed;
        } catch (SQLiteException | KeystoreCrypto.CryptoException e) {
            return false;
        } finally {
            db.endTransaction();
        }
    }

    public boolean updateContentOnly(String id, String content) {
        ContentValues values = new ContentValues();
        values.put(COL_CONTENT, content);
        values.put(COL_UPDATED_AT, System.currentTimeMillis());
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            boolean changed = db.update(TABLE, values, COL_ID + " = ? AND " + COL_CONTENT + " <> ?",
                    new String[]{id, content}) > 0;
            if (changed) {
                requestSync();
            }
            return changed;
        } catch (SQLiteException e) {
            return false;
        }
    }

    public String revealSecret(MemoItem item) throws KeystoreCrypto.CryptoException {
        return secretBox.open(TABLE, item.getId(), COL_SECRET_MEMO, item.getSecretMemo());
    }

    public String revealSecretNote(PersonNote note) throws KeystoreCrypto.CryptoException {
        return secretBox.open(NOTE_TABLE, note.getPersonId(), NOTE_COL_SECRET_NOTE,
                note.getSecretNote());
    }

    public int encryptLegacySecrets() {
        return SecretMigration.encryptTable(helper, secretBox, TABLE, COL_ID, COL_SECRET_MEMO);
    }

    public int encryptLegacyNoteSecrets() {
        return SecretMigration.encryptTable(helper, secretBox, NOTE_TABLE, NOTE_COL_PERSON_ID,
                NOTE_COL_SECRET_NOTE);
    }

    public MemoItem getById(String id) {
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, null, COL_ID + " = ?",
                    new String[]{id}, null, null, null)) {
                if (cursor.moveToFirst()) {
                    return readItem(cursor);
                }
            }
        } catch (SQLiteException e) {
            return null;
        }
        return null;
    }

    public List<MemoItem> getForPerson(String personId) {
        List<MemoItem> items = new ArrayList<>();
        String orderBy = COL_CREATED_AT + " DESC, rowid DESC";
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, null, COL_PERSON_ID + " = ?",
                    new String[]{personId}, null, null, orderBy)) {
                while (cursor.moveToNext()) {
                    items.add(readItem(cursor));
                }
            }
        } catch (SQLiteException e) {
            items.clear();
        }
        return items;
    }

    public Map<String, MemoItem> getLatestPerPerson() {
        Map<String, MemoItem> latest = new HashMap<>();
        String where = "rowid = (SELECT rowid FROM " + TABLE + " AS inner_memo WHERE inner_memo."
                + COL_PERSON_ID + " = " + TABLE + "." + COL_PERSON_ID
                + " ORDER BY inner_memo." + COL_CREATED_AT + " DESC, inner_memo.rowid DESC LIMIT 1)";
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, null, where, null, null, null, null)) {
                while (cursor.moveToNext()) {
                    MemoItem item = readItem(cursor);
                    latest.put(item.getPersonId(), item);
                }
            }
        } catch (SQLiteException e) {
            latest.clear();
        }
        return latest;
    }

    public List<MemoItem> getAllForAi() {
        List<MemoItem> items = new ArrayList<>();
        String[] columns = {COL_ID, COL_PERSON_ID, COL_YEAR, COL_MONTH, COL_DAY,
                COL_CONTENT, COL_CREATED_AT};
        String where = "TRIM(" + COL_CONTENT + ") <> ''";
        String orderBy = COL_CREATED_AT + " DESC, rowid DESC";
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(TABLE, columns, where, null, null, null, orderBy)) {
                while (cursor.moveToNext()) {
                    items.add(new MemoItem(
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_ID)),
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_PERSON_ID)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_YEAR)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_MONTH)),
                            cursor.getInt(cursor.getColumnIndexOrThrow(COL_DAY)),
                            cursor.getString(cursor.getColumnIndexOrThrow(COL_CONTENT)),
                            cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED_AT))));
                }
            }
        } catch (SQLiteException e) {
            items.clear();
        }
        return items;
    }

    public List<PersonNote> getAiNotesForAi() {
        List<PersonNote> notes = new ArrayList<>();
        String[] columns = {NOTE_COL_PERSON_ID, NOTE_COL_AI_NOTE, NOTE_COL_UPDATED_AT};
        String where = "TRIM(IFNULL(" + NOTE_COL_AI_NOTE + ", '')) <> ''";
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(NOTE_TABLE, columns, where, null, null, null,
                    NOTE_COL_UPDATED_AT + " DESC")) {
                while (cursor.moveToNext()) {
                    notes.add(new PersonNote(
                            cursor.getString(cursor.getColumnIndexOrThrow(NOTE_COL_PERSON_ID)),
                            cursor.getString(cursor.getColumnIndexOrThrow(NOTE_COL_AI_NOTE)),
                            null,
                            cursor.getLong(cursor.getColumnIndexOrThrow(NOTE_COL_UPDATED_AT))));
                }
            }
        } catch (SQLiteException e) {
            notes.clear();
        }
        return notes;
    }

    public boolean deleteAllForPerson(String personId) {
        SQLiteDatabase db;
        try {
            db = helper.getWritableDatabase();
            db.beginTransaction();
        } catch (SQLiteException e) {
            return false;
        }
        try {
            db.delete(TABLE, COL_PERSON_ID + " = ?", new String[]{personId});
            db.delete(NOTE_TABLE, NOTE_COL_PERSON_ID + " = ?", new String[]{personId});
            db.setTransactionSuccessful();
            requestSync();
            return true;
        } catch (SQLiteException e) {
            return false;
        } finally {
            db.endTransaction();
        }
    }

    public PersonNote getPersonNote(String personId) {
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(NOTE_TABLE, null, NOTE_COL_PERSON_ID + " = ?",
                    new String[]{personId}, null, null, null)) {
                if (cursor.moveToFirst()) {
                    return new PersonNote(
                            cursor.getString(cursor.getColumnIndexOrThrow(NOTE_COL_PERSON_ID)),
                            cursor.getString(cursor.getColumnIndexOrThrow(NOTE_COL_AI_NOTE)),
                            cursor.getString(cursor.getColumnIndexOrThrow(NOTE_COL_SECRET_NOTE)),
                            cursor.getLong(cursor.getColumnIndexOrThrow(NOTE_COL_UPDATED_AT)));
                }
            }
        } catch (SQLiteException e) {
            return null;
        }
        return null;
    }

    public boolean savePersonNote(String personId, String aiNote, String secretNote) {
        String storedSecret;
        try {
            storedSecret = secretBox.seal(NOTE_TABLE, personId, NOTE_COL_SECRET_NOTE,
                    blankToNull(secretNote));
        } catch (KeystoreCrypto.CryptoException e) {
            return false;
        }
        ContentValues values = new ContentValues();
        values.put(NOTE_COL_PERSON_ID, personId);
        values.put(NOTE_COL_AI_NOTE, blankToNull(aiNote));
        values.put(NOTE_COL_SECRET_NOTE, storedSecret);
        values.put(NOTE_COL_UPDATED_AT, System.currentTimeMillis());
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            boolean saved = db.insertWithOnConflict(NOTE_TABLE, null, values,
                    SQLiteDatabase.CONFLICT_REPLACE) != -1;
            if (saved) {
                requestSync();
            }
            return saved;
        } catch (SQLiteException e) {
            return false;
        }
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String blankToNull(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        return text.trim();
    }

    private MemoItem readItem(Cursor cursor) {
        int updatedIndex = cursor.getColumnIndexOrThrow(COL_UPDATED_AT);
        Long updatedAt = cursor.isNull(updatedIndex) ? null : cursor.getLong(updatedIndex);
        return new MemoItem(
                cursor.getString(cursor.getColumnIndexOrThrow(COL_ID)),
                cursor.getString(cursor.getColumnIndexOrThrow(COL_PERSON_ID)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_YEAR)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_MONTH)),
                cursor.getInt(cursor.getColumnIndexOrThrow(COL_DAY)),
                cursor.getString(cursor.getColumnIndexOrThrow(COL_CONTENT)),
                cursor.getString(cursor.getColumnIndexOrThrow(COL_SECRET_MEMO)),
                cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED_AT)),
                updatedAt);
    }

    private static class DbHelper extends SQLiteOpenHelper {

        DbHelper(Context context, String dbName) {
            super(context, dbName, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + TABLE + " ("
                    + COL_ID + " TEXT PRIMARY KEY, "
                    + COL_PERSON_ID + " TEXT NOT NULL, "
                    + COL_YEAR + " INTEGER NOT NULL, "
                    + COL_MONTH + " INTEGER NOT NULL, "
                    + COL_DAY + " INTEGER NOT NULL, "
                    + COL_CONTENT + " TEXT NOT NULL, "
                    + COL_SECRET_MEMO + " TEXT, "
                    + COL_CREATED_AT + " INTEGER NOT NULL, "
                    + COL_UPDATED_AT + " INTEGER)");
            db.execSQL("CREATE INDEX idx_memos_person ON " + TABLE + " ("
                    + COL_PERSON_ID + ", " + COL_CREATED_AT + ")");
            createNoteTable(db);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_UPDATED_AT + " INTEGER");
                createNoteTable(db);
            }
            if (oldVersion < 3) {
                db.execSQL("ALTER TABLE " + TABLE + " ADD COLUMN " + COL_SECRET_MEMO + " TEXT");
            }
        }

        private void createNoteTable(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + NOTE_TABLE + " ("
                    + NOTE_COL_PERSON_ID + " TEXT PRIMARY KEY, "
                    + NOTE_COL_AI_NOTE + " TEXT, "
                    + NOTE_COL_SECRET_NOTE + " TEXT, "
                    + NOTE_COL_UPDATED_AT + " INTEGER NOT NULL)");
        }
    }
}
