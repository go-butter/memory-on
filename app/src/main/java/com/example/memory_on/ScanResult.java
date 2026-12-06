package com.example.memory_on;

import java.io.Serializable;

// 누구예요 결과 화면이 읽는 데이터임. 바꿀 수 없는 값이고 Bitmap은 넣지 않고 임시 사진은 경로만 넣음 (getCacheDir 안).
// Intent extra로만 쓰이고 저장하거나 로그에 찍지 않음. 유사도(cosine x 100)는 이름을 말하는 결과에만 넣음. 썸네일은 암호화를 푼 값이라 이 화면 안에서만 씀.
public class ScanResult implements Serializable {

    public enum Status {
        RECOGNIZED, NOT_RECOGNIZED
    }

    public enum FailureReason {
        NONE, NO_FACE, MULTIPLE_FACES, TOO_DARK, TOO_SMALL, UNSURE,
        UNREGISTERED, NOBODY_REGISTERED,
        UNREADABLE
    }

    private final Status status;
    private final FailureReason failureReason;
    private final String personId;
    private final String displayName;
    private final int age;
    private final int similarityPercent;
    private final String photoPath;
    private final byte[] thumbnail;
    private final String[] unreadablePersonIds;

    private ScanResult(Status status, FailureReason failureReason, String personId,
                       String displayName, int age, int similarityPercent, String photoPath,
                       byte[] thumbnail, String[] unreadablePersonIds) {
        this.status = status;
        this.failureReason = failureReason;
        this.personId = personId;
        this.displayName = displayName;
        this.age = age;
        this.similarityPercent = similarityPercent;
        this.photoPath = photoPath;
        this.thumbnail = thumbnail;
        this.unreadablePersonIds = unreadablePersonIds;
    }

    public static ScanResult recognizedPerson(String personId, String displayName, int age,
                                              int similarityPercent, byte[] thumbnail, String photoPath) {
        return new ScanResult(Status.RECOGNIZED, FailureReason.NONE, personId, displayName, age,
                similarityPercent, photoPath, thumbnail, new String[0]);
    }

    public static ScanResult notRecognized(FailureReason reason) {
        return new ScanResult(Status.NOT_RECOGNIZED, reason, null, null, 0, 0, null, null,
                new String[0]);
    }

    public static ScanResult unreadable(java.util.List<String> personIds) {
        return new ScanResult(Status.NOT_RECOGNIZED, FailureReason.UNREADABLE, null, null, 0, 0,
                null, null, personIds.toArray(new String[0]));
    }

    public String[] getUnreadablePersonIds() {
        return unreadablePersonIds;
    }

    public Status getStatus() {
        return status;
    }

    public FailureReason getFailureReason() {
        return failureReason;
    }

    public String getPersonId() {
        return personId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getAge() {
        return age;
    }

    public int getSimilarityPercent() {
        return similarityPercent;
    }

    public String getPhotoPath() {
        return photoPath;
    }

    public byte[] getThumbnail() {
        return thumbnail;
    }
}
