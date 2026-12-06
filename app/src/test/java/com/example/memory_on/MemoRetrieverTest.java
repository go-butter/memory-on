package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// AI에 붙일 메모 고르기를 확인함: 키워드 맞춤, 조사 떼기, 최근 순, 질문 속 사람 가산점, 개수 한도.
public class MemoRetrieverTest {

    private final List<MemoItem> memos = Arrays.asList(
            new MemoItem("1", "jieun", 2026, 11, 28, "토요일 오후 2시에 지은이랑 점심 먹기로 함", 3L),
            new MemoItem("2", "minjun", 2026, 11, 20, "민준이 초등학교 입학 준비, 가방 사줌", 2L),
            new MemoItem("3", "jieun", 2026, 11, 15, "지은이가 김장 김치 가져옴", 1L));

    private static MemoItem memo(String id, String personId, String content, long createdAt) {
        return new MemoItem(id, personId, 2026, 11, 1, content, createdAt);
    }

    private static List<String> ids(List<MemoItem> list) {
        List<String> out = new ArrayList<>();
        for (MemoItem m : list) {
            out.add(m.getId());
        }
        return out;
    }

    @Test
    public void keywordMatch() {
        assertEquals("2", MemoRetriever.selectForPrompt(memos, "민준이는 요즘 뭐해?", null, 3).get(0).getId());
    }

    @Test
    public void josaStrippedAndRecentFirst() {
        assertEquals("1", MemoRetriever.selectForPrompt(memos, "지은이랑 뭐 하기로 했지?", null, 3).get(0).getId());
    }

    @Test
    public void noKeywordMatchKeepsNewestFirst() {
        List<MemoItem> r = MemoRetriever.selectForPrompt(memos, "아들 생일 언제야?", null, 5);
        assertEquals(Arrays.asList("1", "2", "3"), ids(r));
    }

    @Test
    public void personBonusMovesPersonMemosUp() {
        List<MemoItem> r = MemoRetriever.selectForPrompt(memos, "요즘 별일 없었나?", "minjun", 5);
        assertEquals(Arrays.asList("2", "1", "3"), ids(r));
    }

    @Test
    public void keywordBeatsPersonBonus() {
        List<MemoItem> r = MemoRetriever.selectForPrompt(memos, "지은이 김장", "minjun", 5);
        assertEquals("3", r.get(0).getId());
    }

    @Test
    public void limitTruncates() {
        assertEquals(2, MemoRetriever.selectForPrompt(memos, "요즘 별일 없었나?", null, 2).size());
    }

    @Test
    public void zeroOrNegativeLimitGivesEmpty() {
        assertTrue(MemoRetriever.selectForPrompt(memos, "지은이", null, 0).isEmpty());
        assertTrue(MemoRetriever.selectForPrompt(memos, "지은이", null, -3).isEmpty());
    }

    @Test
    public void sendsAllWhenAtMostLimit() {
        assertEquals(3, MemoRetriever.selectForPrompt(memos, "민준이는 요즘 뭐해?", null, 3).size());
    }

    @Test
    public void emptyOrNullListGivesEmpty() {
        assertTrue(MemoRetriever.selectForPrompt(new ArrayList<>(), "지은이", "jieun", 5).isEmpty());
        assertTrue(MemoRetriever.selectForPrompt(null, "지은이", "jieun", 5).isEmpty());
    }

    @Test
    public void nullOrEmptyQuestionKeepsNewestFirst() {
        assertEquals(Arrays.asList("1", "2", "3"), ids(MemoRetriever.selectForPrompt(memos, null, null, 5)));
        assertEquals(Arrays.asList("1", "2", "3"), ids(MemoRetriever.selectForPrompt(memos, "", null, 5)));
        assertEquals(Arrays.asList("1", "2", "3"), ids(MemoRetriever.selectForPrompt(memos, "   ", null, 5)));
    }

    @Test
    public void nullContentDoesNotCrash() {
        List<MemoItem> list = Arrays.asList(memo("n", "jieun", null, 9L), memos.get(0));
        List<MemoItem> r = MemoRetriever.selectForPrompt(list, "지은이랑", null, 5);
        assertEquals(Arrays.asList("1", "n"), ids(r));
    }

    @Test
    public void keepsWordThatReallyAppearsInMemos() {
        List<MemoItem> list = Arrays.asList(
                memo("a", "p", "고양시 행사에 감", 5L),
                memo("b", "p", "고양이 밥 사줌", 1L));
        assertEquals(Arrays.asList("고양이"), MemoRetriever.keywords(list, "고양이가"));
        assertEquals("b", MemoRetriever.selectForPrompt(list, "고양이가 어디 있어?", null, 5).get(0).getId());
    }

    @Test
    public void wordNotInAnyMemoIsDropped() {
        assertTrue(MemoRetriever.keywords(memos, "공원으로 가자").isEmpty());
    }

    @Test
    public void candidatesExamples() {
        assertEquals(Arrays.asList("지은이랑", "지은이", "지은"), MemoRetriever.candidates("지은이랑"));
        assertEquals(Arrays.asList("병원에서", "병원"), MemoRetriever.candidates("병원에서"));
        assertEquals(Arrays.asList("제주도에", "제주도"), MemoRetriever.candidates("제주도에"));
        assertEquals(Arrays.asList("학교로", "학교"), MemoRetriever.candidates("학교로"));
        assertEquals(Arrays.asList("친구에게서", "친구"), MemoRetriever.candidates("친구에게서"));
        assertEquals(Arrays.asList("작가의", "작가"), MemoRetriever.candidates("작가의"));
        assertEquals(Collections.singletonList("아이"), MemoRetriever.candidates("아이"));
    }

    @Test
    public void tieOrderIsNewestThenId() {
        List<MemoItem> list = Arrays.asList(
                memo("b", "p", "점심", 5L),
                memo("a", "p", "점심", 5L),
                memo("c", "p", "점심", 7L));
        assertEquals(Arrays.asList("c", "a", "b"), ids(MemoRetriever.selectForPrompt(list, "점심", null, 5)));
        List<MemoItem> reversed = new ArrayList<>(list);
        Collections.reverse(reversed);
        assertEquals(Arrays.asList("c", "a", "b"), ids(MemoRetriever.selectForPrompt(reversed, "점심", null, 5)));
    }

    @Test
    public void overLimitPicksByScoreThenRecency() {
        List<MemoItem> list = new ArrayList<>();
        list.add(memo("old", "p", "해산물 먹음", 0L));
        for (int i = 1; i <= 24; i++) {
            list.add(memo("m" + i, "p", "메모 " + i, i));
        }
        List<MemoItem> r = MemoRetriever.selectForPrompt(list, "해산물이 뭐였지?", null, 20);
        assertEquals(20, r.size());
        assertEquals("old", r.get(0).getId());
        assertEquals("m24", r.get(1).getId());
        assertEquals("m6", r.get(19).getId());
    }
}
