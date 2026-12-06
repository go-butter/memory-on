package com.example.memory_on;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

// 어르신 가입 입력 확인(아이디 정리, 비밀번호 길이, 두 번 입력이 같은지)을 확인함.
public class PasswordRulesTest {

    @Test
    public void goodInputHasNoError() {
        assertEquals(0, PasswordRules.errorFor("kim1234", "12345678", "12345678"));
    }

    @Test
    public void usernameIsNormalizedBeforeChecking() {
        assertEquals(0, PasswordRules.errorFor("  KimHalmeoni ", "12345678", "12345678"));
    }

    @Test
    public void shortPasswordIsRejected() {
        assertEquals(R.string.account_error_password_short,
                PasswordRules.errorFor("kim1234", "1234567", "1234567"));
    }

    @Test
    public void differentPasswordsAreRejected() {
        assertEquals(R.string.account_error_password_mismatch,
                PasswordRules.errorFor("kim1234", "12345678", "12345679"));
    }

    @Test
    public void liveMatchIsHiddenUntilPasswordIsLongEnoughAndAgainIsNotEmpty() {
        assertEquals(0, PasswordRules.liveMatchFor("1234567", "1234567"));
        assertEquals(0, PasswordRules.liveMatchFor("12345678", ""));
        assertEquals(0, PasswordRules.liveMatchFor("12345678", null));
        assertEquals(0, PasswordRules.liveMatchFor(null, "12345678"));
    }

    @Test
    public void liveMatchSaysSameOrDifferent() {
        assertEquals(R.string.password_match_same, PasswordRules.liveMatchFor("12345678", "12345678"));
        assertEquals(R.string.password_match_different, PasswordRules.liveMatchFor("12345678", "1234567"));
    }

    @Test
    public void usernameIsCheckedFirst() {
        assertEquals(R.string.account_error_username,
                PasswordRules.errorFor("ab", "12345678", "12345678"));
        assertEquals(R.string.account_error_username,
                PasswordRules.errorFor(null, "12345678", "12345678"));
    }
}
