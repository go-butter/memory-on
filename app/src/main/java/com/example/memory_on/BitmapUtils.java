package com.example.memory_on;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.util.Log;

import androidx.exifinterface.media.ExifInterface;

import java.io.IOException;
import java.io.InputStream;

// bitmap 축소와 EXIF 회전을 처리함. 얼굴 감지 전에 bitmap이 똑바로 서 있어야 하고 큰 사진은 줄여서 읽음.
public class BitmapUtils {
    private static final String TAG = "BitmapUtils";

    private static final int MAX_DECODE_SIDE = 1280;

    public static Bitmap loadUpright(Context context, Uri uri) throws IOException {
        ContentResolver resolver = context.getContentResolver();

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight);
        Bitmap bitmap;
        try (InputStream in = resolver.openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, options);
        }
        if (bitmap == null) {
            throw new IOException("Could not decode image: " + uri);
        }

        int orientation;
        try (InputStream in = resolver.openInputStream(uri)) {
            orientation = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        }

        Log.d(TAG, "Loaded " + bounds.outWidth + "x" + bounds.outHeight
                + " -> " + bitmap.getWidth() + "x" + bitmap.getHeight()
                + ", sample=" + options.inSampleSize + ", exif=" + orientation);
        return applyExifOrientation(bitmap, orientation);
    }

    private static int calculateSampleSize(int width, int height) {
        int sampleSize = 1;
        while (Math.max(width, height) / (sampleSize * 2) >= MAX_DECODE_SIDE) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    private static Bitmap applyExifOrientation(Bitmap bitmap, int orientation) {
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.setScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.setRotate(180);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.setRotate(180);
                matrix.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.setRotate(90);
                matrix.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.setRotate(90);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.setRotate(-90);
                matrix.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.setRotate(-90);
                break;
            default:
                return bitmap;
        }
        return transform(bitmap, matrix);
    }

    public static Bitmap rotate(Bitmap bitmap, int degrees) {
        if (degrees == 0) {
            return bitmap;
        }
        Matrix matrix = new Matrix();
        matrix.setRotate(degrees);
        return transform(bitmap, matrix);
    }

    private static Bitmap transform(Bitmap bitmap, Matrix matrix) {
        Bitmap result = Bitmap.createBitmap(bitmap, 0, 0,
                bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        bitmap.recycle();
        return result;
    }
}
