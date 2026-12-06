package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import android.content.Context;
import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

// SummaryCache가 내장 메모리 파일(openFileOutput/openFileInput)로 읽고 쓰는지, 예전 방식으로 쓴 파일도 읽는지 확인함. 시험용 사람 id(test_cache_*)만 쓰고 끝나면 지움.
// `-e summaryCacheTest 1`을 줄 때만 실행됨. 실행: adb shell am instrument -w -e summaryCacheTest 1 -e class com.example.memory_on.SummaryCacheFileTest
// com.example.memory_on.test/androidx.test.runner.AndroidJUnitRunner
@RunWith(AndroidJUnit4.class)
public class SummaryCacheFileTest {
    private static final String P1 = "test_cache_p1";
    private static final String P2 = "test_cache_p2";

    private Context context;
    private SummaryCache cache;

    @Before
    public void setUp() {
        Bundle args = InstrumentationRegistry.getArguments();
        Assume.assumeTrue("summaryCacheTest=1 인자가 없어서 건너뜀", "1".equals(args.getString("summaryCacheTest")));
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        cache = new SummaryCache(context);
        cache.delete(P1);
        cache.delete(P2);
    }

    @After
    public void tearDown() {
        if (cache != null) {
            cache.delete(P1);
            cache.delete(P2);
        }
    }

    @Test
    public void readHitsOnlyOnSameFingerprint() {
        assertNull(cache.read(P1, "f1"));
        cache.write(P1, "f1", "딸이 파스타를 드셨어요.");
        assertEquals("딸이 파스타를 드셨어요.", cache.read(P1, "f1"));
        assertNull(cache.read(P1, "f2"));
        assertNull(cache.read(P2, "f1"));
    }

    @Test
    public void writeOverwritesAndDeleteRemoves() {
        cache.write(P1, "f1", "첫 요약");
        cache.write(P1, "f2", "새 요약");
        assertNull(cache.read(P1, "f1"));
        assertEquals("새 요약", cache.read(P1, "f2"));
        cache.delete(P1);
        assertNull(cache.read(P1, "f2"));
        assertFalse(new File(context.getFilesDir(), "summary_" + P1 + ".txt").exists());
    }

    @Test
    public void promptVersionChangeInvalidatesCachedSummary() {
        String v1 = SummaryCache.fingerprint(1, 2, 1000L, java.util.Collections.<RelayPayload.Memo>emptyList());
        String v2 = SummaryCache.fingerprint(2, 2, 1000L, java.util.Collections.<RelayPayload.Memo>emptyList());
        cache.write(P1, v1, "옛 prompt 요약");
        assertEquals("옛 prompt 요약", cache.read(P1, v1));
        assertNull(cache.read(P1, v2));
    }

    @Test
    public void readsFileWrittenInOldWay() throws IOException {
        File old = new File(context.getFilesDir(), "summary_" + P1 + ".txt");
        FileOutputStream out = new FileOutputStream(old);
        out.write(("옛 fingerprint\n옛 요약").getBytes(StandardCharsets.UTF_8));
        out.close();
        assertEquals("옛 요약", cache.read(P1, "옛 fingerprint"));
    }

    @Test
    public void unsafePersonIdIsIgnored() {
        cache.write("../evil", "f", "글");
        cache.write(null, "f", "글");
        assertNull(cache.read("../evil", "f"));
        assertFalse(new File(context.getFilesDir().getParentFile(), "summary_../evil.txt").exists());
    }
}
