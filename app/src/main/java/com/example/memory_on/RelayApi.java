package com.example.memory_on;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// relay-server의 로그인/연결/동기화 API 호출임. Firebase 로그인 토큰을 Authorization 헤더에 붙이고 주소는 BuildConfig.RELAY_URL임.
// 통신은 background thread에서 하고 결과는 main thread에서 callback으로 줌. AI 채팅(RelayClient, APP_TOKEN)과는 따로임.
// 토큰, 보낸 글, 받은 글, 주소를 로그에 찍지 않음: Log 호출이 없음.
public class RelayApi {

    public interface Callback {
        void onSuccess(JSONObject result);

        void onError(String errorCode, String message);
    }

    private static final int MAX_RESPONSE_BYTES = 64 * 1024;
    public static final int COPY_RESPONSE_BYTES = 1024 * 1024;
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    public static final class Result {
        public final JSONObject json;
        public final String errorCode;

        Result(JSONObject json, String errorCode) {
            this.json = json;
            this.errorCode = errorCode;
        }

        public boolean isOk() {
            return errorCode == null;
        }
    }

    private RelayApi() {
    }

    public static void call(Context context, String method, String path,
                            @Nullable JSONObject body, Callback callback) {
        call(context, method, path, body == null ? null : body.toString(), MAX_RESPONSE_BYTES, callback);
    }

    public static void call(Context context, String method, String path,
                            @Nullable String body, int maxResponseBytes, Callback callback) {
        Context appContext = context.getApplicationContext();
        String baseUrl = BuildConfig.RELAY_URL.trim();
        if (baseUrl.isEmpty()) {
            callback.onError("not_configured", appContext.getString(R.string.relay_error_url));
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.onError("no_token", messageFor(appContext, "no_token"));
            return;
        }
        user.getIdToken(false)
                .addOnSuccessListener(result -> executor.execute(() -> {
                    Result r = request(baseUrl, method, path, body, result.getToken(), maxResponseBytes);
                    if (r.isOk()) {
                        mainHandler.post(() -> callback.onSuccess(r.json));
                    } else {
                        String message = messageFor(appContext, r.errorCode);
                        mainHandler.post(() -> callback.onError(r.errorCode, message));
                    }
                }))
                .addOnFailureListener(e ->
                        callback.onError("network", appContext.getString(R.string.relay_error_network)));
    }

    public static Result callBlocking(Context context, String method, String path,
                                      @Nullable String body, int maxResponseBytes) {
        String baseUrl = BuildConfig.RELAY_URL.trim();
        if (baseUrl.isEmpty()) {
            return new Result(null, "not_configured");
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            return new Result(null, "no_token");
        }
        try {
            String token = Tasks.await(user.getIdToken(false)).getToken();
            return request(baseUrl, method, path, body, token, maxResponseBytes);
        } catch (ExecutionException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return new Result(null, "network");
        }
    }

    private static Result request(String baseUrl, String method, String path, @Nullable String body,
                                  String token, int maxResponseBytes) {
        HttpURLConnection conn = null;
        try {
            String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            conn = (HttpURLConnection) new URL(base + path).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }

            int status = conn.getResponseCode();
            String text = readAll(status < 400 ? conn.getInputStream() : conn.getErrorStream(), maxResponseBytes);
            JSONObject json = text.isEmpty() ? new JSONObject() : new JSONObject(text);
            if (status < 400) {
                return new Result(json, null);
            }
            return new Result(null, json.optString("error", "server_error"));
        } catch (IOException e) {
            return new Result(null, "network");
        } catch (JSONException e) {
            return new Result(null, "bad_response");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(@Nullable InputStream in, int maxBytes) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream input = in) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, n);
                if (buffer.size() > maxBytes) {
                    throw new IOException("response too large");
                }
            }
            return buffer.toString("UTF-8");
        }
    }

    static String messageFor(Context context, String code) {
        int res;
        switch (code) {
            case "no_token":
            case "bad_token":
                res = R.string.relay_error_login;
                break;
            case "no_profile":
                res = R.string.relay_error_no_profile;
                break;
            case "wrong_role":
                res = R.string.relay_error_wrong_role;
                break;
            case "bad_username":
                res = R.string.relay_error_bad_username;
                break;
            case "role_conflict":
                res = R.string.relay_error_role_conflict;
                break;
            case "not_configured":
                res = R.string.relay_error_not_configured;
                break;
            case "bad_code_format":
                res = R.string.link_error_code_format;
                break;
            case "bad_code":
                res = R.string.link_error_code_wrong;
                break;
            case "too_many":
                res = R.string.link_error_too_many;
                break;
            case "no_link":
                res = R.string.link_error_no_link;
                break;
            case "no_person":
                res = R.string.guardian_error_no_person;
                break;
            case "no_record":
                res = R.string.guardian_error_no_record;
                break;
            case "honorific_taken":
                res = R.string.guardian_error_honorific_taken;
                break;
            case "exists":
            case "bad_record":
            case "bad_field":
            case "secret_field":
            case "too_many_records":
                res = R.string.guardian_error_rejected;
                break;
            case "inbox_full":
                res = R.string.guardian_error_inbox_full;
                break;
            default:
                res = R.string.relay_error_server;
                break;
        }
        return context.getString(res);
    }
}
