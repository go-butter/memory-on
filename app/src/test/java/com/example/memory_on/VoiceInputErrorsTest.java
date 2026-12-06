package com.example.memory_on;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

// SpeechRecognizer 오류 코드가 사용자에게 보일 종류로 묶이는지 확인함.
public class VoiceInputErrorsTest {

    @Test
    public void noMatchAndSpeechTimeout_areNotHeard() {
        assertEquals(VoiceInputErrors.Kind.NOT_HEARD, VoiceInputErrors.kindOf(7));
        assertEquals(VoiceInputErrors.Kind.NOT_HEARD, VoiceInputErrors.kindOf(6));
    }

    @Test
    public void languageErrors_areSeparate() {
        assertEquals(VoiceInputErrors.Kind.LANGUAGE_UNSUPPORTED, VoiceInputErrors.kindOf(12));
        assertEquals(VoiceInputErrors.Kind.LANGUAGE_MISSING, VoiceInputErrors.kindOf(13));
    }

    @Test
    public void insufficientPermissions_isPermission() {
        assertEquals(VoiceInputErrors.Kind.PERMISSION, VoiceInputErrors.kindOf(9));
    }

    @Test
    public void everythingElse_isOther() {
        int[] others = {1, 2, 3, 4, 5, 8, 10, 11, 14, 15, 0, -1, 99};
        for (int code : others) {
            assertEquals("code " + code, VoiceInputErrors.Kind.OTHER, VoiceInputErrors.kindOf(code));
        }
    }
}
