package com.drivehub.kamera.fun;

/** Where the car has been, for the marks its tyres leave in the game view. Metres, seen from the rear axle. One thread. */
public final class TireTrail {
    private static final int SIZE = 160;
    private static final double EVERY = 0.22;
    private final double[] x = new double[SIZE], y = new double[SIZE], h = new double[SIZE], black = new double[SIZE];
    private int next, used;
    private double px, py, heading, since;

    /** @param kmh negative in reverse @param curvature 1/m, positive to the right */
    public void move(double kmh, double curvature, double seconds) {
        if (!Double.isFinite(kmh) || kmh == 0) return;
        double bend = Double.isFinite(curvature) ? curvature : 0, run = kmh / 3.6 * Math.min(0.2, seconds);
        px += run * Math.cos(heading + bend * run / 2); py += run * Math.sin(heading + bend * run / 2); heading += bend * run;
        since += Math.abs(run);
        if (since < EVERY * Math.max(1, Math.abs(kmh) / 25)) return;
        since = 0;
        x[next] = px; y[next] = py; h[next] = heading;
        // Bends leave rubber; more so when they are fast.
        black[next] = Math.max(0, Math.min(1, (Math.abs(bend) - 0.03) * (4 + Math.abs(kmh) * 0.5)));
        next = (next + 1) % SIZE; used = Math.min(SIZE, used + 1);
    }
    public int size() { return used; }
    public void clear() { used = 0; }
    private int at(int i) { return (next - used + i + SIZE) % SIZE; }
    public double black(int i) { return black[at(i)] * (used < SIZE ? 1 : Math.min(1, (i + 1) / 30.0)); }
    /** Oldest first: metres forward and right of the present rear axle, for the wheel this far beside the middle. */
    public void point(int i, double beside, double[] out) {
        int k = at(i);
        double wx = x[k] - Math.sin(h[k]) * beside - px, wy = y[k] + Math.cos(h[k]) * beside - py, c = Math.cos(heading), s = Math.sin(heading);
        out[0] = wx * c + wy * s; out[1] = -wx * s + wy * c;
    }
}
