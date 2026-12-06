package com.example.memory_on;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

// relay 요청이 실패한 이유(HTTP 상태, 예외)를 사용자에게 보일 글(string resource id)로 바꿈. android 객체를 안 써서 JVM test 가능.
// 응답 글이나 예외 메시지는 다루지 않음.
public final class RelayErrors {

    private RelayErrors() {
    }

    public static int forStatus(int status) {
        if (status == 401) {
            return R.string.ai_chat_error_auth;
        }
        if (status == 400 || status == 413) {
            return R.string.ai_chat_error_bad_request;
        }
        if (status == 502) {
            return R.string.ai_chat_error_server;
        }
        return R.string.ai_chat_error;
    }

    public static int forException(Exception e) {
        if (e instanceof SocketTimeoutException) {
            return R.string.ai_chat_error_timeout;
        }
        if (e instanceof UnknownHostException || e instanceof ConnectException
                || e instanceof NoRouteToHostException) {
            return R.string.ai_chat_error_network;
        }
        return R.string.ai_chat_error;
    }
}
