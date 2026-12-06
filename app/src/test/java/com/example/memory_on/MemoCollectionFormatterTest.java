package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.memory_on.MemoCollectionFormatter.Field;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// 전체 요약 글 만들기를 확인함: 날짜 표기(올해/다른 해), 같은 날 여러 건, 빈 글 건너뛰기, 두 칸을 섞지 않음.
public class MemoCollectionFormatterTest {

    private static final String EMPTY = "아직 메모가 없어요";

    private MemoItem memo(int year, int month, int day, String content, long createdAt) {
        return memo(year, month, day, content, null, createdAt);
    }

    private MemoItem memo(int year, int month, int day, String content, String secret, long createdAt) {
        return new MemoItem("id_" + createdAt, "person", year, month, day, content, secret,
                createdAt, null);
    }

    @Test
    public void sameYear_monthAndDayOnly() {
        List<String> lines = MemoCollectionFormatter.toLines(
                Arrays.asList(memo(2026, 11, 23, "김장 김치 가져다줬어요", 1L)), 2026, Field.AI);
        assertEquals(Arrays.asList("(11/23) 김장 김치 가져다줬어요"), lines);
    }

    @Test
    public void noZeroPadding() {
        List<String> lines = MemoCollectionFormatter.toLines(
                Arrays.asList(memo(2026, 3, 5, "병원", 1L)), 2026, Field.AI);
        assertEquals("(3/5) 병원", lines.get(0));
    }

    @Test
    public void otherYear_hasYear() {
        List<String> lines = MemoCollectionFormatter.toLines(
                Arrays.asList(memo(2025, 11, 23, "작년 메모", 1L)), 2026, Field.AI);
        assertEquals("(2025/11/23) 작년 메모", lines.get(0));
    }

    @Test
    public void sameDayMultiple_eachHasDateTag() {
        List<MemoItem> memos = Arrays.asList(
                memo(2026, 11, 23, "두 번째", 20L),
                memo(2026, 11, 23, "첫 번째", 10L));
        assertEquals("(11/23) 첫 번째\n(11/23) 두 번째",
                MemoCollectionFormatter.join(null, memos, 2026, Field.AI, EMPTY));
    }

    @Test
    public void emptyList_showsEmptyText() {
        List<MemoItem> memos = new ArrayList<>();
        assertTrue(MemoCollectionFormatter.toLines(memos, 2026, Field.AI).isEmpty());
        assertEquals(EMPTY, MemoCollectionFormatter.join(null, memos, 2026, Field.AI, EMPTY));
        assertEquals(EMPTY, MemoCollectionFormatter.join("  ", memos, 2026, Field.SECRET, EMPTY));
    }

    @Test
    public void newestFirstInput_becomesOldestFirst() {
        List<MemoItem> memos = new ArrayList<>(Arrays.asList(
                memo(2026, 11, 14, "c", 40L),
                memo(2026, 11, 10, "b2", 30L),
                memo(2026, 11, 10, "b1", 20L),
                memo(2025, 12, 31, "a", 10L)));
        List<MemoItem> before = new ArrayList<>(memos);

        List<String> lines = MemoCollectionFormatter.toLines(memos, 2026, Field.AI);

        assertEquals(Arrays.asList("(2025/12/31) a", "(11/10) b1", "(11/10) b2", "(11/14) c"), lines);
        assertEquals(before, memos);
    }

    @Test
    public void aiField_skipsBlankContent_secretOnlyMemo() {
        List<MemoItem> memos = Arrays.asList(
                memo(2026, 11, 10, "", "비번 1234", 10L),
                memo(2026, 11, 11, "   ", null, 20L),
                memo(2026, 11, 12, "산책", null, 30L));
        assertEquals(Arrays.asList("(11/12) 산책"),
                MemoCollectionFormatter.toLines(memos, 2026, Field.AI));
    }

    @Test
    public void secretField_skipsBlankSecret() {
        List<MemoItem> memos = Arrays.asList(
                memo(2026, 11, 10, "병원", "비번 1234", 10L),
                memo(2026, 11, 11, "산책", null, 20L),
                memo(2025, 1, 2, "옛날", "  ", 5L),
                memo(2025, 12, 31, "작년", "작년 비밀", 6L));
        assertEquals(Arrays.asList("(2025/12/31) 작년 비밀", "(11/10) 비번 1234"),
                MemoCollectionFormatter.toLines(memos, 2026, Field.SECRET));
    }

    @Test
    public void secretText_neverInAiSection() {
        List<MemoItem> memos = Arrays.asList(memo(2026, 11, 10, "병원", "비번 1234", 10L));
        String ai = MemoCollectionFormatter.join("AI 노트", memos, 2026, Field.AI, EMPTY);
        assertFalse(ai.contains("비번 1234"));
        String secret = MemoCollectionFormatter.join("비밀 노트", memos, 2026, Field.SECRET, EMPTY);
        assertEquals("비밀 노트\n(11/10) 비번 1234", secret);
        assertFalse(secret.contains("병원"));
    }

    @Test
    public void personNote_comesFirst_withoutDate() {
        List<MemoItem> memos = Arrays.asList(memo(2026, 11, 10, "병원", 10L));
        assertEquals("손녀예요\n(11/10) 병원",
                MemoCollectionFormatter.join(" 손녀예요 ", memos, 2026, Field.AI, EMPTY));
        assertEquals("손녀예요",
                MemoCollectionFormatter.join("손녀예요", new ArrayList<>(), 2026, Field.AI, EMPTY));
    }
}
