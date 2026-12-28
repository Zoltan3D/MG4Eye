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
    public enum Phase { PLACE, ALIGN, STEER_IN, ARC_IN, STEER_STRAIGHT, REVERSE_STRAIGHT, STEER_OUT, ARC_OUT, STEER_FORWARD, ARC_FORWARD, STEER_FINISH, FINISH, DONE, LOST }
    /** Why a space cannot be used from here. */
    public enum Problem { NONE, TOO_SHORT, TOO_CLOSE, TOO_FAR, NOT_ALIGNED }

    static final double AXLE_TO_REAR = VehicleGeometry.MG4.rearOverhangMm / 1000, LENGTH = VehicleGeometry.MG4.lengthMm / 1000,
            HALF_WIDTH = VehicleGeometry.MG4.widthMm / 2000, AXLE_TO_NOSE = LENGTH - AXLE_TO_REAR;
    /** Gaps kept to the neighbours while planning and at the rear at the end. */
    static final double SIDE_GAP = 0.15, REAR_GAP = 0.35;
    private static final double MAX_ANGLE = Math.toRadians(48), ON_POINT = 0.12, NEAR = 0.11, STOPPED_KMH = 0.4, STRAIGHT = 0.10;
    private static final double GIVE_UP_KMH = 12, SENSOR_STOP_CM = 30;

    private final double lock;
    private Phase phase = Phase.PLACE;
    private Problem problem = Problem.NONE;
    private ParkSpot spot = ParkSpot.suggest(true, true);
    /** Rear axle since the space was placed: metres forward and right, heading to the right. */
    private double x, y, heading, curvature, kmh;
    private double distance, start, hold = 1;
    private int rearCm = -1;
    /** Angle left when a short space has to be finished by driving forwards; 0 when reversing is enough. */
    private double swing;
    private static final double[] SWINGS = {0, Math.toRadians(6), Math.toRadians(9), Math.toRadians(12), Math.toRadians(15)};

    /** @param maxCurvature full lock at the rear axle, 1/m */
    public ParkAssist(double maxCurvature) {
        if (!(maxCurvature > 0.05 && maxCurvature < 1)) throw new IllegalArgumentException("Implausible steering limit");
        lock = maxCurvature;
    }

    // ---- driver ----
    public void begin(boolean parallel, boolean right) { x = y = heading = 0; phase = Phase.PLACE; place(ParkSpot.suggest(parallel, right)); }
    /** New position of the space, given in the car's present frame. */
    public void place(ParkSpot wanted) {
        if (phase != Phase.PLACE) return;
        x = y = heading = 0;
        spot = wanted;
        check();
    }
    public boolean confirm() {
        if (phase != Phase.PLACE || problem != Problem.NONE) return false;
        phase = Phase.ALIGN;
        step();
        return true;
    }
    public void cancel() { x = y = heading = 0; phase = Phase.PLACE; check(); }

    // ---- car ----
    /** @param signedKmh negative in reverse, NaN when unknown @param curvature 1/m, positive right, NaN when unknown */
    public void update(double signedKmh, double curvature, int rearCm, double seconds) {
        this.rearCm = rearCm;
        if (!Double.isFinite(signedKmh) || !Double.isFinite(curvature)) {
            if (guiding()) phase = Phase.LOST;
            return;
        }
        kmh = signedKmh;
        this.curvature = curvature;
        double run = signedKmh / 3.6 * Math.max(0, Math.min(0.5, seconds)), turn = curvature * run;
        x += run * Math.cos(heading + turn / 2);
        y += run * Math.sin(heading + turn / 2);
        heading += turn;
        if (phase == Phase.PLACE) {
            // The space stays on the ground while the car still rolls.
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
    public ParkSpot spot() { return spot; }
    public boolean guiding() { return phase != Phase.PLACE && phase != Phase.DONE && phase != Phase.LOST; }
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
    /** A short space: the end is driven forwards. */
    public boolean twoMoves() { return swing > 0; }
    public boolean wheelReady() { return wheelAt(wantedWheel()); }
    /** The sensors see something closer than the plan allows. */
    public boolean obstacle() { return guiding() && distance < 0 && moving() && rearCm > 0 && rearCm < SENSOR_STOP_CM; }
    /** A step that is driven, not one where only the wheel turns. */
    public boolean moving() { return phase == Phase.ALIGN || phase == Phase.ARC_IN || phase == Phase.REVERSE_STRAIGHT || phase == Phase.ARC_OUT || phase == Phase.ARC_FORWARD || phase == Phase.FINISH; }

    /** Corners of the space seen from the present position of the car: forward, right, four times. */
    public double[] spotOutline() { return fromCar(rectangle(0, 0, spot.length, ParkSpot.WIDTH)); }
    /** Where the car should end up. */
    public double[] goalOutline() { return fromCar(rectangle(goalOffset(), 0, LENGTH, 2 * HALF_WIDTH)); }

    // ---- frames ----
    private double goalOffset() { return spot.parallel ? 0 : REAR_GAP - (spot.length - LENGTH) / 2; }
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
    private double[] shift(double[] q) {
        if (swing == 0) return q;
        double r = radius(), c = Math.cos(swing), s = Math.sin(swing);
        return new double[]{q[0] - AXLE_TO_REAR * (c - 1) - HALF_WIDTH * s + r * s, q[1] + 2 * r * (1 - c), q[2]};
    }

    // ---- geometry ----
    /** The plan keeps a little steering in reserve, to correct with during the last arc. */
    private double radius() { return 1 / (lock * (spot.parallel ? 0.94 : 0.96)); }

    /** Angle between the two arcs and the straight piece joining them, for a car v metres out at angle a. */
    private static double[] sBend(double v, double a, double r) {
        double cos = (1 + Math.cos(a) - v / r) / 2, angle = Math.acos(Math.max(-1, Math.min(1, cos))), straight = 0;
        if (cos >= 1) angle = 0;
        if (angle > MAX_ANGLE) {
            angle = MAX_ANGLE;
            straight = (v - r * (1 + Math.cos(a) - 2 * Math.cos(angle))) / Math.sin(angle);
        }
        return new double[]{angle, straight, r * (2 * Math.sin(angle) - Math.sin(a)) + straight * Math.cos(angle)};
    }

    /** Metres to roll straight on before turning in; NaN when no such point is within reach. */
    private double runUp(double[] q) {
        double r = radius();
        if (!spot.parallel) return (r * (1 - Math.cos(q[2])) - q[1]) / Math.sin(q[2]);
        double low = -5, high = 10;
        for (int i = 0; i < 48; i++) {
            double s = (low + high) / 2;
            if (q[0] + s * Math.cos(q[2]) - sBend(q[1] + s * Math.sin(q[2]), q[2], r)[2] < 0) low = s; else high = s;
        }
        return low < -4.9 || high > 9.9 ? Double.NaN : (low + high) / 2;
    }

    private void check() {
        double[] q = pose();
        problem = Problem.NONE;
        swing = 0;
        if (spot.parallel ? Math.abs(q[2]) > Math.toRadians(20) : q[2] < Math.toRadians(55) || q[2] > Math.toRadians(125)) { problem = Problem.NOT_ALIGNED; return; }
        double s = runUp(q);
        if (spot.parallel) {
            if (q[1] < 2 * HALF_WIDTH + 0.25) problem = Problem.TOO_CLOSE;
            else if (q[1] > 4.5 || !Double.isFinite(s)) problem = Problem.TOO_FAR;
            else {
                problem = Problem.TOO_SHORT;
                for (double angle : SWINGS) {
                    swing = angle;
                    double run = runUp(shift(q));
                    if (Double.isFinite(run) && clear(q, run)) { problem = Problem.NONE; return; }
                }
                swing = 0;
            }
        } else if (!Double.isFinite(s) || s < -5 || s > 10 || q[0] > 11) problem = Problem.TOO_FAR;
        else if (!clear(q, s)) problem = Problem.TOO_CLOSE;
    }

    /** Runs the whole plan on paper against a car on each side of the space. */
    private boolean clear(double[] q, double s) {
        double r = radius(), u = q[0] + s * Math.cos(q[2]), v = q[1] + s * Math.sin(q[2]), a = q[2], ds = 0.05;
        double[] bend = spot.parallel ? sBend(shift(new double[]{u, v, a})[1], a, r) : null;
        double straight = bend == null ? 0 : bend[1];
        boolean out = false, forward = false;
        for (int i = 0; i < 900; i++) {
            double k;
            if (spot.parallel) {
                if (!out && a < bend[0] - 1e-3) k = -1 / r;
                else if (straight > 0) { k = 0; straight -= ds; out = true; }
                else {
                    out = true;
                    k = 1 / r;
                    if (a <= 0.01) return true;
                    if (!forward && swing > 0 && a <= swing) { forward = true; ds = -ds; }
                    if (forward) k = -1 / r;
                }
            } else if (a > 0.01) k = 1 / r;
            else { if (u <= 0) return true; k = 0; }
            u -= ds * Math.cos(a); v -= ds * Math.sin(a); a -= ds * k;
            if (hits(u, v, a)) return false;
        }
        return false;
    }

    private boolean hits(double u, double v, double a) {
        // Neighbours: in front of and behind a kerb space, or on both sides of a bay.
        double rearEnd = -AXLE_TO_REAR - REAR_GAP, frontEnd = rearEnd + spot.length, c = Math.cos(a), s = Math.sin(a);
        for (int i = 0; i <= 10; i++) for (int side = -1; side <= 1; side += 2) {
            double l = -AXLE_TO_REAR + LENGTH * i / 10, w = side * HALF_WIDTH, pu = u + l * c - w * s, pv = v + l * s + w * c;
            if (spot.parallel) {
                if (pv < HALF_WIDTH + SIDE_GAP && (pu > frontEnd && pu < frontEnd + 5 || pu < rearEnd - 0.02)) return true;
            } else if (Math.abs(pv) > ParkSpot.WIDTH / 2 + 0.15 && pu < frontEnd - 0.35) return true;
        }
        return false;
    }

    // ---- guidance ----
    private boolean wheelAt(double wanted) { return wanted == 0 ? Math.abs(wheel()) < STRAIGHT : wheel() * Math.signum(wanted) > Math.abs(wanted) - 0.13; }
    private void go(Phase next) { hold = 1; phase = next; start = 0; distance = 0; }
    private void left(double metres) { distance = metres; start = Math.max(start, Math.abs(metres)); }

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
                        // Turn back when the second arc, at full lock, just reaches the space.
                        double cos = (r - q[1] + real * Math.cos(q[2])) / (r + real), angle = Math.acos(Math.max(-1, Math.min(1, cos)));
                        boolean join = angle > MAX_ANGLE;
                        double metres = real * (Math.min(angle, MAX_ANGLE) - q[2]);
                        left(-Math.max(0, metres));
                        if (metres < NEAR) go(join ? Phase.STEER_STRAIGHT : Phase.STEER_OUT);
                    }
                    break;
                case STEER_STRAIGHT:
                    distance = 0;
                    if (wheelAt(0)) go(Phase.REVERSE_STRAIGHT);
                    break;
                case REVERSE_STRAIGHT: {
                    double metres = (q[1] - r * (1 - Math.cos(q[2]))) / Math.max(0.1, Math.sin(q[2]));
                    left(-Math.max(0, metres));
                    if (metres < NEAR) go(Phase.STEER_OUT);
                    break;
                }
                case STEER_OUT:
                    distance = 0;
                    if (wheelAt(wantedWheel())) go(Phase.ARC_OUT);
                    break;
                case ARC_OUT: {
                    double metres = real * (q[2] - swing);
                    left(-Math.max(0, metres));
                    if (metres < (swing > 0 ? NEAR : 0.15)) go(swing > 0 ? Phase.STEER_FORWARD : Phase.STEER_FINISH);
                    break;
                }
                case STEER_FORWARD:
                    distance = 0;
                    if (wheelAt(wantedWheel())) go(Phase.ARC_FORWARD);
                    break;
                case ARC_FORWARD:
                    left(real * Math.max(0, q[2]));
                    if (q[2] < Math.toRadians(2)) go(Phase.STEER_FINISH);
                    break;
                case STEER_FINISH:
                    distance = 0;
                    if (wheelAt(0)) go(Phase.FINISH);
                    break;
                case FINISH: {
                    // Centre between both cars at the kerb; to the back of a bay.
                    double metres = (spot.parallel ? spot.length / 2 - REAR_GAP - LENGTH / 2 : 0) - q[0];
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
