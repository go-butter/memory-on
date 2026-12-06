package com.example.memory_on;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 누구예요 결과 화면의 메모 요약을 중계 서버(/api/summary)에 물음. 보낼 내용은 호출하는 쪽이 RelayPayloadBuilder.buildSummary로 만들어 넘김.
// 실패는 이유 없이 onFailure()만 부르고 화면은 조용히 가장 최근 메모를 그대로 둠. 서버 요약 prompt를 바꾸면 PROMPT_VERSION을 올려야 저장된 요약이 다시 만들어짐.
// 메모, 요약, 주소, 토큰을 로그에 찍지 않음: Log 호출이 없음.
public class RelaySummarizer {

    static final int PROMPT_VERSION = 1;

    public interface Callback {
        void onSuccess(String summary);

        void onFailure();
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "relay-summarizer");
        t.setDaemon(true);
        return t;
    });

    private final RelayClient client;

    public RelaySummarizer() {
        this(BuildConfig.RELAY_URL, BuildConfig.RELAY_APP_TOKEN);
    }

    RelaySummarizer(String baseUrl, String appToken) {
        this.client = new RelayClient(baseUrl, appToken);
    }

    public boolean isConfigured() {
        return client.isConfigured();
    }

    public void summarize(String body, Callback callback) {
        EXECUTOR.execute(() -> {
            try {
                String json = client.postJson("api/summary", body);
                String summary = ScanCardText.acceptSummary(new JSONObject(json).optString("summary", ""));
                if (summary == null) {
                    callback.onFailure();
                } else {
                    callback.onSuccess(summary);
                }
            } catch (RelayClient.RelayException | JSONException e) {
                callback.onFailure();
            }
        });
    }
}
