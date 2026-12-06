package com.example.memory_on;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

// AI에 보낼 내용을 만듦. DB는 호출하는 쪽이 읽어서 넘김 (plain Java, JVM test 가능).
// 비밀 메모(MemoItem.secretMemo, ScheduleItem.secretMemo, PersonNote.secretNote)는 읽지 않음. 메모는 이름을 바꾸기 전 글로 고른 뒤에 이름을 호칭으로 바꿈.
// 등록되지 않은 사람(지운 사람)의 메모와 일정 사람 칸은 호칭을 몰라서 보내지 않음.
public final class RelayPayloadBuilder {

    public static final int MAX_QUESTION = 300;
    static final int MAX_MEMOS = 20;
    static final int MAX_SCHEDULES = 20;
    static final int MEMO_TEXT_MAX = 500;
    static final int SCHEDULE_MEMO_MAX = 300;
    static final int TITLE_MAX = 100;
    static final int PLACE_MAX = 100;
    static final int LABEL_MAX = 30;

    static final int SCHEDULE_DAYS_BACK = 14;
    static final int SCHEDULE_DAYS_AHEAD = 90;

    private RelayPayloadBuilder() {
    }

    public static RelayPayload build(String question, List<MemoItem> memos, List<PersonNote> aiNotes,
                                     List<ScheduleItem> schedules, List<FamilyPerson> people,
                                     int todayYear, int todayMonth, int todayDay) {
        return build(question, memos, aiNotes, schedules, people, todayYear, todayMonth, todayDay, null);
    }

    public static RelayPayload build(String question, List<MemoItem> memos, List<PersonNote> aiNotes,
                                     List<ScheduleItem> schedules, List<FamilyPerson> people,
                                     int todayYear, int todayMonth, int todayDay, String elderName) {
        NameSubstituter names = new NameSubstituter(people, elderName);
        String q = question == null ? "" : question.trim();

        Set<String> matched = new HashSet<>();
        for (FamilyPerson p : people) {
            if (names.mentions(q, p.getId())) {
                matched.add(p.getId());
            }
        }

        return new RelayPayload(names.apply(q),
                selectMemos(q, memos, aiNotes, names, matched),
                selectSchedules(schedules, names, matched, todayYear, todayMonth, todayDay));
    }

    private static List<RelayPayload.Memo> selectMemos(String question, List<MemoItem> memos,
                                                       List<PersonNote> aiNotes, NameSubstituter names,
                                                       Set<String> matched) {
        List<MemoItem> all = new ArrayList<>();
        if (memos != null) {
            for (MemoItem m : memos) {
                if (names.labelOf(m.getPersonId()) != null && !isBlank(m.getContent())) {
                    all.add(m);
                }
            }
        }
        if (aiNotes != null) {
            for (PersonNote n : aiNotes) {
                if (names.labelOf(n.getPersonId()) != null && !isBlank(n.getAiNote())) {
                    all.add(noteToMemo(n));
                }
            }
        }

        List<MemoItem> chosen = new ArrayList<>();
        List<MemoItem> first = new ArrayList<>();
        for (MemoItem m : all) {
            if (matched.contains(m.getPersonId())) {
                first.add(m);
            }
        }
        first.sort((a, b) -> Long.compare(b.getCreatedAtMillis(), a.getCreatedAtMillis()));
        for (MemoItem m : first) {
            if (chosen.size() < MAX_MEMOS) {
                chosen.add(m);
            }
        }
        for (MemoItem m : MemoRetriever.selectForPrompt(all, question, null, MAX_MEMOS)) {
            if (chosen.size() < MAX_MEMOS && !chosen.contains(m)) {
                chosen.add(m);
            }
        }

        List<RelayPayload.Memo> out = new ArrayList<>();
        for (MemoItem m : chosen) {
            out.add(new RelayPayload.Memo(
                    dateText(m.getYear(), m.getMonth(), m.getDay()),
                    cut(names.labelOf(m.getPersonId()), LABEL_MAX),
                    cut(names.apply(m.getContent().trim()), MEMO_TEXT_MAX)));
        }
        return out;
    }

    private static MemoItem noteToMemo(PersonNote n) {
        int[] ymd = ymdOf(n.getUpdatedAtMillis());
        return new MemoItem("note:" + n.getPersonId(), n.getPersonId(),
                ymd[0], ymd[1], ymd[2], n.getAiNote(), n.getUpdatedAtMillis());
    }

    public static List<MemoItem> personMemos(String personId, List<MemoItem> memos, List<PersonNote> aiNotes) {
        List<MemoItem> mine = new ArrayList<>();
        if (memos != null) {
            for (MemoItem m : memos) {
                if (personId != null && personId.equals(m.getPersonId()) && !isBlank(m.getContent())) {
                    mine.add(m);
                }
            }
        }
        if (aiNotes != null) {
            for (PersonNote n : aiNotes) {
                if (personId != null && personId.equals(n.getPersonId()) && !isBlank(n.getAiNote())) {
                    mine.add(noteToMemo(n));
                }
            }
        }
        mine.sort((a, b) -> Long.compare(b.getCreatedAtMillis(), a.getCreatedAtMillis()));
        return new ArrayList<>(mine.subList(0, Math.min(MAX_MEMOS, mine.size())));
    }

    public static RelayPayload buildSummary(String personId, List<MemoItem> personMemos,
                                            List<FamilyPerson> people) {
        return buildSummary(personId, personMemos, people, null);
    }

    public static RelayPayload buildSummary(String personId, List<MemoItem> personMemos,
                                            List<FamilyPerson> people, String elderName) {
        NameSubstituter names = new NameSubstituter(people, elderName);
        List<RelayPayload.Memo> out = new ArrayList<>();
        if (names.labelOf(personId) != null) {
            for (MemoItem m : personMemos) {
                out.add(new RelayPayload.Memo(
                        dateText(m.getYear(), m.getMonth(), m.getDay()),
                        cut(names.labelOf(personId), LABEL_MAX),
                        cut(names.apply(m.getContent().trim()), MEMO_TEXT_MAX)));
            }
        }
        return new RelayPayload(null, out, new ArrayList<>());
    }

    private static List<RelayPayload.Schedule> selectSchedules(List<ScheduleItem> schedules,
                                                               NameSubstituter names, Set<String> matched,
                                                               int ty, int tm, int td) {
        List<RelayPayload.Schedule> out = new ArrayList<>();
        if (schedules == null) {
            return out;
        }
        long today = epochDay(ty, tm, td);
        List<ScheduleItem> inWindow = new ArrayList<>();
        for (ScheduleItem s : schedules) {
            long diff = epochDay(s.getYear(), s.getMonth(), s.getDay()) - today;
            if (diff >= -SCHEDULE_DAYS_BACK && diff <= SCHEDULE_DAYS_AHEAD && !isBlank(s.getTitle())) {
                inWindow.add(s);
            }
        }
        inWindow.sort(Comparator
                .comparingInt((ScheduleItem s) -> matched.contains(s.getPersonId()) ? 0 : 1)
                .thenComparingLong(s -> Math.abs(epochDay(s.getYear(), s.getMonth(), s.getDay()) - today)));
        List<ScheduleItem> chosen = new ArrayList<>(
                inWindow.subList(0, Math.min(MAX_SCHEDULES, inWindow.size())));
        chosen.sort(Comparator
                .comparingLong((ScheduleItem s) -> epochDay(s.getYear(), s.getMonth(), s.getDay()))
                .thenComparingInt(s -> s.getStartHour() * 60 + s.getStartMinute()));

        for (ScheduleItem s : chosen) {
            String label = names.labelOf(s.getPersonId());
            out.add(new RelayPayload.Schedule(
                    dateText(s.getYear(), s.getMonth(), s.getDay()),
                    String.format("%02d:%02d", s.getStartHour(), s.getStartMinute()),
                    cut(names.apply(s.getTitle().trim()), TITLE_MAX),
                    blankToNull(cut(names.apply(nullToEmpty(s.getPlace()).trim()), PLACE_MAX)),
                    blankToNull(cut(label, LABEL_MAX)),
                    blankToNull(cut(names.apply(nullToEmpty(s.getAiMemo()).trim()), SCHEDULE_MEMO_MAX))));
        }
        return out;
    }

    static String dateText(int year, int month, int day) {
        return String.format("%04d-%02d-%02d", year, month, day);
    }

    private static int[] ymdOf(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return new int[]{c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)};
    }

    private static long epochDay(int year, int month, int day) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(year, month - 1, day);
        return c.getTimeInMillis() / 86400000L;
    }

    private static String cut(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String blankToNull(String s) {
        return isBlank(s) ? null : s;
    }
}
