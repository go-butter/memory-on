package com.example.memory_on;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 기억 노트, 메모, 일정이 보여 줄 가족 목록을 people.db에서 읽어 둠. 이름/호칭만 메모리에 두고 얼굴 썸네일은 보여 줄 때만 풀고 보관하지 않음.
// refresh()는 DB를 읽으므로 background thread에서 부를 것. 나머지 메서드는 캐시를 쓰고 캐시가 비었을 때만 그 자리에서 읽음.
public class FamilyDirectory {

    public static class Entry {
        private final String id;
        private final String name;
        private final String displayName;

        Entry(String id, String name, String displayName) {
            this.id = id;
            this.name = name;
            this.displayName = displayName;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getLabel() {
            return displayName;
        }
    }

    private static final ExecutorService PHOTO_EXECUTOR = Executors.newSingleThreadExecutor();
    private static List<FamilyPerson> cache;

    private FamilyDirectory() {
    }

    public static synchronized void invalidate() {
        cache = null;
    }

    public static synchronized void refresh(Context context) {
        cache = PeopleRepository.getInstance(context).getAll();
    }

    private static synchronized List<FamilyPerson> people(Context context) {
        if (cache == null) {
            refresh(context);
        }
        return cache;
    }

    public static List<Entry> getAll(Context context) {
        return real(context);
    }

    public static List<Entry> getRegistered(Context context) {
        return real(context);
    }

    public static List<Entry> getMemoPeople(Context context) {
        return real(context);
    }

    public static Entry getById(Context context, String id) {
        if (id == null) {
            return null;
        }
        for (Entry entry : getAll(context)) {
            if (entry.getId().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    private static List<Entry> real(Context context) {
        List<Entry> entries = new ArrayList<>();
        for (FamilyPerson person : people(context)) {
            entries.add(new Entry(person.getId(), person.getName(), person.getDisplayName()));
        }
        return entries;
    }

    public static void bindPhoto(Context context, Entry entry, ImageView view) {
        view.setImageResource(R.drawable.ic_person_default);
        view.setTag(entry.id);
        Context appContext = context.getApplicationContext();
        PHOTO_EXECUTOR.execute(() -> {
            byte[] jpeg = PeopleRepository.getInstance(appContext).getThumbnail(entry.id);
            if (jpeg == null) {
                return;
            }
            Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            if (bitmap == null) {
                return;
            }
            view.post(() -> {
                if (entry.id.equals(view.getTag())) {
                    view.setImageBitmap(bitmap);
                }
            });
        });
    }
}
