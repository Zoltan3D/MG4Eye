package com.drivehub.kamera.park;

/**
 * The look of the ground around the car as a small map of light and dark edges, 10 cm per cell. Comparing two of them
 * tells how far the car stands from the place where the first one was taken, without satellites and in a garage too.
 */
public final class GroundPatch {
    static final int ROWS = 104, COLS = 104;
    static final double CELL = 0.10;
    /** Rear axle in the map. */
    private static final double ROW0 = 58, COL0 = (COLS - 1) / 2.0;
    /** Edge strength 0..15, or -1 where nothing was seen. */
    final byte[] cells;
    GroundPatch(byte[] cells) { this.cells = cells; }

    interface Light { int at(double forward, double side); }
    static GroundPatch take(Light ground) {
        byte[] out = new byte[ROWS * COLS];
        for (int r = 0; r < ROWS; r++) for (int c = 0; c < COLS; c++) {
            double f = (ROW0 - r) * CELL, s = (c - COL0) * CELL;
            int a = ground.at(f + 0.1, s), b = ground.at(f - 0.1, s), d = ground.at(f, s + 0.1), e = ground.at(f, s - 0.1);
            out[r * COLS + c] = a < 0 || b < 0 || d < 0 || e < 0 ? -1 : (byte) Math.min(15, (Math.abs(a - b) + Math.abs(d - e)) / 5);
        }
        return new GroundPatch(out);
    }

    public String format() {
        StringBuilder s = new StringBuilder();
        for (byte v : cells) s.append(v < 0 ? '-' : (char) ('a' + v));
        return s.toString();
    }
    public static GroundPatch parse(String text) {
        if (text == null || text.length() != ROWS * COLS) return null;
        byte[] out = new byte[text.length()];
        for (int i = 0; i < out.length; i++) { int v = text.charAt(i) - 'a'; if (v > 15) return null; out[i] = (byte) (v < 0 ? -1 : v); }
        return new GroundPatch(out);
    }

    /** Where the car stands now, seen from where {@code then} was taken: forward, right (m), turn (rad), certainty 0..1. */
    public static double[] locate(GroundPatch then, GroundPatch now) {
        double[] best = {0, 0, 0, -1};
        search(then, now, best, 0, 0, 0, 1.6, 0.2, 15, 3, 3);
        search(then, now, best, best[0], best[1], best[2], 0.2, 0.1, 3, 1, 2);
        search(then, now, best, best[0], best[1], best[2], 0.06, 0.03, 1, 0.5, 1);
        return best;
    }
    private static void search(GroundPatch a, GroundPatch b, double[] best, double f0, double s0, double t0, double reach, double step, double turn, double turnStep, int skip) {
        double top = -1; double[] at = {f0, s0, t0};
        for (double t = -turn; t <= turn + 1e-9; t += turnStep) for (double f = -reach; f <= reach + 1e-9; f += step) for (double s = -reach; s <= reach + 1e-9; s += step) {
            double v = alike(a, b, f0 + f, s0 + s, t0 + Math.toRadians(t), skip);
            if (v > top) { top = v; at[0] = f0 + f; at[1] = s0 + s; at[2] = t0 + Math.toRadians(t); }
        }
        best[0] = at[0]; best[1] = at[1]; best[2] = at[2]; best[3] = top;
    }
    private static double alike(GroundPatch a, GroundPatch b, double f, double s, double t, int skip) {
        double c = Math.cos(t), n = Math.sin(t), sa = 0, sb = 0, saa = 0, sbb = 0, sab = 0;
        int k = 0;
        for (int r = 2; r < ROWS - 2; r += skip) for (int q = 2; q < COLS - 2; q += skip) {
            int vb = b.cells[r * COLS + q];
            if (vb < 0) continue;
            double x = (ROW0 - r) * CELL, y = (q - COL0) * CELL, fa = f + x * c - y * n, ya = s + x * n + y * c;
            int ra = (int) Math.round(ROW0 - fa / CELL), qa = (int) Math.round(ya / CELL + COL0);
            if (ra < 0 || qa < 0 || ra >= ROWS || qa >= COLS) continue;
            int va = a.cells[ra * COLS + qa];
            if (va < 0) continue;
            sa += va; sb += vb; saa += va * va; sbb += vb * vb; sab += va * vb; k++;
        }
        if (k * skip * skip < 2500) return -1;
        double va = saa - sa * sa / k, vb = sbb - sb * sb / k;
        return va < 1 || vb < 1 ? 0 : (sab - sa * sb / k) / Math.sqrt(va * vb);
    }
}
