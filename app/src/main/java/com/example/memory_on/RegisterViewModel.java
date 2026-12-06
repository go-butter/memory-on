package com.example.memory_on;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.ViewModel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// 가족 등록 화면의 상태와 작업을 Activity 밖에 둠: 화면이 다시 만들어져도 고른 사진 결과와 진행 중인 작업이 남음.
// 사진 처리, 저장, 지우기는 모두 worker thread 하나에서 함 (FaceEmbedder가 thread-safe가 아니기 때문). 상태는 main thread에서만 바꾸고 읽음.
// 얼굴 이미지, embedding, 이름, 호칭을 로그에 찍지 않음.
public class RegisterViewModel extends ViewModel {
    private static final String TAG = "RegisterViewModel";

    public static final int MIN_PHOTOS = 4;
    public static final int MAX_PHOTOS = 10;
    private static final int THUMB_JPEG_QUALITY = 85;
    private static final int PREVIEW_SIZE = 96;

    public static final int SAVE_NONE = 0;
    public static final int SAVE_OK = 1;
    public static final int SAVE_OK_NOTE_FAILED = 2;
    public static final int SAVE_FAILED = 3;
    public static final int SAVE_HONORIFIC_TAKEN = 4;

    public static class PhotoItem {
        public final int number;
        public boolean accepted;
        public int reasonRes;
        float[] embedding;
        byte[] thumbnail;
        public Bitmap preview;

        PhotoItem(int number) {
            this.number = number;
        }
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final List<PhotoItem> photos = new ArrayList<>();
    private List<FamilyPerson> people = new ArrayList<>();
    private int nextNumber = 1;
    private boolean busy = false;
    private int saveResult = SAVE_NONE;
    private Runnable listener;
    private boolean guideShown = false;

    private FaceCropper cropper;
    private FaceEmbedder embedder;

    public void setListener(Runnable listener) {
        this.listener = listener;
    }

    public List<PhotoItem> getPhotos() {
        return photos;
    }

    public List<FamilyPerson> getPeople() {
        return people;
    }

    public boolean isBusy() {
        return busy;
    }

    public boolean isGuideShown() {
        return guideShown;
    }

    public void setGuideShown(boolean value) {
        guideShown = value;
    }

    public int getSaveResult() {
        return saveResult;
    }

    public void clearStatus() {
        saveResult = SAVE_NONE;
    }

    public boolean hasRejected() {
        for (PhotoItem item : photos) {
            if (!item.accepted) {
                return true;
            }
        }
        return false;
    }

    public int acceptedCount() {
        int count = 0;
        for (PhotoItem item : photos) {
            if (item.accepted) {
                count++;
            }
        }
        return count;
    }

    public byte[] getPreviewThumbnail() {
        for (PhotoItem item : photos) {
            if (item.accepted) {
                return item.thumbnail;
            }
        }
        return null;
    }

    public List<String> existingNames() {
        List<String> names = new ArrayList<>();
        for (FamilyPerson person : people) {
            names.add(person.getName());
        }
        return names;
    }

    public List<String> existingHonorifics() {
        List<String> honorifics = new ArrayList<>();
        for (FamilyPerson person : people) {
            honorifics.add(person.getHonorific());
        }
        return honorifics;
    }

    public void removePhoto(int index) {
        if (busy || index < 0 || index >= photos.size()) {
            return;
        }
        photos.remove(index);
        notifyChanged();
    }

    public void loadPeople(Context context) {
        PeopleRepository repository = PeopleRepository.getInstance(context);
        executor.execute(() -> {
            List<FamilyPerson> loaded = repository.getAll();
            mainHandler.post(() -> {
                people = loaded;
                notifyChanged();
            });
        });
    }

    public void addPhotos(Context context, List<Uri> uris) {
        if (busy || uris.isEmpty()) {
            return;
        }
        Context appContext = context.getApplicationContext();
        setBusy(true);
        saveResult = SAVE_NONE;
        for (Uri uri : uris) {
            PhotoItem item = new PhotoItem(nextNumber++);
            executor.execute(() -> {
                checkPhoto(appContext, uri, item);
                mainHandler.post(() -> {
                    if (item.accepted && acceptedCount() >= MAX_PHOTOS) {
                        item.accepted = false;
                        item.reasonRes = R.string.register_reject_too_many;
                        item.embedding = null;
                        item.thumbnail = null;
                    }
                    photos.add(item);
                    notifyChanged();
                });
            });
        }
        executor.execute(() -> mainHandler.post(() -> setBusy(false)));
    }

    public void replacePhoto(Context context, PhotoItem old, Uri uri) {
        if (busy || !photos.contains(old)) {
            return;
        }
        Context appContext = context.getApplicationContext();
        setBusy(true);
        saveResult = SAVE_NONE;
        PhotoItem item = new PhotoItem(old.number);
        executor.execute(() -> {
            checkPhoto(appContext, uri, item);
            mainHandler.post(() -> {
                int index = photos.indexOf(old);
                if (index >= 0) {
                    photos.set(index, item);
                }
                setBusy(false);
            });
        });
    }

    private void checkPhoto(Context context, Uri uri, PhotoItem item) {
        Bitmap bitmap = null;
        try {
            if (cropper == null) {
                cropper = new FaceCropper();
            }
            if (embedder == null) {
                embedder = new FaceEmbedder(context);
            }
            bitmap = BitmapUtils.loadUpright(context, uri);
            item.preview = makePreview(bitmap);
            FaceCropper.Result face = cropper.detectAndCrop(bitmap);
            if (face.faceCount == 0) {
                item.reasonRes = R.string.register_reject_no_face;
            } else if (face.faceCount > 1) {
                item.reasonRes = R.string.register_reject_multiple;
            } else if (face.landmarksMissing) {
                item.reasonRes = R.string.register_reject_landmarks;
            } else {
                item.embedding = embedder.embed(face.face);
                item.thumbnail = toJpeg(face.face);
                item.accepted = true;
                face.face.recycle();
            }
        } catch (IOException | ExecutionException | IllegalStateException e) {
            Log.e(TAG, "Could not check photo: " + e.getClass().getSimpleName());
            item.reasonRes = R.string.register_reject_error;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            item.reasonRes = R.string.register_reject_error;
        } finally {
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private static Bitmap makePreview(Bitmap source) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        Bitmap square = Bitmap.createBitmap(source, x, y, side, side);
        Bitmap scaled = Bitmap.createScaledBitmap(square, PREVIEW_SIZE, PREVIEW_SIZE, true);
        if (scaled == source || scaled == square) {
            scaled = scaled.copy(Bitmap.Config.ARGB_8888, false);
        }
        return scaled;
    }

    private static byte[] toJpeg(Bitmap face) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        face.compress(Bitmap.CompressFormat.JPEG, THUMB_JPEG_QUALITY, out);
        return out.toByteArray();
    }

    public void save(Context context, String name, String honorific, String relation,
                     Integer birthYear, String aiMemo, String secretMemo) {
        if (busy) {
            return;
        }
        Context appContext = context.getApplicationContext();
        List<float[]> embeddings = new ArrayList<>();
        byte[] thumbnail = null;
        for (PhotoItem item : photos) {
            if (item.accepted) {
                embeddings.add(item.embedding);
                if (thumbnail == null) {
                    thumbnail = item.thumbnail;
                }
            }
        }
        if (embeddings.size() < MIN_PHOTOS) {
            return;
        }
        byte[] firstThumbnail = thumbnail;
        setBusy(true);
        executor.execute(() -> {
            int result = doSave(appContext, name, honorific, relation, birthYear,
                    embeddings, firstThumbnail, aiMemo, secretMemo);
            List<FamilyPerson> loaded = PeopleRepository.getInstance(appContext).getAll();
            mainHandler.post(() -> {
                people = loaded;
                saveResult = result;
                if (result == SAVE_OK || result == SAVE_OK_NOTE_FAILED) {
                    photos.clear();
                    nextNumber = 1;
                    guideShown = false;
                    FamilyDirectory.invalidate();
                }
                setBusy(false);
            });
        });
    }

    private int doSave(Context context, String name, String honorific, String relation,
                       Integer birthYear, List<float[]> embeddings, byte[] thumbnail,
                       String aiMemo, String secretMemo) {
        PeopleRepository repository = PeopleRepository.getInstance(context);
        List<String> honorifics = new ArrayList<>();
        for (FamilyPerson person : repository.getAll()) {
            honorifics.add(person.getHonorific());
        }
        if (PersonRules.isHonorificTaken(honorific, honorifics)) {
            return SAVE_HONORIFIC_TAKEN;
        }
        String id;
        try {
            id = repository.register(name, honorific, relation, birthYear, embeddings, thumbnail,
                    System.currentTimeMillis());
        } catch (PeopleRepository.HonorificTakenException e) {
            return SAVE_HONORIFIC_TAKEN;
        } catch (IllegalStateException e) {
            Log.e(TAG, "Could not save person: " + e.getClass().getSimpleName());
            return SAVE_FAILED;
        }
        SyncManager.requestSync(context);
        boolean hasNote = !aiMemo.trim().isEmpty() || !secretMemo.trim().isEmpty();
        if (hasNote && !MemoRepository.getInstance(context).savePersonNote(id, aiMemo, secretMemo)) {
            return SAVE_OK_NOTE_FAILED;
        }
        return SAVE_OK;
    }

    private void setBusy(boolean value) {
        busy = value;
        notifyChanged();
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.run();
        }
    }

    @Override
    protected void onCleared() {
        listener = null;
        executor.execute(() -> {
            if (cropper != null) {
                cropper.close();
            }
            if (embedder != null) {
                embedder.close();
            }
        });
        executor.shutdown();
    }
}
