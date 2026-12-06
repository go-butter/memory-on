package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// 보호자 연결 코드(6자리)와 QR 글의 모양 확인, 다른 앱의 QR을 거절하는지 확인함.
public class LinkCodeTest {

    @Test
    public void sixDigitsAreValid() {
        assertTrue(LinkCode.isValid("123456"));
        assertTrue(LinkCode.isValid("000000"));
    }

    @Test
    public void wrongLengthOrCharactersAreInvalid() {
        assertFalse(LinkCode.isValid(null));
        assertFalse(LinkCode.isValid(""));
        assertFalse(LinkCode.isValid("12345"));
        assertFalse(LinkCode.isValid("1234567"));
        assertFalse(LinkCode.isValid("12a456"));
        assertFalse(LinkCode.isValid("12 456"));
    }

    @Test
    public void qrTextRoundTrips() {
        assertEquals("123456", LinkCode.fromQrText(LinkCode.toQrText("123456")));
        assertEquals("123456", LinkCode.fromQrText("  memoryon:link:123456\n"));
    }

    @Test
    public void otherQrCodesAreRejected() {
        assertNull(LinkCode.fromQrText(null));
        assertNull(LinkCode.fromQrText("123456"));
        assertNull(LinkCode.fromQrText("https://example.com/123456"));
        assertNull(LinkCode.fromQrText("memoryon:link:12345"));
        assertNull(LinkCode.fromQrText("memoryon:link:12345a"));
        assertNull(LinkCode.fromQrText("memoryon:link:1234567"));
    }

    @Test
    public void displayGroupsByThree() {
        assertEquals("123 456", LinkCode.display("123456"));
    }
}
