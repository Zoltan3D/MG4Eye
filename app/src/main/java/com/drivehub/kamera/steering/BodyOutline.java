package com.drivehub.kamera.steering;

/**
 * Where the body of the MG4 ends, bumpers with their round corners, straight down on the ground, and where its corners
 * go in a bend. Millimetres from the middle of the car: x to the right, y towards the rear.
 */
public final class BodyOutline {
    /** Corners: right is odd, rear is 2 or more. */
    public static final int FRONT_LEFT = 0, FRONT_RIGHT = 1, REAR_LEFT = 2, REAR_RIGHT = 3;
    /** Right half from nose to tail, without mirrors, measured on the shape of the car. */
    private static final double[] HALF = {
            0, -2144, 270, -2129, 466, -2100, 607, -2036, 751, -1942, 790, -1907, 871, -1781, 892, -1738, 905, -1669, 916, -1466, 922, -1129,
            922, 1341, 920, 1740, 912, 1857, 892, 1926, 843, 2009, 808, 2047, 725, 2095, 634, 2117, 472, 2133, 199, 2144};
    private static final double[] ALL = all();
    private static final double AXLE = VehicleGeometry.MG4.rearAxleY(0);
    private BodyOutline() { }

    private static double[] all() {
        int n = HALF.length / 2;
        double[] out = new double[2 * (2 * n + 1)];
        for (int i = 0; i < n; i++) { out[2 * i] = HALF[2 * i]; out[2 * i + 1] = HALF[2 * i + 1]; }
        // Back along the other side; the nose itself closes the line.
        for (int i = 0; i < n; i++) { int k = n - 1 - i; out[2 * (n + i)] = -HALF[2 * k]; out[2 * (n + i) + 1] = HALF[2 * k + 1]; }
        // A little further than once round, so that soft ends leave no gap.
        out[4 * n] = HALF[2]; out[4 * n + 1] = HALF[3];
        return out;
    }
    /** Line all around the car, a little more than once: x, y, x, y, ... */
    public static double[] line() { return ALL.clone(); }

    /** The corner at the front that swings out when the wheels stand like this, or {@code before} while they are nearly straight. */
    public static int swinging(double curvature, int before) { return !(Math.abs(curvature) >= 3e-5) ? before : curvature > 0 ? FRONT_LEFT : FRONT_RIGHT; }

    /**
     * The point of a corner that reaches furthest in this bend: furthest out on the outer side, furthest in on the inner.
     * @param curvature per mm, positive to the right
     */
    static double[] reach(int corner, double curvature) {
        boolean right = (corner & 1) != 0, rear = corner >= 2;
        double side = right ? 1 : -1, best = 0;
        double[] at = null;
        boolean outer = curvature > 0 != right;
        for (int i = 0; i < HALF.length; i += 2) {
            double x = HALF[i], y = HALF[i + 1];
            if (x < 600 || rear != y > 0) continue;
            double from = Math.hypot(y - AXLE, side * x - (Math.abs(curvature) < 1e-7 ? side * -1e7 : 1 / curvature)), much = Math.abs(curvature) < 1e-7 || outer ? from : -from;
            if (at == null || much > best) { best = much; at = new double[]{side * x, y}; }
        }
        return at;
    }
    /**
     * Millimetres left between the way of a corner and a straight edge on the ground, below 0 when it goes over it.
     * @param edge two points of it: x, y, x, y; the car stands on the free side
     */
    public static double gap(int corner, double curvature, double metres, double[] edge) {
        double dx = edge[2] - edge[0], dy = edge[3] - edge[1], l = Math.hypot(dx, dy), least = Double.MAX_VALUE;
        if (l < 1) return least;
        double here = edge[1] * dx - edge[0] * dy; // Side on which the middle of the car lies.
        double[] p = path(corner, curvature, metres, 27);
        for (int i = 0; i < p.length; i += 2) least = Math.min(least, ((edge[1] - p[i + 1]) * dx - (edge[0] - p[i]) * dy) / l * Math.signum(here));
        return least;
    }
    /**
     * The way this corner goes.
     * @param metres driven, negative backwards
     * @param points at least 2
     */
    public static double[] path(int corner, double curvature, double metres, int points) {
        double[] p = reach(corner, curvature), out = new double[2 * points];
        double ahead = AXLE - p[1], right = p[0];
        for (int i = 0; i < points; i++) {
            double s = metres * 1000 * i / (points - 1), turn = curvature * s, c = Math.cos(turn), n = Math.sin(turn);
            double f = Math.abs(turn) < 1e-6 ? s : n / curvature, r = Math.abs(turn) < 1e-6 ? s * turn / 2 : (1 - c) / curvature;
            out[2 * i] = r + ahead * n + right * c;
            out[2 * i + 1] = AXLE - (f + ahead * c - right * n);
        }
        return out;
    }
}
