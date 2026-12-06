package com.example.memory_on;

import android.speech.SpeechRecognizer;

// SpeechRecognizer 오류 코드를 사용자에게 보여 줄 종류로 묶음 (JVM test 가능).
// ERROR_* 상수는 컴파일 때 숫자로 들어가서 test에서 android 코드를 부르지 않음.
public class VoiceInputErrors {

    public enum Kind {
        NOT_HEARD,
        LANGUAGE_UNSUPPORTED,
        LANGUAGE_MISSING,
        PERMISSION,
        OTHER
    }

    public static Kind kindOf(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return Kind.NOT_HEARD;
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                return Kind.LANGUAGE_UNSUPPORTED;
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return Kind.LANGUAGE_MISSING;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return Kind.PERMISSION;
            default:
                return Kind.OTHER;
        }
    }
}
