package com.example.memory_on;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.Tensor;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Arrays;

// MobileFaceNet TFLite(LiteRT, assets/mobilefacenet.tflite)로 112x112 얼굴을 192차원 embedding으로 바꿈. 모델 asset은 APK에 압축 없이 들어 있어야 함 (openFd).
// thread-safe 아님: background thread 하나에서 인스턴스 하나만 사용해야 함. embedding을 로그에 찍지 않음.
public class FaceEmbedder {
    private static final String TAG = "FaceEmbedder";

    private static final String MODEL_FILE = "mobilefacenet.tflite";
    public static final int INPUT_SIZE = 112;
    public static final int EMBEDDING_SIZE = 192;
    private static final int[] EXPECTED_INPUT_SHAPE = {1, INPUT_SIZE, INPUT_SIZE, 3};
    private static final int[] EXPECTED_OUTPUT_SHAPE = {1, EMBEDDING_SIZE};

    private static final float PIXEL_MEAN = 128f;
    private static final float PIXEL_STD = 128f;

    private static final int NUM_THREADS = 4;
    private static final int BYTES_PER_FLOAT = 4;

    private final Interpreter interpreter;
    private final ByteBuffer inputBuffer;
    private final int[] pixels = new int[INPUT_SIZE * INPUT_SIZE];
    private final float[][] output = new float[1][EMBEDDING_SIZE];

    public FaceEmbedder(Context context) throws IOException {
        Interpreter.Options options = new Interpreter.Options().setNumThreads(NUM_THREADS);
        interpreter = new Interpreter(loadModel(context), options);
        checkTensors();

        inputBuffer = ByteBuffer.allocateDirect(BYTES_PER_FLOAT * INPUT_SIZE * INPUT_SIZE * 3);
        inputBuffer.order(ByteOrder.nativeOrder());
    }

    private static MappedByteBuffer loadModel(Context context) throws IOException {
        try (AssetFileDescriptor fd = context.getAssets().openFd(MODEL_FILE);
             FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
            return in.getChannel().map(FileChannel.MapMode.READ_ONLY,
                    fd.getStartOffset(), fd.getDeclaredLength());
        }
    }

    private void checkTensors() {
        Tensor input = interpreter.getInputTensor(0);
        Tensor output = interpreter.getOutputTensor(0);
        Log.d(TAG, "Input tensor: " + Arrays.toString(input.shape()) + " " + input.dataType());
        Log.d(TAG, "Output tensor: " + Arrays.toString(output.shape()) + " " + output.dataType());

        if (!Arrays.equals(input.shape(), EXPECTED_INPUT_SHAPE)
                || input.dataType() != DataType.FLOAT32
                || !Arrays.equals(output.shape(), EXPECTED_OUTPUT_SHAPE)
                || output.dataType() != DataType.FLOAT32) {
            interpreter.close();
            throw new IllegalStateException("Unexpected model tensors: input "
                    + Arrays.toString(input.shape()) + " " + input.dataType()
                    + ", output " + Arrays.toString(output.shape()) + " " + output.dataType()
                    + ". Expected input " + Arrays.toString(EXPECTED_INPUT_SHAPE)
                    + " FLOAT32, output " + Arrays.toString(EXPECTED_OUTPUT_SHAPE) + " FLOAT32.");
        }
    }

    public float[] embed(Bitmap face) {
        Bitmap scaled = Bitmap.createScaledBitmap(face, INPUT_SIZE, INPUT_SIZE, true);
        scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE);

        inputBuffer.rewind();
        for (int pixel : pixels) {
            inputBuffer.putFloat((Color.red(pixel) - PIXEL_MEAN) / PIXEL_STD);
            inputBuffer.putFloat((Color.green(pixel) - PIXEL_MEAN) / PIXEL_STD);
            inputBuffer.putFloat((Color.blue(pixel) - PIXEL_MEAN) / PIXEL_STD);
        }
        inputBuffer.rewind();

        long start = System.currentTimeMillis();
        interpreter.run(inputBuffer, output);
        Log.d(TAG, "Inference took " + (System.currentTimeMillis() - start) + " ms");

        return output[0].clone();
    }

    public void close() {
        interpreter.close();
    }
}
