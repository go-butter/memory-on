package com.example.memory_on;

import android.content.Context;

import java.util.Collections;
import java.util.Map;

// FaceMatcher의 결과 종류(MATCH, UNSURE, NO_FACE, MULTIPLE_FACES, NOBODY_REGISTERED, REGISTRATION_UNREADABLE, 오류)와 최고 후보/점수를 담음.
// MATCH일 때만 이름을 말함. REGISTRATION_UNREADABLE은 등록된 사람이 있지만 key나 버전 때문에 읽을 수 없는 경우임.
public class MatchResult {

    public enum Type {
        MATCH,
        UNSURE,
        NO_FACE,
        MULTIPLE_FACES,
        NOBODY_REGISTERED,
        REGISTRATION_UNREADABLE,
        CAMERA_ERROR,
        ANALYSIS_ERROR
    }

    public final Type type;
    public final String bestName;
    public final float bestScore;
    public final Map<String, Float> scores;

    MatchResult(Type type, String bestName, float bestScore, Map<String, Float> scores) {
        this.type = type;
        this.bestName = bestName;
        this.bestScore = bestScore;
        this.scores = scores;
    }

    public static MatchResult of(Type type) {
        return new MatchResult(type, null, 0f, Collections.emptyMap());
    }

    public String getMessage(Context context) {
        switch (type) {
            case MATCH:
                return context.getString(R.string.result_match, bestName);
            case UNSURE:
                return context.getString(R.string.result_unsure);
            case NO_FACE:
                return context.getString(R.string.result_no_face);
            case MULTIPLE_FACES:
                return context.getString(R.string.result_multiple_faces);
            case NOBODY_REGISTERED:
                return context.getString(R.string.result_nobody_registered);
            case REGISTRATION_UNREADABLE:
                return context.getString(R.string.result_unreadable);
            case CAMERA_ERROR:
                return context.getString(R.string.error_camera);
            case ANALYSIS_ERROR:
            default:
                return context.getString(R.string.error_analysis);
        }
    }
}
