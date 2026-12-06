package com.example.memory_on;

// 기억 노트의 메모 한 건임. 바꿀 수 없는 값이고 MemoRepository가 만들어서 넘김.
// secretMemo는 기기 밖으로 보내지 않음. DB에서 읽은 값은 암호문("enc1:...")일 수 있어서 화면에 보이기 전에 MemoRepository.revealSecret으로 풀어야 함.
public class MemoItem {

    private final String id;
    private final String personId;
    private final int year;
    private final int month;
    private final int day;
    private final String content;
    private final String secretMemo;
    private final long createdAtMillis;
    private final Long updatedAtMillis;

    public MemoItem(String id, String personId, int year, int month, int day,
                    String content, long createdAtMillis) {
        this(id, personId, year, month, day, content, null, createdAtMillis, null);
    }

    public MemoItem(String id, String personId, int year, int month, int day,
                    String content, String secretMemo, long createdAtMillis, Long updatedAtMillis) {
        this.id = id;
        this.personId = personId;
        this.year = year;
        this.month = month;
        this.day = day;
        this.content = content;
        this.secretMemo = secretMemo;
        this.createdAtMillis = createdAtMillis;
        this.updatedAtMillis = updatedAtMillis;
    }

    public String getId() {
        return id;
    }

    public String getPersonId() {
        return personId;
    }

    public int getYear() {
        return year;
    }

    public int getMonth() {
        return month;
    }

    public int getDay() {
        return day;
    }

    public String getContent() {
        return content;
    }

    public String getSecretMemo() {
        return secretMemo;
    }

    public boolean isSecretOnly() {
        return content.trim().isEmpty();
    }

    public long getCreatedAtMillis() {
        return createdAtMillis;
    }

    public Long getUpdatedAtMillis() {
        return updatedAtMillis;
    }
}
