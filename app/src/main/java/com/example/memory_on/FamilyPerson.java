package com.example.memory_on;

// people.db의 사람 한 행임. 이름과 호칭은 평문이고 태어난 해, 썸네일, embedding은 암호화돼 있어서 여기에 없음 (PeopleRepository가 필요할 때 풂).
public class FamilyPerson {
    private final String id;
    private final String name;
    private final String honorific;
    private final String relation;
    private final String alignVersion;
    private final String modelVersion;
    private final long createdAtMillis;

    public FamilyPerson(String id, String name, String honorific, String relation,
                        String alignVersion, String modelVersion, long createdAtMillis) {
        this.id = id;
        this.name = name;
        this.honorific = honorific;
        this.relation = relation;
        this.alignVersion = alignVersion;
        this.modelVersion = modelVersion;
        this.createdAtMillis = createdAtMillis;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getHonorific() {
        return honorific;
    }

    public String getRelation() {
        return relation;
    }

    public String getAlignVersion() {
        return alignVersion;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public long getCreatedAtMillis() {
        return createdAtMillis;
    }

    public String getDisplayName() {
        return honorific + " " + name;
    }
}
