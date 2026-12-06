package com.example.memory_on;

// 한 사람의 전체 요약(AI 메모 + 비밀 메모)임. MemoRepository가 만들어서 넘기고 사람마다 하나뿐이라 personId가 key임.
// secretNote는 기기 밖(서버, 동기화, AI)으로 보내지 않고 Intent extra, 로그에도 넣지 않음.
public class PersonNote {

    private final String personId;
    private final String aiNote;
    private final String secretNote;
    private final long updatedAtMillis;

    public PersonNote(String personId, String aiNote, String secretNote, long updatedAtMillis) {
        this.personId = personId;
        this.aiNote = aiNote;
        this.secretNote = secretNote;
        this.updatedAtMillis = updatedAtMillis;
    }

    public String getPersonId() {
        return personId;
    }

    public String getAiNote() {
        return aiNote;
    }

    public String getSecretNote() {
        return secretNote;
    }

    public long getUpdatedAtMillis() {
        return updatedAtMillis;
    }
}
