package com.example.memory_on;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

// Josa가 받침 있는 말, 없는 말, 한글이 아닌 말에 맞는 조사를 고르는지 확인함.
public class JosaTest {

    @Test
    public void iga_withBatchimIsI() {
        assertEquals("이", Josa.iga("큰딸"));
        assertEquals("이", Josa.iga("큰아들"));
    }

    @Test
    public void iga_withoutBatchimIsGa() {
        assertEquals("가", Josa.iga("손자"));
        assertEquals("가", Josa.iga("둘째 손자"));
        assertEquals("가", Josa.iga("손녀"));
    }

    @Test
    public void iga_notHangulIsEither() {
        assertEquals("이(가)", Josa.iga("abc"));
        assertEquals("이(가)", Josa.iga(""));
        assertEquals("이(가)", Josa.iga(null));
    }
}
