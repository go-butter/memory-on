package com.example.memory_on;

import static org.junit.Assert.assertEquals;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import org.junit.Test;

// relay 요청 실패(HTTP 상태, 예외)가 사용자에게 보일 글로 바뀌는지 확인함.
public class RelayErrorsTest {

    @Test
    public void statusCodes() {
        assertEquals(R.string.ai_chat_error_auth, RelayErrors.forStatus(401));
        assertEquals(R.string.ai_chat_error_bad_request, RelayErrors.forStatus(400));
        assertEquals(R.string.ai_chat_error_bad_request, RelayErrors.forStatus(413));
        assertEquals(R.string.ai_chat_error_server, RelayErrors.forStatus(502));
        assertEquals(R.string.ai_chat_error, RelayErrors.forStatus(500));
    }

    @Test
    public void exceptions() {
        assertEquals(R.string.ai_chat_error_timeout, RelayErrors.forException(new SocketTimeoutException()));
        assertEquals(R.string.ai_chat_error_network, RelayErrors.forException(new UnknownHostException()));
        assertEquals(R.string.ai_chat_error_network, RelayErrors.forException(new ConnectException()));
        assertEquals(R.string.ai_chat_error, RelayErrors.forException(new IOException()));
    }
}
