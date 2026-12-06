package com.example.memory_on;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.graphics.Rect;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.mlkit.vision.face.FaceLandmark;

import java.util.List;
import java.util.concurrent.ExecutionException;

// ML Kit 얼굴 감지 + landmark로 얼굴을 찾음. 얼굴이 정확히 하나이고 landmark 5개가 모두 있을 때만 FaceAligner로 정렬한 112x112를 돌려줌.
// 아니면 얼굴 개수만, 또는 landmarksMissing을 알려 주고 이름은 말하지 않음. 감지가 끝날 때까지 block되므로 main thread 밖에서 부를 것.
public class FaceCropper {
    private static final String TAG = "FaceCropper";

    public static class Result {
        public final int faceCount;
        public final Bitmap face;
        public final boolean landmarksMissing;
        public final float[] points;
        public final int boxSize;

        Result(int faceCount, Bitmap face, boolean landmarksMissing, float[] points, int boxSize) {
            this.faceCount = faceCount;
            this.face = face;
            this.landmarksMissing = landmarksMissing;
            this.points = points;
            this.boxSize = boxSize;
        }
    }

    private final FaceDetector detector;

    public FaceCropper() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .build();
        detector = FaceDetection.getClient(options);
    }

    public Result detectAndCrop(Bitmap bitmap) throws ExecutionException, InterruptedException {
        List<Face> faces = Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)));
        Log.d(TAG, "Detected " + faces.size() + " face(s) in "
                + bitmap.getWidth() + "x" + bitmap.getHeight());

        if (faces.size() != 1) {
            return new Result(faces.size(), null, false, null, -1);
        }

        Rect box = faces.get(0).getBoundingBox();
        int boxSize = Math.min(box.width(), box.height());
        float[] points = fivePoints(faces.get(0));
        if (points == null) {
            Log.d(TAG, "Landmarks missing");
            return new Result(1, null, true, null, boxSize);
        }

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] aligned = FaceAligner.warp(pixels, width, height, FaceAligner.similarityTransform(points));
        Bitmap face = Bitmap.createBitmap(aligned, FaceAligner.OUTPUT_SIZE, FaceAligner.OUTPUT_SIZE,
                Bitmap.Config.ARGB_8888);
        return new Result(1, face, false, points, boxSize);
    }

    private static float[] fivePoints(Face face) {
        FaceLandmark eyeA = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark eyeB = face.getLandmark(FaceLandmark.RIGHT_EYE);
        FaceLandmark nose = face.getLandmark(FaceLandmark.NOSE_BASE);
        FaceLandmark mouthA = face.getLandmark(FaceLandmark.MOUTH_LEFT);
        FaceLandmark mouthB = face.getLandmark(FaceLandmark.MOUTH_RIGHT);
        if (eyeA == null || eyeB == null || nose == null || mouthA == null || mouthB == null) {
            return null;
        }
        PointF[] eyes = sortByX(eyeA.getPosition(), eyeB.getPosition());
        PointF[] mouth = sortByX(mouthA.getPosition(), mouthB.getPosition());
        PointF n = nose.getPosition();
        return new float[]{
                eyes[0].x, eyes[0].y, eyes[1].x, eyes[1].y,
                n.x, n.y,
                mouth[0].x, mouth[0].y, mouth[1].x, mouth[1].y};
    }

    private static PointF[] sortByX(PointF a, PointF b) {
        return a.x <= b.x ? new PointF[]{a, b} : new PointF[]{b, a};
    }

    public void close() {
        detector.close();
    }
}
