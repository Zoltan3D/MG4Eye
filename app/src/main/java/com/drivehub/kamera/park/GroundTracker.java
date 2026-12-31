package com.drivehub.kamera.park;

import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import com.drivehub.kamera.steering.VehicleGeometry;
import java.nio.ByteBuffer;

/**
 * Measures how fast the car moves over the ground at walking pace, where the speed signal of the car is too coarse or
 * still says zero: the ground beside the doors is compared with the same ground a moment earlier. The steering angle says
 * how it turned meanwhile.
 */
public final class GroundTracker {
    /** Cells along the car and away from it; millimetres per cell; furthest shift that is looked at. */
    private static final int LONG = 150, WIDE = 28, CELL = 20, FAR = 24, AROUND = 4;
    private static final long WAIT_MS = 180, ROLLING_MS = 85, STALE_MS = 700;
    private final int[][] pixel = new int[2][];
    private final float[][] before = new float[2][], now = new float[2][];
    private final long[] beforeMs = new long[2], newestMs = new long[2];
    private final double[] speed = new double[2];
    private final boolean[] sure = new boolean[2];
    private Object preparedFor;
    /** Middle of the strip seen from the rear axle: how far forward, and how far out its nearest cell is. */
    private double ahead, out;
    private double low = -1.4, high = 1.4, bend;
    private boolean rolling;

    public void prepare(FisheyeCamera[] cameras, CarFrame car) {
        if (preparedFor == cameras) return;
        preparedFor = cameras;
        double[] p = new double[3];
        out = car.width / 2 + 330; ahead = VehicleGeometry.MG4.rearAxleY(car.centerY) - car.centerY;
        for (int side = 0; side < 2; side++) {
            int[] px = new int[LONG * WIDE];
            for (int i = 0; i < LONG; i++) for (int j = 0; j < WIDE; j++) {
                double x = car.centerX + (side == 0 ? -1 : 1) * (out + j * CELL), y = car.centerY + (i - LONG / 2) * CELL;
                cameras[side].projectWorld(x, y, 0, p);
                px[i * WIDE + j] = cameras[side].validity(p, 80) < 1 ? -1 : ((int) Math.max(0, Math.min(479, Math.round(p[1]))) * 720 + (int) Math.max(0, Math.min(719, Math.round(p[0])))) * 2 + 1;
            }
            pixel[side] = px; before[side] = null; now[side] = new float[LONG * WIDE];
        }
    }

    /** What the car itself says, km/h, negative in reverse, and its curve (positive right, per mm). Zero: anything below its first step. */
    public void expect(double kmh, double curvaturePerMm) {
        boolean moves = Math.abs(kmh) >= 1;
        if (moves != rolling) for (int side = 0; side < 2; side++) { before[side] = null; sure[side] = false; }
        rolling = moves; bend = Double.isFinite(curvaturePerMm) ? curvaturePerMm : 0;
        // Whole numbers may be rounded or cut off.
        double v = Math.abs(kmh), a = moves ? v - 0.7 : -1.4, b = moves ? v + 1.2 : 1.4;
        low = kmh < 0 ? -b : a; high = kmh < 0 ? -a : b;
    }

    /** @param taken when the camera took the picture; only differences count @param ms the present time */
    public void sample(int side, ByteBuffer uyvy, long taken, long ms) {
        float[] a = now[side];
        int[] px = pixel[side];
        for (int i = 0; i < a.length; i++) a[i] = px[i] < 0 ? -1 : uyvy.get(px[i]) & 255;
        long dt = taken - beforeMs[side];
        if (before[side] == null || dt > STALE_MS || dt < 0) { keep(side, taken); speed[side] = 0; sure[side] = false; newestMs[side] = ms; return; }
        if (dt < (rolling ? ROLLING_MS : WAIT_MS)) return;
        double from = low * dt / 3.6, to = high * dt / 3.6;
        double shift = Math.max(Math.abs(from), Math.abs(to)) > (FAR - AROUND) * CELL ? Double.NaN : shift(before[side], a, from, to, bend, ahead, side == 0 ? -out : out);
        newestMs[side] = ms;
        sure[side] = !Double.isNaN(shift);
        speed[side] = !sure[side] || !rolling && Math.abs(shift) < 3 ? 0 : shift / dt * 3.6;
        // A short way is measured badly: wait until it is longer than one cell, but not for ever.
        if (rolling || !sure[side] || Math.abs(shift) > 25 || dt > 550) keep(side, taken);
    }
    private void keep(int side, long ms) { before[side] = now[side].clone(); beforeMs[side] = ms; }

    static double shift(float[] a, float[] b) { return shift(a, b, -140, 140, 0, 1100, 1250); }
    /**
     * Millimetres driven forwards between two strips; NaN without a clear answer.
     * @param from and to: what is possible @param bend curve driven meanwhile, positive right @param ahead of the rear axle is the
     * middle of the strip, and out its nearest cell, negative on the left
     */
    static double shift(float[] a, float[] b, double from, double to, double bend, double ahead, double out) {
        int first = Math.max(-FAR, (int) Math.floor(from / CELL) - AROUND), last = Math.min(FAR, (int) Math.ceil(to / CELL) + AROUND), many = last - first + 1;
        double[] cost = new double[many];
        double low = Double.MAX_VALUE, sum = 0;
        int best = 0;
        for (int s = 0; s < many; s++) {
            double way = (s + first) * CELL, turn = way * bend, diff = 0;
            int n = 0;
            boolean straight = Math.abs(turn) < 0.0008;
            int margin = Math.abs(s + first) + 2;
            for (int i = margin; i < LONG - margin; i++) for (int j = 0; j < WIDE; j += 2) {
                float p = a[i * WIDE + j], p1 = a[(i - 1) * WIDE + j], q, q1;
                if (p < 0 || p1 < 0) continue;
                if (straight) { q = b[(i + s + first) * WIDE + j]; q1 = b[(i + s + first - 1) * WIDE + j]; }
                else {
                    // Where this bit of ground lies now, seen from the turned car.
                    double x = ahead - (i - LONG / 2) * CELL - way, y = (out < 0 ? out - j * CELL : out + j * CELL) - way * turn / 2;
                    double row = LONG / 2 - (x + y * turn - ahead) / CELL, col = ((y - x * turn) - out) / (out < 0 ? -CELL : CELL);
                    q = at(b, row, col); q1 = at(b, row - 1, col + turn * (out < 0 ? 1 : -1));
                }
                if (q < 0 || q1 < 0) continue;
                // Differences between neighbours: a passing shadow or an exposure step does not matter.
                diff += Math.min(40, Math.abs((p - p1) - (q - q1))); n++;
            }
            if (n < 350) return Double.NaN;
            cost[s] = diff / n; sum += diff / n;
            if (cost[s] < low) { low = cost[s]; best = s; }
        }
        // Smooth ground looks the same everywhere: better no answer than a wrong one.
        double second = Double.MAX_VALUE;
        for (int s = 0; s < many; s++) if (Math.abs(s - best) > 2) second = Math.min(second, cost[s]);
        if (low > 0.90 * sum / many || second < 1.04 * low) return Double.NaN;
        double part = 0;
        if (best > 0 && best < many - 1) {
            double l = cost[best - 1], r = cost[best + 1], d = l - 2 * low + r;
            if (d > 1e-6) part = Math.max(-0.5, Math.min(0.5, (l - r) / (2 * d)));
        }
        // Things move backwards (towards +y) when the car drives forwards.
        double way = (best + first + part) * CELL;
        return way < from - CELL || way > to + CELL ? Double.NaN : way;
    }
    private static float at(float[] b, double row, double col) {
        int i = (int) Math.floor(row), j = (int) Math.floor(col);
        if (i < 0 || j < 0 || i + 1 >= LONG || j + 1 >= WIDE) return -1;
        float f = (float) (row - i), g = (float) (col - j), p = b[i * WIDE + j], q = b[i * WIDE + j + 1], r = b[(i + 1) * WIDE + j], s = b[(i + 1) * WIDE + j + 1];
        return p < 0 || q < 0 || r < 0 || s < 0 ? -1 : (p * (1 - g) + q * g) * (1 - f) + (r * (1 - g) + s * g) * f;
    }

    /** Creeping below the first step of the speed signal; 0 when nothing is seen to move. */
    public double kmh(long ms) {
        double sum = 0; int n = 0;
        for (int i = 0; i < 2; i++) if (ms - newestMs[i] < STALE_MS && before[i] != null) { sum += speed[i]; n++; }
        return n == 0 ? 0 : sum / n;
    }
    /** The same at walking pace, or NaN when the ground gives no clear answer. */
    public double rolling(long ms) {
        double sum = 0; int n = 0;
        for (int i = 0; i < 2; i++) if (rolling && sure[i] && ms - newestMs[i] < 250) { sum += speed[i]; n++; }
        return n == 0 || n == 2 && Math.abs(speed[0] - speed[1]) > 0.9 ? Double.NaN : sum / n;
    }
}
