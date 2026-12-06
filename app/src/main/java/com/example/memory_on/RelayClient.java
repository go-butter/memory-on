package com.example.memory_on;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

// AI 중계 서버(relay-server)에 JSON을 POST함. AI 채팅(/api/ask)과 결과 화면의 메모 요약(/api/summary)이 같이 쓰고 background thread에서만 부를 것.
// 주소와 토큰은 debug BuildConfig에서만 오고 release는 주소가 비어 있어 요청을 보내지 않음.
// 보내는 글, 받은 글, 주소, 토큰을 로그에 찍지 않음: Log 호출이 없음.
public class RelayClient {

    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 22000;
    private static final int MAX_RESPONSE_BYTES = 64 * 1024;

    public static class RelayException extends Exception {
        final int messageResId;

        RelayException(int messageResId) {
            super(null, null, false, false);
            this.messageResId = messageResId;
        }
    }

    private final String baseUrl;
    private final String appToken;

    public RelayClient(String baseUrl, String appToken) {
        this.baseUrl = baseUrl.trim();
        this.appToken = appToken;
    }

    public boolean isConfigured() {
        return !baseUrl.isEmpty();
    }

    public String postJson(String path, String body) throws RelayException {
        if (!isConfigured()) {
            throw new RelayException(R.string.ai_chat_error_not_configured);
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(baseUrl.endsWith("/") ? baseUrl + path : baseUrl + "/" + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("x-app-token", appToken);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
            }

            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new RelayException(RelayErrors.forStatus(status));
            }
            return readAll(conn.getInputStream());
        } catch (IOException e) {
            throw new RelayException(RelayErrors.forException(e));
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = stream.read(buffer)) != -1) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_RESPONSE_BYTES) {
                    throw new IOException("response too large");
                }
            }
            return out.toString("UTF-8");
        }
    }
}
