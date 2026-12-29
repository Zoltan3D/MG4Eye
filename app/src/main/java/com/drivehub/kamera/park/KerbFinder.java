package com.drivehub.kamera.park;

import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import com.drivehub.kamera.steering.VehicleGeometry;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Distance from the body to the kerb, seen by the camera under the mirror. Looks for one straight edge along the car;
 * without a clear one it says nothing. One thread.
 */
public final class KerbFinder {
    private static final int STATIONS = 26, STEPS = 60;
    /** Closer than this the body hides the ground or throws its own shadow. */
    private static final double FIRST = 60, STEP = 20, NEAR = 26;
    private static final int CONTRAST = 13;
    private final int[][] source = new int[2][STATIONS * STEPS * 3];
    private final double[] along = new double[STATIONS];
    private final double[] line = new double[STEPS];
    private final double[] recentFront = new double[5], recentRear = new double[5];
    private int count;
    private boolean lastRight;
    /** Millimetres next to the axles, NaN while nothing is certain. */
    public volatile double front = Double.NaN, rear = Double.NaN;

    public KerbFinder(FisheyeCamera[] cameras, CarFrame car) {
        double[] p = new double[3];
        double from = VehicleGeometry.MG4.frontAxleY(car.centerY) - 350, to = VehicleGeometry.MG4.rearAxleY(car.centerY) + 350;
        for (int side = 0; side < 2; side++) for (int s = 0; s < STATIONS; s++) {
            double y = from + (to - from) * s / (STATIONS - 1);
            along[s] = y - car.centerY;
            for (int d = 0; d < STEPS; d++) for (int k = -1; k <= 1; k++) {
                double x = car.centerX + (side == 0 ? -1 : 1) * (car.width / 2 + FIRST + d * STEP);
                cameras[side].projectWorld(x, y + k * 28, 0, p);
                int at = (s * STEPS + d) * 3 + k + 1;
                if (cameras[side].validity(p, 86) < 1) { source[side][at] = -1; continue; }
                int u = (int) Math.max(0, Math.min(719, Math.round(p[0]))), v = (int) Math.max(0, Math.min(479, Math.round(p[1])));
                source[side][at] = (v * 720 + u) * 2 + 1;
            }
        }
    }

    public void sample(boolean right, ByteBuffer uyvy) {
        if (right != lastRight) { count = 0; lastRight = right; front = rear = Double.NaN; }
        double[][] edges = new double[STATIONS][];
        int[] table = source[right ? 1 : 0];
        int seen = 0;
        for (int s = 0; s < STATIONS; s++) {
            boolean whole = true;
            for (int d = 0; d < STEPS; d++) {
                int sum = 0, n = 0;
                for (int k = 0; k < 3; k++) { int at = table[(s * STEPS + d) * 3 + k]; if (at >= 0) { sum += uyvy.get(at) & 255; n++; } }
                line[d] = n == 0 ? Double.NaN : sum / (double) n;
                if (n == 0 && d < 20) whole = false;
            }
            if (whole) seen++;
            edges[s] = whole ? edges() : new double[0];
        }
        double[] found = seen < STATIONS / 2 ? null : straight(edges, seen);
        push(found);
    }

    /** Places where the brightness jumps, in mm from the body. */
    private double[] edges() {
        double[] jump = new double[STEPS], out = new double[STEPS];
        int n = 0;
        for (int d = 3; d < STEPS - 3; d++) jump[d] = Math.abs(line[d + 1] + line[d + 2] + line[d + 3] - line[d - 1] - line[d - 2] - line[d - 3]) / 3;
        for (int d = 3; d < STEPS - 3; d++)
            if (jump[d] >= CONTRAST && jump[d] >= jump[d - 1] && jump[d] > jump[d + 1] && jump[d] >= jump[d - 2] && jump[d] >= jump[d + 2]) {
                double a = jump[d - 1], b = jump[d + 1], m = jump[d], bend = a + b - 2 * m;
                out[n++] = FIRST + STEP * (d + (bend < -1e-6 ? (a - b) / (2 * bend) : 0));
            }
        return Arrays.copyOf(out, n);
    }

    /** The edge nearest to the car that runs along most of it; {front, rear} or null. */
    private double[] straight(double[][] edges, int seen) {
        double[] best = null;
        double nearest = Double.MAX_VALUE;
        for (int a = 0; a < STATIONS / 2; a += 2) for (int b = STATIONS / 2; b < STATIONS; b += 2)
            for (double p : edges[a]) for (double q : edges[b]) {
                double slope = (q - p) / (along[b] - along[a]);
                if (Math.abs(slope) > 0.2) continue;
                int hits = 0;
                double n = 0, sx = 0, sy = 0, sxx = 0, sxy = 0;
                for (int s = 0; s < STATIONS; s++) {
                    double want = p + slope * (along[s] - along[a]), off = NEAR, at = 0;
                    for (double e : edges[s]) if (Math.abs(e - want) < off) { off = Math.abs(e - want); at = e; }
                    if (off < NEAR) { hits++; n++; sx += along[s]; sy += at; sxx += along[s] * along[s]; sxy += along[s] * at; }
                }
                if (hits < 0.72 * seen) continue;
                double det = n * sxx - sx * sx;
                if (Math.abs(det) < 1) continue;
                double m = (n * sxy - sx * sy) / det, c = (sy - m * sx) / n;
                double f = c + m * VehicleGeometry.MG4.frontAxleY(0), r = c + m * VehicleGeometry.MG4.rearAxleY(0);
                if (f + r < nearest) { nearest = f + r; best = new double[]{f, r}; }
            }
        return best;
    }

    private void push(double[] found) {
        recentFront[count % 5] = found == null ? Double.NaN : found[0];
        recentRear[count % 5] = found == null ? Double.NaN : found[1];
        count++;
        front = middle(recentFront); rear = middle(recentRear);
    }
    /** Three of the last five looks have to agree. */
    private double middle(double[] recent) {
        double[] v = new double[5];
        int n = 0;
        for (int i = 0; i < Math.min(5, count); i++) if (!Double.isNaN(recent[i])) v[n++] = recent[i];
        if (n < 3) return Double.NaN;
        Arrays.sort(v, 0, n);
        double m = v[n / 2];
        int close = 0;
        for (int i = 0; i < n; i++) if (Math.abs(v[i] - m) < 60) close++;
        return close < 3 ? Double.NaN : m;
    }
}
