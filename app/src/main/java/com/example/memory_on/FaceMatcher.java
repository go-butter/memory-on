package com.example.memory_on;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// L2 정규화한 embedding과 사람별 기준 벡터(centroid)의 cosine similarity(= dot product)를 THRESHOLD와 비교해 MatchResult를 만듦.
// THRESHOLD 0.69는 앱 pipeline으로 dev group에서 고르고 test group에서 한 번 확인한 값이라 바꾸면 다시 측정해야 함.
// embedding, 이름, 점수를 로그에 찍지 않음.
public class FaceMatcher {
    public static final float THRESHOLD = 0.69f;

    public static float[] l2Normalize(float[] vector) {
        float sum = 0f;
        for (float v : vector) {
            sum += v * v;
        }
        float norm = (float) Math.sqrt(sum);

        float[] result = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            result[i] = vector[i] / norm;
        }
        return result;
    }

    public static float[] centroid(List<float[]> embeddings) {
        float[] sum = new float[embeddings.get(0).length];
        for (float[] embedding : embeddings) {
            float[] unit = l2Normalize(embedding);
            for (int i = 0; i < sum.length; i++) {
                sum[i] += unit[i];
            }
        }
        return l2Normalize(sum);
    }

    public static float cosineSimilarity(float[] a, float[] b) {
        float dot = 0f;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
        }
        return dot;
    }

    public static MatchResult match(float[] embedding, Map<String, float[]> centroids) {
        if (centroids.isEmpty()) {
            return MatchResult.of(MatchResult.Type.NOBODY_REGISTERED);
        }

        float[] query = l2Normalize(embedding);
        Map<String, Float> scores = new LinkedHashMap<>();
        String bestName = null;
        float bestScore = -1f;
        for (Map.Entry<String, float[]> entry : centroids.entrySet()) {
            float score = cosineSimilarity(query, entry.getValue());
            scores.put(entry.getKey(), score);
            if (score > bestScore) {
                bestScore = score;
                bestName = entry.getKey();
            }
        }

        MatchResult.Type type = bestScore >= THRESHOLD
                ? MatchResult.Type.MATCH
                : MatchResult.Type.UNSURE;
        return new MatchResult(type, bestName, bestScore, scores);
    }
}
