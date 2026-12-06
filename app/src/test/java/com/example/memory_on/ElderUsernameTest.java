package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// 어르신 아이디 정리(trim, 소문자)와 규칙, 가짜 주소 만들기를 확인함. 기본 locale에 기대지 않는지도 봄.
public class ElderUsernameTest {

    @Test
    public void normalizeTrimsAndLowercases() {
        assertEquals("kimhalmeoni", ElderUsername.normalize("KimHalmeoni "));
        assertEquals("abc123", ElderUsername.normalize("\tABC123\n"));
        assertEquals("", ElderUsername.normalize(null));
    }

    @Test
    public void normalizeDoesNotDependOnDefaultLocale() {
        java.util.Locale old = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(new java.util.Locale("tr", "TR"));
            assertEquals("kimi1234", ElderUsername.normalize("KIMI1234"));
        } finally {
            java.util.Locale.setDefault(old);
        }
    }

    @Test
    public void validUsernames() {
        assertTrue(ElderUsername.isValid("abcd"));
        assertTrue(ElderUsername.isValid("1234"));
        assertTrue(ElderUsername.isValid("kim1234"));
        assertTrue(ElderUsername.isValid("abcdefghij0123456789"));
    }

    @Test
    public void invalidUsernames() {
        assertFalse(ElderUsername.isValid(null));
        assertFalse(ElderUsername.isValid(""));
        assertFalse(ElderUsername.isValid("abc"));
        assertFalse(ElderUsername.isValid("abcdefghij01234567890"));
        assertFalse(ElderUsername.isValid("Kim1234"));
        assertFalse(ElderUsername.isValid("kim 1234"));
        assertFalse(ElderUsername.isValid("kim_1234"));
        assertFalse(ElderUsername.isValid("kim-1234"));
        assertFalse(ElderUsername.isValid("kim@1234"));
        assertFalse(ElderUsername.isValid("김할머니1"));
        assertFalse(ElderUsername.isValid("ｋｉｍ１２３４"));
    }

    @Test
    public void authEmailUsesTheFixedReservedDomain() {
        assertEquals("kim1234@nuguyeyo.invalid", ElderUsername.toAuthEmail("kim1234"));
        assertTrue(ElderUsername.AUTH_DOMAIN.endsWith(".invalid"));
    }

    @Test
    public void idComesBackFromAuthEmail() {
        assertEquals("kim1234", ElderUsername.fromAuthEmail("kim1234@nuguyeyo.invalid"));
        assertEquals("kim1234", ElderUsername.fromAuthEmail(ElderUsername.toAuthEmail("kim1234")));
        assertNull(ElderUsername.fromAuthEmail(null));
        assertNull(ElderUsername.fromAuthEmail("kim1234@gmail.com"));
        assertNull(ElderUsername.fromAuthEmail("ab@nuguyeyo.invalid"));
    }
}
