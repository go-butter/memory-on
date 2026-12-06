package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

// SummaryCache.fingerprint가 같은 메모에는 같은 값이고 글, 개수, 시각, 호칭, prompt 버전이 바뀌면 달라지는지 확인함.
// 파일 읽기/쓰기는 Context가 필요해서 androidTest의 SummaryCacheFileTest가 확인함.
public class SummaryCacheTest {

    private static List<RelayPayload.Memo> memos(String text) {
        return Arrays.asList(new RelayPayload.Memo("2026-11-28", "딸", text),
                new RelayPayload.Memo("2026-11-20", "딸", "예전 메모"));
    }

    @Test
    public void fingerprintIsStableAndDetectsChanges() {
        String base = SummaryCache.fingerprint(2, 1000L, memos("내용"));
        assertEquals(base, SummaryCache.fingerprint(2, 1000L, memos("내용")));
        assertFalse(base.equals(SummaryCache.fingerprint(2, 1000L, memos("고친 내용"))));
        assertFalse(base.equals(SummaryCache.fingerprint(3, 1000L, memos("내용"))));
        assertFalse(base.equals(SummaryCache.fingerprint(2, 2000L, memos("내용"))));
        List<RelayPayload.Memo> renamed = Arrays.asList(new RelayPayload.Memo("2026-11-28", "큰딸", "내용"),
                new RelayPayload.Memo("2026-11-20", "큰딸", "예전 메모"));
        assertFalse(base.equals(SummaryCache.fingerprint(2, 1000L, renamed)));
    }

    @Test
    public void promptVersionIsPartOfFingerprint() {
        String v1 = SummaryCache.fingerprint(1, 2, 1000L, memos("내용"));
        String v2 = SummaryCache.fingerprint(2, 2, 1000L, memos("내용"));
        assertFalse(v1.equals(v2));
        assertEquals(SummaryCache.fingerprint(RelaySummarizer.PROMPT_VERSION, 2, 1000L, memos("내용")),
                SummaryCache.fingerprint(2, 1000L, memos("내용")));
    }
}
