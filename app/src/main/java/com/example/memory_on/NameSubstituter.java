package com.example.memory_on;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// AI로 보내기 전에 글 속 등록된 사람의 이름을 "[호칭]"으로 바꿈. 개인정보 쪽으로 넓게 맞춤: 이름 전체, 성을 뺀 이름, 둘 뒤에 "이"가 붙은 것 (한 글자 조각은 "이"가 붙은 것만).
// 같은 조각이 둘 이상의 사람과 맞으면 "[가족]"으로 바꾸고, 어르신 본인의 이름은 "[어르신]"으로 바꿈. 호칭에 이름이 들어 있으면 그대로 보내지 않음.
// 낱말 경계를 보지 않아서 이름이 들어 있는 다른 낱말도 바뀌고 조사는 고치지 않음. android import 없음 (JVM test 가능). 글을 로그에 찍지 않음.
public final class NameSubstituter {

    static final String UNKNOWN = "가족";
    static final String ELDER_LABEL = "어르신";
    private static final String ELDER_ID = "\u0000elder";

    private final Map<String, String> labels = new HashMap<>();
    private final Map<String, List<String>> variantsOfPerson = new HashMap<>();
    private final Map<String, String> replacement = new HashMap<>();
    private final List<String> variantsLongFirst = new ArrayList<>();

    public NameSubstituter(List<FamilyPerson> people) {
        this(people, null);
    }

    public NameSubstituter(List<FamilyPerson> people, String elderName) {
        Map<String, Set<String>> owners = new HashMap<>();
        for (FamilyPerson p : people) {
            List<String> variants = variantsOf(p.getName());
            variantsOfPerson.put(p.getId(), variants);
            for (String v : variants) {
                owners.computeIfAbsent(v, k -> new HashSet<>()).add(p.getId());
            }
        }
        String elder = ElderNameRules.normalize(elderName);
        if (elder != null) {
            for (String v : variantsOf(elder)) {
                owners.computeIfAbsent(v, k -> new HashSet<>()).add(ELDER_ID);
            }
            labels.put(ELDER_ID, ELDER_LABEL);
        }
        for (FamilyPerson p : people) {
            String honorific = p.getHonorific() == null ? "" : p.getHonorific().trim();
            labels.put(p.getId(), honorific.isEmpty() || containsAnyVariant(honorific, owners.keySet())
                    ? UNKNOWN : honorific);
        }
        for (Map.Entry<String, Set<String>> e : owners.entrySet()) {
            Set<String> ids = e.getValue();
            String label = ids.size() == 1 ? labels.get(ids.iterator().next()) : UNKNOWN;
            replacement.put(e.getKey(), "[" + label + "]");
        }
        variantsLongFirst.addAll(owners.keySet());
        variantsLongFirst.sort((a, b) -> b.length() - a.length());
    }

    static List<String> variantsOf(String name) {
        List<String> out = new ArrayList<>();
        String full = name == null ? "" : name.trim();
        if (full.isEmpty()) {
            return out;
        }
        out.add(full + "이");
        if (full.length() >= 2) {
            out.add(full);
            String given = full.substring(1);
            out.add(given + "이");
            if (given.length() >= 2) {
                out.add(given);
            }
        }
        return out;
    }

    public String labelOf(String personId) {
        return labels.get(personId);
    }

    public boolean mentions(String text, String personId) {
        List<String> variants = variantsOfPerson.get(personId);
        return text != null && variants != null && containsAnyVariant(text, variants);
    }

    public String apply(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            String hit = null;
            for (String v : variantsLongFirst) {
                if (text.startsWith(v, i)) {
                    hit = v;
                    break;
                }
            }
            if (hit == null) {
                out.append(text.charAt(i));
                i++;
            } else {
                out.append(replacement.get(hit));
                i += hit.length();
            }
        }
        return out.toString();
    }

    private static boolean containsAnyVariant(String text, Iterable<String> variants) {
        for (String v : variants) {
            if (text.contains(v)) {
                return true;
            }
        }
        return false;
    }
}
