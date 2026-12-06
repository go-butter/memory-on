package com.example.memory_on;

import java.util.ArrayList;
import java.util.List;

// 채팅 메시지 목록을 다루는 작은 함수들임 (android import 없음, JVM test 가능).
public class ChatMessages {

    public static List<ChatMessage> recent(List<ChatMessage> messages, int max) {
        if (max <= 0) {
            return new ArrayList<>();
        }
        int from = Math.max(0, messages.size() - max);
        return new ArrayList<>(messages.subList(from, messages.size()));
    }

    public static boolean canSend(String text, boolean pending) {
        if (pending || text == null) {
            return false;
        }
        return !text.trim().isEmpty();
    }
}
