package com.example.memory_on;

// 메모에서 뽑은 일정 초안 한 건임. MemoScheduleExtractor가 만들고 사용자가 확인하기 전에는 저장하지 않음. 바꿀 수 없는 값이고 month는 1~12임.
// 날짜는 day == 0이면 글에서 못 찾은 것, dateUncertain이면 채워 놓았지만 사용자가 골라야 하는 것임. 시간은 timeState로 구분함.
public class ScheduleDraft {

    public enum Status {
        FOUND,
        PAST,
        NOTHING
    }

    public static final int TIME_NONE = 0;
    public static final int TIME_NEED_PERIOD = 1;
    public static final int TIME_OK = 2;

    private final Status status;
    private final int year;
    private final int month;
    private final int day;
    private final boolean dateUncertain;
    private final int hour;
    private final int minute;
    private final int timeState;
    private final String place;
    private final String personId;
    private final String personName;
    private final String title;

    public ScheduleDraft(Status status, int year, int month, int day, boolean dateUncertain,
                         int hour, int minute, int timeState, String place,
                         String personId, String personName, String title) {
        this.status = status;
        this.year = year;
        this.month = month;
        this.day = day;
        this.dateUncertain = dateUncertain;
        this.hour = hour;
        this.minute = minute;
        this.timeState = timeState;
        this.place = place;
        this.personId = personId;
        this.personName = personName;
        this.title = title;
    }

    public static ScheduleDraft blank(String personId, String personName) {
        return new ScheduleDraft(Status.FOUND, 0, 0, 0, false, 0, 0, TIME_NONE, null,
                personId, personName, "");
    }

    public static ScheduleDraft past() {
        return new ScheduleDraft(Status.PAST, 0, 0, 0, false, 0, 0, TIME_NONE, null, null, null, null);
    }

    public static ScheduleDraft nothing() {
        return new ScheduleDraft(Status.NOTHING, 0, 0, 0, false, 0, 0, TIME_NONE, null, null, null, null);
    }

    public Status getStatus() {
        return status;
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

    public boolean hasDate() {
        return day != 0;
    }

    public boolean isDateUncertain() {
        return dateUncertain;
    }

    public boolean needsDateChoice() {
        return day == 0 || dateUncertain;
    }

    public int getHour() {
        return hour;
    }

    public int getMinute() {
        return minute;
    }

    public int getTimeState() {
        return timeState;
    }

    public String getPlace() {
        return place;
    }

    public String getPersonId() {
        return personId;
    }

    public String getPersonName() {
        return personName;
    }

    public String getTitle() {
        return title;
    }

    public boolean isComplete() {
        return !needsDateChoice() && timeState == TIME_OK;
    }

    public ScheduleDraft withDate(int newYear, int newMonth, int newDay) {
        return new ScheduleDraft(status, newYear, newMonth, newDay, false, hour, minute, timeState,
                place, personId, personName, title);
    }

    public ScheduleDraft withPeriod(boolean pm) {
        int h24 = pm ? hour % 12 + 12 : hour % 12;
        return withTime(h24, minute);
    }

    public ScheduleDraft withTime(int newHour, int newMinute) {
        return new ScheduleDraft(status, year, month, day, dateUncertain, newHour, newMinute,
                TIME_OK, place, personId, personName, title);
    }
}