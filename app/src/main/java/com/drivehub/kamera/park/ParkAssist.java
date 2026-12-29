package com.drivehub.kamera.park;

import com.drivehub.kamera.steering.VehicleGeometry;

/**
 * Tells the driver one thing at a time to reverse into a space the driver has pointed at. It never drives.
 * <p>
 * The remaining manoeuvre is computed again from the estimated position at every step, so turning a little late or not
 * quite to full lock is corrected instead of adding up. Position comes from speed and steering only: it drifts, which is
 * why the parking sensors always have the last word. No Android dependency; one thread.
 */
public final class ParkAssist {
    public enum Phase { PLACE, ALIGN, STEER_IN, ARC_IN, STEER_STRAIGHT, REVERSE_STRAIGHT, STEER_OUT, ARC_OUT, STEER_FORWARD, ARC_FORWARD, STEER_BACK, ARC_BACK, STEER_FINISH, FINISH, DONE, LOST,
        OUT_STEER_FORWARD, OUT_FORWARD, OUT_STEER_BACK, OUT_BACK, FREE }
    /** Why a space cannot be used from here. */
    public enum Problem { NONE, TOO_SHORT, TOO_CLOSE, TOO_FAR, NOT_ALIGNED }

    static final double AXLE_TO_REAR = VehicleGeometry.MG4.rearOverhangMm / 1000, LENGTH = VehicleGeometry.MG4.lengthMm / 1000,
            HALF_WIDTH = VehicleGeometry.MG4.widthMm / 2000, AXLE_TO_NOSE = LENGTH - AXLE_TO_REAR;
    /** Gaps kept to the neighbours while planning and at the rear at the end. */
    static final double REAR_GAP = 0.35, TIGHT_GAP = 0.20;
    private static final double MAX_ANGLE = Math.toRadians(47), ON_POINT = 0.12, NEAR = 0.11, STOPPED_KMH = 0.4, STRAIGHT = 0.10;
    /** Room kept to the corners of the neighbouring cars, best first. */
    private static final double[] SIDE_GAPS = {0.35, 0.30, 0.26, 0.22};
    private static final double SHORTEST = 5.25;
    private static final double OUT_GAP = 0.20;
    private static final int MAX_MOVES = 7;
    private static final double GIVE_UP_KMH = 12, SENSOR_STOP_CM = 30;

    private final double lock;
    private Phase phase = Phase.PLACE;
    private Problem problem = Problem.NONE;
    private ParkSpot spot = ParkSpot.suggest(true, true);
    /** Rear axle since the space was placed: metres forward and right, heading to the right. */
    private double x, y, heading, curvature, kmh;
    private double distance, start, hold = 1, idle;
    private int rearCm = -1;
    /** Angle left when a short space has to be finished by driving forwards; 0 when reversing is enough. */
    private double swing;
    /** Where the reversing arc would end if it went on to angle zero, see {@link #reversing()}. */
    private double baseU, baseV;
    /** Moves planned inside a very short space; 1 when reversing alone is enough. */
    private int moves = 1, shuffles;
    private int frontCm = -1;
    private boolean forwardFirst, lastMove;
    /** For each side gap: moves, angle, u, v, and the length it was worked out for. */
    private final double[][] plans = new double[SIDE_GAPS.length][5];
    private double sideGap;
    private static final double[] SWINGS = {0, Math.toRadians(6), Math.toRadians(9), Math.toRadians(12), Math.toRadians(15)};

    /** @param maxCurvature full lock at the rear axle, 1/m */
    public ParkAssist(double maxCurvature) {
        if (!(maxCurvature > 0.05 && maxCurvature < 1)) throw new IllegalArgumentException("Implausible steering limit");
        lock = maxCurvature;
    }

    // ---- charging ----
    /** Flap of the MG4: on the left, above and just behind the rear wheel. From the middle of the car, forward and right. */
    public static final double PORT_ALONG = -1.72, PORT_ACROSS = -0.88;
    /** The post, seen from the middle of the space: towards the nose of the parked car and to its right. Null: any space. */
    private double[] post;
    public double[] post() { return post == null ? null : post.clone(); }
    public void setPost(double[] at) { post = at == null ? null : at.clone(); if (phase == Phase.PLACE) check(); }
    /** Where the driver tapped, metres forward and right of the present rear axle. */
    public void postAt(double forward, double side) {
        ParkSpot s = spot();
        double c = Math.cos(s.heading()), n = Math.sin(s.heading()), dx = forward - s.forward, dy = side - s.side;
        setPost(new double[]{Math.max(-6, Math.min(6, dx * c + dy * n)), Math.max(-5, Math.min(5, -dx * n + dy * c))});
    }
    /** How far the parked car stands from its usual place, to bring the flap next to the post. */
    private double shift() {
        if (post == null || spot.leaving) return 0;
        double want = post[0] - PORT_ALONG - usual(), free = Math.max(0, (spot.length - LENGTH) / 2 - 0.3);
        return spot.parallel ? Math.max(-free, Math.min(free, want)) : Math.max(-0.12, Math.min(0.7, want));
    }
    /** Metres from the flap to the post once parked. */
    public double cable() { return post == null ? 0 : Math.hypot(post[0] - goalOffset() - PORT_ALONG, post[1] - PORT_ACROSS); }
    /** Flap and post as they lie now: forward, right, twice. */
    public double[] chargeLine() { return post == null ? null : fromCar(points(goalOffset() + PORT_ALONG, PORT_ACROSS, post[0], post[1])); }
    private double[] points(double a, double b, double c, double d) {
        double k = Math.cos(spot.heading()), n = Math.sin(spot.heading());
        return new double[]{spot.forward + a * k - b * n, spot.side + a * n + b * k, spot.forward + c * k - d * n, spot.side + c * n + d * k};
    }

    // ---- driver ----
    public void begin(boolean parallel, boolean right) { x = y = heading = 0; phase = Phase.PLACE; spot = home = ParkSpot.suggest(parallel, right); following = true; caught = false; check(); }

    // ---- looking for a space ----
    /** Driving on this far from a chosen space means: not this one. */
    private static final double LET_GO = 1.2;
    /** Standing this long means: this one. */
    private static final double CHOSEN_S = 0.4;
    /** While looking, the frame travels beside the car at this place. */
    private ParkSpot home = spot;
    /** Travelling with the car; otherwise the frame lies on the ground. */
    private boolean following;
    /** On lines seen while rolling. */
    private boolean caught;
    /** Where the car is since this help exists; only differences count. */
    private double roadX, roadY, roadHeading;
    public boolean following() { return phase == Phase.PLACE && !spot.leaving && following; }
    /** The frame lies on lines that were found while the car was rolling. */
    public boolean caught() { return caught; }
    /** Remember this when a picture is taken ... */
    public double[] whereabouts() { return new double[]{roadX, roadY, roadHeading}; }
    /** ... to know where something seen in it is now. */
    public ParkSpot since(double[] pose, ParkSpot seen) {
        double c = Math.cos(pose[2]), s = Math.sin(pose[2]), fx = roadX - pose[0], fy = roadY - pose[1];
        double df = fx * c + fy * s, ds = -fx * s + fy * c, turn = roadHeading - pose[2];
        double cc = Math.cos(turn), ss = Math.sin(turn), a = seen.forward - df, b = seen.side - ds;
        return seen.at(a * cc + b * ss, -a * ss + b * cc, seen.angle - turn);
    }
    /** Lines of a space beside the rolling car: the frame stays on them until the car has gone past. */
    public void catchOn(ParkSpot seen) {
        if (!following() && !caught) return;
        if (phase != Phase.PLACE || Math.abs(seen.forward - home.forward) > LET_GO) return;
        x = y = heading = 0; spot = seen; caught = true; following = false;
        // The row is as far away as it was here.
        home = home.movedTo(home.forward, seen.side);
        check();
    }
    /** The usual place beside the car, where the next space is looked for. */
    public ParkSpot home() { return home; }
    /** Which side, without starting again. */
    public void side(boolean right) {
        if (phase != Phase.PLACE || spot.leaving || spot.right == right) return;
        home = home.right == right ? home : home.otherSide();
        x = y = heading = 0; spot = home; following = true; caught = false;
        check();
    }
    private void look() {
        if (idle >= CHOSEN_S) { if (following) { following = false; caught = false; } else caught = false; return; }
        if (following) { x = y = heading = 0; return; }
        // Passed the caught space, or driven on from the one chosen at the last stop.
        if (kmh > STOPPED_KMH && home.forward - spot().forward > LET_GO) { spot = home; x = y = heading = 0; following = true; caught = false; }
    }
    /** New position of the space, given in the car's present frame. */
    public void place(ParkSpot wanted) {
        if (phase != Phase.PLACE) return;
        x = y = heading = 0;
        spot = wanted;
        // Put there by hand or on lines at a stop: that is where it lies, and where the next one is looked for.
        following = false; caught = false;
        home = wanted.leaving ? wanted : ParkSpot.suggest(wanted.parallel, wanted.right).edges(wanted.length);
        check();
    }
    public boolean confirm() {
        shuffles = 0; following = caught = false;
        if (phase != Phase.PLACE || problem != Problem.NONE) return false;
        phase = !spot.leaving ? Phase.ALIGN : forwardFirst ? Phase.OUT_STEER_FORWARD : Phase.OUT_STEER_BACK;
        lastMove = false;
        step();
        return true;
    }
    public void cancel() {
        boolean out = spot.leaving;
        x = y = heading = 0; phase = Phase.PLACE;
        if (!out) { spot = home; following = true; caught = false; }
        check();
    }

    // ---- car ----
    /** @param signedKmh negative in reverse, NaN when unknown @param curvature 1/m, positive right, NaN when unknown */
    public void update(double signedKmh, double curvature, int rearCm, int frontCm, double seconds) {
        this.rearCm = rearCm;
        this.frontCm = frontCm;
        if (!Double.isFinite(signedKmh) || !Double.isFinite(curvature)) {
            if (guiding()) phase = Phase.LOST;
            return;
        }
        kmh = signedKmh;
        idle = Math.abs(signedKmh) < STOPPED_KMH ? idle + seconds : 0;
        this.curvature = curvature;
        double run = signedKmh / 3.6 * Math.max(0, Math.min(0.5, seconds)), turn = curvature * run;
        roadX += run * Math.cos(roadHeading + turn / 2); roadY += run * Math.sin(roadHeading + turn / 2); roadHeading += turn;
        x += run * Math.cos(heading + turn / 2);
        y += run * Math.sin(heading + turn / 2);
        heading += turn;
        if (phase == Phase.PLACE) {
            if (!spot.leaving) look();
            if (run != 0) check();
            return;
        }
        if (!guiding()) return;
        if (Math.abs(signedKmh) > GIVE_UP_KMH) { phase = Phase.LOST; return; }
        step();
    }

    // ---- what to show ----
    public Phase phase() { return phase; }
    public Problem problem() { return problem; }
    /** The space as it lies now, seen from the car. */
    public ParkSpot spot() {
        double c = Math.cos(heading), s = Math.sin(heading), dx = spot.forward - x, dy = spot.side - y;
        return spot.at(dx * c + dy * s, -dx * s + dy * c, spot.angle - heading);
    }
    /**
     * Lines on the ground show where the space really is: shift the estimated position towards it. Only small steps are
     * believed; a big difference means another line.
     */
    public boolean correct(ParkSpot guess, ParkSpot seen, double share) {
        double df = seen.forward - guess.forward, ds = seen.side - guess.side, da = wrap(seen.angle - guess.angle);
        if (!guiding() || spot.leaving || Math.hypot(df, ds) > 0.45 || Math.abs(da) > Math.toRadians(5)) return false;
        ParkSpot now = spot();
        double f = now.forward + share * df, s = now.side + share * ds;
        heading = spot.angle - (now.angle + share * da);
        x = spot.forward - f * Math.cos(heading) + s * Math.sin(heading);
        y = spot.side - f * Math.sin(heading) - s * Math.cos(heading);
        return true;
    }
    public boolean guiding() { return phase != Phase.PLACE && phase != Phase.DONE && phase != Phase.FREE && phase != Phase.LOST; }
    /** Metres left in this step: positive forwards, negative backwards. */
    public double distance() { return distance; }
    /** How much of this step is done, 0..1. */
    public double progress() { return start <= 0 ? 0 : Math.max(0, Math.min(1, 1 - Math.abs(distance) / start)); }
    /** Wheel position wanted now, -1 full left .. 1 full right. */
    public double wantedWheel() {
        double in = spot.right ? 1 : -1;
        switch (phase) {
            case ARC_IN: if (!spot.parallel) return in * needed();
            case STEER_IN: case STEER_FORWARD: case ARC_FORWARD: return in;
            case STEER_BACK: case ARC_BACK: case OUT_STEER_FORWARD: case OUT_FORWARD: return -in;
            case OUT_STEER_BACK: case OUT_BACK: return in;
            case ARC_OUT: return -in * needed();
            case STEER_OUT: return -in;
            default: return 0;
        }
    }
    /** Share of full lock with which the present arc ends exactly in the space. */
    private double needed() {
        double[] q = reversing();
        if (q[2] < Math.toRadians(12)) return hold;
        return hold = Math.max(0.7, Math.min(1, (1 - Math.cos(q[2])) / Math.max(0.02, q[1]) / lock));
    }
    /** True when the driver should be braking by now, given the present speed. */
    public boolean brake() {
        double v = Math.abs(kmh);
        return guiding() && v > STOPPED_KMH && (!moving() || Math.abs(distance) < 0.08 + 0.10 * v);
    }
    public double wheel() { return Math.max(-1, Math.min(1, curvature / lock)); }
    /** Getting out: this forward move leads into the road. */
    public boolean lastMove() { return lastMove; }
    /** Changes of direction needed once reversing starts: 1 for a roomy space. */
    public int moves() { return moves; }
    public boolean wheelReady() { return wheelAt(wantedWheel()); }
    /** The sensors see something closer than the plan allows. */
    public boolean obstacle() {
        if (!guiding() || !moving() || shuffling()) return false;
        // In a tight space the plan itself goes closer; there the sensors end each move, see room().
        double limit = moves > 2 || phase == Phase.ARC_OUT || phase == Phase.FINISH ? 18 : SENSOR_STOP_CM;
        return distance < 0 && rearCm > 0 && rearCm < limit || frontCm > 0 && frontCm < 15;
    }
    private boolean shuffling() { return phase == Phase.OUT_FORWARD || phase == Phase.OUT_BACK || phase == Phase.ARC_FORWARD || phase == Phase.ARC_BACK; }
    /** A step that is driven, not one where only the wheel turns. */
    public boolean moving() { return phase == Phase.ALIGN || phase == Phase.ARC_IN || phase == Phase.REVERSE_STRAIGHT || phase == Phase.ARC_OUT || shuffling() || phase == Phase.FINISH; }

    /** Corners of the space seen from the present position of the car: forward, right, four times. */
    public double[] spotOutline() { return fromCar(rectangle(0, 0, spot.length, ParkSpot.WIDTH)); }
    /** Where the car should end up. */
    public double[] goalOutline() { return fromCar(rectangle(goalOffset(), 0, LENGTH, 2 * HALF_WIDTH)); }

    // ---- frames ----
    private double usual() { return spot.parallel ? 0 : REAR_GAP - (spot.length - LENGTH) / 2; }
    private double goalOffset() { return usual() + shift(); }
    /** Rectangle around a point given along and across the space, in the placing frame. */
    private double[] rectangle(double along, double across, double length, double width) {
        double[] out = new double[8];
        double c = Math.cos(spot.heading()), s = Math.sin(spot.heading());
        for (int i = 0; i < 4; i++) {
            double a = along + (i == 0 || i == 3 ? 1 : -1) * length / 2, b = across + (i < 2 ? -1 : 1) * width / 2;
            out[2 * i] = spot.forward + a * c - b * s;
            out[2 * i + 1] = spot.side + a * s + b * c;
        }
        return out;
    }
    private double[] fromCar(double[] p) {
        double c = Math.cos(heading), s = Math.sin(heading);
        for (int i = 0; i < p.length; i += 2) {
            double dx = p[i] - x, dy = p[i + 1] - y;
            p[i] = dx * c + dy * s;
            p[i + 1] = -dx * s + dy * c;
        }
        return p;
    }
    /**
     * Pose relative to the final rear axle: u out of the space along the parked car, v towards the road, a the angle,
     * all positive on the way in. Left and right spaces become the same problem.
     */
    private double[] pose() {
        double h = spot.heading(), c = Math.cos(h), s = Math.sin(h), dx = x - spot.forward, dy = y - spot.side;
        double along = dx * c + dy * s - goalAxle(), across = -dx * s + dy * c;
        double mirror = spot.parallel == spot.right ? -1 : 1;
        return new double[]{along, across * mirror, wrap(heading - h) * mirror};
    }
    /** Rear axle at the end of the reversing part, measured from the centre of the space. */
    private double goalAxle() { return spot.parallel ? -spot.length / 2 + REAR_GAP + AXLE_TO_REAR : goalOffset() - LENGTH / 2 + AXLE_TO_REAR; }
    private static double wrap(double a) { return Math.atan2(Math.sin(a), Math.cos(a)); }

    /** Pose relative to where the reversing arc would end: deeper and further back when a forward move follows. */
    private double[] reversing() { return shift(pose()); }
    private double[] shift(double[] q) { return new double[]{q[0] - baseU, q[1] - baseV, q[2]}; }
    private void plan(double angle, double u, double v, int moves) { swing = angle; baseU = u; baseV = v; this.moves = moves; }
    /** One forward move at the end, starting with the rear at its usual gap. */
    private void planSwing(double angle) {
        double r = radius(), c = Math.cos(angle), n = Math.sin(angle);
        plan(angle, angle == 0 ? 0 : AXLE_TO_REAR * (c - 1) + HALF_WIDTH * n - r * n, -2 * r * (1 - c), angle == 0 ? 1 : 2);
    }

    // ---- geometry ----
    /** The plan keeps a little steering in reserve, to correct with during the last arc. */
    private double radius() { return 1 / (lock * (spot.parallel ? 0.94 : 0.96)); }

    /** Turning in is simply "full lock": there is nothing to aim at with a reserve. */
    private double inner() { return 1 / (lock * 0.985); }

    /** Angle at which both arcs touch without a straight piece between them. */
    private double touching(double v, double a, double in) {
        double r = radius(), cos = (in * Math.cos(a) + r - v) / (in + r);
        return cos >= 1 ? 0 : Math.acos(Math.max(-1, cos));
    }
    /** Straight piece for a given angle between the arcs. */
    private double join(double v, double a, double in, double angle) {
        return angle < 0.02 ? 0 : Math.max(0, (v - in * (Math.cos(a) - Math.cos(angle)) - radius() * (1 - Math.cos(angle))) / Math.sin(angle));
    }
    private double along(double v, double a, double in, double angle) {
        return in * (Math.sin(angle) - Math.sin(a)) + join(v, a, in, angle) * Math.cos(angle) + radius() * Math.sin(angle);
    }
    /**
     * Usual path from v metres out at angle a: angle, straight piece, metres along the space. It stays a little flatter
     * than the shortest one, so that stopping too early or too late can still be made up for on the way.
     */
    private double[] sBend(double v, double a) {
        double in = inner(), angle = Math.max(0, Math.min(MAX_ANGLE, touching(v, a, in) - Math.toRadians(5)));
        if (angle < a) angle = Math.max(0, a);
        return new double[]{angle, join(v, a, in, angle), along(v, a, in, angle)};
    }
    /** Angle that brings the car to both the right depth and the right place along the kerb from here. */
    private double aim(double[] q, double in) {
        double high = touching(q[1], q[2], in), low = Math.max(q[2], Math.toRadians(15));
        if (high <= low || along(q[1], q[2], in, high) >= q[0]) return high;
        for (int i = 0; i < 30; i++) {
            double m = (low + high) / 2;
            if (along(q[1], q[2], in, m) > q[0]) low = m; else high = m;
        }
        return (low + high) / 2;
    }

    /** Metres to roll straight on before turning in; NaN when no such point is within reach. */
    private double runUp(double[] q) {
        double r = radius();
        if (!spot.parallel) return (r * (1 - Math.cos(q[2])) - q[1]) / Math.sin(q[2]);
        double low = -5, high = 10;
        for (int i = 0; i < 48; i++) {
            double s = (low + high) / 2;
            if (q[0] + s * Math.cos(q[2]) - sBend(q[1] + s * Math.sin(q[2]), q[2])[2] < 0) low = s; else high = s;
        }
        return low < -4.9 || high > 9.9 ? Double.NaN : (low + high) / 2;
    }

    private void check() {
        double[] q = pose();
        if (spot.leaving) { checkOut(q); return; }
        problem = Problem.NONE;
        planSwing(0);
        if (spot.parallel ? Math.abs(q[2]) > Math.toRadians(20) : q[2] < Math.toRadians(55) || q[2] > Math.toRadians(125)) { problem = Problem.NOT_ALIGNED; return; }
        double s = runUp(q);
        if (spot.parallel) {
            if (q[1] < 2 * HALF_WIDTH + 0.25) problem = Problem.TOO_CLOSE;
            else if (q[1] > 4.5 || !Double.isFinite(s)) problem = Problem.TOO_FAR;
            else {
                problem = Problem.TOO_SHORT;
                if (spot.length < SHORTEST) return;
                // The widest gap to the neighbours' corners wins unless it costs more than one extra move.
                int best = 0;
                double angle = 0, u = 0, v = 0, gap = 0;
                for (int i = 0; i < SIDE_GAPS.length; i++) {
                    sideGap = SIDE_GAPS[i];
                    if (!search(q, i) || best > 0 && moves + 1 >= best) continue;
                    best = moves; angle = swing; u = baseU; v = baseV; gap = sideGap;
                }
                planSwing(0);
                if (best == 0) return;
                problem = Problem.NONE;
                sideGap = gap;
                plan(angle, u, v, best);
            }
        } else if (!Double.isFinite(s) || s < -5 || s > 10 || q[0] > 11) problem = Problem.TOO_FAR;
        else if (!clear(q, s)) problem = Problem.TOO_CLOSE;
    }

    private boolean search(double[] q, int level) {
        for (double angle : SWINGS) { planSwing(angle); if (fits(q)) return true; }
        if (!shuffle(level)) return false;
        double[] p = plans[level];
        plan(p[1], p[2], p[3], (int) p[0]);
        return fits(q);
    }
    private boolean fits(double[] q) { double run = runUp(shift(q)); return Double.isFinite(run) && clear(q, run); }

    /**
     * Very short spaces: leaves the space on paper, forwards and backwards at full lock, and plays it in reverse.
     * The point where the car gets out is where the reversing arc has to bring it in.
     */
    private boolean shuffle(int level) {
        double[] p = plans[level];
        if (p[4] == spot.length) return p[0] > 0;
        p[4] = spot.length;
        p[0] = 0;
        double r = radius(), free = spot.length - LENGTH - 2 * TIGHT_GAP;
        if (free < 0.05) return false;
        for (int first = 0; first < 2; first++) for (int at = 0; at <= 6; at++) {
            // u = 0 leaves REAR_GAP behind the car.
            double u = TIGHT_GAP - REAR_GAP + free * at / 6, v = 0, a = 0;
            boolean forward = first == 0;
            for (int n = 0; n < MAX_MOVES; n++, forward = !forward) {
                if (forward) {
                    double fu = u, fv = v, fa = a;
                    while (fa < Math.toRadians(40) && !hits(fu, fv, fa, 0) && !kerb(fv, fa)) { fu += 0.02 * Math.cos(fa); fv += 0.02 * Math.sin(fa); fa += 0.02 / r; }
                    if (fa >= Math.toRadians(40)) {
                        if (p[0] == 0 || n + 1 < p[0]) {
                            p[0] = n + 1; p[1] = a;
                            p[2] = u - r * Math.sin(a); p[3] = v - r * (1 - Math.cos(a));
                        }
                        break;
                    }
                }
                double d = forward ? 0.01 : -0.01, moved = 0;
                while (moved < 2) {
                    double nu = u + d * Math.cos(a), nv = v + d * Math.sin(a), na = a + 0.01 / r;
                    if (hits(nu, nv, na, TIGHT_GAP) || kerb(nv, na)) break;
                    u = nu; v = nv; a = na; moved += 0.01;
                }
                if (moved < 0.05 && n > 0) break;
            }
        }
        return p[0] > 0;
    }
    // ---- getting out ----
    /** Tries both directions first and keeps the shorter way out. */
    private void checkOut(double[] q) {
        problem = Problem.TOO_SHORT;
        planSwing(0);
        moves = 0;
        sideGap = OUT_GAP;
        for (int first = 0; first < 2; first++) {
            double[] at = q.clone();
            boolean forward = first == 0;
            for (int n = 1; n <= MAX_MOVES + 2; n++, forward = !forward) {
                if (forward && wayOut(at) >= 0) {
                    if (moves == 0 || n < moves) { moves = n; forwardFirst = first == 0; problem = Problem.NONE; }
                    break;
                }
                double before = at[2];
                while (at[2] - before < 1) {
                    double[] next = roll(at, forward ? 0.01 : -0.01, forward ? 1 : -1);
                    if (hits(next[0], next[1], next[2], TIGHT_GAP) && !hits(at[0], at[1], at[2], TIGHT_GAP) || kerb(next[1], next[2]) || hits(next[0], next[1], next[2], 0.08)) break;
                    if (hits(at[0], at[1], at[2], TIGHT_GAP) && closer(at, next)) break;
                    at = next;
                }
                if (at[2] - before < 0.01 && n > 1) break;
            }
        }
    }
    /** Already nearer to a neighbour than planned: only moving away from it is allowed. */
    private boolean closer(double[] a, double[] b) { return b[0] > a[0] ? frontRoom(b) < 0 : rearRoom(b) < 0; }
    private double[] roll(double[] q, double metres, int bend) {
        return new double[]{q[0] + metres * Math.cos(q[2]), q[1] + metres * Math.sin(q[2]), q[2] + metres * bend / radius()};
    }
    /** Metres forward at full lock until the car can straighten up in the road without touching the car in front; -1 if it would touch. */
    private double wayOut(double[] q) {
        double[] at = q;
        for (int i = 0; i < 260; i++) {
            if (hits(at[0], at[1], at[2], 0) || kerb(at[1], at[2])) return -1;
            if (i % 5 == 0 && at[2] > 0.05 && straightensUp(at)) return i * 0.02;
            at = roll(at, 0.02, 1);
        }
        return -1;
    }
    private boolean straightensUp(double[] at) {
        for (int i = 0; i < 200 && at[2] > 0; i++) {
            at = new double[]{at[0] + 0.04 * Math.cos(at[2]), at[1] + 0.04 * Math.sin(at[2]), at[2] - 0.04 / (1.3 * radius())};
            if (hits(at[0], at[1], at[2], 0)) return false;
        }
        return at[1] - HALF_WIDTH > HALF_WIDTH + sideGap;
    }

    /** The rear wheel would climb the kerb, or the bumper reach far over it. */
    private static boolean kerb(double v, double a) {
        return v - HALF_WIDTH * Math.cos(a) < -HALF_WIDTH - 0.12 || v - AXLE_TO_REAR * Math.sin(a) - HALF_WIDTH * Math.cos(a) < -HALF_WIDTH - 0.28;
    }

    /** Runs the whole plan on paper against a car on each side of the space. */
    private boolean clear(double[] q, double s) {
        double r = radius(), u = q[0] + s * Math.cos(q[2]), v = q[1] + s * Math.sin(q[2]), a = q[2], ds = 0.05;
        double[] bend = spot.parallel ? sBend(shift(new double[]{u, v, a})[1], a) : null;
        double straight = bend == null ? 0 : bend[1];
        boolean out = false, forward = false;
        for (int i = 0; i < 900; i++) {
            double k;
            if (spot.parallel) {
                if (!out && a < bend[0] - 1e-3) k = -1 / inner();
                else if (straight > 0) { k = 0; straight -= ds; out = true; }
                else {
                    out = true;
                    k = 1 / r;
                    if (a <= 0.01) return true;
                    // The moves inside a very short space were already checked by shuffle().
                    if (moves > 2 && a <= swing) return true;
                    if (!forward && swing > 0 && a <= swing) { forward = true; ds = -ds; }
                    if (forward) k = -1 / r;
                }
            } else if (a > 0.01) k = 1 / r;
            else { if (u <= 0) return true; k = 0; }
            u -= ds * Math.cos(a); v -= ds * Math.sin(a); a -= ds * k;
            if (hits(u, v, a, moves > 2 ? 0.02 : 0)) return false;
        }
        return false;
    }

    private boolean hits(double u, double v, double a, double gap) {
        // Neighbours: in front of and behind a kerb space, or on both sides of a bay.
        double rearEnd = -AXLE_TO_REAR - REAR_GAP - (spot.parallel ? 0 : shift()), frontEnd = rearEnd + spot.length, c = Math.cos(a), s = Math.sin(a);
        for (int i = 0; i <= 20; i++) for (int side = -1; side <= 1; side += 2) {
            double l = -AXLE_TO_REAR + LENGTH * i / 20, w = side * HALF_WIDTH, pu = u + l * c - w * s, pv = v + l * s + w * c;
            if (spot.parallel) {
                if (pv < HALF_WIDTH + sideGap && (pu > frontEnd - gap && pu < frontEnd + 5 || pu < rearEnd - 0.02 + gap)) return true;
            } else if (Math.abs(pv) > ParkSpot.WIDTH / 2 + 0.15 && pu < frontEnd - 0.35) return true;
        }
        return false;
    }

    /** Metres left before the neighbour in front or behind. A sensor that sees it beats the estimate. */
    private double room(boolean ahead) {
        int cm = ahead ? frontCm : rearCm;
        if (cm > 0 && cm < 100) return cm / 100.0 - TIGHT_GAP;
        return ahead ? frontRoom(pose()) : rearRoom(pose());
    }
    private double frontRoom(double[] q) { return spot.length - AXLE_TO_REAR - REAR_GAP - TIGHT_GAP - q[0] - AXLE_TO_NOSE * Math.cos(q[2]) - HALF_WIDTH * Math.abs(Math.sin(q[2])); }
    private double rearRoom(double[] q) { return q[0] - AXLE_TO_REAR * Math.cos(q[2]) - HALF_WIDTH * Math.abs(Math.sin(q[2])) + AXLE_TO_REAR + REAR_GAP - TIGHT_GAP; }

    /** Straight piece after which one arc ends exactly in the space, as far as the steering allows such an arc. */
    private double straight(double[] q) {
        double c = 1 - Math.cos(q[2]), n = Math.max(0.1, Math.sin(q[2])), exact = q[1] * n / Math.max(0.01, c) - q[0];
        return Math.max((q[1] - 1.12 * radius() * c) / n, Math.min((q[1] - 0.96 * radius() * c) / n, exact));
    }

    // ---- guidance ----
    private boolean wheelAt(double wanted) { return wanted == 0 ? Math.abs(wheel()) < STRAIGHT : wheel() * Math.signum(wanted) > Math.abs(wanted) - 0.13; }
    private void go(Phase next) { hold = 1; idle = 0; phase = next; start = 0; distance = 0; }
    private void next(Phase next) { if (++shuffles > 2 * MAX_MOVES) { phase = Phase.LOST; return; } go(next); }
    private void left(double metres) { distance = metres; start = Math.max(start, Math.abs(metres)); }

    /** Close enough once stopped; while still rolling, only at the point itself. */
    private static boolean reached(double metres, boolean stopped) { return metres < (stopped ? NEAR : 0.02); }

    /** End of a move inside the space: at the gap, or standing a hand's width before it because the driver is careful. */
    private boolean ended(double metres) { return metres < 0.05 || metres < 0.13 && idle > 0.8; }

    private void step() {
        boolean stopped = Math.abs(kmh) < STOPPED_KMH;
        for (int guard = 0; guard < 12; guard++) {
            Phase before = phase;
            double[] q = phase == Phase.FINISH ? pose() : reversing();
            double r = radius(), k = Math.abs(curvature), real = k > 0.6 * lock ? 1 / k : r;
            switch (phase) {
                case ALIGN: {
                    double s = runUp(q);
                    if (!Double.isFinite(s)) { phase = Phase.LOST; return; }
                    left(s);
                    if (Math.abs(s) < ON_POINT && stopped) go(Phase.STEER_IN);
                    break;
                }
                case STEER_IN:
                    distance = 0;
                    if (Math.abs(runUp(q)) > 0.45 && !wheelAt(wantedWheel())) go(Phase.ALIGN);
                    else if (wheelAt(wantedWheel())) go(Phase.ARC_IN);
                    break;
                case ARC_IN:
                    if (!spot.parallel) {
                        left(-real * Math.max(0, q[2]));
                        if (q[2] < Math.toRadians(1.5)) go(Phase.STEER_FINISH);
                    } else {
                        double in = k > 0.6 * lock ? real : inner(), angle = aim(q, in), metres = in * (angle - q[2]);
                        left(-Math.max(0, metres));
                        if (reached(metres, stopped)) go(straight(q) > 0.15 ? Phase.STEER_STRAIGHT : Phase.STEER_OUT);
                    }
                    break;
                case STEER_STRAIGHT:
                    distance = 0;
                    if (wheelAt(0)) go(Phase.REVERSE_STRAIGHT);
                    break;
                case REVERSE_STRAIGHT: {
                    double metres = straight(q);
                    left(-Math.max(0, metres));
                    if (reached(metres, stopped)) go(Phase.STEER_OUT);
                    break;
                }
                case STEER_OUT:
                    distance = 0;
                    if (wheelAt(wantedWheel())) go(Phase.ARC_OUT);
                    break;
                case ARC_OUT: {
                    double metres = real * (q[2] - swing);
                    // The space may be shorter than the driver thought: the sensor then ends this move and the car goes on in steps.
                    boolean wall = rearCm > 0 && rearCm < 100 && room(false) < metres;
                    if (moves > 2 || wall) metres = Math.min(metres, room(false));
                    left(-Math.max(0, metres));
                    if (wall && q[2] > Math.toRadians(4)) { left(-Math.max(0, metres)); if (ended(metres)) { moves = Math.max(moves, 3); go(Phase.STEER_FORWARD); } }
                    else if (swing > 0 ? reached(metres, stopped) : metres < 0.15) go(swing > 0 ? Phase.STEER_FORWARD : Phase.STEER_FINISH);
                    break;
                }
                case STEER_FORWARD:
                    distance = 0;
                    if (wheelAt(wantedWheel())) go(Phase.ARC_FORWARD);
                    break;
                case STEER_BACK:
                    distance = 0;
                    if (wheelAt(wantedWheel())) go(Phase.ARC_BACK);
                    break;
                case ARC_FORWARD: case ARC_BACK: {
                    boolean ahead = phase == Phase.ARC_FORWARD;
                    double turn = real * Math.max(0, q[2]), metres = Math.min(turn, Math.max(0, room(ahead)));
                    left(ahead ? metres : -metres);
                    if (q[2] < Math.toRadians(2)) go(Phase.STEER_FINISH);
                    else if (ended(metres)) {
                        if (++shuffles > 2 * MAX_MOVES) { phase = Phase.LOST; return; }
                        go(ahead ? Phase.STEER_BACK : Phase.STEER_FORWARD);
                    }
                    break;
                }
                case OUT_STEER_FORWARD: case OUT_STEER_BACK:
                    distance = 0;
                    if (wheelAt(wantedWheel())) go(phase == Phase.OUT_STEER_FORWARD ? Phase.OUT_FORWARD : Phase.OUT_BACK);
                    break;
                case OUT_FORWARD: {
                    q = pose();
                    if (lastMove && q[2] > 0.05 && straightensUp(q)) { phase = Phase.FREE; distance = 0; return; }
                    double out = wayOut(q);
                    // Once the way is free it stays the last move: the sensors would only see the car being passed.
                    if (out >= 0) lastMove = true;
                    if (lastMove && out < 0 && frontCm > 0 && frontCm < 25) lastMove = false;
                    left(lastMove ? Math.max(0.1, out) : Math.max(0, room(true)));
                    if (!lastMove && ended(distance)) next(Phase.OUT_STEER_BACK);
                    break;
                }
                case OUT_BACK:
                    left(-Math.max(0, room(false)));
                    if (ended(-distance)) next(Phase.OUT_STEER_FORWARD);
                    break;
                case STEER_FINISH:
                    distance = 0;
                    if (wheelAt(0)) go(Phase.FINISH);
                    break;
                case FINISH: {
                    // Centre between both cars at the kerb; to the back of a bay.
                    double metres = (spot.parallel ? spot.length / 2 - REAR_GAP - LENGTH / 2 + shift() : 0) - q[0];
                    if (metres > 0 && frontCm > 0) metres = Math.max(0, Math.min(metres, room(true)));
                    if (metres < 0 && rearCm > 0) metres = Math.min(0, Math.max(metres, -room(false)));
                    left(metres);
                    if (Math.abs(metres) < 0.15 && stopped) go(Phase.DONE);
                    break;
                }
                default: return;
            }
            if (phase == before) return;
        }
    }

    /** Sideways and angle error once finished: metres towards the road, radians. */
    double[] error() { double[] q = pose(); return new double[]{q[1], q[2]}; }
}
