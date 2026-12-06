package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// 어르신 이름 규칙(공백 정리, 1~20자, 제어 문자)을 확인함. 서버 relay-server/syncRules.test.mjs와 같은 경계를 씀.
public class ElderNameRulesTest {

    @Test
    public void trimsAndKeepsKorean() {
        assertEquals("김갑순", ElderNameRules.normalize("  김갑순 "));
        assertEquals("김갑순", ElderNameRules.normalize("　김갑순　"));
        assertEquals("김 갑순", ElderNameRules.normalize("김 갑순"));
    }

    @Test
    public void oneToTwentyCharsOnly() {
        assertTrue(ElderNameRules.isValid("김"));
        assertTrue(ElderNameRules.isValid("가".repeat(20)));
        assertFalse(ElderNameRules.isValid("가".repeat(21)));
        assertTrue(ElderNameRules.isValid("  " + "가".repeat(20) + "  "));
    }

    @Test
    public void requiredAndNoControlChars() {
        assertNull(ElderNameRules.normalize(null));
        assertNull(ElderNameRules.normalize(""));
        assertNull(ElderNameRules.normalize("   　 "));
        assertNull(ElderNameRules.normalize("김\n갑순"));
        assertNull(ElderNameRules.normalize("김\t갑순"));
        assertNull(ElderNameRules.normalize("김" + (char) 0 + "갑순"));
    }

    @Test
    public void countsCodePointsNotUtf16Units() {
        String emoji = new String(Character.toChars(0x1F600));
        assertTrue(ElderNameRules.isValid(emoji.repeat(20)));
        assertFalse(ElderNameRules.isValid(emoji.repeat(21)));
    }
}
