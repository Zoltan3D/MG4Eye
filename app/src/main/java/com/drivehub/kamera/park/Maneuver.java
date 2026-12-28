package com.drivehub.kamera.park;

import com.drivehub.kamera.steering.VehicleGeometry;

/**
 * Learns one manoeuvre while the driver shows it, for example into the own garage, and later tells how to do the same
 * again. It finds its place from the look of the ground at the start. Like the other help it never drives.
 */
public final class Maneuver {
    public enum Phase { EMPTY, SAVED, LEARNING, LOOKING, FOLLOW, DONE, LOST, FAR }
    private static final double STEP = 0.05, LOOK_AHEAD = 0.9, STOPPED = 0.4, FASTEST = 12, SURE = 0.45;
    private static final int MOST = 2400;
    private final double lock;
    private Phase phase = Phase.EMPTY;
    /** Forward, right, heading and direction (+1/-1) of every step, from the starting place. */
    private float[][] path = {};
    private GroundPatch ground;
    private float[][] taking = new float[MOST][];
    private int taken;
    private double x, y, heading, kmh, curvature, distance, start, wanted;
    private int at, end;
    private boolean switching;

    public Maneuver(double maxCurvature) { lock = maxCurvature; }

    // ---- keeping ----
    public String format() {
        if (path.length == 0 || ground == null) return "";
        StringBuilder s = new StringBuilder("mg4eye-way 1\n").append(ground.format());
        for (float[] p : path) s.append('\n').append(Math.round(p[0] * 1000)).append(' ').append(Math.round(p[1] * 1000)).append(' ').append(Math.round(p[2] * 10000)).append(' ').append(p[3] > 0 ? 1 : -1);
        return s.toString();
    }
    public void load(String text) {
        path = new float[0][]; ground = null; phase = Phase.EMPTY;
        if (text == null || !text.startsWith("mg4eye-way 1\n")) return;
        String[] lines = text.split("\n");
        try {
            GroundPatch g = GroundPatch.parse(lines[1]);
            float[][] p = new float[lines.length - 2][];
            for (int i = 0; i < p.length; i++) { String[] q = lines[i + 2].split(" "); p[i] = new float[]{Integer.parseInt(q[0]) / 1000f, Integer.parseInt(q[1]) / 1000f, Integer.parseInt(q[2]) / 10000f, Integer.parseInt(q[3])}; }
            if (g == null || p.length < 10) return;
            ground = g; path = p; phase = Phase.SAVED;
        } catch (RuntimeException damaged) { path = new float[0][]; }
    }

    // ---- driver ----
    public void learn(GroundPatch here) { if (here == null) return; ground = here; x = y = heading = 0; taken = 0; phase = Phase.LEARNING; add(1); }
    /** @return true when something worth keeping was shown */
    public boolean finish() {
        if (phase != Phase.LEARNING) return false;
        if (taken < 20) { phase = path.length > 0 ? Phase.SAVED : Phase.EMPTY; return false; }
        path = java.util.Arrays.copyOf(taking, taken);
        // The first step only marks the place: it takes the direction of the drive that follows.
        path[0][3] = path[1][3];
        phase = Phase.SAVED;
        return true;
    }
    public void look() { if (path.length > 0) phase = Phase.LOOKING; }
    /** Compare the ground here with the ground at the start; slow, not for the drawing thread. */
    public double[] locate(GroundPatch here) { return here == null || ground == null ? null : GroundPatch.locate(ground, here); }
    public void begin(double[] place) {
        if (phase != Phase.LOOKING) return;
        if (place == null || place[3] < SURE) { phase = Phase.FAR; return; }
        x = place[0]; y = place[1]; heading = place[2]; at = 0; segment(); phase = Phase.FOLLOW; aim();
    }
    public void cancel() { phase = path.length > 0 ? Phase.SAVED : Phase.EMPTY; }

    // ---- car ----
    public void update(double signedKmh, double k, double seconds) {
        if (phase != Phase.LEARNING && phase != Phase.FOLLOW) return;
        if (!Double.isFinite(signedKmh) || !Double.isFinite(k) || Math.abs(signedKmh) > FASTEST && phase == Phase.FOLLOW) { phase = Phase.LOST; return; }
        kmh = signedKmh; curvature = k;
        double run = signedKmh / 3.6 * Math.max(0, Math.min(0.5, seconds)), turn = k * run;
        x += run * Math.cos(heading + turn / 2); y += run * Math.sin(heading + turn / 2); heading += turn;
        if (phase == Phase.LEARNING) {
            float[] last = taking[taken - 1];
            if (Math.hypot(x - last[0], y - last[1]) >= STEP) { add(run >= 0 ? 1 : -1); if (taken == MOST) finish(); }
            return;
        }
        aim();
    }
    private void add(int direction) { taking[taken++] = new float[]{(float) x, (float) y, (float) heading, direction}; }

    /** Piece driven in one direction. */
    private void segment() { end = at; while (end + 1 < path.length && path[end + 1][3] == path[Math.min(at + 1, path.length - 1)][3]) end++; start = 0; switching = true; }
    private double direction() { return path[Math.min(at + 1, path.length - 1)][3]; }

    private void aim() {
        // Nearest point ahead on this piece; never back.
        double near = 9;
        int from = at;
        for (int i = from; i <= Math.min(end, from + 40); i++) { double d = Math.hypot(path[i][0] - x, path[i][1] - y); if (d < near) { near = d; at = i; } }
        if (near > 0.9) { phase = Phase.LOST; return; }
        double sign = direction(), rest = 0;
        for (int i = at; i < end; i++) rest += Math.hypot(path[i + 1][0] - path[i][0], path[i + 1][1] - path[i][1]);
        // Along the last bit, what is left in the driving direction counts.
        if (at == end) rest = Math.max(0, sign * ((path[end][0] - x) * Math.cos(heading) + (path[end][1] - y) * Math.sin(heading)));
        distance = sign * rest;
        start = Math.max(start, rest);
        boolean stopped = Math.abs(kmh) < STOPPED;
        if (switching && !stopped && kmh * sign > 0) switching = false;
        if (rest < (stopped ? 0.12 : 0.02)) {
            if (end >= path.length - 1) { if (stopped) { phase = Phase.DONE; distance = 0; } return; }
            at = end; segment(); aim(); return;
        }
        // Aim at a point a little further on; past the end, straight on from there.
        double ahead = LOOK_AHEAD, tx = path[end][0] + sign * Math.cos(path[end][2]) * ahead, ty = path[end][1] + sign * Math.sin(path[end][2]) * ahead, sum = 0;
        for (int i = at; i < end; i++) {
            sum += Math.hypot(path[i + 1][0] - path[i][0], path[i + 1][1] - path[i][1]);
            if (sum >= ahead) { tx = path[i + 1][0]; ty = path[i + 1][1]; break; }
        }
        if (sum < ahead) { double more = ahead - sum; tx = path[end][0] + sign * Math.cos(path[end][2]) * more; ty = path[end][1] + sign * Math.sin(path[end][2]) * more; }
        double dx = tx - x, dy = ty - y, side = -dx * Math.sin(heading) + dy * Math.cos(heading), l2 = dx * dx + dy * dy;
        wanted = Math.max(-1, Math.min(1, 2 * side / Math.max(0.2, l2) / lock));
    }

    // ---- what to show ----
    public Phase phase() { return phase; }
    public double distance() { return distance; }
    public double progress() { return start <= 0 ? 0 : 1 - Math.abs(distance) / start; }
    public double wantedWheel() { return phase == Phase.FOLLOW ? wanted : 0; }
    public double wheel() { return Math.max(-1, Math.min(1, curvature / lock)); }
    public boolean wheelReady() { return Math.abs(wheel() - wantedWheel()) < 0.16; }
    /** Direction still to be engaged before this piece. */
    public boolean switching() { return switching && Math.abs(kmh) < STOPPED; }
    public boolean brake() { double v = Math.abs(kmh); return phase == Phase.FOLLOW && v > STOPPED && Math.abs(distance) < 0.08 + 0.10 * v; }
    public double learnedMetres() { double s = 0; int n = phase == Phase.LEARNING ? taken : path.length; float[][] p = phase == Phase.LEARNING ? taking : path; for (int i = 1; i < n; i++) s += Math.hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]); return s; }
    /** The rest of the way seen from the car: forward, right, forward, right... */
    public double[] way() {
        int n = phase == Phase.LEARNING ? taken : path.length, from = phase == Phase.FOLLOW ? at : 0, skip = 4;
        float[][] p = phase == Phase.LEARNING ? taking : path;
        double[] out = new double[Math.max(0, (n - from + skip - 1) / skip) * 2];
        for (int i = from, k = 0; i < n && k < out.length; i += skip, k += 2) seen(p[i][0], p[i][1], out, k);
        return out;
    }
    /** Outline of the car at the end. */
    public double[] goal() {
        float[] e = path[path.length - 1];
        double[] out = new double[8];
        double c = Math.cos(e[2]), s = Math.sin(e[2]), back = -VehicleGeometry.MG4.rearOverhangMm / 1000, nose = back + VehicleGeometry.MG4.lengthMm / 1000, half = VehicleGeometry.MG4.widthMm / 2000;
        for (int i = 0; i < 4; i++) { double l = i == 0 || i == 3 ? nose : back, w = i < 2 ? -half : half; seen(e[0] + l * c - w * s, e[1] + l * s + w * c, out, 2 * i); }
        return out;
    }
    private void seen(double px, double py, double[] out, int k) { double dx = px - x, dy = py - y; out[k] = dx * Math.cos(heading) + dy * Math.sin(heading); out[k + 1] = -dx * Math.sin(heading) + dy * Math.cos(heading); }
}
