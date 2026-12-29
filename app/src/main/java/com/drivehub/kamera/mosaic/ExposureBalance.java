package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import java.nio.ByteBuffer;

/**
 * Evens out brightness between the four cameras. Both cameras of a corner see the same ground points; their
 * measured luma gives one small least-squares problem, so no camera is taken as the reference.
 */
public final class ExposureBalance {
    /** corner -> {side camera, front/rear camera} */
    private static final int[][] PAIRS = {{0, 2}, {1, 2}, {0, 3}, {1, 3}};
    private static final double MAX_LOG = 0.55, SMOOTH = 0.12, PULL = 0.15;
    private final int[][][] offsets = new int[4][2][];
    private final double[][] mean = new double[4][2];
    private final double[] log = new double[4], whole = new double[4];
    private final float[] gains = {1, 1, 1, 1};

    public ExposureBalance(FisheyeCamera[] cameras, CarFrame car) {
        double[] a = new double[3], b = new double[3];
        for (int p = 0; p < 4; p++) {
            int[][] points = new int[2][64];
            int n = 0;
            double sx = PAIRS[p][0] == 0 ? -1 : 1, sy = PAIRS[p][1] == 2 ? -1 : 1;
            for (int i = 0; i < 8; i++) for (int j = 0; j < 8; j++) {
                double x = car.centerX + sx * (car.width / 2 + 150 + 220 * i), y = car.centerY + sy * (car.length / 2 + 150 + 220 * j);
                FisheyeCamera ca = cameras[PAIRS[p][0]], cb = cameras[PAIRS[p][1]];
                ca.projectWorld(x, y, 0, a);
                cb.projectWorld(x, y, 0, b);
                if (ca.validity(a, 84) < 1 || cb.validity(b, 84) < 1) continue;
                points[0][n] = offset(a);
                points[1][n++] = offset(b);
            }
            for (int s = 0; s < 2; s++) offsets[p][s] = java.util.Arrays.copyOf(points[s], n);
        }
    }

    private static int offset(double[] p) {
        int u = (int) Math.max(0, Math.min(719, Math.round(p[0]))), v = (int) Math.max(0, Math.min(479, Math.round(p[1])));
        return (v * 720 + u) * 2 + 1; // UYVY: luma is the odd byte
    }

    /** Mean luma of whole pictures, 0 to 235: dark asphalt by day is not night, there is a sky above it. */
    public double brightness() {
        double sum = 0; int n = 0;
        for (double v : whole) if (v > 0) { sum += v; n++; }
        return n == 0 ? 120 : sum / n;
    }

    public int sampleCount(int corner) { return offsets[corner][0].length; }

    /** GL thread, right after a new frame was copied. */
    public void measure(int camera, ByteBuffer uyvy) {
        double all = 0; int n = 0;
        for (int v = 12; v < 470; v += 24) for (int u = 60; u < 660; u += 30) { all += uyvy.get((v * 720 + u) * 2 + 1) & 255; n++; }
        whole[camera] = Math.max(1, all / n - 16);
        for (int p = 0; p < 4; p++) for (int s = 0; s < 2; s++) {
            if (PAIRS[p][s] != camera || offsets[p][s].length == 0) continue;
            double sum = 0;
            for (int o : offsets[p][s]) sum += uyvy.get(o) & 255;
            mean[p][s] = Math.max(1, sum / offsets[p][s].length - 16);
        }
    }

    /** One smoothed step. The result multiplies the RGB of each camera. */
    public float[] update() {
        double[][] m = new double[4][5];
        for (int i = 0; i < 4; i++) m[i][i] = PULL;
        for (int p = 0; p < 4; p++) {
            // Near-black pairs carry noise, not exposure.
            if (offsets[p][0].length < 6 || mean[p][0] < 6 || mean[p][1] < 6) continue;
            int a = PAIRS[p][0], b = PAIRS[p][1];
            double d = Math.log(mean[p][1] / mean[p][0]);
            m[a][a] += 1; m[b][b] += 1; m[a][b] -= 1; m[b][a] -= 1;
            m[a][4] += d; m[b][4] -= d;
        }
        for (int c = 0; c < 4; c++) for (int r = 0; r < 4; r++) {
            if (r == c) continue;
            double f = m[r][c] / m[c][c];
            for (int k = c; k < 5; k++) m[r][k] -= f * m[c][k];
        }
        for (int i = 0; i < 4; i++) {
            double target = Math.max(-MAX_LOG, Math.min(MAX_LOG, m[i][4] / m[i][i]));
            log[i] += SMOOTH * (target - log[i]);
            gains[i] = (float) Math.exp(log[i]);
        }
        return gains;
    }

    public float[] gains() { return gains; }
}
