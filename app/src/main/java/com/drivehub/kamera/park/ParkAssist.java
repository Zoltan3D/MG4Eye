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
        OUT_STEER_FORWARD, OUT_FORWARD, OUT_STEER_BACK, OUT_BACK, FREE,
        /** Moves that bring the car to where the usual way in begins, and working them out again. */
        SET_STEER, SET_MOVE, THINK }
    /** Why a space cannot be used from here. */
    public enum Problem { NONE, TOO_SHORT, TOO_CLOSE, TOO_FAR, NOT_ALIGNED, SEARCHING, NO_ROOM }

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
    private static final double GIVE_UP_KMH = 12, SENSOR_STOP_CM = 30, CLOSEST_CM = 18;
    /** The driver has stopped and seen how near it is: from here on only what is really close counts. */
    private boolean looked;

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
    public void begin(boolean parallel, boolean right) { x = y = heading = 0; phase = Phase.PLACE; spot = home = ParkSpot.suggest(parallel, right); following = true; caught = false; edge = wall = notThat = Double.NaN; edgeSeen = false; refused.clear(); check(); }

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
    /** How far the chosen space already lay behind its usual place when the car stopped. */
    private double pastAtStop;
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
    /** One space seen beside the rolling car. */
    public void catchOn(ParkSpot seen) { offer(new ParkSpot[]{seen}, new boolean[1]); }
    /** A space further away than this from where the frame travels is not meant. */
    private static final double MEANT = 4;
    /** Spaces the driver stopped at and then drove past: road position of their middle. */
    private final java.util.List<double[]> refused = new java.util.ArrayList<>();
    private double[] onRoad(ParkSpot s) { double c = Math.cos(roadHeading), n = Math.sin(roadHeading); return new double[]{roadX + s.forward * c - s.side * n, roadY + s.forward * n + s.side * c}; }
    private boolean refused(ParkSpot s) {
        double[] at = onRoad(s);
        for (double[] r : refused) if (Math.hypot(at[0] - r[0], at[1] - r[1]) < 1.3) return true;
        return false;
    }
    /** How far a space is from the one the driver most likely means. */
    private double unlikely(ParkSpot s, double aim, double taken) {
        return Math.abs(s.forward - aim) + taken + (refused(s) ? 1.5 : 0) - (caught && Math.abs(s.forward - spot().forward) < 1 ? 0.4 : 0);
    }
    /** After a stop: the space of this row that the driver most likely means, null for an empty row. */
    public ParkSpot pick(ParkSpot[] row, boolean[] taken) {
        ParkSpot best = null;
        double aim = spot().forward, low = 0;
        for (int i = 0; i < row.length; i++) {
            // Where the driver stands exactly beside it, the picture counts for less; further away it decides.
            double off = Math.abs(row[i].forward - aim), u = unlikely(row[i], aim, i < taken.length && taken[i] ? 1.2 + 1.5 * Math.max(0, off - 1) : 0);
            if (best == null || u < low) { best = row[i]; low = u; }
        }
        return best;
    }
    /**
     * All spaces seen beside the rolling car: the frame lies down on the one closest to where it travels, and goes on to
     * the next one as soon as that is closer.
     */
    public void offer(ParkSpot[] row, boolean[] taken) {
        if (phase != Phase.PLACE || !following() && !caught) return;
        ParkSpot best = null;
        double low = MEANT;
        for (int i = 0; i < row.length; i++) {
            ParkSpot s = row[i];
            if (!s.parallel && Math.abs(s.forward - home.forward) > LET_GO) continue;
            // The driver looked at it and drove on. Rolling back to it brings it back.
            if (home.forward - s.forward > 0.8 && kmh > 0 && refused(s)) continue;
            // A car seems to stand there. Only stopping beside it says otherwise.
            if (i < taken.length && taken[i]) continue;
            double u = unlikely(s, home.forward, 0);
            if (u < low) { best = s; low = u; }
        }
        if (best == null) return;
        x = y = heading = 0; spot = best; caught = true; following = false;
        // The row is as far away as it was here.
        home = home.movedTo(home.forward, best.side + (home.forward - best.forward) * Math.tan(best.parallel ? best.angle : 0));
        check();
    }
    /** The usual place beside the car, where the next space is looked for. */
    public ParkSpot home() { return home; }
    /** Which side, without starting again. */
    public void side(boolean right) {
        if (phase != Phase.PLACE || spot.leaving || spot.right == right) return;
        home = home.right == right ? home : home.otherSide();
        x = y = heading = 0; spot = home; following = true; caught = false; refused.clear();
        check();
    }
    private void look() {
        double past = home.forward - spot().forward;
        if (idle >= CHOSEN_S) { following = false; caught = false; pastAtStop = past; return; }
        if (following) { x = y = heading = 0; return; }
        // Passed the caught space, or driven on from the one chosen at the last stop: that one was not wanted.
        if (kmh <= STOPPED_KMH || past <= (caught && spot.parallel ? spot.length / 2 + 0.4 : Math.max(LET_GO, pastAtStop + 0.9))) return;
        if (!caught) { refused.add(onRoad(spot())); if (refused.size() > 6) refused.remove(0); }
        spot = home; x = y = heading = 0; following = true; caught = false;
        // Further on the street may be wider.
        if (edgeSeen) { edge = Double.NaN; edgeSeen = false; }
        notThat = Double.NaN;
    }
    /** New position of the space, given in the car's present frame. */
    public void place(ParkSpot wanted) {
        if (phase != Phase.PLACE) return;
        // The other side of the road stays where it is on the ground.
        double[] line = Double.isNaN(edge) || wanted.right != spot.right || wanted.parallel != spot.parallel ? null : edgeLine();
        if (line == null) edge = Double.NaN;
        x = y = heading = 0;
        spot = wanted;
        if (line != null) edge = Math.max(1, edgeAt((line[0] + line[2]) / 2, (line[1] + line[3]) / 2));
        // Put there by hand or on lines at a stop: that is where it lies, and where the next one is looked for.
        following = false; caught = false; wall = Double.NaN;
        home = wanted.leaving ? wanted : ParkSpot.suggest(wanted.parallel, wanted.right).edges(wanted.length);
        pastAtStop = home.forward - wanted.forward;
        check();
    }
    public boolean confirm() {
        if (phase == Phase.PLACE && edgeSeen && !judged) { settle(); judge(); settle(); }
        if (phase == Phase.PLACE && problem != Problem.NONE && !spot.leaving && problem != Problem.NO_ROOM) { if (!search.busy() && !tried) seek(); while (search.busy()) think(100000); }
        shuffles = 0; following = caught = false; refused.clear();
        if (phase != Phase.PLACE || problem != Problem.NONE) return false;
        phase = !spot.leaving ? setting ? Phase.SET_STEER : Phase.ALIGN : forwardFirst ? Phase.OUT_STEER_FORWARD : Phase.OUT_STEER_BACK;
        lastMove = looked = false; piece = 0; gone = 0; wall = Double.NaN;
        step();
        return true;
    }
    public void cancel() {
        boolean out = spot.leaving;
        x = y = heading = 0; phase = Phase.PLACE; wall = Double.NaN;
        if (!out) { spot = home; following = true; caught = false; }
        check();
    }

    // ---- car ----
    /** @param signedKmh negative in reverse, NaN when unknown @param curvature 1/m, positive right, NaN when unknown */
    public void update(double signedKmh, double curvature, int rearCm, int frontCm, double seconds) {
        this.rearCm = rearCm;
        this.frontCm = frontCm;
        if (search.busy()) think(SLICE);
        if (!Double.isFinite(signedKmh) || !Double.isFinite(curvature)) {
            // The car skips a reading now and then: that must not end a manoeuvre. It rolls on as it did.
            silent += seconds;
            if (!guiding() || silent > SILENT_S) { if (guiding()) { search.stop(); phase = Phase.LOST; } return; }
            signedKmh = Double.isFinite(signedKmh) ? signedKmh : kmh;
            curvature = Double.isFinite(curvature) ? curvature : this.curvature;
        } else silent = 0;
        kmh = signedKmh;
        idle = Math.abs(signedKmh) < STOPPED_KMH ? idle + seconds : 0;
        stood = Math.abs(signedKmh) < STOPPED_KMH ? stood + seconds : 0;
        this.curvature = curvature;
        double run = signedKmh / 3.6 * Math.max(0, Math.min(0.5, seconds)), turn = curvature * run;
        roadX += run * Math.cos(roadHeading + turn / 2); roadY += run * Math.sin(roadHeading + turn / 2); roadHeading += turn;
        x += run * Math.cos(heading + turn / 2);
        y += run * Math.sin(heading + turn / 2);
        heading += turn;
        if (phase == Phase.PLACE) {
            judge();
            if (!spot.leaving) look();
            if (run != 0) check();
            else if (!tried && !following && !spot.leaving && problem != Problem.NONE && !search.busy() && idle >= 0.3) seek();
            return;
        }
        if (!guiding()) return;
        if (Math.abs(signedKmh) > GIVE_UP_KMH) { search.stop(); phase = Phase.LOST; return; }
        gone += run;
        if (goodEnough()) { search.stop(); distance = 0; phase = Phase.DONE; return; }
        if (phase == Phase.THINK) return;
        if (idle > 1.2 && obstacle()) {
            if (rearCm >= CLOSEST_CM) looked = true;
            // Something stands there that was not in the plan. A hand's width before the end is the end; otherwise it goes on another way.
            else if (distance < -0.25 && (phase == Phase.ARC_IN || phase == Phase.REVERSE_STRAIGHT)) { again(-1); return; }
            else if (distance < 0 && phase == Phase.ARC_IN && spot.parallel) { go(Phase.STEER_OUT); return; }
            else if (distance < 0 && phase == Phase.REVERSE_STRAIGHT) { go(Phase.STEER_OUT); return; }
        }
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
            case SET_STEER: case SET_MOVE: return bends[piece] * mirror();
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
    public int moves() { return setting ? total : moves; }
    public boolean wheelReady() { return wheelAt(wantedWheel()); }
    /** The sensors see something closer than the plan allows. */
    public boolean obstacle() {
        if (!guiding() || !moving() || shuffling()) return false;
        // In a tight space the plan itself goes closer; there the sensors end each move, see room().
        double limit = looked || moves > 2 || phase == Phase.ARC_OUT || phase == Phase.FINISH ? CLOSEST_CM : SENSOR_STOP_CM;
        return distance < 0 && rearCm > 0 && rearCm < limit || frontCm > 0 && frontCm < 15;
    }
    private boolean shuffling() { return phase == Phase.OUT_FORWARD || phase == Phase.OUT_BACK || phase == Phase.ARC_FORWARD || phase == Phase.ARC_BACK; }
    /** A step that is driven, not one where only the wheel turns. */
    public boolean moving() { return phase == Phase.ALIGN || phase == Phase.ARC_IN || phase == Phase.REVERSE_STRAIGHT || phase == Phase.ARC_OUT || shuffling() || phase == Phase.FINISH || phase == Phase.SET_MOVE; }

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
        double mirror = mirror();
        return new double[]{along, across * mirror, wrap(heading - h) * mirror};
    }
    private double mirror() { return spot.parallel == spot.right ? -1 : 1; }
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
        search.stop(); setting = tried = false; far = limit();
        double[] q = pose();
        if (spot.leaving) { checkOut(q); return; }
        direct(q);
        // Only a standing car is worth the search: while rolling everything changes again at once.
        if (problem != Problem.NONE && !following && !caught && Math.abs(kmh) < STOPPED_KMH) seek();
    }
    /** The usual way: roll straight on, then reverse in. */
    private void direct(double[] q) {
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

    /** Seconds without moving; unlike {@link #idle} it goes on from one step to the next. */
    private double stood;
    /** Seconds without speed or steering angle, and how long that may last. */
    private double silent;
    private static final double SILENT_S = 0.8;
    /** Nobody parks to the centimetre: standing inside the space and about straight is parked. The straighter, the sooner. */
    private boolean goodEnough() { return !spot.leaving && (stood > 1 && inside(Math.toRadians(4.5)) || stood > 2.5 && inside(Math.toRadians(8))); }
    private boolean inside(double crooked) {
        double[] q = pose();
        if (Math.abs(q[2]) > crooked) return false;
        // Next to a charger the flap has to come within reach of the cable as well.
        if (post != null && Math.abs(q[0] - (spot.parallel ? spot.length / 2 - REAR_GAP - LENGTH / 2 + shift() : 0)) > 0.3) return false;
        double rearEnd = -AXLE_TO_REAR - REAR_GAP - (spot.parallel ? 0 : shift()), frontEnd = rearEnd + spot.length, c = Math.cos(q[2]), n = Math.sin(q[2]);
        for (int i = 0; i < 4; i++) {
            double l = i < 2 ? -AXLE_TO_REAR : AXLE_TO_NOSE, w = i % 2 == 0 ? HALF_WIDTH : -HALF_WIDTH, pu = q[0] + l * c - w * n, pv = q[1] + l * n + w * c;
            if (spot.parallel ? pu > frontEnd - 0.12 || pu < rearEnd + 0.12 || pv > HALF_WIDTH + 0.4 || pv < -HALF_WIDTH - 0.35 : pu > frontEnd + 0.3 || Math.abs(pv) > ParkSpot.WIDTH / 2 + 0.28) return false;
        }
        return true;
    }
    /** No way on from here; standing well enough already is still a success. */
    private void giveUp() { distance = 0; phase = inside(Math.toRadians(8)) ? Phase.DONE : Phase.LOST; }

    // ---- moves before the usual way ----
    private static final int SLICE = 6000;
    /** Room beyond the car that is tried first, on the side away from the row; more only when it saves moves. */
    private static final double[] ROOMS = {0.6, 1.3, 2.4, 4.5};
    private static final double MOST_SETUP = 34;
    private final SetupSearch search = new SetupSearch();
    /** The other side of the road from the middle of the space, given by the driver or met by the sensors; NaN when unknown. */
    private double edge = Double.NaN, wall = Double.NaN;
    /** Same, while planning, in the frame of {@link #pose()}. */
    private double far = 1e9, reach, margin;
    /** Kept to the other side of the road. */
    private static final double EDGE_GAP = 0.15;
    private boolean setting, tried, loose;
    private int rethought;
    /** Extra distance while searching, so that stopping a hand's width too early or late does not spoil the plan. */
    private double reserve;
    private boolean easy, coarse;
    /** Steps looked at while searching: the measure for how long a slice takes. */
    int effort;
    private int attempt, blocked;
    private Problem reason = Problem.NONE;
    /** The plan being driven, the piece of it, and metres driven in this piece. */
    private int[] ways = new int[0], bends = new int[0];
    private double[] lengths = new double[0];
    private int piece;
    private double gone;
    /** Best answer of the attempts so far. */
    private int[] keptWays, keptBends;
    private double[] keptLengths;
    private double[] keptPlan;
    private int keptRuns;

    private double limit() { double e = Double.isNaN(wall) ? edge : Double.isNaN(edge) ? wall : Math.min(wall, edge); return Double.isNaN(e) ? 1e9 : spot.parallel ? e : e - goalAxle(); }
    /** How far the car reaches out to the other side of the road in this position. */
    private double out(double u, double v, double a) {
        double c = Math.cos(a), n = Math.sin(a), most = -1e9;
        for (int i = 0; i < 4; i++) { double l = i < 2 ? -AXLE_TO_REAR : AXLE_TO_NOSE, w = i % 2 == 0 ? HALF_WIDTH : -HALF_WIDTH; most = Math.max(most, spot.parallel ? v + l * n + w * c : u + l * c - w * n); }
        return most;
    }
    /** Something has to be driven before the usual way begins. */
    public boolean setting() { return setting && (phase == Phase.PLACE || phase == Phase.SET_STEER || phase == Phase.SET_MOVE); }
    /** That next piece goes forwards. */
    public boolean ahead() { return setting && ways[piece] > 0; }
    public boolean searching() { return search.busy(); }
    /** Works the present question out to the end. */
    void settle() { while (search.busy()) think(100000); }

    private void seek() {
        tried = true; loose = false; rethought = 0; reason = problem; keptPlan = null; attempt = -1; blocked = 0;
        problem = Problem.SEARCHING;
        if (!again()) problem = reason;
    }
    /** Next attempt with more room; false when there is none left. */
    private boolean again() {
        double[] q = pose();
        double free = limit(), now = out(q[0], q[1], q[2]);
        while (++attempt < ROOMS.length) {
            far = now + ROOMS[attempt];
            boolean all = far >= free;
            if (all) { far = Math.max(free - (loose ? 0.06 : EDGE_GAP), now + 0.02); attempt = ROOMS.length; }
            if (!wayIn()) { if (all) return false; continue; }
            margin = loose ? 0.09 : 0.15;
            // Already nearer than that: then as near as it stands, and while driving a little nearer still.
            double least = phase == Phase.THINK ? -0.06 : 0;
            while (touches(q[0], q[1], q[2])) { margin -= 0.05; if (margin < least - 1e-6) return false; }
            search.start(this, q, 1 / (lock * 0.97), blocked, MOST_SETUP);
            return true;
        }
        return false;
    }
    /** Ways to drive the last part, most forgiving first: angle, u, v, moves, side gap. Worked out once for each length. */
    private final double[][] ends = new double[3][];
    private double endsFor = -1;
    private static final double[][] GOOD = {{2.2, 0}, {2.5, 0}, {2.8, 0}, {3.2, 0}, {3.6, 0}, {2.3, 0.12}, {2.7, 0.2}, {3.1, 0.3}, {2.6, -0.1}, {3.0, -0.1}};
    private boolean wayIn() {
        planSwing(0);
        if (!spot.parallel) return true;
        if (spot.length < SHORTEST) return false;
        if (endsFor == spot.length) return ends[0] != null;
        endsFor = spot.length;
        java.util.Arrays.fill(ends, null);
        double[] marks = new double[ends.length];
        double was = far;
        far = 1e9;
        for (int i = 0; i < SIDE_GAPS.length; i++) for (int w = 0; w <= SWINGS.length; w++) {
            sideGap = SIDE_GAPS[i];
            if (w < SWINGS.length) planSwing(SWINGS[w]);
            else { if (!shuffle(i)) continue; double[] p = plans[i]; plan(p[1], p[2], p[3], (int) p[0]); }
            double mark = -2.5 * (moves - 1) + sideGap;
            int good = 0;
            for (double[] g : GOOD) if (fits(new double[]{4, g[0], g[1]})) good++;
            if (good == 0) continue;
            mark += good;
            double[] end = {swing, baseU, baseV, moves, sideGap};
            for (int k = 0; k < ends.length; k++) if (ends[k] == null || mark > marks[k]) { double[] e = ends[k]; double m = marks[k]; ends[k] = end; marks[k] = mark; if (e == null) break; end = e; mark = m; }
        }
        far = was;
        return ends[0] != null;
    }
    private void use(double[] end) { plan(end[0], end[1], end[2], (int) end[3]); sideGap = end[4]; }
    /** For the search: metres to roll straight on before the usual way in works from here, NaN when it does not. */
    double finish(double u, double v, double a) {
        double wide = easy ? 0.1 : 0;
        if (spot.parallel ? a < -0.35 - wide || a > 0.75 + wide || v < 1.4 - wide || v > 5 + wide : a < 0.2 - wide || a > 2.6 + wide) return Double.NaN;
        if (!spot.parallel) return last(u, v, a);
        for (double[] end : ends) {
            if (end == null) break;
            use(end);
            double s = last(u, v, a);
            if (!Double.isNaN(s)) return s;
        }
        return Double.NaN;
    }
    private double last(double u, double v, double a) {
        double[] q = shift(new double[]{u, v, a});
        if (spot.parallel && q[1] < radius() * (1 - Math.cos(a))) return Double.NaN;
        double s = runUp(q);
        if (!(s > (easy ? -8 : -7) && s < (easy ? 6 : 5))) return Double.NaN;
        for (double part = Math.signum(s) * 0.4; Math.abs(part) < Math.abs(s) + 0.39; part += Math.signum(s) * 0.4) { double m = Math.abs(part) > Math.abs(s) ? s : part; if (touches(u + m * Math.cos(a), v + m * Math.sin(a), a)) return Double.NaN; }
        reserve = easy ? 0 : loose ? 0.02 : 0.07;
        coarse = search.busy();
        boolean good = clear(new double[]{u, v, a}, s);
        coarse = false;
        reserve = 0;
        return good ? s : Double.NaN;
    }
    /** For the search: too near to a neighbour, the kerb or the other side of the road. */
    boolean touches(double u, double v, double a) {
        effort++;
        return out(u, v, a) > far || spot.parallel && kerb(v, a) || meets(u, v, a, margin, spot.parallel ? HALF_WIDTH : 0, spot.parallel ? 0 : -0.35);
    }
    private void think(int budget) {
        if (!search.work(budget)) return;
        boolean guided = phase == Phase.THINK;
        if (search.found()) {
            if (spot.parallel) finish(search.lastU(), search.lastV(), search.lastA());
            int runs = search.runs + moves - 1;
            if (keptPlan == null || runs < keptRuns) {
                keptRuns = runs; keptPlan = new double[]{swing, baseU, baseV, moves, sideGap, far};
                keptWays = java.util.Arrays.copyOf(search.direction, search.count); keptBends = java.util.Arrays.copyOf(search.bend, search.count); keptLengths = java.util.Arrays.copyOf(search.length, search.count);
            }
        }
        // Some more room is taken when it saves a move, a lot of it only when nothing else will do.
        int few = attempt > 1 ? 3 : spot.parallel ? (int) ends[0][3] : 1;
        if ((keptPlan == null || keptRuns > few) && again()) return;
        if (keptPlan == null && !loose) { loose = true; attempt = -1; if (again()) return; }
        if (keptPlan == null) {
            if (guided) giveUp();
            problem = !Double.isNaN(edge) && reason != Problem.TOO_SHORT ? Problem.NO_ROOM : reason;
            return;
        }
        plan(keptPlan[0], keptPlan[1], keptPlan[2], (int) keptPlan[3]); sideGap = keptPlan[4]; far = keptPlan[5];
        ways = keptWays; bends = keptBends; lengths = keptLengths; piece = 0;
        problem = Problem.NONE; setting = ways.length > 0; total = keptRuns;
        if (guided) go(setting ? Phase.SET_STEER : Phase.ALIGN);
    }
    private int total;
    private void again(int blockedWay) {
        reason = Problem.TOO_CLOSE; keptPlan = null; attempt = -1; blocked = blockedWay; loose = false; go(Phase.THINK);
        if (++rethought > 12) { giveUp(); return; }
        if (again()) return;
        loose = true; attempt = -1;
        if (!again()) giveUp();
    }
    /** The rest of the plan still works from where the car really is. */
    private boolean stillGood(int next) {
        double[] q = pose();
        double u = q[0], v = q[1], a = q[2], r = 1 / (lock * 0.97), had = margin;
        double wide = far;
        easy = true;
        margin = Math.max(-0.03, margin - (loose ? 0.04 : 0.08)); far += loose ? 0.03 : 0.08;
        try {
            for (int i = next; i < ways.length; i++) for (double m = 0; m < lengths[i]; m += 0.2) { double t = bends[i] * 0.2 * ways[i] / r; u += 0.2 * ways[i] * Math.cos(a + t / 2); v += 0.2 * ways[i] * Math.sin(a + t / 2); a += t; if (touches(u, v, a)) return false; }
            return !Double.isNaN(finish(u, v, a));
        } finally { easy = false; margin = had; far = wide; }
    }

    /** Stopped a little early or late: the pieces still to come make up for it, so that the plan stays the same for the driver. */
    private boolean repaired(int next) {
        if (stillGood(next)) return true;
        int last = ways.length - 1;
        double end = lengths[last], before = last > next ? lengths[last - 1] : 0;
        for (int i = 1; i < 121; i++) {
            // Small changes first: 0, +1, -1, +2, -2 ... tenths of a metre.
            int a = i % 11, b = last > next ? i / 11 : 0;
            lengths[last] = end + (a % 2 == 1 ? 1 : -1) * (a + 1) / 2 * 0.1;
            if (last > next) lengths[last - 1] = before + (b % 2 == 1 ? 1 : -1) * (b + 1) / 2 * 0.1;
            if (lengths[last] > 0.15 && (last == next || lengths[last - 1] > 0.15) && stillGood(next)) return true;
            if (last == next && i == 10) break;
        }
        lengths[last] = end;
        if (last > next) lengths[last - 1] = before;
        return false;
    }

    // ---- the other side of the road ----
    /** Metres from the middle of the space to where the road ends; NaN when nothing limits it. */
    public double edge() { return edge; }
    public void setEdge(double metres) {
        if (phase != Phase.PLACE || spot.leaving) return;
        double[] q = pose();
        double least = out(q[0], q[1], q[2]) + (spot.parallel ? 0 : goalAxle()) + 0.05;
        edge = metres > 10 ? Double.NaN : Math.max(least, metres);
        edgeSeen = false;
        check();
    }
    // The kerb over there, seen by the camera under the mirror. It may just as well be a shadow or a painted line: it is
    // kept to when the car gets in all the same, and forgotten when it costs too much.
    private boolean edgeSeen, judged;
    private int movesWithout;
    private double notThat = Double.NaN;
    /** The limit was found by the camera, not given by the driver. */
    public boolean edgeSeen() { return edgeSeen && !Double.isNaN(edge); }
    /** @param metres from the middle of the space to an edge on the other side of the road */
    public void seeEdge(double metres) {
        if (phase != Phase.PLACE || spot.leaving || !spot.parallel || following || caught || search.busy() || !Double.isNaN(edge) && !edgeSeen) return;
        double[] q = pose();
        metres = Math.max(metres, out(q[0], q[1], q[2]) + 0.05);
        if (edgeSeen && Math.abs(edge - metres) < 0.1 || Math.abs(notThat - metres) < 0.3) return;
        if (!edgeSeen && problem == Problem.NONE && edgeNeeded() + EDGE_GAP <= metres) return; // Far enough away for the plan as it is.
        if (!edgeSeen) movesWithout = problem == Problem.NONE ? moves() : MAX_MOVES;
        edge = metres; edgeSeen = true; judged = false;
        check();
    }
    private void judge() {
        if (!edgeSeen || judged || search.busy()) return;
        judged = true;
        if (problem == Problem.NONE && moves() <= movesWithout + 2) return;
        notThat = edge; edge = Double.NaN; edgeSeen = false;
        check();
    }
    /** What the plan needs on that side, or the limit given by the driver; metres from the middle of the space. */
    public double edgeNeeded() {
        if (!Double.isNaN(edge)) return edge;
        double most = -1e9;
        for (double[] p : course()) most = Math.max(most, out(p[0], p[1], p[2]));
        return most + (spot.parallel ? 0 : goalAxle());
    }
    /** Room needed beside the car as it stands now. */
    public double roomNeeded() { double[] q = pose(); return Math.max(0, edgeNeeded() - out(q[0], q[1], q[2]) - (spot.parallel ? 0 : goalAxle())); }
    /** That line on the ground seen from the car: forward, right, twice. */
    public double[] edgeLine() {
        double e = edgeNeeded(), l = 7;
        return e < -100 ? null : fromCar(spot.parallel ? points(-l, -e * mirrorSide(), l, -e * mirrorSide()) : points(e, -l, e, l));
    }
    /** Along the space, towards the road is on the left of a car parked at the right. */
    private double mirrorSide() { return spot.right ? 1 : -1; }
    public double edgeAt(double forward, double side) {
        ParkSpot s = spot();
        double c = Math.cos(s.heading()), n = Math.sin(s.heading()), dx = forward - s.forward, dy = side - s.side;
        return spot.parallel ? -(-dx * n + dy * c) * mirrorSide() : dx * c + dy * n;
    }
    /** All positions still to come, from the present one, in the frame of {@link #pose()}. */
    private java.util.List<double[]> course() {
        java.util.List<double[]> out = new java.util.ArrayList<>();
        double[] q = pose();
        double u = q[0], v = q[1], a = q[2], r = 1 / (lock * 0.97);
        out.add(new double[]{u, v, a});
        boolean before = phase == Phase.PLACE || phase == Phase.SET_STEER || phase == Phase.SET_MOVE;
        if (before && setting) for (int i = phase == Phase.PLACE ? 0 : piece; i < ways.length; i++) {
            double rest = lengths[i] - (phase == Phase.SET_MOVE && i == piece ? Math.abs(gone) : 0);
            for (double m = 0; m < rest - 0.05; m += 0.2) { double t = bends[i] * 0.2 * ways[i] / r; u += 0.2 * ways[i] * Math.cos(a + t / 2); v += 0.2 * ways[i] * Math.sin(a + t / 2); a += t; out.add(new double[]{u, v, a}); }
        }
        if (before || phase == Phase.ALIGN) { double[] p = shift(new double[]{u, v, a}); double s = runUp(p); if (Double.isFinite(s)) { u += s * Math.cos(a); v += s * Math.sin(a); out.add(new double[]{u, v, a}); trace = out; clear(new double[]{u, v, a}, 0); trace = null; } }
        return out;
    }
    private java.util.List<double[]> trace;
    /** The way still to go, middle of the car, seen from it: forward, right, forward, right... */
    public double[] way() {
        java.util.List<double[]> way = course();
        double[] out = new double[way.size() * 2];
        double h = spot.heading(), c = Math.cos(h), n = Math.sin(h), g = goalAxle();
        for (int i = 0; i < way.size(); i++) {
            double[] p = way.get(i);
            double u = p[0] + ParkSpot.CAR_MIDDLE * Math.cos(p[2]) + g, v = (p[1] + ParkSpot.CAR_MIDDLE * Math.sin(p[2])) * mirror();
            out[2 * i] = spot.forward + u * c - v * n; out[2 * i + 1] = spot.side + u * n + v * c;
        }
        return fromCar(out);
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
        if (coarse) ds = 0.12;
        for (int i = 0; i < 900; i++) {
            effort++;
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
            if (trace != null) { trace.add(new double[]{u, v, a}); continue; }
            if (out(u, v, a) > far || hits(u, v, a, moves > 2 ? 0.02 : 0)) return false;
        }
        return false;
    }

    private boolean hits(double u, double v, double a, double gap) { return meets(u, v, a, reserve, spot.parallel ? HALF_WIDTH + sideGap : 0, spot.parallel ? gap : -0.35); }
    /**
     * The body, grown by a margin, against the neighbours: in front of and behind a kerb space, or on both sides of a bay.
     * @param line how far the neighbours reach towards the road @param gap kept to their ends, or how far they stay behind the line
     */
    private boolean meets(double u, double v, double a, double grown, double line, double gap) {
        double rearEnd = -AXLE_TO_REAR - REAR_GAP - (spot.parallel ? 0 : shift()), frontEnd = rearEnd + spot.length, c = Math.cos(a), n = Math.sin(a);
        double back = -AXLE_TO_REAR - grown, nose = AXLE_TO_NOSE + grown, half = HALF_WIDTH + grown;
        for (int i = 0; i < 4; i++) {
            double l = i < 2 ? back : nose, w = i % 2 == 0 ? half : -half, pu = u + l * c - w * n, pv = v + l * n + w * c;
            if (spot.parallel ? pv < line && (pu > frontEnd - gap || pu < rearEnd - 0.02 + gap) : Math.abs(pv) > ParkSpot.WIDTH / 2 + 0.15 && pu < frontEnd + gap) return true;
        }
        for (int i = -1; i <= 1; i += 2) {
            double du = (spot.parallel ? i > 0 ? frontEnd - gap : rearEnd - 0.02 + gap : frontEnd + gap) - u, dv = (spot.parallel ? line : i * (ParkSpot.WIDTH / 2 + 0.15)) - v, l = du * c + dv * n, w = -du * n + dv * c;
            if (l > back && l < nose && Math.abs(w) < half) return true;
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
    private void go(Phase next) { hold = 1; idle = 0; looked = false; phase = next; start = 0; distance = 0; }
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
                case SET_STEER:
                    distance = 0;
                    if (wheelAt(wantedWheel())) { go(Phase.SET_MOVE); gone = 0; }
                    break;
                case SET_MOVE: {
                    double rest = lengths[piece] - gone * ways[piece];
                    left(ways[piece] * Math.max(0, rest));
                    int near = ways[piece] > 0 ? frontCm : rearCm;
                    // Standing before something that was not in the plan: it goes on from here in another way.
                    if (rest > 0.2 && near > 0 && near < 45 && idle > 1.2) { double[] at = pose(); if (ways[piece] > 0) wall = out(at[0], at[1], at[2]) + 0.1 + (spot.parallel ? 0 : goalAxle()); again(ways[piece]); return; }
                    if (!reached(rest, stopped)) break;
                    if (++piece < ways.length) { if (repaired(piece)) go(Phase.SET_STEER); else { piece--; if (!stopped) break; again(0); return; } break; }
                    piece--;
                    if (!stopped) break;
                    setting = false;
                    if (stillGood(ways.length)) go(Phase.ALIGN); else { again(0); return; }
                    break;
                }
                case ALIGN: {
                    double s = runUp(q);
                    if (!Double.isFinite(s)) { again(0); return; }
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
                        if (++shuffles > 2 * MAX_MOVES) { giveUp(); return; }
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

    /** For tests: the middle of the car stands this far behind the middle of the space, off to one side and turned. */
    void put(double behind, double off, double turn) {
        double h = spot.heading();
        heading = h + turn;
        x = spot.forward - behind * Math.cos(h) - off * Math.sin(h) - ParkSpot.CAR_MIDDLE * Math.cos(heading); y = spot.side - behind * Math.sin(h) + off * Math.cos(h) - ParkSpot.CAR_MIDDLE * Math.sin(heading);
    }
    /** Sideways and angle error once finished: metres towards the road, radians. */
    double[] error() { double[] q = pose(); return new double[]{q[1], q[2]}; }
}
