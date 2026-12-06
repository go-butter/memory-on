package com.example.memory_on;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

// KeystoreCrypto와 people.db 암호화를 확인함. 실제 key alias와 실제 DB는 건드리지 않고 시험용 alias와 DB 이름만 쓰고 끝나면 지움.
// `-e cryptoTest 1`을 줄 때만 실행됨. 실행: adb shell am instrument -w -e cryptoTest 1 -e class com.example.memory_on.KeystoreCryptoTest
// com.example.memory_on.test/androidx.test.runner.AndroidJUnitRunner (connected*AndroidTest로 돌리지 않음)
@RunWith(AndroidJUnit4.class)
public class KeystoreCryptoTest {
    private static final String TEST_ALIAS = "memory_on_face_key_test";
    private static final String TEST_DB = "people_test.db";

    private Context context;
    private KeystoreCrypto crypto;
    private PeopleRepository repository;

    @Before
    public void setUp() {
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("cryptoTest=1 인자가 없어서 건너뜀", "1".equals(args.getString("cryptoTest")));
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        crypto = new KeystoreCrypto(TEST_ALIAS);
        crypto.deleteKey();
        context.deleteDatabase(TEST_DB);
        repository = new PeopleRepository(context, TEST_DB, crypto);
    }

    @After
    public void tearDown() {
        if (repository != null) {
            repository.close();
        }
        if (context != null) {
            context.deleteDatabase(TEST_DB);
        }
        if (crypto != null) {
            crypto.deleteKey();
        }
    }

    @Test
    public void roundTrip_returnsOriginalBytes() throws Exception {
        byte[] plain = "round trip".getBytes(StandardCharsets.UTF_8);
        KeystoreCrypto.Sealed sealed = crypto.encrypt(plain, "p:face:1");
        assertEquals(12, sealed.iv.length);
        assertFalse(Arrays.equals(plain, sealed.cipher));
        assertArrayEquals(plain, crypto.decrypt(sealed.iv, sealed.cipher, "p:face:1"));
    }

    @Test
    public void sameInputTwice_hasDifferentIvAndCipher() throws Exception {
        byte[] plain = new byte[32];
        KeystoreCrypto.Sealed a = crypto.encrypt(plain, "x");
        KeystoreCrypto.Sealed b = crypto.encrypt(plain, "x");
        assertFalse(Arrays.equals(a.iv, b.iv));
        assertFalse(Arrays.equals(a.cipher, b.cipher));
    }

    @Test
    public void wrongAad_failsToDecrypt() throws Exception {
        KeystoreCrypto.Sealed sealed = crypto.encrypt(new byte[16], "person-a:birth");
        try {
            crypto.decrypt(sealed.iv, sealed.cipher, "person-b:birth");
            fail("다른 AAD인데 풀렸음");
        } catch (KeystoreCrypto.CryptoException expected) {
            // 기대한 결과
        }
    }

    @Test
    public void tamperedCipher_failsToDecrypt() throws Exception {
        KeystoreCrypto.Sealed sealed = crypto.encrypt(new byte[16], "a");
        sealed.cipher[0] ^= 1;
        try {
            crypto.decrypt(sealed.iv, sealed.cipher, "a");
            fail("바뀐 암호문이 풀렸음");
        } catch (KeystoreCrypto.CryptoException expected) {
            // 기대한 결과
        }
    }

    @Test
    public void missingKey_failsSafeAndDoesNotCreateNewKey() throws Exception {
        KeystoreCrypto.Sealed sealed = crypto.encrypt(new byte[16], "a");
        crypto.deleteKey();
        assertFalse(crypto.hasKey());
        try {
            crypto.decrypt(sealed.iv, sealed.cipher, "a");
            fail("key가 없는데 풀렸음");
        } catch (KeystoreCrypto.CryptoException expected) {
            // 기대한 결과
        }
        assertFalse("풀 때 key를 새로 만들면 안 됨", crypto.hasKey());
    }

    @Test
    public void floatBytes_roundTrip() {
        float[] values = {1.5f, -2f, 0f, 3.25f};
        assertArrayEquals(values, KeystoreCrypto.bytesToFloats(KeystoreCrypto.floatsToBytes(values)), 0f);
    }

    @Test
    public void repository_registerReadAndDelete() throws Exception {
        List<float[]> embeddings = randomEmbeddings(4, 1);
        byte[] thumb = {1, 2, 3, 4, 5};
        String id = repository.register("시험", "둘째 손자", "손자", 1950, embeddings, thumb, 1000L);

        List<FamilyPerson> people = repository.getAll();
        assertEquals(1, people.size());
        assertEquals(id, people.get(0).getId());
        assertEquals("둘째 손자 시험", people.get(0).getDisplayName());
        assertEquals(Integer.valueOf(1950), repository.getBirthYear(id));
        assertArrayEquals(thumb, repository.getThumbnail(id));

        PeopleRepository.Centroids centroids = repository.loadCentroids();
        assertEquals(0, centroids.unreadable);
        assertEquals(0, centroids.outdated);
        assertArrayEquals(FaceMatcher.centroid(embeddings), centroids.byPersonId.get(id), 1e-6f);

        assertTrue(repository.deleteFaceData(id));
        assertTrue(repository.getAll().isEmpty());
        assertTrue(repository.loadCentroids().byPersonId.isEmpty());
    }

    @Test
    public void repository_withoutAgeAndThumbnail_returnsNull() throws Exception {
        String id = repository.register("시험", "손녀", "손녀", null, randomEmbeddings(4, 2), null, 1L);
        assertNull(repository.getBirthYear(id));
        assertNull(repository.getThumbnail(id));
    }

    @Test
    public void repository_sameHonorificAfterSpaceNormalization_isRejectedAndSavesNothing()
            throws Exception {
        repository.register("가", "둘째 손자", "손자", null, randomEmbeddings(4, 3), null, 1L);
        try {
            repository.register("나", "둘째손자", "손자", null, randomEmbeddings(4, 4), null, 2L);
            fail("같은 호칭이 저장됐음");
        } catch (PeopleRepository.HonorificTakenException expected) {
            // 기대한 결과
        }
        assertEquals(1, repository.getAll().size());
        assertEquals(1, repository.loadCentroids().byPersonId.size());
    }

    @Test
    public void repository_sameNameWithDifferentHonorific_isAllowed() throws Exception {
        repository.register("지은", "큰딸", "딸", null, randomEmbeddings(4, 5), null, 1L);
        repository.register("지은", "손녀", "손녀", null, randomEmbeddings(4, 6), null, 2L);
        assertEquals(2, repository.getAll().size());
    }

    @Test
    public void repository_lostKey_isUnreadableNotCrash() throws Exception {
        String id = repository.register("시험", "아들", "아들", 1960, randomEmbeddings(4, 7),
                new byte[]{9}, 1L);
        crypto.deleteKey();

        PeopleRepository.Centroids centroids = repository.loadCentroids();
        assertEquals(1, centroids.unreadable);
        assertTrue(centroids.byPersonId.isEmpty());
        assertNull(repository.getBirthYear(id));
        assertNull(repository.getThumbnail(id));
        assertNotNull(repository.getById(id));
    }

    private static List<float[]> randomEmbeddings(int count, long seed) {
        Random random = new Random(seed);
        List<float[]> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            float[] e = new float[192];
            for (int j = 0; j < e.length; j++) {
                e[j] = random.nextFloat() - 0.5f;
            }
            list.add(e);
        }
        return list;
    }
}
