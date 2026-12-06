package com.example.memory_on;

// 달력 화면이 읽는 일정 한 건임. 바꿀 수 없는 값이고 ScheduleRepository가 만들어서 넘김. minSdk 24라 java.time 대신 연/월/일을 int로 둠.
// secretMemo는 기기 밖으로 보내지 않음. DB에서 읽은 값은 암호문("enc1:...")일 수 있어서 화면에 보이기 전에 ScheduleRepository.revealSecret으로 풀어야 함.
public class ScheduleItem {

    private final String id;
    private final int year;
    private final int month;
    private final int day;
    private final int startHour;
    private final int startMinute;
    private final String title;
    private final String place;
    private final String personName;
    private final String aiMemo;
    private final String secretMemo;
    private final String personId;
    private final long createdAt;
    private final long updatedAt;

    public ScheduleItem(String id, int year, int month, int day, int startHour, int startMinute,
                        String title, String place, String personName,
                        String aiMemo, String secretMemo) {
        this(id, year, month, day, startHour, startMinute, title, place, personName, aiMemo,
                secretMemo, null, 0L, 0L);
    }

    public ScheduleItem(String id, int year, int month, int day, int startHour, int startMinute,
                        String title, String place, String personName,
                        String aiMemo, String secretMemo,
                        String personId, long createdAt, long updatedAt) {
        this.id = id;
        this.year = year;
        this.month = month;
        this.day = day;
        this.startHour = startHour;
        this.startMinute = startMinute;
        this.title = title;
        this.place = place;
        this.personName = personName;
        this.aiMemo = aiMemo;
        this.secretMemo = secretMemo;
        this.personId = personId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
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

    public int getStartHour() {
        return startHour;
    }

    public int getStartMinute() {
        return startMinute;
    }

    public String getTitle() {
        return title;
    }

    public String getPlace() {
        return place;
    }

    public String getPersonName() {
        return personName;
    }

    public String getAiMemo() {
        return aiMemo;
    }

    public String getSecretMemo() {
        return secretMemo;
    }

    public String getPersonId() {
        return personId;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }
}
