package com.example.memory_on;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 어르신 폰의 서버 사본 동기화. 순서: (1) inbox에서 보호자 요청을 받아 (2) 이 폰의 DB에 반영하고 (3) 받았다는 표시(ack)와 함께 전체 목록을 올림.
// 앱을 열 때(MainActivity)와 메모/일정/사람이 바뀐 직후(repository)에 부름. 연결된 적 없으면 서버가 409로 답하고 아무것도 올리지 않으며, 인터넷이 없으면 조용히 끝나고 다음에 전체를 다시 올림.
// 비밀 메모 칸을 읽지 않는 query만 씀. 요청 글, 메모, 이름, 토큰을 로그에 찍지 않음: Log 호출이 없음.
public final class SyncManager {

    private static final int SMALL_RESPONSE_BYTES = 64 * 1024;

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private static boolean running;
    private static boolean pending;
    private static volatile boolean applying;

    private SyncManager() {
    }

    public static void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public static void requestSync(Context context) {
        if (applying) {
            return;
        }
        Context appContext = context.getApplicationContext();
        synchronized (SyncManager.class) {
            if (running) {
                pending = true;
                return;
            }
            running = true;
        }
        executor.execute(() -> loop(appContext));
    }

    private static void loop(Context context) {
        while (true) {
            try {
                syncOnce(context);
            } catch (RuntimeException e) {
                // 한 번 실패해도 다음에 다시 함. 내용은 남기지 않음
            }
            synchronized (SyncManager.class) {
                if (!pending) {
                    running = false;
                    return;
                }
                pending = false;
            }
        }
    }

    private static void syncOnce(Context context) {
        if (!UserSession.ROLE_ELDER.equals(UserSession.getRole(context))) {
            return;
        }
        RelayApi.Result inbox = RelayApi.callBlocking(context, "GET", "/api/inbox", null,
                RelayApi.COPY_RESPONSE_BYTES);
        if (!inbox.isOk()) {
            return;
        }
        JSONArray requests = inbox.json.optJSONArray("requests");

        MemoRepository memos = MemoRepository.getInstance(context);
        ScheduleRepository schedules = ScheduleRepository.getInstance(context);
        PeopleRepository peopleRepo = PeopleRepository.getInstance(context);
        List<FamilyPerson> registered = peopleRepo.getAll();
        Set<String> personIds = new HashSet<>();
        for (FamilyPerson person : registered) {
            personIds.add(person.getId());
        }

        InboxApplier.Result result = new InboxApplier.Result();
        if (requests != null && requests.length() > 0) {
            applying = true;
            try {
                result = new InboxApplier(memos, schedules, peopleRepo, context, personIds)
                        .apply(requests);
                if (result.applied > 0) {
                    registered = peopleRepo.getAll();
                    FamilyDirectory.invalidate();
                }
            } finally {
                applying = false;
            }
        }

        Map<String, String> aiNotes = new HashMap<>();
        for (PersonNote note : memos.getAiNotesForAi()) {
            aiNotes.put(note.getPersonId(), note.getAiNote());
        }
        List<SyncPayload.Person> people = new ArrayList<>();
        for (FamilyPerson person : registered) {
            people.add(new SyncPayload.Person(person.getId(), person.getName(), person.getHonorific(),
                    aiNotes.get(person.getId())));
        }
        String body = SyncPayload.snapshotJson(result.ackIds, people, memos.getAllForAi(),
                schedules.getAllForSync(), ElderProfile.getName(context));
        RelayApi.callBlocking(context, "POST", "/api/snapshot", body, SMALL_RESPONSE_BYTES);

        if (result.applied > 0) {
            mainHandler.post(() -> {
                for (Runnable listener : listeners) {
                    listener.run();
                }
            });
        }
    }
}
