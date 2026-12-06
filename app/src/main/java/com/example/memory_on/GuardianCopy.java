package com.example.memory_on;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 보호자가 서버에서 받은 어르신 사본임. 화면을 열 때마다 새로 받고 폰에 저장하지 않음. 비밀 메모 칸은 서버에도 없어서 이 class에도 없음.
// 요청 결과는 main thread에서 callback으로 줌. 메모/일정 글과 이름을 로그에 찍지 않음: Log 호출이 없음.
public class GuardianCopy {

    public static class Person {
        public final String id;
        public final String name;
        public final String relation;
        public final String aiNote;

        Person(String id, String name, String relation, String aiNote) {
            this.id = id;
            this.name = name;
            this.relation = relation;
            this.aiNote = aiNote;
        }

        public String getDisplayName() {
            return relation + " " + name;
        }
    }

    public static class Memo {
        public final String id;
        public final String personId;
        public final int year;
        public final int month;
        public final int day;
        public final String content;
        public final long createdAt;

        Memo(String id, String personId, int year, int month, int day, String content, long createdAt) {
            this.id = id;
            this.personId = personId;
            this.year = year;
            this.month = month;
            this.day = day;
            this.content = content;
            this.createdAt = createdAt;
        }
    }

    public static class Schedule {
        public final String id;
        public final String personId;
        public final String personName;
        public final int year;
        public final int month;
        public final int day;
        public final int hour;
        public final int minute;
        public final String title;
        public final String place;
        public final String aiMemo;

        Schedule(String id, String personId, String personName, int year, int month, int day,
                 int hour, int minute, String title, String place, String aiMemo) {
            this.id = id;
            this.personId = personId;
            this.personName = personName;
            this.year = year;
            this.month = month;
            this.day = day;
            this.hour = hour;
            this.minute = minute;
            this.title = title;
            this.place = place;
            this.aiMemo = aiMemo;
        }
    }

    public interface Callback {
        void onLoaded(GuardianCopy copy);

        void onError(String message);
    }

    public final long snapshotAtMs;
    public final List<Person> people = new ArrayList<>();
    public final List<Memo> memos = new ArrayList<>();
    public final List<Schedule> schedules = new ArrayList<>();

    private GuardianCopy(long snapshotAtMs) {
        this.snapshotAtMs = snapshotAtMs;
    }

    public static void load(Context context, String linkId, Callback callback) {
        RelayApi.call(context, "GET", "/api/links/" + linkId + "/copy", (String) null,
                RelayApi.COPY_RESPONSE_BYTES, new RelayApi.Callback() {
                    @Override
                    public void onSuccess(JSONObject result) {
                        callback.onLoaded(parse(result));
                    }

                    @Override
                    public void onError(String errorCode, String message) {
                        callback.onError(message);
                    }
                });
    }

    static GuardianCopy parse(JSONObject json) {
        GuardianCopy copy = new GuardianCopy(json.optLong("snapshotAtMs", 0L));
        JSONArray people = json.optJSONArray("people");
        for (int i = 0; people != null && i < people.length(); i++) {
            JSONObject p = people.optJSONObject(i);
            if (p != null) {
                copy.people.add(new Person(p.optString("id"), p.optString("name"),
                        p.optString("relation"), text(p, "aiNote")));
            }
        }
        JSONArray memos = json.optJSONArray("memos");
        for (int i = 0; memos != null && i < memos.length(); i++) {
            JSONObject m = memos.optJSONObject(i);
            if (m != null) {
                copy.memos.add(new Memo(m.optString("id"), m.optString("personId"), m.optInt("year"),
                        m.optInt("month"), m.optInt("day"), m.optString("content"), m.optLong("createdAt")));
            }
        }
        JSONArray schedules = json.optJSONArray("schedules");
        for (int i = 0; schedules != null && i < schedules.length(); i++) {
            JSONObject s = schedules.optJSONObject(i);
            if (s != null) {
                copy.schedules.add(new Schedule(s.optString("id"), text(s, "personId"), text(s, "personName"),
                        s.optInt("year"), s.optInt("month"), s.optInt("day"), s.optInt("hour"),
                        s.optInt("minute"), s.optString("title"), text(s, "place"), text(s, "aiMemo")));
            }
        }
        Collections.sort(copy.memos, (a, b) -> {
            int byDate = Integer.compare(dateKey(b.year, b.month, b.day), dateKey(a.year, a.month, a.day));
            return byDate != 0 ? byDate : Long.compare(b.createdAt, a.createdAt);
        });
        Collections.sort(copy.schedules, (a, b) -> {
            int byDate = Integer.compare(dateKey(a.year, a.month, a.day), dateKey(b.year, b.month, b.day));
            return byDate != 0 ? byDate : Integer.compare(a.hour * 60 + a.minute, b.hour * 60 + b.minute);
        });
        return copy;
    }

    private static String text(JSONObject json, String key) {
        return json.isNull(key) ? null : json.optString(key, null);
    }

    static int dateKey(int year, int month, int day) {
        return year * 10000 + month * 100 + day;
    }

    public Person findPerson(String id) {
        for (Person p : people) {
            if (p.id.equals(id)) {
                return p;
            }
        }
        return null;
    }

    public Memo findMemo(String id) {
        for (Memo m : memos) {
            if (m.id.equals(id)) {
                return m;
            }
        }
        return null;
    }

    public Schedule findSchedule(String id) {
        for (Schedule s : schedules) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }

    public List<Memo> memosOf(String personId) {
        List<Memo> result = new ArrayList<>();
        for (Memo m : memos) {
            if (m.personId.equals(personId)) {
                result.add(m);
            }
        }
        return result;
    }

    public static void sendChange(Context context, String linkId, String changeJson, RelayApi.Callback callback) {
        RelayApi.call(context, "POST", "/api/links/" + linkId + "/changes", changeJson, 64 * 1024, callback);
    }
}
