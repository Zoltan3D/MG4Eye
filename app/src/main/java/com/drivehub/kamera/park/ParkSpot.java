package com.drivehub.kamera.park;

/**
 * The space the driver points at, on the ground, in metres. Coordinates follow the car when it was placed: forward and
 * right from the rear axle. The heading is the direction the parked car will face, positive to the right.
 */
public final class ParkSpot {
    public static final double WIDTH = 2.0, BAY_LENGTH = 5.0, MIN_LENGTH = 4.6, MAX_LENGTH = 9;
    public final boolean parallel, right;
    /** The car already stands in this space and wants to get out; {@link #right} is the kerb side. */
    public final boolean leaving;
    /** Centre of the space. */
    public final double forward, side, length;
    /** Small turn against the usual direction, positive to the right. */
    public final double angle;

    /** Middle of the car, ahead of the rear axle. */
    static final double CAR_MIDDLE = 1.4025, CAR_LENGTH = 4.287;

    public ParkSpot(boolean parallel, boolean right, double forward, double side, double length) { this(parallel, right, false, forward, side, length, 0); }
    private ParkSpot(boolean parallel, boolean right, boolean leaving, double forward, double side, double length, double angle) {
        this.angle = angle;
        this.leaving = leaving;
        this.parallel = parallel;
        this.right = right;
        this.forward = Math.max(-9, Math.min(6, forward));
        this.side = side;
        this.length = parallel ? Math.max(MIN_LENGTH, Math.min(MAX_LENGTH, length)) : BAY_LENGTH;
    }

    /** Usual situation: stopped beside the car in front of the gap, or just past the bay. */
    public static ParkSpot suggest(boolean parallel, boolean right) {
        double s = right ? 1 : -1;
        return parallel ? new ParkSpot(true, right, -4.2, s * 2.6, 6.4) : new ParkSpot(false, right, -3.6, s * 5.0, BAY_LENGTH);
    }

    /** Space around the parked car; distances in metres to the neighbours, or negative when no sensor sees them. */
    public static ParkSpot around(boolean right, double front, double rear) {
        double head = CAR_LENGTH / 2 + (front < 0 ? 0.7 : front), tail = CAR_LENGTH / 2 + (rear < 0 ? 0.7 : rear);
        return new ParkSpot(true, right, true, CAR_MIDDLE + (head - tail) / 2, 0, head + tail, 0);
    }
    /** Same place with another length; the front end, beside the car ahead, stays. */
    ParkSpot edges(double length) { return parallel ? edgeTo(false, forward + this.length / 2 - length) : this; }
    public ParkSpot otherSide() { return new ParkSpot(parallel, !right, leaving, forward, -side, length, -angle); }
    public ParkSpot turned(double angle) { return new ParkSpot(parallel, right, leaving, forward, side, length, angle); }
    ParkSpot at(double forward, double side, double angle) { return new ParkSpot(this, forward, side, angle); }
    /** Same space from elsewhere: no limits apply, the car may have driven on. */
    private ParkSpot(ParkSpot p, double forward, double side, double angle) {
        parallel = p.parallel; right = p.right; leaving = p.leaving; length = p.length;
        this.forward = forward; this.side = side; this.angle = angle;
    }
    public ParkSpot movedTo(double forward, double side) { return leaving ? this : new ParkSpot(parallel, side >= 0, leaving, forward, side, length, side >= 0 == right ? angle : -angle); }
    /** Move only the front or rear edge of a kerb space. */
    public ParkSpot edgeTo(boolean front, double forward) {
        double rear = this.forward - length / 2, head = this.forward + length / 2;
        if (front) head = Math.max(rear + MIN_LENGTH, Math.min(rear + MAX_LENGTH, forward));
        else rear = Math.min(head - MIN_LENGTH, Math.max(head - MAX_LENGTH, forward));
        if (leaving) { head = Math.max(head, CAR_MIDDLE + CAR_LENGTH / 2 + 0.1); rear = Math.min(rear, CAR_MIDDLE - CAR_LENGTH / 2 - 0.1); }
        return new ParkSpot(parallel, right, leaving, (rear + head) / 2, side + ((rear + head) / 2 - this.forward) * Math.tan(angle), head - rear, angle);
    }
    /** Heading of the parked car: along the road, or nose out of the bay. */
    public double heading() { return (parallel ? 0 : right ? -Math.PI / 2 : Math.PI / 2) + angle; }
}
