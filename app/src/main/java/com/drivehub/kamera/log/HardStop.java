package com.drivehub.kamera.log;

/**
 * Emergency braking or an impact, from the speed alone: more than two thirds of full braking force for a second, or
 * a jump no brake can make. Ordinary braking, also firm, stays far below.
 */
public final class HardStop {
    private static final int KEPT = 12;
    /** km/h lost per second. */
    private static final double BRAKING = 23, FROM_KMH = 30;
    private static final long PAUSE_MS = 90_000;
    private final long[] at = new long[KEPT];
    private final float[] kmh = new float[KEPT];
    private int count;
    private long last = Long.MIN_VALUE / 2;
    /** Seen, but not told yet: a signal that only skipped is back at once. */
    private long since = -1;
    private float then;
    private static final long SURE_MS = 900;

    /** @return true once per event */
    public boolean feed(long ms, float speed) {
        if (!Float.isFinite(speed) || count > 0 && (ms <= at[count - 1] || ms - at[count - 1] > 1200)) { count = 0; since = -1; if (!Float.isFinite(speed)) return false; }
        if (count == KEPT) { System.arraycopy(at, 1, at, 0, KEPT - 1); System.arraycopy(kmh, 1, kmh, 0, KEPT - 1); count--; }
        at[count] = ms; kmh[count++] = speed;
        if (since >= 0) {
            if (speed > then + 6) since = -1;
            else if (ms - since >= SURE_MS) { since = -1; last = ms; return true; }
            return false;
        }
        if (ms - last < PAUSE_MS) return false;
        for (int i = count - 2; i >= 0; i--) {
            double s = (ms - at[i]) / 1000.0, lost = kmh[i] - speed;
            if (s > 2 || kmh[i] < FROM_KMH) continue;
            // Whole numbers and late readings: a short look must show clearly more than a long one.
            if (s >= 0.85 ? lost >= BRAKING * s : s >= 0.4 && lost >= 26) { since = ms; then = speed; return false; }
        }
        return false;
    }
}
