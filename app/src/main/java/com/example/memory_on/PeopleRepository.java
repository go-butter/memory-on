package com.example.memory_on;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 가족(사람)을 기기 안 SQLite(people.db)에 저장함. embedding, 태어난 해, 얼굴 썸네일은 KeystoreCrypto로 암호화해 저장하고 AAD에 id와 용도를 넣어 다른 칸으로 옮겨 붙이면 풀리지 않게 함. 이름과 호칭은 평문임.
// loadCentroids()는 worker thread에서만 embedding을 풀어 사람별 기준 벡터를 줌. key나 버전 때문에 못 읽는 사람은 비교하지 않고 "다시 등록" 안내 대상으로 알려 줌.
// 이름을 말하는 결과의 기록(scan_log)은 id와 시각만 평문으로 두고 최근 10줄만 남김. 사람을 지우면 그 사람의 얼굴 데이터와 기록을 같이 지움.
// 메서드는 DB와 Keystore를 쓰므로 main thread 밖에서 부를 것. 이름, 호칭, embedding을 로그에 찍지 않음: Log 호출이 없음.
public class PeopleRepository {

    public static final String DEFAULT_DB_NAME = "people.db";
    public static final String ALIGN_VERSION = "5pt";
    public static final String MODEL_VERSION = "mobilefacenet-192-v1";

    private static final int DB_VERSION = 2;
    static final int SCAN_LOG_KEEP = 10;

    private static final String PEOPLE = "people";
    private static final String P_ID = "id";
    private static final String P_NAME = "name";
    private static final String P_HONORIFIC = "honorific";
    private static final String P_RELATION = "relation";
    private static final String P_HONORIFIC_KEY = "honorific_key";
    private static final String P_BIRTH_IV = "birth_iv";
    private static final String P_BIRTH_CIPHER = "birth_cipher";
    private static final String P_THUMB_IV = "thumb_iv";
    private static final String P_THUMB_CIPHER = "thumb_cipher";
    private static final String P_ALIGN_VER = "align_ver";
    private static final String P_MODEL_VER = "model_ver";
    private static final String P_CREATED_AT = "created_at";

    private static final String FACES = "person_faces";
    private static final String F_ID = "id";
    private static final String F_PERSON_ID = "person_id";
    private static final String F_IV = "iv";
    private static final String F_CIPHER = "cipher";
    private static final String F_CREATED_AT = "created_at";

    private static final String SCAN_LOG = "scan_log";
    private static final String S_ID = "id";
    private static final String S_PERSON_ID = "person_id";
    private static final String S_SEEN_AT = "seen_at";

    public static class HonorificTakenException extends Exception {
        public HonorificTakenException() {
            super("honorific taken");
        }
    }

    public static class Centroids {
        public final Map<String, float[]> byPersonId = new LinkedHashMap<>();
        public int unreadable = 0;
        public int outdated = 0;
        public final List<String> notComparableIds = new ArrayList<>();
    }

    public static class RecentScan {
        public final FamilyPerson person;
        public final long seenAtMillis;

        RecentScan(FamilyPerson person, long seenAtMillis) {
            this.person = person;
            this.seenAtMillis = seenAtMillis;
        }
    }

    private static PeopleRepository instance;

    private final DbHelper helper;
    private final KeystoreCrypto crypto;

    public PeopleRepository(Context context, String dbName, KeystoreCrypto crypto) {
        this.helper = new DbHelper(context.getApplicationContext(), dbName);
        this.crypto = crypto;
    }

    public static synchronized PeopleRepository getInstance(Context context) {
        if (instance == null) {
            instance = new PeopleRepository(context, DEFAULT_DB_NAME,
                    new KeystoreCrypto(KeystoreCrypto.DEFAULT_ALIAS));
        }
        return instance;
    }

    public void close() {
        helper.close();
    }

    public static void deleteLegacyTestFile(Context context) {
        File dir = context.getFilesDir();
        new File(dir, "test_people.json").delete();
        new File(dir, "test_people.json.bak").delete();
    }

    public String register(String name, String honorific, String relation, Integer birthYear,
                           List<float[]> embeddings, byte[] thumbnailJpeg, long nowMillis)
            throws HonorificTakenException {
        String id = UUID.randomUUID().toString();
        ContentValues person = new ContentValues();
        List<ContentValues> faces = new ArrayList<>();
        try {
            person.put(P_ID, id);
            person.put(P_NAME, name);
            person.put(P_HONORIFIC, honorific);
            person.put(P_RELATION, relation);
            person.put(P_HONORIFIC_KEY, PersonRules.normalizeKey(honorific));
            if (birthYear != null) {
                KeystoreCrypto.Sealed birth = crypto.encrypt(
                        birthYear.toString().getBytes(StandardCharsets.UTF_8), aad(id, "birth"));
                person.put(P_BIRTH_IV, birth.iv);
                person.put(P_BIRTH_CIPHER, birth.cipher);
            }
            if (thumbnailJpeg != null) {
                KeystoreCrypto.Sealed thumb = crypto.encrypt(thumbnailJpeg, aad(id, "thumb"));
                person.put(P_THUMB_IV, thumb.iv);
                person.put(P_THUMB_CIPHER, thumb.cipher);
            }
            person.put(P_ALIGN_VER, ALIGN_VERSION);
            person.put(P_MODEL_VER, MODEL_VERSION);
            person.put(P_CREATED_AT, nowMillis);

            for (float[] embedding : embeddings) {
                String faceId = UUID.randomUUID().toString();
                KeystoreCrypto.Sealed sealed = crypto.encrypt(
                        KeystoreCrypto.floatsToBytes(embedding), aad(id, "face:" + faceId));
                ContentValues face = new ContentValues();
                face.put(F_ID, faceId);
                face.put(F_PERSON_ID, id);
                face.put(F_IV, sealed.iv);
                face.put(F_CIPHER, sealed.cipher);
                face.put(F_CREATED_AT, nowMillis);
                faces.add(face);
            }
        } catch (KeystoreCrypto.CryptoException e) {
            throw new IllegalStateException("Could not encrypt", e);
        }

        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.insertOrThrow(PEOPLE, null, person);
            for (ContentValues face : faces) {
                db.insertOrThrow(FACES, null, face);
            }
            db.setTransactionSuccessful();
        } catch (SQLiteConstraintException e) {
            throw new HonorificTakenException();
        } catch (SQLiteException e) {
            throw new IllegalStateException("Could not save person", e);
        } finally {
            db.endTransaction();
        }
        return id;
    }

    public boolean updateNameAndHonorific(String id, String name, String honorific)
            throws HonorificTakenException {
        ContentValues values = new ContentValues();
        values.put(P_NAME, name);
        values.put(P_HONORIFIC, honorific);
        values.put(P_RELATION, honorific);
        values.put(P_HONORIFIC_KEY, PersonRules.normalizeKey(honorific));
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            return db.update(PEOPLE, values, P_ID + " = ?", new String[]{id}) > 0;
        } catch (SQLiteConstraintException e) {
            throw new HonorificTakenException();
        } catch (SQLiteException e) {
            throw new IllegalStateException("Could not update person", e);
        }
    }

    public List<FamilyPerson> getAll() {
        List<FamilyPerson> people = new ArrayList<>();
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(PEOPLE, null, null, null, null, null,
                    P_CREATED_AT + " ASC, rowid ASC")) {
                while (cursor.moveToNext()) {
                    people.add(readPerson(cursor));
                }
            }
        } catch (SQLiteException e) {
            people.clear();
        }
        return people;
    }

    public FamilyPerson getById(String id) {
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(PEOPLE, null, P_ID + " = ?", new String[]{id},
                    null, null, null)) {
                if (cursor.moveToFirst()) {
                    return readPerson(cursor);
                }
            }
        } catch (SQLiteException e) {
            return null;
        }
        return null;
    }

    public Integer getBirthYear(String id) {
        byte[][] sealed = readSealed(id, P_BIRTH_IV, P_BIRTH_CIPHER);
        if (sealed == null) {
            return null;
        }
        try {
            byte[] plain = crypto.decrypt(sealed[0], sealed[1], aad(id, "birth"));
            return Integer.valueOf(new String(plain, StandardCharsets.UTF_8));
        } catch (KeystoreCrypto.CryptoException | NumberFormatException e) {
            return null;
        }
    }

    public byte[] getThumbnail(String id) {
        byte[][] sealed = readSealed(id, P_THUMB_IV, P_THUMB_CIPHER);
        if (sealed == null) {
            return null;
        }
        try {
            return crypto.decrypt(sealed[0], sealed[1], aad(id, "thumb"));
        } catch (KeystoreCrypto.CryptoException e) {
            return null;
        }
    }

    public Centroids loadCentroids() {
        Centroids result = new Centroids();
        for (FamilyPerson person : getAll()) {
            if (!ALIGN_VERSION.equals(person.getAlignVersion())
                    || !MODEL_VERSION.equals(person.getModelVersion())) {
                result.outdated++;
                result.notComparableIds.add(person.getId());
                continue;
            }
            List<float[]> embeddings = readEmbeddings(person.getId());
            if (embeddings == null || embeddings.isEmpty()) {
                result.unreadable++;
                result.notComparableIds.add(person.getId());
                continue;
            }
            result.byPersonId.put(person.getId(), FaceMatcher.centroid(embeddings));
        }
        return result;
    }

    public boolean recordScan(String personId, long seenAtMillis) {
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.beginTransaction();
            try {
                ContentValues values = new ContentValues();
                values.put(S_PERSON_ID, personId);
                values.put(S_SEEN_AT, seenAtMillis);
                db.insertOrThrow(SCAN_LOG, null, values);
                db.execSQL("DELETE FROM " + SCAN_LOG + " WHERE " + S_ID + " NOT IN (SELECT "
                        + S_ID + " FROM " + SCAN_LOG + " ORDER BY " + S_SEEN_AT + " DESC, "
                        + S_ID + " DESC LIMIT " + SCAN_LOG_KEEP + ")");
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            return true;
        } catch (SQLiteException e) {
            return false;
        }
    }

    public RecentScan getLatestScan() {
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(SCAN_LOG, null, null, null, null, null,
                    S_SEEN_AT + " DESC, " + S_ID + " DESC", "1")) {
                if (!cursor.moveToFirst()) {
                    return null;
                }
                String personId = cursor.getString(cursor.getColumnIndexOrThrow(S_PERSON_ID));
                long seenAt = cursor.getLong(cursor.getColumnIndexOrThrow(S_SEEN_AT));
                FamilyPerson person = getById(personId);
                return person == null ? null : new RecentScan(person, seenAt);
            }
        } catch (SQLiteException e) {
            return null;
        }
    }

    // scan_log(최대 10줄)에서 사람마다 가장 최근 한 줄만, 최근 순으로 줌. 지워진 사람은 건너뜀.
    public List<RecentScan> getRecentScansByPerson() {
        List<RecentScan> result = new ArrayList<>();
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(SCAN_LOG, null, null, null, null, null,
                    S_SEEN_AT + " DESC, " + S_ID + " DESC")) {
                Set<String> seen = new HashSet<>();
                while (cursor.moveToNext()) {
                    String personId = cursor.getString(cursor.getColumnIndexOrThrow(S_PERSON_ID));
                    if (!seen.add(personId)) {
                        continue;
                    }
                    long seenAt = cursor.getLong(cursor.getColumnIndexOrThrow(S_SEEN_AT));
                    FamilyPerson person = getById(personId);
                    if (person != null) {
                        result.add(new RecentScan(person, seenAt));
                    }
                }
            }
        } catch (SQLiteException e) {
            result.clear();
        }
        return result;
    }

    public boolean deletePerson(String id, MemoRepository memos) {
        if (!memos.deleteAllForPerson(id)) {
            return false;
        }
        return deleteFaceData(id);
    }

    public boolean deleteFaceData(String id) {
        try {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.delete(SCAN_LOG, S_PERSON_ID + " = ?", new String[]{id});
            db.delete(FACES, F_PERSON_ID + " = ?", new String[]{id});
            db.delete(PEOPLE, P_ID + " = ?", new String[]{id});
            return true;
        } catch (SQLiteException e) {
            return false;
        }
    }

    private List<float[]> readEmbeddings(String personId) {
        List<float[]> embeddings = new ArrayList<>();
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(FACES, null, F_PERSON_ID + " = ?",
                    new String[]{personId}, null, null, F_CREATED_AT + " ASC, rowid ASC")) {
                while (cursor.moveToNext()) {
                    String faceId = cursor.getString(cursor.getColumnIndexOrThrow(F_ID));
                    byte[] iv = cursor.getBlob(cursor.getColumnIndexOrThrow(F_IV));
                    byte[] cipher = cursor.getBlob(cursor.getColumnIndexOrThrow(F_CIPHER));
                    byte[] plain = crypto.decrypt(iv, cipher, aad(personId, "face:" + faceId));
                    embeddings.add(KeystoreCrypto.bytesToFloats(plain));
                }
            }
        } catch (SQLiteException e) {
            throw new IllegalStateException("Could not read faces", e);
        } catch (KeystoreCrypto.CryptoException e) {
            return null;
        }
        return embeddings;
    }

    private byte[][] readSealed(String id, String ivColumn, String cipherColumn) {
        try {
            SQLiteDatabase db = helper.getReadableDatabase();
            try (Cursor cursor = db.query(PEOPLE, new String[]{ivColumn, cipherColumn},
                    P_ID + " = ?", new String[]{id}, null, null, null)) {
                if (cursor.moveToFirst() && !cursor.isNull(0) && !cursor.isNull(1)) {
                    return new byte[][]{cursor.getBlob(0), cursor.getBlob(1)};
                }
            }
        } catch (SQLiteException e) {
            return null;
        }
        return null;
    }

    private static String aad(String personId, String purpose) {
        return personId + ":" + purpose;
    }

    private FamilyPerson readPerson(Cursor cursor) {
        return new FamilyPerson(
                cursor.getString(cursor.getColumnIndexOrThrow(P_ID)),
                cursor.getString(cursor.getColumnIndexOrThrow(P_NAME)),
                cursor.getString(cursor.getColumnIndexOrThrow(P_HONORIFIC)),
                cursor.getString(cursor.getColumnIndexOrThrow(P_RELATION)),
                cursor.getString(cursor.getColumnIndexOrThrow(P_ALIGN_VER)),
                cursor.getString(cursor.getColumnIndexOrThrow(P_MODEL_VER)),
                cursor.getLong(cursor.getColumnIndexOrThrow(P_CREATED_AT)));
    }

    private static class DbHelper extends SQLiteOpenHelper {

        DbHelper(Context context, String dbName) {
            super(context, dbName, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + PEOPLE + " ("
                    + P_ID + " TEXT PRIMARY KEY, "
                    + P_NAME + " TEXT NOT NULL, "
                    + P_HONORIFIC + " TEXT NOT NULL, "
                    + P_RELATION + " TEXT NOT NULL, "
                    + P_HONORIFIC_KEY + " TEXT NOT NULL, "
                    + P_BIRTH_IV + " BLOB, "
                    + P_BIRTH_CIPHER + " BLOB, "
                    + P_THUMB_IV + " BLOB, "
                    + P_THUMB_CIPHER + " BLOB, "
                    + P_ALIGN_VER + " TEXT NOT NULL, "
                    + P_MODEL_VER + " TEXT NOT NULL, "
                    + P_CREATED_AT + " INTEGER NOT NULL)");
            db.execSQL("CREATE UNIQUE INDEX idx_people_honorific ON " + PEOPLE
                    + " (" + P_HONORIFIC_KEY + ")");
            db.execSQL("CREATE TABLE " + FACES + " ("
                    + F_ID + " TEXT PRIMARY KEY, "
                    + F_PERSON_ID + " TEXT NOT NULL, "
                    + F_IV + " BLOB NOT NULL, "
                    + F_CIPHER + " BLOB NOT NULL, "
                    + F_CREATED_AT + " INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX idx_faces_person ON " + FACES + " (" + F_PERSON_ID + ")");
            createScanLog(db);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            if (oldVersion < 2) {
                createScanLog(db);
            }
        }

        private static void createScanLog(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE " + SCAN_LOG + " ("
                    + S_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + S_PERSON_ID + " TEXT NOT NULL, "
                    + S_SEEN_AT + " INTEGER NOT NULL)");
            db.execSQL("CREATE INDEX idx_scan_log_person ON " + SCAN_LOG + " (" + S_PERSON_ID + ")");
        }
    }
}
