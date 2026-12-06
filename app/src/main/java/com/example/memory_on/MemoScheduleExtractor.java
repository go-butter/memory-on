package com.example.memory_on;

import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 메모 글에서 일정 초안(ScheduleDraft)을 규칙으로 뽑음. 기기 안에서만 돌고 network와 AI를 안 씀. 메모 글과 이름을 로그에 찍지 않음.
// 글을 문장으로 나눠 일정을 권할 수 있는 첫 문장을 읽음. 약속/예정 말투면 미래, 과거 말투나 어제/지난주 같은 말이 있으면 지난 일이라 권하지 않음.
// 날짜(오늘/내일/요일/M월 N일 ...), 시간(오전/오후 + N시 ...), 장소는 글에서 읽고, 정해지지 않은 날짜와 오전/오후는 사용자가 고르게 둠.
// 사람은 X랑/X하고/X와/X한테의 X가 등록된 관계나 이름과 똑같고 하나만 맞을 때만 이어짐 (성을 뺀 이름은 안 맞춤). 아니면 글 그대로이고 끝의 "이"를 뗀 모양으로 저장함.
public class MemoScheduleExtractor {

    private static final int TITLE_MAX_LENGTH = 20;
    private static final int JONG_SS = 20;
    private static final int JONG_RIEUL = 8;

    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[.!?~\\n]+");

    private static final Pattern FUTURE_CUE = Pattern.compile(
            "기로\\s*(했|함|해|하였|됐|되었)|예정|약속|보자|만나자|가자|오자|하자|먹자|볼게|가야|해야|와야|봐야"
                    + "|예약했|예약함|예약해|잡았|잡혔|잡혀|잡아");
    private static final Pattern PAST_DATE_WORD = Pattern.compile(
            "어제|엊그제|그제|그저께|지난\\s*주|지난\\s*달|작년");

    private static final Pattern DATE_RELATIVE = Pattern.compile("(내일\\s*모레|글피|모레|내일|오늘)(?:에(?!서))?");
    private static final Pattern DATE_WEEKDAY = Pattern.compile(
            "(이번|다음)\\s*주\\s*([월화수목금토일])요일?(?:에(?!서))?");
    private static final Pattern DATE_WEEKEND = Pattern.compile("이번\\s*주말(?:에(?!서))?");
    private static final Pattern DATE_MONTH_DAY = Pattern.compile(
            "(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일(?:에(?!서))?");
    private static final Pattern DATE_DAY = Pattern.compile(
            "(?<!\\d)(\\d{1,2})\\s*일(?!간|\\s*동안|\\s*후|\\s*전|\\s*뒤|째)(?:에(?!서))?");

    private static final Pattern TIME = Pattern.compile(
            "(오전|오후|아침|점심|저녁|밤)?\\s*(?:에)?\\s*(\\d{1,2})\\s*시(?!간)\\s*(?:(반)|(\\d{1,2})\\s*분)?(?:에(?!서))?");

    private static final Pattern PERSON = Pattern.compile(
            "(?<![가-힣])([가-힣]{1,5}?)(이랑|랑|하고|와|과|한테|에게)(?![가-힣])");
    private static final Pattern PLACE_AT = Pattern.compile("(?<![가-힣])([가-힣]{1,8})에서");
    private static final String PLACE_WORDS = "병원|약국|시장|마트|공원|식당|교회|성당|은행|학교|복지관|도서관|미용실|목욕탕";
    private static final Pattern PLACE_WORD = Pattern.compile("(?<![가-힣])([가-힣]*(?:" + PLACE_WORDS + "))");
    private static final Pattern PLACE_ENDING = Pattern.compile("(?:" + PLACE_WORDS + ")$");
    private static final Pattern DATE_WORD_ONLY = Pattern.compile("^(오늘|내일|모레|글피|어제)$");

    private static final Pattern CUE_ONLY_TITLE = Pattern.compile(
            "^(보자|보자고|봐요|만나자|만나요|가자|가요|와요|오자|볼게|볼게요)$");

    public ScheduleDraft extract(String memoText, String memoPersonId, String memoPersonDisplayName,
                                 List<FamilyPerson> people, int year, int month, int day) {
        if (memoText == null || memoText.trim().isEmpty()) {
            return ScheduleDraft.nothing();
        }
        boolean sawPast = false;
        for (String sentence : SENTENCE_SPLIT.split(memoText)) {
            String text = sentence.trim();
            if (text.isEmpty()) {
                continue;
            }
            ScheduleDraft draft = readSentence(text, memoPersonId, memoPersonDisplayName, people,
                    year, month, day);
            if (draft.getStatus() == ScheduleDraft.Status.FOUND) {
                return draft;
            }
            if (draft.getStatus() == ScheduleDraft.Status.PAST) {
                sawPast = true;
            }
        }
        return sawPast ? ScheduleDraft.past() : ScheduleDraft.nothing();
    }

    private ScheduleDraft readSentence(String sentence, String memoPersonId, String memoPersonDisplayName,
                                       List<FamilyPerson> people, int year, int month, int day) {
        if (isPast(sentence)) {
            return ScheduleDraft.past();
        }
        String[] work = {sentence};
        int today = ymd(year, month, day);

        int dateYmd = 0;
        boolean dateUncertain = false;
        Calendar memoDate = calendarOf(year, month, day);
        Matcher m = DATE_RELATIVE.matcher(work[0]);
        if (m.find()) {
            String word = m.group(1);
            int plus = "글피".equals(word) ? 3
                    : word.startsWith("내일") && word.length() > 2 || "모레".equals(word) ? 2
                    : "내일".equals(word) ? 1 : 0;
            dateYmd = ymdOf(addDays(memoDate, plus));
            work[0] = blank(work[0], m);
        } else if ((m = DATE_WEEKDAY.matcher(work[0])).find()) {
            int index = "월화수목금토일".indexOf(m.group(2).charAt(0));
            Calendar target = addDays(mondayOf(memoDate), index + ("다음".equals(m.group(1)) ? 7 : 0));
            if (ymdOf(target) < today) {
                target = addDays(target, 7);
                dateUncertain = true;
            }
            dateYmd = ymdOf(target);
            work[0] = blank(work[0], m);
        } else if ((m = DATE_WEEKEND.matcher(work[0])).find()) {
            Calendar saturday = addDays(mondayOf(memoDate), 5);
            if (ymdOf(saturday) < today) {
                saturday = addDays(saturday, 1);
            }
            if (ymdOf(saturday) < today) {
                saturday = addDays(saturday, 6);
            }
            dateYmd = ymdOf(saturday);
            dateUncertain = true;
            work[0] = blank(work[0], m);
        } else if ((m = DATE_MONTH_DAY.matcher(work[0])).find()) {
            int mm = Integer.parseInt(m.group(1));
            int dd = Integer.parseInt(m.group(2));
            work[0] = blank(work[0], m);
            if (isValidDate(year, mm, dd)) {
                if (ymd(year, mm, dd) < today) {
                    return ScheduleDraft.past();
                }
                dateYmd = ymd(year, mm, dd);
            }
        } else if ((m = DATE_DAY.matcher(work[0])).find()) {
            int dd = Integer.parseInt(m.group(1));
            work[0] = blank(work[0], m);
            if (dd >= day) {
                if (isValidDate(year, month, dd)) {
                    dateYmd = ymd(year, month, dd);
                }
            } else {
                Calendar next = calendarOf(year, month, 1);
                next.add(Calendar.MONTH, 1);
                int ny = next.get(Calendar.YEAR);
                int nm = next.get(Calendar.MONTH) + 1;
                if (isValidDate(ny, nm, dd)) {
                    dateYmd = ymd(ny, nm, dd);
                    dateUncertain = true;
                }
            }
        }

        int hour = 0;
        int minute = 0;
        int timeState = ScheduleDraft.TIME_NONE;
        m = TIME.matcher(work[0]);
        if (m.find()) {
            int written = Integer.parseInt(m.group(2));
            int min = m.group(3) != null ? 30 : m.group(4) != null ? Integer.parseInt(m.group(4)) : 0;
            if (written <= 23 && min <= 59) {
                int resolved = resolveHour(m.group(1), written);
                minute = min;
                if (resolved >= 0) {
                    hour = resolved;
                    timeState = ScheduleDraft.TIME_OK;
                } else {
                    hour = written;
                    timeState = ScheduleDraft.TIME_NEED_PERIOD;
                }
                work[0] = blank(work[0], m);
            }
        }

        if (dateYmd == 0 && timeState == ScheduleDraft.TIME_NONE) {
            return ScheduleDraft.nothing();
        }

        String personId = memoPersonId;
        String personName = memoPersonDisplayName;
        String[] found = findPerson(sentence, people);
        if (found != null) {
            personId = found[0];
            personName = found[1];
        }
        String place = findPlace(sentence);
        String title = makeTitle(work[0], memoPersonDisplayName);

        int y = dateYmd / 10000;
        int mo = dateYmd / 100 % 100;
        int d = dateYmd % 100;
        return new ScheduleDraft(ScheduleDraft.Status.FOUND, y, mo, d, dateUncertain, hour, minute,
                timeState, place, personId, personName, title);
    }

    private boolean isPast(String sentence) {
        if (PAST_DATE_WORD.matcher(sentence).find()) {
            return true;
        }
        if (isFuture(sentence)) {
            return false;
        }
        for (int i = 0; i < sentence.length(); i++) {
            char c = sentence.charAt(i);
            if (c != '있' && jongseong(c) == JONG_SS) {
                return true;
            }
        }
        return false;
    }

    private boolean isFuture(String sentence) {
        if (FUTURE_CUE.matcher(sentence).find()) {
            return true;
        }
        for (int i = 1; i < sentence.length(); i++) {
            char c = sentence.charAt(i);
            if (c != '거' && c != '게') {
                continue;
            }
            int p = i - 1;
            while (p >= 0 && sentence.charAt(p) == ' ') {
                p--;
            }
            if (p >= 0 && jongseong(sentence.charAt(p)) == JONG_RIEUL) {
                return true;
            }
        }
        return false;
    }

    private int jongseong(char c) {
        if (c < 0xAC00 || c > 0xD7A3) {
            return -1;
        }
        return (c - 0xAC00) % 28;
    }

    private int resolveHour(String period, int written) {
        if (period == null) {
            return written == 0 || written >= 13 ? written : -1;
        }
        if (written > 12) {
            return written;
        }
        switch (period) {
            case "오전":
            case "아침":
                return written == 12 ? 0 : written;
            case "오후":
                return written == 12 ? 12 : written + 12;
            case "점심":
                if (written == 11 || written == 12) {
                    return written;
                }
                return written >= 1 && written <= 4 ? written + 12 : -1;
            case "저녁":
                return written >= 4 ? written + 12 : -1;
            default:
                return written >= 6 ? written + 12 : -1;
        }
    }

    private String[] findPerson(String sentence, List<FamilyPerson> people) {
        String[] freeText = null;
        Matcher m = PERSON.matcher(sentence);
        while (m.find()) {
            String token = m.group(1);
            String particle = m.group(2);
            String name = "이랑".equals(particle) ? token + "이" : token;
            FamilyPerson linked = matchPerson(name, people);
            if (linked != null) {
                return new String[]{linked.getId(), linked.getDisplayName()};
            }
            boolean usable = freeText == null && !PLACE_ENDING.matcher(token).find()
                    && !DATE_WORD_ONLY.matcher(token).find()
                    && !(token.length() < 2 && ("와".equals(particle) || "과".equals(particle)));
            if (usable) {
                freeText = new String[]{null, stripNameSuffix(name)};
            }
        }
        return freeText;
    }

    static String stripNameSuffix(String name) {
        if (name == null || name.length() < 3 || !name.endsWith("이")) {
            return name;
        }
        String stem = name.substring(0, name.length() - 1);
        for (int i = 0; i < stem.length(); i++) {
            char c = stem.charAt(i);
            if (c < 0xAC00 || c > 0xD7A3) {
                return name;
            }
        }
        char last = stem.charAt(stem.length() - 1);
        return (last - 0xAC00) % 28 != 0 ? stem : name;
    }

    private FamilyPerson matchPerson(String token, List<FamilyPerson> people) {
        String key = PersonRules.normalizeKey(token);
        String keyNoI = key.endsWith("이") && key.length() > 1 ? key.substring(0, key.length() - 1) : key;
        FamilyPerson match = null;
        for (FamilyPerson person : people) {
            if (!matches(person, key) && !matches(person, keyNoI)) {
                continue;
            }
            if (match != null) {
                return null;
            }
            match = person;
        }
        return match;
    }

    private boolean matches(FamilyPerson person, String key) {
        if (key.isEmpty()) {
            return false;
        }
        String nameKey = PersonRules.normalizeKey(person.getName());
        return key.equals(PersonRules.normalizeKey(person.getRelation()))
                || key.equals(nameKey) || key.equals(stripNameSuffix(nameKey));
    }

    private String findPlace(String sentence) {
        Matcher m = PLACE_AT.matcher(sentence);
        if (m.find()) {
            return m.group(1);
        }
        m = PLACE_WORD.matcher(sentence);
        return m.find() ? m.group(1) : null;
    }

    private String makeTitle(String left, String memoPersonDisplayName) {
        String title = left.replaceAll("\\s+", " ").trim();
        while (title.startsWith("에 ") || title.startsWith("은 ") || title.startsWith("는 ")
                || title.startsWith("도 ")) {
            title = title.substring(2).trim();
        }
        if (title.length() < 2 || CUE_ONLY_TITLE.matcher(title).find()) {
            return memoPersonDisplayName == null ? "일정" : memoPersonDisplayName + " 일정";
        }
        if (title.length() > TITLE_MAX_LENGTH) {
            return title.substring(0, TITLE_MAX_LENGTH) + "…";
        }
        return title;
    }

    private String blank(String text, Matcher m) {
        return text.substring(0, m.start()) + " " + text.substring(m.end());
    }

    private Calendar calendarOf(int y, int mo, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, mo - 1, d);
        return c;
    }

    private Calendar addDays(Calendar from, int days) {
        Calendar c = (Calendar) from.clone();
        c.add(Calendar.DAY_OF_MONTH, days);
        return c;
    }

    private Calendar mondayOf(Calendar date) {
        int sinceMonday = (date.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        return addDays(date, -sinceMonday);
    }

    private int ymd(int y, int mo, int d) {
        return y * 10000 + mo * 100 + d;
    }

    private int ymdOf(Calendar c) {
        return ymd(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    private boolean isValidDate(int y, int mo, int d) {
        if (mo < 1 || mo > 12 || d < 1) {
            return false;
        }
        return d <= calendarOf(y, mo, 1).getActualMaximum(Calendar.DAY_OF_MONTH);
    }
}