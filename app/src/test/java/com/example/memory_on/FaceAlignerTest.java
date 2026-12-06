package com.example.memory_on;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

// FaceAligner가 PC 정렬(cv2.warpAffine)과 같은 행렬과 결과를 내는지 확인함.
// fixture는 합성 이미지로 미리 만든 값임 (얼굴 사진 없음).
public class FaceAlignerTest {

    private static final int MAX_DIFF_INSIDE = 1;
    private static final int MAX_DIFF_BORDER = 8;
    private static final double MAX_MEAN_DIFF = 0.5;
    private static final double MATRIX_TOLERANCE = 1e-4;

    private static class Case {
        String name;
        float[] points;
        double[] matrix;
        List<String> rows = new ArrayList<>();
    }

    private int width;
    private int height;

    private int[] syntheticPixels() {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = x;
                int g = y + 40;
                int b = (x * x + y * y) / 300;
                pixels[y * width + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return pixels;
    }

    private List<Case> loadCases() throws IOException {
        InputStream in = getClass().getClassLoader().getResourceAsStream("align_fixture.txt");
        assertNotNull("align_fixture.txt missing", in);
        List<Case> cases = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            Case current = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split(" ");
                switch (parts[0]) {
                    case "size":
                        width = Integer.parseInt(parts[1]);
                        height = Integer.parseInt(parts[2]);
                        break;
                    case "case":
                        current = new Case();
                        current.name = parts[1];
                        cases.add(current);
                        break;
                    case "points":
                        current.points = new float[10];
                        for (int i = 0; i < 10; i++) {
                            current.points[i] = Float.parseFloat(parts[i + 1]);
                        }
                        break;
                    case "matrix":
                        current.matrix = new double[6];
                        for (int i = 0; i < 6; i++) {
                            current.matrix[i] = Double.parseDouble(parts[i + 1]);
                        }
                        break;
                    case "row":
                        current.rows.add(parts[1]);
                        break;
                    default:
                        throw new IOException("Unknown fixture line: " + parts[0]);
                }
            }
        }
        return cases;
    }

    @Test
    public void matrixMatchesPc() throws IOException {
        for (Case c : loadCases()) {
            double[] m = FaceAligner.similarityTransform(c.points);
            for (int i = 0; i < 6; i++) {
                assertEquals(c.name + " m[" + i + "]", c.matrix[i], m[i], MATRIX_TOLERANCE);
            }
        }
    }

    @Test
    public void templatePointsMapToThemselves() {
        float[] points = new float[10];
        for (int i = 0; i < 10; i++) {
            points[i] = (float) FaceAligner.TEMPLATE[i];
        }
        double[] m = FaceAligner.similarityTransform(points);
        for (int i = 0; i < 5; i++) {
            double x = points[2 * i];
            double y = points[2 * i + 1];
            double tx = m[0] * x + m[1] * y + m[2];
            double ty = m[3] * x + m[4] * y + m[5];
            assertEquals(FaceAligner.TEMPLATE[2 * i], tx, 1e-3);
            assertEquals(FaceAligner.TEMPLATE[2 * i + 1], ty, 1e-3);
        }
    }

    @Test
    public void warpMatchesPc() throws IOException {
        List<Case> cases = loadCases();
        int[] src = syntheticPixels();
        for (Case c : cases) {
            double[] m = FaceAligner.similarityTransform(c.points);
            int[] out = FaceAligner.warp(src, width, height, m);
            assertEquals(c.name + " rows", FaceAligner.OUTPUT_SIZE, c.rows.size());

            int maxInside = 0;
            int maxBorder = 0;
            long sumDiff = 0;
            for (int y = 0; y < FaceAligner.OUTPUT_SIZE; y++) {
                String row = c.rows.get(y);
                for (int x = 0; x < FaceAligner.OUTPUT_SIZE; x++) {
                    int expected = Integer.parseInt(row.substring(x * 6, x * 6 + 6), 16);
                    int actual = out[y * FaceAligner.OUTPUT_SIZE + x];
                    boolean border = isBorder(m, x, y);
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        int d = Math.abs(((expected >> shift) & 0xFF) - ((actual >> shift) & 0xFF));
                        if (border) {
                            maxBorder = Math.max(maxBorder, d);
                        } else {
                            maxInside = Math.max(maxInside, d);
                        }
                        sumDiff += d;
                    }
                }
            }
            double meanDiff = sumDiff / (double) (FaceAligner.OUTPUT_SIZE * FaceAligner.OUTPUT_SIZE * 3);
            System.out.println(c.name + ": max diff inside " + maxInside + ", border " + maxBorder
                    + ", mean " + meanDiff);
            assertTrue(c.name + " inside diff " + maxInside, maxInside <= MAX_DIFF_INSIDE);
            assertTrue(c.name + " border diff " + maxBorder, maxBorder <= MAX_DIFF_BORDER);
            assertTrue(c.name + " mean diff " + meanDiff, meanDiff <= MAX_MEAN_DIFF);
        }
    }

    private boolean isBorder(double[] m, int x, int y) {
        double det = m[0] * m[4] - m[1] * m[3];
        double u = x - m[2];
        double v = y - m[5];
        double sx = (m[4] * u - m[1] * v) / det;
        double sy = (-m[3] * u + m[0] * v) / det;
        int x0 = (int) Math.floor(sx);
        int y0 = (int) Math.floor(sy);
        int inside = 0;
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = 0; dx <= 1; dx++) {
                int px = x0 + dx;
                int py = y0 + dy;
                if (px >= 0 && py >= 0 && px < width && py < height) {
                    inside++;
                }
            }
        }
        return inside > 0 && inside < 4;
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsWrongPointCount() {
        FaceAligner.similarityTransform(new float[8]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsSamePoint() {
        FaceAligner.similarityTransform(new float[10]);
    }
}
