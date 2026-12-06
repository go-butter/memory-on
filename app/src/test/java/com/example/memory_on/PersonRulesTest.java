package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// 가족 등록 규칙을 확인함: 호칭 만들기, 공백 무시한 같은 호칭 비교, 같은 이름 안내.
public class PersonRulesTest {

    @Test
    public void buildHonorific_joinsQualifierAndRelation() {
        assertEquals("둘째 손자", PersonRules.buildHonorific("둘째", "손자"));
    }

    @Test
    public void buildHonorific_withoutQualifierIsRelationOnly() {
        assertEquals("손자", PersonRules.buildHonorific("", "손자"));
        assertEquals("손자", PersonRules.buildHonorific("   ", "  손자 "));
        assertEquals("손자", PersonRules.buildHonorific(null, "손자"));
    }

    @Test
    public void buildHonorific_squeezesInnerSpaces() {
        assertEquals("서울 손자", PersonRules.buildHonorific("  서울 ", "손자"));
        assertEquals("큰 딸", PersonRules.buildHonorific("큰", "딸"));
        assertEquals("a b 손자", PersonRules.buildHonorific("a   b", "손자"));
    }

    @Test
    public void normalizeKey_ignoresEveryKindOfSpace() {
        assertEquals("둘째손자", PersonRules.normalizeKey(" 둘째  손자 "));
        assertEquals("둘째손자", PersonRules.normalizeKey("둘째 손자"));
        assertEquals("둘째손자", PersonRules.normalizeKey("둘째　손자"));
        assertEquals("둘째손자", PersonRules.normalizeKey("둘째\t손자\n"));
    }

    @Test
    public void normalizeKey_mergesDecomposedHangulAndLowercases() {
        assertEquals(PersonRules.normalizeKey("한"), PersonRules.normalizeKey("한"));
        assertEquals("abc", PersonRules.normalizeKey("A B c"));
    }

    @Test
    public void normalizeKey_nullIsEmpty() {
        assertEquals("", PersonRules.normalizeKey(null));
    }

    @Test
    public void isHonorificTaken_sameAfterSpaceNormalization() {
        List<String> existing = Arrays.asList("큰딸", "둘째 손자");
        assertTrue(PersonRules.isHonorificTaken("큰 딸", existing));
        assertTrue(PersonRules.isHonorificTaken("둘째손자", existing));
        assertFalse(PersonRules.isHonorificTaken("첫째 손자", existing));
        assertFalse(PersonRules.isHonorificTaken("손자", existing));
    }

    @Test
    public void isHonorificTaken_emptyIsNeverTaken() {
        assertFalse(PersonRules.isHonorificTaken("", Arrays.asList("큰딸")));
        assertFalse(PersonRules.isHonorificTaken("   ", Collections.singletonList("")));
    }

    @Test
    public void isNameTaken_allowsDetectionButNotBlocking() {
        List<String> existing = Arrays.asList("지은", "민준");
        assertTrue(PersonRules.isNameTaken("지은", existing));
        assertTrue(PersonRules.isNameTaken(" 지 은 ", existing));
        assertFalse(PersonRules.isNameTaken("순애", existing));
        assertFalse(PersonRules.isNameTaken("지은", Collections.<String>emptyList()));
    }

    @Test
    public void birthYear_roundTrip() {
        assertEquals(1950, PersonRules.birthYearFromAge(76, 2026));
        assertEquals(76, PersonRules.ageFromBirthYear(1950, 2026));
    }
}
