package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

// TTS로 읽을 글 다듬기(이모지 빼기)와 긴 글을 문장 끝에서 나누는 것을 확인함.
public class SpeechTextTest {

    @Test
    public void forSpeech_removesEmojiAndKeepsKorean() {
        assertEquals("안녕하세요, 갑순님! \n저는 기억 비서예요.",
                SpeechText.forSpeech("안녕하세요, 갑순님! 👋\n저는 기억 비서예요."));
    }

    @Test
    public void forSpeech_nullOrEmojiOnly_returnsEmpty() {
        assertEquals("", SpeechText.forSpeech(null));
        assertEquals("", SpeechText.forSpeech("👋"));
    }

    @Test
    public void split_shortText_isOnePart() {
        List<String> parts = SpeechText.split("짧은 글이에요.", 100);
        assertEquals(1, parts.size());
        assertEquals("짧은 글이에요.", parts.get(0));
    }

    @Test
    public void split_longText_cutsAtSentenceEndAndKeepsAllText() {
        List<String> parts = SpeechText.split("첫째 문장이에요. 둘째 문장이에요. 셋째 문장이에요.", 20);
        assertEquals(2, parts.size());
        assertEquals("첫째 문장이에요. 둘째 문장이에요.", parts.get(0));
        assertEquals("셋째 문장이에요.", parts.get(1));
        for (String part : parts) {
            assertTrue(part.length() <= 20);
        }
    }

    @Test
    public void split_noBreakPoint_cutsAtMax() {
        List<String> parts = SpeechText.split("가나다라마바사아자차", 4);
        assertEquals(3, parts.size());
        assertEquals("가나다라", parts.get(0));
        assertEquals("마바사아", parts.get(1));
        assertEquals("자차", parts.get(2));
    }

    @Test
    public void split_emptyOrNull_isEmpty() {
        assertTrue(SpeechText.split("", 10).isEmpty());
        assertTrue(SpeechText.split(null, 10).isEmpty());
    }
}
