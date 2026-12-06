package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

// AI로 보내기 전 이름을 "[호칭]"으로 바꾸는 규칙을 확인함: 이름 전체/성을 뺀 이름/"이", 겹치는 이름, 어르신 본인 이름.
public class NameSubstituterTest {

    private static FamilyPerson person(String id, String name, String honorific) {
        return new FamilyPerson(id, name, honorific, honorific, "5pt", "m", 0L);
    }

    private static NameSubstituter of(FamilyPerson... people) {
        List<FamilyPerson> list = new ArrayList<>();
        for (FamilyPerson p : people) {
            list.add(p);
        }
        return new NameSubstituter(list);
    }

    @Test
    public void example1_questionWithGivenNameAndParticle() {
        NameSubstituter s = of(person("a", "이지은", "딸"));
        assertEquals("[딸]랑 뭐 먹었지?", s.apply("지은이랑 뭐 먹었지?"));
    }

    @Test
    public void example2_fullNameWithI() {
        NameSubstituter s = of(person("a", "이지은", "딸"));
        assertEquals("[딸] 해산물을 먹었음", s.apply("이지은이 해산물을 먹었음"));
    }

    @Test
    public void example3_givenNameWithGa() {
        NameSubstituter s = of(person("a", "이지은", "딸"));
        assertEquals("[딸]가 왔다", s.apply("지은이가 왔다"));
    }

    @Test
    public void example4_oneCharGivenNameOnlyWithI() {
        NameSubstituter s = of(person("a", "이준", "아들"));
        assertEquals("[아들]랑 밥 먹었다", s.apply("준이랑 밥 먹었다"));
        assertEquals("[아들] 왔다", s.apply("이준 왔다"));
        assertEquals("준비 끝", s.apply("준비 끝"));
    }

    @Test
    public void example5_sharedGivenNameBecomesNeutral() {
        NameSubstituter s = of(person("a", "이지은", "딸"), person("b", "박지은", "며느리"));
        assertEquals("[가족]랑 갔다", s.apply("지은이랑 갔다"));
        assertEquals("[딸] / [며느리]", s.apply("이지은 / 박지은"));
    }

    @Test
    public void overRedaction_nameInsideOtherWord_isAcceptedTradeOff() {
        NameSubstituter s = of(person("a", "김하나", "손녀"));
        assertEquals("[손녀]도 없다", s.apply("하나도 없다"));
    }

    @Test
    public void honorificContainingNameIsNotSent() {
        NameSubstituter s = of(person("a", "이지은", "지은 엄마"));
        assertEquals("가족", s.labelOf("a"));
        assertFalse(s.apply("지은이 왔다").contains("지은"));
    }

    @Test
    public void labelIsHonorificAndMentionsWorks() {
        NameSubstituter s = of(person("a", "이지은", "딸"), person("b", "김민준", "아들"));
        assertEquals("딸", s.labelOf("a"));
        assertTrue(s.mentions("민준이 언제 와?", "b"));
        assertFalse(s.mentions("민준이 언제 와?", "a"));
    }

    @Test
    public void replacedTextIsNotReplacedAgain() {
        NameSubstituter s = of(person("a", "이딸기", "딸"));
        assertEquals("[딸]", s.apply("이딸기"));
    }

    @Test
    public void nullAndEmpty() {
        NameSubstituter s = of(person("a", "이지은", "딸"));
        assertNull(s.apply(null));
        assertEquals("", s.apply(""));
        assertNull(s.labelOf("zzz"));
    }

    private static NameSubstituter withElder(String elderName, FamilyPerson... people) {
        List<FamilyPerson> list = new ArrayList<>();
        for (FamilyPerson p : people) {
            list.add(p);
        }
        return new NameSubstituter(list, elderName);
    }

    @Test
    public void elderName_fullGivenAndParticleBecomeElderLabel() {
        NameSubstituter s = withElder("김갑순", person("a", "이지은", "딸"));
        assertEquals("[어르신] 병원 갔다. [어르신] 약", s.apply("갑순이 병원 갔다. 김갑순 약"));
    }

    @Test
    public void elderName_andFamilyNamesAreReplacedTogether() {
        NameSubstituter s = withElder("김갑순", person("a", "이지은", "딸"));
        assertEquals("[딸]랑 [어르신]", s.apply("지은이랑 갑순이"));
    }

    @Test
    public void elderName_sameAsFamilyMemberFallsBackToFamilyLabel() {
        NameSubstituter s = withElder("김갑순", person("a", "김갑순", "딸"));
        assertEquals("[가족]", s.apply("갑순"));
        assertEquals("[가족]", s.apply("김갑순"));
    }

    @Test
    public void elderName_blankOrMissingChangesNothing() {
        for (String blank : new String[]{null, "", "   "}) {
            NameSubstituter s = withElder(blank, person("a", "이지은", "딸"));
            assertEquals("갑순이 병원", s.apply("갑순이 병원"));
        }
    }

    @Test
    public void elderName_oneCharNameOnlyReplacedWithI() {
        NameSubstituter s = withElder("갑");
        assertEquals("[어르신]가 갔다 갑옷", s.apply("갑이가 갔다 갑옷"));
    }

    @Test
    public void elderName_doesNotChangeFamilyLabels() {
        NameSubstituter s = withElder("김갑순", person("a", "이지은", "딸"));
        assertEquals("딸", s.labelOf("a"));
        assertNull(s.labelOf("zzz"));
    }
}
