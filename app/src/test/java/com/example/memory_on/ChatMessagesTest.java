package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

// ChatMessages.recent가 최근 메시지만 순서대로 고르고 원래 목록을 바꾸지 않는지 확인함.
public class ChatMessagesTest {

    private List<ChatMessage> messages(int count) {
        List<ChatMessage> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new ChatMessage("id" + i, i % 2 == 0 ? ChatMessage.Role.USER : ChatMessage.Role.AI,
                    "글" + i, i));
        }
        return list;
    }

    @Test
    public void recent_fewerThanMax_returnsAllInOrder() {
        List<ChatMessage> result = ChatMessages.recent(messages(3), 10);
        assertEquals(3, result.size());
        assertEquals("id0", result.get(0).id);
        assertEquals("id2", result.get(2).id);
    }

    @Test
    public void recent_moreThanMax_returnsLastOnes() {
        List<ChatMessage> result = ChatMessages.recent(messages(5), 2);
        assertEquals(2, result.size());
        assertEquals("id3", result.get(0).id);
        assertEquals("id4", result.get(1).id);
    }

    @Test
    public void recent_zeroOrEmpty_returnsEmpty() {
        assertTrue(ChatMessages.recent(messages(3), 0).isEmpty());
        assertTrue(ChatMessages.recent(new ArrayList<ChatMessage>(), 5).isEmpty());
    }

    @Test
    public void recent_doesNotChangeOriginal() {
        List<ChatMessage> original = messages(4);
        List<ChatMessage> result = ChatMessages.recent(original, 2);
        result.clear();
        assertEquals(4, original.size());
    }

    @Test
    public void canSend_blankOrNull_false() {
        assertFalse(ChatMessages.canSend(null, false));
        assertFalse(ChatMessages.canSend("", false));
        assertFalse(ChatMessages.canSend("   \t\n", false));
    }

    @Test
    public void canSend_text_trueUnlessPending() {
        assertTrue(ChatMessages.canSend("안녕", false));
        assertFalse(ChatMessages.canSend("안녕", true));
    }
}
