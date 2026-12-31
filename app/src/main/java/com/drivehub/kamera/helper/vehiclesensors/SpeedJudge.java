package com.drivehub.kamera.helper.vehiclesensors;

/**
 * Decides whether another speed reading of the car can be believed. The usual one is right but only comes in whole km/h,
 * which is nearly a metre of error over one parking move. A finer one is used once it has agreed with it for a while,
 * and never further away from it than rounding explains.
 */
public final class SpeedJudge {
    /** The car may report metres per second or km/h. */
    private static final double[] UNITS = {3.6, 1};
    private static final int ENOUGH = 40;
    private static final double AGREES = 1.7, APART = 1.4;
    private final int[] right = new int[UNITS.length];
    private int seen, broken, vain;
    private double low = 999, high = -1, unit;

    /** @param usual whole km/h @param other the reading in question, any sign */
    public void feed(double usual, double other) {
        if (!Double.isFinite(usual) || !Double.isFinite(other) || usual < 2) return;
        low = Math.min(low, usual); high = Math.max(high, usual);
        double v = Math.abs(other);
        if (Math.abs(v * 3.6 - Math.rint(v * 3.6)) > 0.06 && Math.abs(v - Math.rint(v)) > 0.02) broken++;
        for (int i = 0; i < UNITS.length; i++) if (Math.abs(v * UNITS[i] - usual) <= AGREES) right[i]++;
        if (unit == 0 && high >= 15) vain++;
        // The latest minutes count, not the whole drive.
        if (++seen > 1200) { seen /= 2; broken /= 2; for (int i = 0; i < right.length; i++) right[i] /= 2; }
        if (seen < ENOUGH) return;
        if (unit != 0) { if (right[unit == 1 ? 1 : 0] < 0.7 * seen) forget(); return; }
        // Slow driving alone cannot tell the units apart.
        if (high - low < 4 || broken < 0.2 * seen) return;
        for (int i = 0; i < UNITS.length; i++) if (right[i] > 0.93 * seen) unit = UNITS[i];
    }
    private void forget() { unit = 0; seen = broken = 0; low = 999; high = -1; java.util.Arrays.fill(right, 0); }

    public boolean trusted() { return unit != 0; }
    /** Compared for minutes at all sorts of speeds, and still not it. */
    public boolean hopeless() { return unit == 0 && vain > 6000; }
    /** km/h per reported unit, 0 while unknown; kept for the next start. */
    public double unit() { return unit; }
    public void trust(double kept) { for (double u : UNITS) if (u == kept) unit = u; }
    /** Best speed in km/h, never negative. */
    public double best(double usual, double other) {
        if (unit == 0 || !Double.isFinite(other) || !Double.isFinite(usual)) return usual;
        double v = Math.abs(other) * unit;
        return Math.abs(v - usual) <= APART ? v : usual;
    }
}
