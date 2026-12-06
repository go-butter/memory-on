package com.example.memory_on;

import java.io.Serializable;
import java.util.UUID;

public class ChatMessage implements Serializable {

    public enum Role {
        USER, AI
    }

    private static final long serialVersionUID = 1L;

    public final String id;
    public final Role role;
    public final String text;
    public final long createdAtMillis;

    public ChatMessage(String id, Role role, String text, long createdAtMillis) {
        this.id = id;
        this.role = role;
        this.text = text;
        this.createdAtMillis = createdAtMillis;
    }

    public static ChatMessage user(String text) {
        return new ChatMessage(UUID.randomUUID().toString(), Role.USER, text,
                System.currentTimeMillis());
    }

    public static ChatMessage ai(String text) {
        return new ChatMessage(UUID.randomUUID().toString(), Role.AI, text,
                System.currentTimeMillis());
    }
}
