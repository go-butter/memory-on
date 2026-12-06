package com.example.memory_on;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// AI 중계 서버(relay-server)에 질문과 메모, 일정을 보내 답을 받음. DB 읽기를 포함해 모든 일이 background thread 하나에서 차례대로 일어남.
// 보내기 전에 NameSubstituter로 이름을 호칭으로 바꾸고 비밀 메모는 읽지 않음. 질문, 메모, 이름, 주소, 토큰을 로그에 찍지 않음: Log 호출이 없음.
public class RelayChatReplier implements ChatReplier {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "relay-chat-replier");
        t.setDaemon(true);
        return t;
    });

    private final Context appContext;
    private final RelayClient client;

    public RelayChatReplier(Context context) {
        this(context, BuildConfig.RELAY_URL, BuildConfig.RELAY_APP_TOKEN);
    }

    RelayChatReplier(Context context, String baseUrl, String appToken) {
        this.appContext = context.getApplicationContext();
        this.client = new RelayClient(baseUrl, appToken);
    }

    @Override
    public void reply(String userText, List<ChatMessage> recent, Callback callback) {
        EXECUTOR.execute(() -> {
            try {
                callback.onSuccess(ask(userText));
            } catch (RelayClient.RelayException e) {
                callback.onFailure(e.messageResId);
            }
        });
    }

    private String ask(String userText) throws RelayClient.RelayException {
        if (!client.isConfigured()) {
            throw new RelayClient.RelayException(R.string.ai_chat_error_not_configured);
        }
        if (userText == null || userText.trim().length() > RelayPayloadBuilder.MAX_QUESTION) {
            throw new RelayClient.RelayException(R.string.ai_chat_error_bad_request);
        }
        return parseAnswer(client.postJson("api/ask", buildBody(userText)));
    }

    String buildBody(String userText) {
        List<FamilyPerson> people = PeopleRepository.getInstance(appContext).getAll();
        Calendar today = Calendar.getInstance();
        return RelayPayloadBuilder.build(userText,
                MemoRepository.getInstance(appContext).getAllForAi(),
                MemoRepository.getInstance(appContext).getAiNotesForAi(),
                ScheduleRepository.getInstance(appContext).getAllForAi(),
                people,
                today.get(Calendar.YEAR), today.get(Calendar.MONTH) + 1,
                today.get(Calendar.DAY_OF_MONTH), ElderProfile.getName(appContext)).toJson();
    }

    private static String parseAnswer(String json) throws RelayClient.RelayException {
        try {
            String answer = new JSONObject(json).optString("answer", "").trim();
            if (answer.isEmpty()) {
                throw new RelayClient.RelayException(R.string.ai_chat_error);
            }
            return answer;
        } catch (JSONException e) {
            throw new RelayClient.RelayException(R.string.ai_chat_error);
        }
    }
}
