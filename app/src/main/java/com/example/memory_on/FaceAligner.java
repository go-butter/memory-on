package com.example.memory_on;

// 얼굴 5점(두 눈, 코, 두 입꼬리)을 arcface template에 맞춰 112x112로 정렬함. android import가 없어서 JVM unit test로 확인함.
// PC(Python cv2)에서 쓴 5점 정렬과 같은 계산임 (닫힌 식 최소제곱).
public class FaceAligner {
    public static final int OUTPUT_SIZE = 112;

    static final double[] TEMPLATE = {
            38.2946, 51.6963,
            73.5318, 51.5014,
            56.0252, 71.7366,
            41.5493, 92.3655,
            70.7299, 92.2041};

    public static double[] similarityTransform(float[] points) {
        if (points == null || points.length != 10) {
            throw new IllegalArgumentException("Need 5 points (10 numbers)");
        }
        double srcMeanX = 0, srcMeanY = 0, dstMeanX = 0, dstMeanY = 0;
        for (int i = 0; i < 5; i++) {
            srcMeanX += points[2 * i];
            srcMeanY += points[2 * i + 1];
            dstMeanX += TEMPLATE[2 * i];
            dstMeanY += TEMPLATE[2 * i + 1];
        }
        srcMeanX /= 5;
        srcMeanY /= 5;
        dstMeanX /= 5;
        dstMeanY /= 5;

        double denom = 0, sumA = 0, sumB = 0;
        for (int i = 0; i < 5; i++) {
            double sx = points[2 * i] - srcMeanX;
            double sy = points[2 * i + 1] - srcMeanY;
            double dx = TEMPLATE[2 * i] - dstMeanX;
            double dy = TEMPLATE[2 * i + 1] - dstMeanY;
            denom += sx * sx + sy * sy;
            sumA += sx * dx + sy * dy;
            sumB += sx * dy - sy * dx;
        }
        if (denom == 0) {
            throw new IllegalArgumentException("All landmarks are the same point");
        }
        double a = sumA / denom;
        double b = sumB / denom;
        double tx = dstMeanX - (a * srcMeanX - b * srcMeanY);
        double ty = dstMeanY - (b * srcMeanX + a * srcMeanY);
        return new double[]{a, -b, tx, b, a, ty};
    }

    public static int[] warp(int[] src, int width, int height, double[] m) {
        double det = m[0] * m[4] - m[1] * m[3];
        if (det == 0) {
            throw new IllegalArgumentException("Transform is not invertible");
        }
        double i00 = m[4] / det;
        double i01 = -m[1] / det;
        double i10 = -m[3] / det;
        double i11 = m[0] / det;

        int[] out = new int[OUTPUT_SIZE * OUTPUT_SIZE];
        for (int y = 0; y < OUTPUT_SIZE; y++) {
            for (int x = 0; x < OUTPUT_SIZE; x++) {
                double u = x - m[2];
                double v = y - m[5];
                double sx = i00 * u + i01 * v;
                double sy = i10 * u + i11 * v;
                out[y * OUTPUT_SIZE + x] = sample(src, width, height, sx, sy);
            }
        }
        return out;
    }

    private static int sample(int[] src, int width, int height, double sx, double sy) {
        int x0 = (int) Math.floor(sx);
        int y0 = (int) Math.floor(sy);
        double fx = sx - x0;
        double fy = sy - y0;

        int p00 = pixelOrBlack(src, width, height, x0, y0);
        int p10 = pixelOrBlack(src, width, height, x0 + 1, y0);
        int p01 = pixelOrBlack(src, width, height, x0, y0 + 1);
        int p11 = pixelOrBlack(src, width, height, x0 + 1, y0 + 1);

        int r = mix(p00 >> 16, p10 >> 16, p01 >> 16, p11 >> 16, fx, fy);
        int g = mix(p00 >> 8, p10 >> 8, p01 >> 8, p11 >> 8, fx, fy);
        int b = mix(p00, p10, p01, p11, fx, fy);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int pixelOrBlack(int[] src, int width, int height, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return 0;
        }
        return src[y * width + x];
    }

    private static int mix(int c00, int c10, int c01, int c11, double fx, double fy) {
        double top = (c00 & 0xFF) * (1 - fx) + (c10 & 0xFF) * fx;
        double bottom = (c01 & 0xFF) * (1 - fx) + (c11 & 0xFF) * fx;
        int value = (int) Math.round(top * (1 - fy) + bottom * fy);
        return Math.max(0, Math.min(255, value));
    }
}
