package com.drivehub.kamera.park;

import com.drivehub.kamera.rivela.Bowl;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import com.drivehub.kamera.steering.VehicleGeometry;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Finds painted parking lines close to where the driver put the frame. It never proposes a space of its own: with worn
 * paint, rain or paving it simply finds nothing and the frame stays where it is. One thread.
 */
public final class LineFinder {
    /** Where to look: a space in the car's present frame. */
    public static final class Request {
        final ParkSpot guess;
        /** Following a space already found: search close by only. */
        final boolean follow;
        public Request(ParkSpot guess, boolean follow) { this.guess = guess; this.follow = follow; }
        /** Only a picture of the ground, for the learned manoeuvres. */
        public static Request ground() { return new Request(null, false); }
        public ParkSpot guess() { return guess; }
        public boolean follow() { return follow; }
    }
    /** The same space, moved onto the lines. */
    public static final class Result {
        public final Request request;
        /** Null when no convincing line was found. */
        public final ParkSpot spot;
        /** Which lines were seen: along the space, and across its ends. */
        public final boolean sides, ends;
        /** Every space of the row that can be seen, the one closest to the guess first; empty when only the line along the road is there. */
        public ParkSpot[] row = {};
        /** For each of them: something stands there, most likely a car. Only a hint: a sharp shadow looks similar. */
        public boolean[] taken = {};
        /** Set for {@link Request#ground()} only. */
        public GroundPatch ground;
        Result(Request request, ParkSpot spot, boolean sides, boolean ends) { this.request = request; this.spot = spot; this.sides = sides; this.ends = ends; }
    }

    private static final double CELL = 0.05, AHEAD = 6.2, BEHIND = 9.4, BESIDE = 7.6;
    private static final int ROWS = (int) ((AHEAD + BEHIND) / CELL), COLS = (int) (2 * BESIDE / CELL);
    /** Paint is about 10 cm wide: brighter than the ground 14 cm away on both sides. */
    private static final double REACH = 0.14;
    private static final int CONTRAST = 16;
    private static final double SURE = 0.55, SEEN = 0.45;
    private final int[] source = new int[ROWS * COLS];
    private final int[][] cells = new int[4][];
    private final short[] luma = new short[ROWS * COLS];
    private Request request;
    private int missing;

    public LineFinder(FisheyeCamera[] cameras, CarFrame car) {
        double[] p = new double[3];
        double axle = VehicleGeometry.MG4.rearAxleY(car.centerY);
        int[] n = new int[4];
        int[][] list = new int[4][ROWS * COLS];
        Arrays.fill(luma, (short) -1);
        for (int r = 0; r < ROWS; r++) for (int c = 0; c < COLS; c++) {
            double x = car.centerX + (c * CELL - BESIDE) * 1000, y = axle - (AHEAD - r * CELL) * 1000;
            if (Math.abs(x - car.centerX) < car.width / 2 + 60 && Math.abs(y - car.centerY) < car.length / 2 + 80) continue;
            double[] own = Bowl.preference(car, x, y, car.front(), car.rear(), car.width / 2);
            int best = 0;
            for (int k = 1; k < 4; k++) if (own[k] > own[best]) best = k;
            cameras[best].projectWorld(x, y, 0, p);
            if (cameras[best].validity(p, 86) < 1) continue;
            int u = (int) Math.max(0, Math.min(719, Math.round(p[0]))), v = (int) Math.max(0, Math.min(479, Math.round(p[1])));
            source[r * COLS + c] = (v * 720 + u) * 2 + 1; // UYVY: luma is the odd byte
            list[best][n[best]++] = r * COLS + c;
        }
        for (int k = 0; k < 4; k++) cells[k] = Arrays.copyOf(list[k], n[k]);
    }

    public void start(Request wanted) { request = wanted; missing = wanted == null ? 0 : 15; }
    public boolean wants(int camera) { return (missing >> camera & 1) != 0; }
    public void sample(int camera, ByteBuffer uyvy) {
        if (!wants(camera)) return;
        for (int cell : cells[camera]) luma[cell] = (short) (uyvy.get(source[cell]) & 255);
        missing &= ~(1 << camera);
    }
    /** @return null while pictures are still missing, or without a request */
    public Result finish() {
        if (request == null || missing != 0) return null;
        Result found;
        if (request.guess == null) { found = new Result(request, null, false, false); found.ground = GroundPatch.take(this::at); }
        else found = request.guess.parallel ? kerb(request) : bay(request);
        request = null;
        return found;
    }

    /** For tests: a ground painted by hand instead of four cameras. */
    interface Ground { int luma(double forward, double side); }
    static Result look(Ground ground, Request wanted) {
        LineFinder f = new LineFinder(ground);
        f.request = wanted;
        return f.finish();
    }
    private LineFinder(Ground ground) {
        for (int r = 0; r < ROWS; r++) for (int c = 0; c < COLS; c++) luma[r * COLS + c] = (short) ground.luma(AHEAD - r * CELL, c * CELL - BESIDE);
    }

    private int at(double forward, double side) {
        int r = (int) Math.round((AHEAD - forward) / CELL), c = (int) Math.round((side + BESIDE) / CELL);
        return r < 0 || c < 0 || r >= ROWS || c >= COLS ? -1 : luma[r * COLS + c];
    }
    /** 0 on plain ground up to 1 on clear paint, -1 where nothing can be seen; (nf, ns) points across the line. */
    private double paint(double f, double s, double nf, double ns) {
        int a = at(f + nf * REACH, s + ns * REACH), b = at(f - nf * REACH, s - ns * REACH), sum = 0;
        if (a < 0 || b < 0) return -1;
        // Three points across the paint: far away the picture is grainy.
        for (int i = -1; i <= 1; i++) { int v = at(f + nf * i * 0.04, s + ns * i * 0.04); if (v < 0) return -1; sum += v; }
        return Math.max(0, Math.min(1, (sum / 3.0 - Math.max(a, b) - 5) / CONTRAST));
    }

    /** A straight piece in the axes of the space: along it from a to b at the given distance across, or the other way round. */
    private final class Axes {
        final double f, s, c, n;
        Axes(ParkSpot g, double turn) { f = g.forward; s = g.side; c = Math.cos(g.heading() + turn); n = Math.sin(g.heading() + turn); }
        /** Share of the visible part that is painted; 0 when too little can be seen. */
        double lengthwise(double across, double from, double to) { return share(from, across, to, across, -n, c); }
        double crosswise(double along, double from, double to) { return share(along, from, along, to, c, n); }
        private double share(double a0, double b0, double a1, double b1, double nf, double ns) {
            int steps = (int) Math.max(8, Math.hypot(a1 - a0, b1 - b0) / 0.08), seen = 0;
            double on = 0;
            for (int i = 0; i <= steps; i++) {
                double a = a0 + (a1 - a0) * i / steps, b = b0 + (b1 - b0) * i / steps;
                double p = paint(f + a * c - b * n, s + a * n + b * c, nf, ns);
                if (p >= 0) { seen++; on += p; }
            }
            return seen < SEEN * (steps + 1) ? 0 : on / seen;
        }
    }

    /** Centre of all equally good answers: a short line fits a whole range of angles. */
    private static final class Middle {
        private final double[][] top = new double[4000][];
        private int n;
        double best;
        void add(double v, double turn, double across) {
            if (v < best - 0.06 || v <= 0.3) return;
            best = Math.max(best, v);
            if (n == top.length) prune();
            if (n < top.length) top[n++] = new double[]{v, turn, across};
        }
        private void prune() { int m = 0; for (int i = 0; i < n; i++) if (top[i][0] >= best - 0.06) top[m++] = top[i]; n = m; }
        double turn() { return mean(1); }
        double across() { return mean(2); }
        private double mean(int k) {
            double sum = 0, w = 0, at = 0;
            for (int i = 0; i < n; i++) if (top[i][0] == best) at = top[i][2];
            // Only answers around the best one: another line further away is not averaged in.
            for (int i = 0; i < n; i++) if (top[i][0] >= best - 0.06 && Math.abs(top[i][2] - at) < 0.2) { double g = top[i][0] - best + 0.061; sum += g * top[i][k]; w += g; }
            return w == 0 ? 0 : sum / w;
        }
    }

    /** Line between the road and the space, then the marks at both ends. */
    private Result kerb(Request q) {
        ParkSpot g = q.guess;
        double road = g.right ? -1 : 1, half = g.length / 2, reach = q.follow ? 0.35 : 0.7, turnMax = q.follow ? 4 : 9;
        double best = 0, turn = 0, across = 0;
        Middle middle = new Middle();
        for (double t = -turnMax; t <= turnMax; t += 0.5) {
            Axes x = new Axes(g, Math.toRadians(t));
            for (double o = -reach; o <= reach; o += 0.04) {
                // The nearest of two equal lines wins.
                double v = x.lengthwise(road * ParkSpot.WIDTH / 2 + o, -half - 0.6, half + 0.6) - 0.06 * Math.abs(o) - 0.006 * Math.abs(t);
                middle.add(v, t, o);
            }
        }
        best = middle.best; turn = Math.toRadians(middle.turn()); across = middle.across();
        boolean side = best > SURE;
        if (!side) { turn = 0; across = 0; }
        Axes x = new Axes(g, turn);
        double line = road * ParkSpot.WIDTH / 2 + across, inner = line - road * 1.1, outer = line - road * 0.15;
        if (!q.follow) return row(q, x, turn, across, inner, outer, line - road * 0.6, side);
        double[] front = end(x, half, reach, inner, outer), rear = end(x, -half, reach, inner, outer);
        if (!side && front[0] < SURE && rear[0] < SURE) return new Result(q, null, false, false);
        double head = front[0] > SURE ? front[1] : rear[0] > SURE ? rear[1] + g.length : half, tail = rear[0] > SURE ? rear[1] : front[0] > SURE ? front[1] - g.length : -half;
        return new Result(q, between(g, x, turn, across, tail, head), side, front[0] > SURE || rear[0] > SURE);
    }
    private static ParkSpot between(ParkSpot g, Axes x, double turn, double across, double tail, double head) {
        double mid = (head + tail) / 2;
        return new ParkSpot(true, g.right, 0, 1, head - tail).at(g.forward + mid * x.c - across * x.n, g.side + mid * x.n + across * x.c, g.angle + turn);
    }

    /** Lengths a painted kerb space can have, and the usual one when only one of its ends is in sight. */
    private static final double SHORT = 4.7, LONG = 8.2, USUAL = 6.0;
    /** How far along the row to look, from the middle of the guess. */
    private static final double ROW = 7.4;
    /**
     * All cross lines of the row and the spaces between them. A frame that only fits its own two ends would lie across the
     * line between two free spaces, or stretch over both.
     */
    private Result row(Request q, Axes x, double turn, double across, double inner, double outer, double near, boolean side) {
        ParkSpot g = q.guess;
        int n = (int) (ROW / 0.04);
        double[] v = new double[2 * n + 1];
        for (int i = 0; i <= 2 * n; i++) {
            double o = (i - n) * 0.04;
            // Often only a short T is painted.
            v[i] = Math.max(x.crosswise(o, inner, outer), 0.9 * x.crosswise(o, near, outer));
        }
        double[] at = new double[24], sure = new double[24];
        int lines = 0;
        for (int i = 0; i <= 2 * n; i++) {
            if (v[i] <= SURE) continue;
            // The strongest within reach of a hand; equally strong neighbours share.
            double top = v[i], sum = 0, w = 0;
            int to = i;
            for (int k = i; k <= Math.min(2 * n, to + 6); k++) if (v[k] > SURE) { to = k; top = Math.max(top, v[k]); }
            for (int k = i; k <= to; k++) if (v[k] > top - 0.08) { double p = v[k] - top + 0.09; sum += p * (k - n) * 0.04; w += p; }
            // Wider than any line: a kerb, a shadow or a car.
            if ((to - i) * 0.04 < 0.5 && lines < at.length) { at[lines] = sum / w; sure[lines++] = top; }
            i = to;
        }
        java.util.List<double[]> found = new java.util.ArrayList<>();
        double usual = USUAL;
        for (int a = 0; a < lines; a++) for (int b = a + 1; b < lines; b++) {
            double length = at[b] - at[a];
            if (length < SHORT || length > LONG) continue;
            boolean one = true;
            // A crack or a manhole may lie in between, another line may not.
            for (int k = a + 1; k < b; k++) one &= sure[k] < 0.8 * Math.min(sure[a], sure[b]);
            if (one) { found.add(new double[]{at[a], at[b], 0}); usual = length; }
        }
        // Next to the first and the last line, and beside a wide unmarked stretch, one end has to do.
        for (int a = 0; a < lines; a++) for (int way = -1; way <= 1; way += 2) {
            double from = way > 0 ? at[a] : at[a] - usual, to = way > 0 ? at[a] + usual : at[a];
            // One lonely mark without the line along the road has to be a clear one.
            boolean free = side || sure[a] > 0.75;
            for (int k = 0; k < lines; k++) free &= k == a || at[k] < from - 0.3 || at[k] > to + 0.3;
            for (double[] f : found) free &= f[1] < from + 0.3 || f[0] > to - 0.3;
            if (free) found.add(new double[]{from, to, 1});
        }
        found.sort((a, b) -> Double.compare(Math.abs(a[0] + a[1]) / 2 + 0.8 * a[2], Math.abs(b[0] + b[1]) / 2 + 0.8 * b[2]));
        ParkSpot[] row = new ParkSpot[found.size()];
        for (int i = 0; i < row.length; i++) row[i] = between(g, x, turn, across, found.get(i)[0], found.get(i)[1]);
        // Without any cross line the frame can only be laid along the road.
        Result r = new Result(q, row.length > 0 ? row[0] : side ? between(g, x, turn, across, -g.length / 2, g.length / 2) : null, side, row.length > 0);
        r.row = row; r.taken = new boolean[row.length];
        for (int i = 0; i < row.length; i++) r.taken[i] = taken(x, found.get(i)[0], found.get(i)[1], inner, outer);
        return r;
    }
    /**
     * Free ground is even and about as bright as the road next to it. Seen from above, a parked car is a jumble of wheels,
     * body and reflections, or a dark block at night.
     */
    private boolean taken(Axes x, double tail, double head, double inner, double outer) {
        double road = Math.signum(outer - inner), from = tail + 0.4, step = (head - tail - 0.8) / 4, most = 0;
        int busy = 0;
        for (int i = 0; i < 4; i++) {
            double[] in = light(x, from + i * step, from + (i + 1) * step, outer - road * 0.15, outer - road * 1.35), out = light(x, from + i * step, from + (i + 1) * step, outer + road * 0.35, outer + road * 1.0);
            if (in == null) continue;
            most = Math.max(most, in[1]);
            if (in[1] > 27 || out != null && in[0] < 0.68 * out[0]) busy++;
        }
        return busy >= 2 && most > 18;
    }
    /** Mean and spread of the brightness; null when too little of it can be seen. */
    private double[] light(Axes x, double a0, double a1, double b0, double b1) {
        double sum = 0, square = 0;
        int n = 0, all = 0;
        for (double a = a0; a < a1; a += 0.08) for (double t = 0; t <= 1; t += 0.08) {
            double b = b0 + (b1 - b0) * t;
            int v = at(x.f + a * x.c - b * x.n, x.s + a * x.n + b * x.c);
            all++;
            if (v < 0) continue;
            sum += v; square += v * v; n++;
        }
        return n < all / 2 ? null : new double[]{sum / n, Math.sqrt(Math.max(0, square / n - sum / n * sum / n))};
    }
    private double[] end(Axes x, double around, double reach, double inner, double outer) {
        double best = 0, at = around;
        for (double o = -reach; o <= reach; o += 0.04) {
            double v = x.crosswise(around + o, inner, outer) - 0.06 * Math.abs(o);
            if (v > best) { best = v; at = around + o; }
        }
        return new double[]{best, at};
    }

    /** Two long parallel lines, then the place where they begin. */
    private Result bay(Request q) {
        ParkSpot g = q.guess;
        double half = g.length / 2, reach = q.follow ? 0.35 : 0.8, turnMax = q.follow ? 4 : 9, best = 0, turn = 0, across = 0, wide = 0;
        int n = (int) ((1.45 + reach) / 0.04);
        double[] profile = new double[2 * n + 1];
        Middle middle = new Middle();
        for (double t = -turnMax; t <= turnMax; t += 0.5) {
            Axes x = new Axes(g, Math.toRadians(t));
            // Only the mouth of the bay is in sight between two parked cars.
            for (int i = 0; i <= 2 * n; i++) profile[i] = x.lengthwise((i - n) * 0.04, half - 1.6, half - 0.2);
            for (int a = 0; a <= 2 * n; a++) for (int b = a + 55; b <= Math.min(2 * n, a + 72); b++) {
                double o = (a + b - 2 * n) * 0.02;
                if (Math.abs(o) > reach) continue;
                double v = Math.min(profile[a], profile[b]) - 0.06 * Math.abs(o) - 0.006 * Math.abs(t);
                if (v > best) { best = v; wide = (b - a) * 0.04; }
                middle.add(v, t, o);
            }
        }
        turn = Math.toRadians(middle.turn()); across = middle.across();
        if (best < SURE) return new Result(q, null, false, false);
        Axes x = new Axes(g, turn);
        double start = 0, top = 0;
        for (double o = -reach; o <= reach; o += 0.04) {
            double v = 0;
            for (int s = -1; s <= 1; s += 2) v += x.lengthwise(across + s * wide / 2, half + o - 0.8, half + o) - x.lengthwise(across + s * wide / 2, half + o + 0.1, half + o + 0.9);
            v -= 0.1 * Math.abs(o);
            if (v > top) { top = v; start = o; }
        }
        boolean mouth = top > 1.1;
        if (!mouth) start = 0;
        return new Result(q, new ParkSpot(false, g.right, g.forward + start * x.c - across * x.n, g.side + start * x.n + across * x.c, g.length).turned(g.angle + turn), true, mouth);
    }
}
