package com.drivehub.kamera.park;

import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import java.nio.ByteBuffer;

/**
 * Measures how far the car creeps while its speed signal still says zero: the ground beside the doors is compared with
 * the same ground a moment earlier. Only forwards and backwards; the steering angle tells the rest.
 */
public final class GroundTracker {
    /** Cells along the car and away from it; millimetres per cell. */
    private static final int LONG = 150, WIDE = 28, CELL = 20, REACH = 7;
    private static final long WAIT_MS = 180, STALE_MS = 700;
    private final int[][] pixel = new int[2][];
    private final float[][] before = new float[2][], now = new float[2][];
    private final long[] beforeMs = new long[2], newestMs = new long[2];
    private final double[] speed = new double[2];
    private Object preparedFor;

    public void prepare(FisheyeCamera[] cameras, CarFrame car) {
        if (preparedFor == cameras) return;
        preparedFor = cameras;
        double[] p = new double[3];
        for (int side = 0; side < 2; side++) {
            int[] px = new int[LONG * WIDE];
            for (int i = 0; i < LONG; i++) for (int j = 0; j < WIDE; j++) {
                double x = car.centerX + (side == 0 ? -1 : 1) * (car.width / 2 + 330 + j * CELL), y = car.centerY + (i - LONG / 2) * CELL;
                cameras[side].projectWorld(x, y, 0, p);
                px[i * WIDE + j] = cameras[side].validity(p, 80) < 1 ? -1 : ((int) Math.max(0, Math.min(479, Math.round(p[1]))) * 720 + (int) Math.max(0, Math.min(719, Math.round(p[0])))) * 2 + 1;
            }
            pixel[side] = px; before[side] = null; now[side] = new float[LONG * WIDE];
        }
    }

    public void sample(int side, ByteBuffer uyvy, long ms) {
        float[] a = now[side];
        int[] px = pixel[side];
        for (int i = 0; i < a.length; i++) a[i] = px[i] < 0 ? -1 : uyvy.get(px[i]) & 255;
        if (before[side] == null || ms - beforeMs[side] > STALE_MS) { keep(side, ms); speed[side] = 0; newestMs[side] = ms; return; }
        if (ms - beforeMs[side] < WAIT_MS) return;
        double shift = shift(before[side], a);
        newestMs[side] = ms;
        speed[side] = Double.isNaN(shift) || Math.abs(shift) < 3 ? 0 : shift / (ms - beforeMs[side]) * 3.6;
        // A short way is measured badly: wait until it is longer than one cell, but not for ever.
        if (Double.isNaN(shift) || Math.abs(shift) > 25 || ms - beforeMs[side] > 550) keep(side, ms);
    }
    private void keep(int side, long ms) { before[side] = now[side].clone(); beforeMs[side] = ms; }

    /** Millimetres driven forwards between two strips; NaN without a clear answer. */
    static double shift(float[] a, float[] b) {
        double[] cost = new double[2 * REACH + 1];
        double low = Double.MAX_VALUE, sum = 0;
        int best = 0;
        for (int s = -REACH; s <= REACH; s++) {
            double diff = 0, mean = 0;
            int n = 0;
            for (int i = REACH + 1; i < LONG - REACH - 1; i++) for (int j = 0; j < WIDE; j += 2) {
                float p = a[i * WIDE + j], q = b[(i + s) * WIDE + j], p1 = a[(i - 1) * WIDE + j], q1 = b[(i + s - 1) * WIDE + j];
                if (p < 0 || q < 0 || p1 < 0 || q1 < 0) continue;
                // Differences between neighbours: a passing shadow or an exposure step does not matter.
                diff += Math.min(40, Math.abs((p - p1) - (q - q1))); n++;
            }
            if (n < 400) return Double.NaN;
            cost[s + REACH] = diff / n; sum += diff / n;
            if (cost[s + REACH] < low) { low = cost[s + REACH]; best = s; }
        }
        // Smooth ground looks the same everywhere: better no answer than a wrong one.
        if (low > 0.90 * sum / cost.length) return Double.NaN;
        double part = 0;
        if (best > -REACH && best < REACH) {
            double l = cost[best + REACH - 1], r = cost[best + REACH + 1], d = l - 2 * low + r;
            if (d > 1e-6) part = Math.max(-0.5, Math.min(0.5, (l - r) / (2 * d)));
        }
        // Things move backwards (towards +y) when the car drives forwards.
        return (best + part) * CELL;
    }
    public double kmh(long ms) {
        double sum = 0; int n = 0;
        for (int i = 0; i < 2; i++) if (ms - newestMs[i] < STALE_MS && before[i] != null) { sum += speed[i]; n++; }
        return n == 0 ? 0 : sum / n;
    }
}
