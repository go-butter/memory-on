package com.example.memory_on;

// 비밀 메모 칸에 저장하는 글의 모양임: "enc1:" + Base64(IV 12 byte + 암호문 + tag 16 byte). 접두사가 없으면 옛 평문임.
// 기록을 다른 사람/칸으로 옮겨 붙이면 풀리지 않게 AAD에 table, id, 칸 이름을 넣음. android import 없음 (JVM test 가능).
public class SecretFormat {

    public static final String PREFIX = "enc1:";
    public static final int IV_BYTES = 12;
    public static final int TAG_BYTES = 16;

    private SecretFormat() {
    }

    public static boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    public static boolean isBlank(String text) {
        return text == null || text.trim().isEmpty();
    }

    public static String payloadText(String stored) {
        return stored.substring(PREFIX.length());
    }

    public static String aad(String table, String id, String field) {
        return table + ":" + id + ":" + field;
    }

    public static byte[] join(byte[] iv, byte[] cipher) {
        byte[] payload = new byte[iv.length + cipher.length];
        System.arraycopy(iv, 0, payload, 0, iv.length);
        System.arraycopy(cipher, 0, payload, iv.length, cipher.length);
        return payload;
    }

    public static boolean isValidPayload(byte[] payload) {
        return payload != null && payload.length >= IV_BYTES + TAG_BYTES;
    }

    public static byte[] ivOf(byte[] payload) {
        byte[] iv = new byte[IV_BYTES];
        System.arraycopy(payload, 0, iv, 0, IV_BYTES);
        return iv;
    }

    public static byte[] cipherOf(byte[] payload) {
        byte[] cipher = new byte[payload.length - IV_BYTES];
        System.arraycopy(payload, IV_BYTES, cipher, 0, cipher.length);
        return cipher;
    }
}
