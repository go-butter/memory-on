package com.example.memory_on;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// 비밀 메모 저장 글의 모양("enc1:" 접두사, AAD 만들기, 빈 글 판단)을 확인함.
public class SecretFormatTest {

    @Test
    public void isEncrypted_onlyForPrefix() {
        assertTrue(SecretFormat.isEncrypted("enc1:AAAA"));
        assertTrue(SecretFormat.isEncrypted("enc1:"));
        assertFalse(SecretFormat.isEncrypted("plain text"));
        assertFalse(SecretFormat.isEncrypted("ENC1:AAAA"));
        assertFalse(SecretFormat.isEncrypted(" enc1:AAAA"));
        assertFalse(SecretFormat.isEncrypted(""));
        assertFalse(SecretFormat.isEncrypted(null));
    }

    @Test
    public void payloadText_dropsPrefix() {
        assertEquals("QUJD", SecretFormat.payloadText("enc1:QUJD"));
        assertEquals("", SecretFormat.payloadText("enc1:"));
    }

    @Test
    public void isBlank_nullEmptyAndSpaces() {
        assertTrue(SecretFormat.isBlank(null));
        assertTrue(SecretFormat.isBlank(""));
        assertTrue(SecretFormat.isBlank("  \n"));
        assertFalse(SecretFormat.isBlank(" a "));
    }

    @Test
    public void aad_hasTableIdAndField() {
        assertEquals("memos:id1:secret_memo", SecretFormat.aad("memos", "id1", "secret_memo"));
        assertEquals("person_notes:p1:secret_note",
                SecretFormat.aad("person_notes", "p1", "secret_note"));
        assertFalse(SecretFormat.aad("memos", "id1", "secret_memo")
                .equals(SecretFormat.aad("schedules", "id1", "secret_memo")));
        assertFalse(SecretFormat.aad("memos", "id1", "secret_memo")
                .equals(SecretFormat.aad("memos", "id2", "secret_memo")));
    }

    @Test
    public void joinAndSplit_roundTrip() {
        byte[] iv = new byte[SecretFormat.IV_BYTES];
        for (int i = 0; i < iv.length; i++) {
            iv[i] = (byte) (i + 1);
        }
        byte[] cipher = new byte[SecretFormat.TAG_BYTES + 5];
        for (int i = 0; i < cipher.length; i++) {
            cipher[i] = (byte) (100 + i);
        }
        byte[] payload = SecretFormat.join(iv, cipher);
        assertTrue(SecretFormat.isValidPayload(payload));
        assertArrayEquals(iv, SecretFormat.ivOf(payload));
        assertArrayEquals(cipher, SecretFormat.cipherOf(payload));
    }

    @Test
    public void isValidPayload_rejectsShortOrNull() {
        assertFalse(SecretFormat.isValidPayload(null));
        assertFalse(SecretFormat.isValidPayload(new byte[0]));
        assertFalse(SecretFormat.isValidPayload(
                new byte[SecretFormat.IV_BYTES + SecretFormat.TAG_BYTES - 1]));
        assertTrue(SecretFormat.isValidPayload(
                new byte[SecretFormat.IV_BYTES + SecretFormat.TAG_BYTES]));
    }
}
