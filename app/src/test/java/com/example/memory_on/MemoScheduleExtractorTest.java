package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// 메모에서 일정 초안을 뽑는 규칙을 예시 문장으로 확인함: 때(미래/과거), 날짜, 시간, 사람 이음, 장소. 정확도를 잰 것은 아님.
public class MemoScheduleExtractorTest {

    private final MemoScheduleExtractor extractor = new MemoScheduleExtractor();

    private final List<FamilyPerson> people = Arrays.asList(
            person("p1", "이지은", "딸"),
            person("p2", "김민준", "아들"));

    private static FamilyPerson person(String id, String name, String relation) {
        return new FamilyPerson(id, name, relation, relation, "5pt", "mfn", 0L);
    }

    private ScheduleDraft extract(String text) {
        return extractor.extract(text, "p1", "딸 이지은", people, 2026, 11, 29);
    }

    private ScheduleDraft extractOn(String text, int y, int m, int d) {
        return extractor.extract(text, "p1", "딸 이지은", people, y, m, d);
    }

    private void assertDate(ScheduleDraft draft, int y, int m, int d, boolean uncertain) {
        assertEquals(ScheduleDraft.Status.FOUND, draft.getStatus());
        assertEquals(y, draft.getYear());
        assertEquals(m, draft.getMonth());
        assertEquals(d, draft.getDay());
        assertEquals(uncertain, draft.isDateUncertain());
    }

    private void assertTime(ScheduleDraft draft, int hour, int minute) {
        assertEquals(ScheduleDraft.TIME_OK, draft.getTimeState());
        assertEquals(hour, draft.getHour());
        assertEquals(minute, draft.getMinute());
    }

    private void assertNeedPeriod(ScheduleDraft draft, int writtenHour, int minute) {
        assertEquals(ScheduleDraft.TIME_NEED_PERIOD, draft.getTimeState());
        assertEquals(writtenHour, draft.getHour());
        assertEquals(minute, draft.getMinute());
    }

    @Test
    public void ex01_tomorrowAfternoonWithLinkedPerson() {
        ScheduleDraft d = extract("내일 오후 3시에 민준이랑 밥 먹기로 했어");
        assertDate(d, 2026, 11, 30, false);
        assertTime(d, 15, 0);
        assertNull(d.getPersonId());
        assertEquals("민준", d.getPersonName());
        assertEquals("민준이랑 밥 먹기로 했어", d.getTitle());
        assertNull(d.getPlace());
        assertTrue(d.isComplete());
    }

    @Test
    public void ex02_pastMeal_noSuggestion() {
        assertEquals(ScheduleDraft.Status.PAST, extract("어제 먹은 해산물이 맛있었지~").getStatus());
    }

    @Test
    public void ex03_nextWeekTuesdayHospital_timeMissing() {
        ScheduleDraft d = extract("다음 주 화요일에 병원");
        assertDate(d, 2026, 12, 1, false);
        assertEquals(ScheduleDraft.TIME_NONE, d.getTimeState());
        assertEquals("병원", d.getPlace());
        assertEquals("병원", d.getTitle());
        assertEquals("p1", d.getPersonId());
        assertFalse(d.isComplete());
    }

    @Test
    public void ex04_onlyTime_dateAndPeriodUncertain() {
        ScheduleDraft d = extract("3시에 보자");
        assertEquals(ScheduleDraft.Status.FOUND, d.getStatus());
        assertTrue(d.needsDateChoice());
        assertFalse(d.hasDate());
        assertNeedPeriod(d, 3, 0);
        assertEquals("딸 이지은 일정", d.getTitle());
        assertEquals("딸 이지은", d.getPersonName());
    }

    @Test
    public void ex05_lastWeekend_past() {
        assertEquals(ScheduleDraft.Status.PAST, extract("지난 주말에 지은이 왔다 감").getStatus());
    }

    @Test
    public void ex06_dayAfterTomorrowEvening() {
        ScheduleDraft d = extract("모레 저녁 6시에 병원 가야 돼");
        assertDate(d, 2026, 12, 1, false);
        assertTime(d, 18, 0);
        assertEquals("병원", d.getPlace());
        assertEquals("병원 가야 돼", d.getTitle());
    }

    @Test
    public void ex07_thisWeekSaturdayAlreadyPast_rollsForwardUncertain() {
        ScheduleDraft d = extract("이번 주 토요일 오전 10시 반에 지은이랑 시장 가기로 했어");
        assertDate(d, 2026, 12, 5, true);
        assertTime(d, 10, 30);
        assertNull(d.getPersonId());
        assertEquals("지은", d.getPersonName());
        assertEquals("시장", d.getPlace());
        assertTrue(d.needsDateChoice());
    }

    @Test
    public void ex08_thisWeekend_freeTextPerson() {
        ScheduleDraft d = extract("이번 주말에 손녀랑 놀러 가기로 했어");
        assertDate(d, 2026, 11, 29, true);
        assertEquals(ScheduleDraft.TIME_NONE, d.getTimeState());
        assertNull(d.getPersonId());
        assertEquals("손녀", d.getPersonName());
    }

    @Test
    public void ex09_explicitDateAndRelationLink() {
        ScheduleDraft d = extract("12월 5일 오전 9시에 딸이랑 병원 가기로 함");
        assertDate(d, 2026, 12, 5, false);
        assertTime(d, 9, 0);
        assertEquals("p1", d.getPersonId());
        assertEquals("병원", d.getPlace());
    }

    @Test
    public void ex10_todayNoon_nameWithIParticle() {
        ScheduleDraft d = extract("오늘 점심 12시에 지은이한테 전화할 거야");
        assertDate(d, 2026, 11, 29, false);
        assertTime(d, 12, 0);
        assertNull(d.getPersonId());
        assertEquals("지은", d.getPersonName());
        assertEquals("지은이한테 전화할 거야", d.getTitle());
    }

    @Test
    public void ex11_yesterdayMet_past() {
        assertEquals(ScheduleDraft.Status.PAST, extract("어제 지은이랑 만났어").getStatus());
    }

    @Test
    public void ex12_nextWeekWednesdayPlaceAt() {
        ScheduleDraft d = extract("다음 주 수요일 3시에 시장에서 보자");
        assertDate(d, 2026, 12, 2, false);
        assertNeedPeriod(d, 3, 0);
        assertEquals("시장", d.getPlace());
        assertEquals("시장에서 보자", d.getTitle());
    }

    @Test
    public void ex13_dayOfMonthMorning() {
        ScheduleDraft d = extract("30일 아침 8시에 약 받으러 가기로 했어");
        assertDate(d, 2026, 11, 30, false);
        assertTime(d, 8, 0);
        assertEquals("약 받으러 가기로 했어", d.getTitle());
    }

    @Test
    public void ex14_duration_isNotATime() {
        assertEquals(ScheduleDraft.Status.PAST, extract("3시간 걸렸어").getStatus());
        assertEquals(ScheduleDraft.Status.NOTHING, extract("3시간 걸려요").getStatus());
    }

    @Test
    public void ex15_bookedInPastTense_bareDayRollsToNextMonth() {
        ScheduleDraft d = extract("5일에 병원 예약했어");
        assertDate(d, 2026, 12, 5, true);
        assertEquals("병원", d.getPlace());
        assertEquals(ScheduleDraft.TIME_NONE, d.getTimeState());
    }

    @Test
    public void thisWeekSundayWrittenOnSunday_isToday_notUncertain() {
        assertDate(extract("이번 주 일요일 2시 예배"), 2026, 11, 29, false);
    }

    @Test
    public void bareDayBeforeToday_hairSalonBooked_nextMonthUncertain() {
        ScheduleDraft d = extract("15일에 미용실 잡았어");
        assertDate(d, 2026, 12, 15, true);
        assertEquals("미용실", d.getPlace());
    }

    @Test
    public void bareDayToday_isNotUncertain() {
        assertDate(extract("29일 오전 9시에 보자"), 2026, 11, 29, false);
    }

    @Test
    public void bareDayRollsAcrossYearEnd() {
        assertDate(extractOn("3일에 병원 가기로 했어", 2026, 12, 20), 2027, 1, 3, true);
    }

    @Test
    public void explicitMonthDayBeforeToday_isPast() {
        assertEquals(ScheduleDraft.Status.PAST, extract("3월 5일 병원 가기로 했어").getStatus());
    }

    @Test
    public void nonexistentDay_dateStaysUnknown() {
        ScheduleDraft d = extractOn("31일 3시에 보자", 2026, 11, 29);
        assertEquals(ScheduleDraft.Status.FOUND, d.getStatus());
        assertFalse(d.hasDate());
    }

    @Test
    public void nextWeekMondayWrittenOnSunday_isTomorrow() {
        assertDate(extract("다음 주 월요일 9시 반에 보자"), 2026, 11, 30, false);
    }

    @Test
    public void thisWeekendOnWeekday_prefillsSaturday() {
        assertDate(extractOn("이번 주말에 보자 3시", 2026, 11, 25), 2026, 11, 28, true);
    }

    @Test
    public void nextWeekAfterMonthEnd_rollsOver() {
        assertDate(extractOn("다음 주 금요일 2시에 보자", 2026, 12, 30), 2027, 1, 8, false);
    }

    @Test
    public void tomorrowFromMonthEnd_rollsToNextMonth() {
        assertDate(extractOn("내일 오후 2시 병원", 2026, 11, 30), 2026, 12, 1, false);
    }

    @Test
    public void tomorrowFromYearEnd_rollsToNextYear() {
        assertDate(extractOn("내일 오후 2시 병원", 2026, 12, 31), 2027, 1, 1, false);
    }

    @Test
    public void afterTomorrow_andDayAfterThat() {
        assertDate(extract("모레 오후 1시 병원"), 2026, 12, 1, false);
        assertDate(extract("글피 오후 1시 병원"), 2026, 12, 2, false);
    }

    @Test
    public void midnightAndNoon() {
        assertTime(extract("오늘 오전 12시"), 0, 0);
        assertTime(extract("오늘 오후 12시"), 12, 0);
    }

    @Test
    public void minutes_andPeriodWords() {
        assertTime(extract("오늘 오후 3시 20분"), 15, 20);
        assertTime(extract("오늘 점심 1시에 보자"), 13, 0);
        assertTime(extract("오늘 밤 9시에 전화할 거야"), 21, 0);
    }

    @Test
    public void nightOneOclock_periodStaysUncertain() {
        assertNeedPeriod(extract("오늘 밤 1시에 보자"), 1, 0);
    }

    @Test
    public void bareHour_periodAlwaysUncertain() {
        assertNeedPeriod(extract("내일 7시에 약 먹기로 했어"), 7, 0);
        assertNeedPeriod(extract("내일 12시에 보자"), 12, 0);
        assertTime(extract("내일 18시에 보자"), 18, 0);
    }

    @Test
    public void chosenPeriod_resolvesHour() {
        ScheduleDraft d = extract("내일 12시에 보자");
        assertTime(d.withPeriod(false), 0, 0);
        assertTime(d.withPeriod(true), 12, 0);
        assertTime(extract("내일 3시 반에 보자").withPeriod(true), 15, 30);
    }

    @Test
    public void outOfRangeTime_isIgnored() {
        assertEquals(ScheduleDraft.Status.NOTHING, extract("25시에 만나요").getStatus());
        assertEquals(ScheduleDraft.Status.NOTHING, extract("3시 70분에 만나요").getStatus());
    }

    @Test
    public void noDateNoTime_isNothing_notPast() {
        assertEquals(ScheduleDraft.Status.NOTHING, extract("손녀 생일 선물을 고민 중이에요").getStatus());
    }

    @Test
    public void presentTenseWithIssIsNotPast() {
        assertEquals(ScheduleDraft.Status.FOUND, extract("내일 3시에 시간 있어요").getStatus());
    }

    @Test
    public void mixedMemo_usesTheFutureSentence() {
        ScheduleDraft d = extract("어제 병원 갔다 왔어. 내일 오후 2시에 다시 가기로 했어");
        assertDate(d, 2026, 11, 30, false);
        assertTime(d, 14, 0);
    }

    @Test
    public void freeTextName_sameWithAndWithoutTrailingI() {
        String[] texts = {"내일 오후 3시에 지은이랑 보자", "내일 오후 3시에 지은랑 보자",
                "내일 오후 3시에 지은이와 보자", "내일 오후 3시에 지은와 보자",
                "내일 오후 3시에 지은이하고 보자", "내일 오후 3시에 지은이한테 전화할 거야",
                "내일 오후 3시에 지은한테 전화할 거야", "내일 오후 3시에 지은이에게 갈게"};
        for (String text : texts) {
            ScheduleDraft d = extract(text);
            assertNull(text, d.getPersonId());
            assertEquals(text, "지은", d.getPersonName());
        }
        assertEquals("봉순", extract("내일 오후 3시에 봉순이랑 보자").getPersonName());
    }

    @Test
    public void freeTextName_keepsIWhenPartOfName() {
        assertEquals("민이", extract("내일 오후 3시에 민이랑 보자").getPersonName());
        assertEquals("민이", extract("내일 오후 3시에 민이와 보자").getPersonName());
        assertEquals("민이", extract("내일 오후 3시에 민이하고 보자").getPersonName());
        assertEquals("미나이", extract("내일 오후 3시에 미나이와 보자").getPersonName());
        assertEquals("다이", extract("내일 오후 3시에 다이한테 전화할 거야").getPersonName());
    }

    @Test
    public void stripNameSuffix_rule() {
        assertEquals("지은", MemoScheduleExtractor.stripNameSuffix("지은이"));
        assertEquals("지은", MemoScheduleExtractor.stripNameSuffix("지은"));
        assertEquals("민이", MemoScheduleExtractor.stripNameSuffix("민이"));
        assertEquals("이", MemoScheduleExtractor.stripNameSuffix("이"));
        assertEquals("미나이", MemoScheduleExtractor.stripNameSuffix("미나이"));
        assertEquals("abc이", MemoScheduleExtractor.stripNameSuffix("abc이"));
        assertNull(MemoScheduleExtractor.stripNameSuffix(null));
    }

    @Test
    public void registeredNameWithTrailingI_linksFromBothForms() {
        List<FamilyPerson> withI = Arrays.asList(person("p4", "지은이", "친구"), person("p5", "민이", "조카"));
        for (String text : new String[]{"내일 오후 3시에 지은이랑 보자", "내일 오후 3시에 지은이와 보자",
                "내일 오후 3시에 지은와 보자"}) {
            ScheduleDraft d = extractor.extract(text, "p4", "친구 지은이", withI, 2026, 11, 29);
            assertEquals(text, "p4", d.getPersonId());
        }
        ScheduleDraft d = extractor.extract("내일 오후 3시에 민이랑 보자", "p4", "친구 지은이", withI, 2026, 11, 29);
        assertEquals("p5", d.getPersonId());
    }

    @Test
    public void givenNameWithoutSurname_staysFreeText() {
        ScheduleDraft d = extract("내일 오후 3시에 지은이랑 보자");
        assertNull(d.getPersonId());
        assertEquals("지은", d.getPersonName());
    }

    @Test
    public void fullNameExact_linksEvenWithTrailingI() {
        ScheduleDraft d = extract("내일 오후 3시에 이지은이랑 보자");
        assertEquals("p1", d.getPersonId());
        assertEquals("딸 이지은", d.getPersonName());
        ScheduleDraft d2 = extract("내일 오후 3시에 김민준하고 보자");
        assertEquals("p2", d2.getPersonId());
    }

    @Test
    public void sameNameTwoPeople_notLinked() {
        List<FamilyPerson> twins = new ArrayList<>(people);
        twins.add(person("p3", "이지은", "친구"));
        ScheduleDraft d = extractor.extract("내일 오후 3시에 이지은이랑 보자", "p2", "아들 김민준",
                twins, 2026, 11, 29);
        assertNull(d.getPersonId());
        assertEquals("이지은", d.getPersonName());
    }

    @Test
    public void placeWordIsNotAPerson() {
        ScheduleDraft d = extract("내일 오후 3시에 병원이랑 약국 가기로 했어");
        assertEquals("p1", d.getPersonId());
    }

    @Test
    public void samplePersonMemo_hasNoLinkedId() {
        ScheduleDraft d = extractor.extract("내일 오후 3시에 보자", null, "큰딸 샘플", people, 2026, 11, 29);
        assertNull(d.getPersonId());
        assertEquals("큰딸 샘플", d.getPersonName());
    }

    @Test
    public void nullOrBlank_isNothing() {
        assertEquals(ScheduleDraft.Status.NOTHING, extract(null).getStatus());
        assertEquals(ScheduleDraft.Status.NOTHING, extract("   ").getStatus());
    }

    @Test
    public void longMemo_titleIsShortened() {
        ScheduleDraft d = extract("내일 오후 2시에 만나기로 했어요 그리고 케이크도 사 가기로 했어요");
        assertEquals(21, d.getTitle().length());
    }
}
