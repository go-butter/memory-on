package com.example.memory_on;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// 서버 inbox의 보호자 요청을 이 폰의 DB에 반영함. 어르신 폰이 기준이라 요청은 "부탁"이고 같은 요청을 두 번 반영해도 안전함.
// 비밀 메모 칸은 건드리지 않음: 새 메모는 비밀 메모 없이 만들고, 고치기는 AI 메모(content)와 updateFromGuardian(비밀 메모를 뺀 칸)만 씀.
// 사람은 이름/호칭 고치기와 지우기만 반영하고 호칭이 겹치면 조용히 건너뜀. 요청 글과 이름을 로그에 찍지 않음: Log 호출이 없음.
public class InboxApplier {

    public static final class Result {
        public final List<String> ackIds = new ArrayList<>();
        public int applied;
    }

    private final MemoRepository memos;
    private final ScheduleRepository schedules;
    private final PeopleRepository people;
    private final Context context;
    private final Set<String> personIds;

    public InboxApplier(MemoRepository memos, ScheduleRepository schedules, PeopleRepository people,
                        Context context, Set<String> personIds) {
        this.memos = memos;
        this.schedules = schedules;
        this.people = people;
        this.context = context;
        this.personIds = personIds;
    }

    public Result apply(JSONArray requests) {
        Result result = new Result();
        for (int i = 0; i < requests.length(); i++) {
            JSONObject request = requests.optJSONObject(i);
            if (request == null) {
                continue;
            }
            String id = request.optString("id", "");
            boolean failed = false;
            JSONObject record = request.optJSONObject("record");
            if (record != null) {
                String kind = request.optString("kind");
                String op = request.optString("op");
                int outcome;
                if ("person".equals(kind)) {
                    outcome = applyPerson(op, record);
                } else if ("memo".equals(kind)) {
                    outcome = applyMemo(op, record);
                } else {
                    outcome = applySchedule(op, record);
                }
                failed = outcome == FAILED;
                if (outcome == CHANGED) {
                    result.applied++;
                }
            }
            if (!failed && !id.isEmpty()) {
                result.ackIds.add(id);
            }
        }
        return result;
    }

    private static final int IGNORED = 0;
    private static final int CHANGED = 1;
    private static final int FAILED = 2;

    private int applyPerson(String op, JSONObject r) {
        String personId = r.optString("id");
        if (!personIds.contains(personId)) {
            return IGNORED;
        }
        if ("delete".equals(op)) {
            if (!people.deletePerson(personId, memos)) {
                return FAILED;
            }
            new SummaryCache(context).delete(personId);
            personIds.remove(personId);
            return CHANGED;
        }
        if ("edit".equals(op)) {
            String name = r.optString("name").trim();
            String honorific = PersonRules.buildHonorific("", r.optString("relation"));
            if (name.isEmpty() || honorific.isEmpty()) {
                return IGNORED;
            }
            try {
                return people.updateNameAndHonorific(personId, name, honorific) ? CHANGED : IGNORED;
            } catch (PeopleRepository.HonorificTakenException e) {
                return IGNORED;
            } catch (IllegalStateException e) {
                return FAILED;
            }
        }
        return IGNORED;
    }

    private int applyMemo(String op, JSONObject r) {
        String memoId = r.optString("id");
        if ("delete".equals(op)) {
            return memos.delete(memoId) ? CHANGED : IGNORED;
        }
        if ("edit".equals(op)) {
            return memos.updateContentOnly(memoId, r.optString("content")) ? CHANGED : IGNORED;
        }
        if ("add".equals(op)) {
            String personId = r.optString("personId");
            if (!personIds.contains(personId) || memos.getById(memoId) != null) {
                return IGNORED;
            }
            MemoItem item = new MemoItem(memoId, personId, r.optInt("year"), r.optInt("month"),
                    r.optInt("day"), r.optString("content"), null, r.optLong("createdAt"), null);
            return memos.insert(item) ? CHANGED : FAILED;
        }
        return IGNORED;
    }

    private int applySchedule(String op, JSONObject r) {
        String scheduleId = r.optString("id");
        if ("delete".equals(op)) {
            return schedules.delete(scheduleId) ? CHANGED : IGNORED;
        }
        if (!"add".equals(op) && !"edit".equals(op)) {
            return IGNORED;
        }
        ScheduleItem item = new ScheduleItem(scheduleId, r.optInt("year"), r.optInt("month"),
                r.optInt("day"), r.optInt("hour"), r.optInt("minute"), r.optString("title"),
                optText(r, "place"), optText(r, "personName"), optText(r, "aiMemo"), null,
                optText(r, "personId"), 0L, 0L);
        if ("edit".equals(op)) {
            return schedules.updateFromGuardian(item) ? CHANGED : IGNORED;
        }
        if (schedules.exists(scheduleId)) {
            return IGNORED;
        }
        return schedules.insert(item) ? CHANGED : FAILED;
    }

    private static String optText(JSONObject r, String key) {
        return r.isNull(key) ? null : r.optString(key, null);
    }
}
