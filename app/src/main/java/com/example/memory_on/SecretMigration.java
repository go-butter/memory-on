package com.example.memory_on;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

// 평문으로 남은 비밀 메모를 암호화함. 앱을 켤 때 worker thread에서 부름.
// 접두사("enc1:")가 없는 빈 칸이 아닌 글만 고르고 UPDATE는 읽은 평문과 같을 때만 해서 여러 번 돌려도 같은 결과이며 그 사이에 새로 저장된 글을 덮어쓰지 않음.
// 로그에는 개수만 찍고 글은 찍지 않음.
public class SecretMigration {

    private static final String TAG = "SecretMigration";

    private SecretMigration() {
    }

    public static void run(Context context) {
        int memos = MemoRepository.getInstance(context).encryptLegacySecrets();
        int notes = MemoRepository.getInstance(context).encryptLegacyNoteSecrets();
        int schedules = ScheduleRepository.getInstance(context).encryptLegacySecrets();
        Log.i(TAG, "encrypted rows: memos=" + memos + ", person_notes=" + notes
                + ", schedules=" + schedules + " (-1 = failed, retry next start)");
    }

    static int encryptTable(SQLiteOpenHelper helper, SecretBox box, String table,
                            String idColumn, String secretColumn) {
        SQLiteDatabase db;
        try {
            db = helper.getWritableDatabase();
            db.beginTransaction();
        } catch (SQLiteException e) {
            return -1;
        }
        try {
            String where = secretColumn + " IS NOT NULL AND TRIM(" + secretColumn + ") <> '' AND SUBSTR("
                    + secretColumn + ", 1, " + SecretFormat.PREFIX.length() + ") <> ?";
            List<String[]> rows = new ArrayList<>();
            try (Cursor cursor = db.query(table, new String[]{idColumn, secretColumn}, where,
                    new String[]{SecretFormat.PREFIX}, null, null, null)) {
                while (cursor.moveToNext()) {
                    rows.add(new String[]{cursor.getString(0), cursor.getString(1)});
                }
            }
            int count = 0;
            for (String[] row : rows) {
                ContentValues values = new ContentValues();
                values.put(secretColumn, box.seal(table, row[0], secretColumn, row[1]));
                count += db.update(table, values, idColumn + " = ? AND " + secretColumn + " = ?",
                        new String[]{row[0], row[1]});
            }
            db.setTransactionSuccessful();
            return count;
        } catch (SQLiteException | KeystoreCrypto.CryptoException e) {
            return -1;
        } finally {
            db.endTransaction();
        }
    }
}
