package com.example.memory_on;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

// Android Keystore의 AES-256 key로 AES-GCM 암호화를 함. 얼굴 데이터용 key와 비밀 메모용 key를 alias로 따로 둠.
// key는 꺼낼 수 없고 기록마다 random IV를 새로 만들어 암호문과 같이 저장함. 풀 때 key가 없으면 새로 만들지 않고 실패함 (새 key로는 옛 데이터를 못 풂).
// 로그에 key, IV, 평문, 이름을 찍지 않음: Log 호출이 없음. Keystore를 써서 막힐 수 있으니 main thread 밖에서 부를 것.
public class KeystoreCrypto {

    public static final String DEFAULT_ALIAS = "memory_on_face_key_v1";
    public static final String MEMO_ALIAS = "memory_on_memo_key_v1";

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;

    public static class CryptoException extends Exception {
        public CryptoException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class Sealed {
        public final byte[] iv;
        public final byte[] cipher;

        public Sealed(byte[] iv, byte[] cipher) {
            this.iv = iv;
            this.cipher = cipher;
        }
    }

    private final String alias;

    public KeystoreCrypto(String alias) {
        this.alias = alias;
    }

    public Sealed encrypt(byte[] plain, String aad) throws CryptoException {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted = cipher.doFinal(plain);
            return new Sealed(cipher.getIV(), encrypted);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new CryptoException("encrypt failed: " + e.getClass().getSimpleName(), e);
        }
    }

    public byte[] decrypt(byte[] iv, byte[] cipherText, String aad) throws CryptoException {
        try {
            Key key = loadKeyStore().getKey(alias, null);
            if (key == null) {
                throw new CryptoException("key missing", null);
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            return cipher.doFinal(cipherText);
        } catch (GeneralSecurityException | java.io.IOException | RuntimeException e) {
            throw new CryptoException("decrypt failed: " + e.getClass().getSimpleName(), e);
        }
    }

    public boolean hasKey() {
        try {
            return loadKeyStore().containsAlias(alias);
        } catch (GeneralSecurityException | java.io.IOException e) {
            return false;
        }
    }

    public void deleteKey() {
        try {
            KeyStore keyStore = loadKeyStore();
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias);
            }
        } catch (GeneralSecurityException | java.io.IOException e) {
            // 지울 key가 없는 것과 같게 봄
        }
    }

    private SecretKey getOrCreateKey() throws GeneralSecurityException {
        try {
            KeyStore keyStore = loadKeyStore();
            Key key = keyStore.getKey(alias, null);
            if (key != null) {
                return (SecretKey) key;
            }
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private static KeyStore loadKeyStore() throws GeneralSecurityException, java.io.IOException {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
        keyStore.load(null);
        return keyStore;
    }

    public static byte[] floatsToBytes(float[] values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4);
        for (float v : values) {
            buffer.putFloat(v);
        }
        return buffer.array();
    }

    public static float[] bytesToFloats(byte[] bytes) {
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        float[] values = new float[bytes.length / 4];
        for (int i = 0; i < values.length; i++) {
            values[i] = buffer.getFloat();
        }
        return values;
    }
}
