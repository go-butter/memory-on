package com.example.memory_on;

import android.util.Base64;

import java.nio.charset.StandardCharsets;

// 비밀 메모 글을 저장 글("enc1:...")로 바꾸고 되돌림. key는 KeystoreCrypto의 메모용 alias임.
// 빈 글은 null(암호화하지 않음)이고 암호화에 실패하면 예외임 (평문으로 저장하지 않음). 풀 때 key가 없거나 tag가 안 맞으면 예외이고 지우거나 고쳐 쓰지 않음.
// 로그에 평문을 찍지 않음: Log 호출이 없음. Keystore를 써서 막힐 수 있으니 main thread 밖에서 부를 것.
public class SecretBox {

    private final KeystoreCrypto crypto;

    public SecretBox(KeystoreCrypto crypto) {
        this.crypto = crypto;
    }

    public static SecretBox forMemos() {
        return new SecretBox(new KeystoreCrypto(KeystoreCrypto.MEMO_ALIAS));
    }

    public String seal(String table, String id, String field, String plain)
            throws KeystoreCrypto.CryptoException {
        if (SecretFormat.isBlank(plain)) {
            return null;
        }
        KeystoreCrypto.Sealed sealed = crypto.encrypt(plain.getBytes(StandardCharsets.UTF_8),
                SecretFormat.aad(table, id, field));
        byte[] payload = SecretFormat.join(sealed.iv, sealed.cipher);
        return SecretFormat.PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP);
    }

    public String open(String table, String id, String field, String stored)
            throws KeystoreCrypto.CryptoException {
        if (SecretFormat.isBlank(stored)) {
            return null;
        }
        if (!SecretFormat.isEncrypted(stored)) {
            return stored;
        }
        byte[] payload;
        try {
            payload = Base64.decode(SecretFormat.payloadText(stored), Base64.NO_WRAP);
        } catch (IllegalArgumentException e) {
            throw new KeystoreCrypto.CryptoException("bad payload", e);
        }
        if (!SecretFormat.isValidPayload(payload)) {
            throw new KeystoreCrypto.CryptoException("bad payload", null);
        }
        byte[] plain = crypto.decrypt(SecretFormat.ivOf(payload), SecretFormat.cipherOf(payload),
                SecretFormat.aad(table, id, field));
        return new String(plain, StandardCharsets.UTF_8);
    }
}
