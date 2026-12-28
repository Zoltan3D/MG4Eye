package com.drivehub.kamera.birdseye;

import com.drivehub.kamera.rivela.Bowl;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;

/**
 * Ground and wall around the car, same vertex layout and camera ownership as {@link Bowl}. Points are spread evenly
 * along rounded rectangles and denser near the car, so painted lines stay straight close to the bumpers.
 */
final class MosaicGround {
    static final int AROUND = 288, RINGS = 72, WALL_COLS = 60, WALL_ROWS = 20;
    /** Starts under the body edge: rounded corners never leave a black gap. */
    static final double INNER_MM = -260, OUTER_MM = 11000, CORNER_MM = 420, CURVE_MM = 1500;
    /** Roof line of a tall neighbour, and how far the panels reach past the bumpers. */
    static final double WALL_TOP_MM = 2050, WALL_PAST_MM = 1500;
    final float[] vertices;
    final short[] indices;
    /** Indices [0, groundCount) are ground; the rest are the two side panels, drawn on top with transparency. */
    final int groundCount = AROUND * (RINGS - 1) * 6;
    private final FisheyeCamera[] cameras;
    private final CarFrame car;
    private final double[] p = new double[3], w = new double[4];
    private int o;

    /** Open space: flat ground up to {@code flatMm}, then the bowl. */
    MosaicGround(FisheyeCamera[] cameras, CarFrame car, double flatMm) { this(cameras, car, flatMm, -1); }

    /**
     * {@code sideMm} >= 0 adds an upright panel at that distance on each side. A camera only knows directions, so a
     * parked car is smeared over flat ground up to the horizon; on a panel at its real distance it keeps its real size.
     */
    MosaicGround(FisheyeCamera[] cameras, CarFrame car, double flatMm, double sideMm) {
        this.cameras = cameras;
        this.car = car;
        boolean panels = sideMm >= 0;
        int ground = (AROUND + 1) * RINGS, panel = (WALL_COLS + 1) * (WALL_ROWS + 1);
        vertices = new float[(ground + (panels ? 2 * panel : 0)) * Bowl.STRIDE];
        indices = new short[groundCount + (panels ? 2 * WALL_COLS * WALL_ROWS * 6 : 0)];
        double[] at = new double[2];
        for (int j = 0; j < RINGS; j++) {
            double t = j / (double) (RINGS - 1), d = INNER_MM + (OUTER_MM - INNER_MM) * Math.pow(t, 1.8);
            double over = Math.max(0, d - flatMm), z = -over * over / (2 * CURVE_MM);
            for (int i = 0; i <= AROUND; i++) {
                outline(car, d, i / (double) AROUND, at);
                double seen = 1 - smooth(OUTER_MM * 0.64, OUTER_MM, d);
                if (panels) {
                    double past = Math.abs(at[0] - car.centerX) - car.width / 2 - sideMm, ahead = Math.abs(at[1] - car.centerY) - car.length / 2;
                    seen *= 1 - smooth(0, 450, past) * (1 - smooth(500, 500 + WALL_PAST_MM + Math.max(0, past), ahead));
                }
                vertex(at[0], at[1], z, seen);
            }
        }
        int n = grid(0, 0, RINGS - 1, AROUND, false);
        for (int side = -1; panels && side <= 1; side += 2) {
            int first = o / Bowl.STRIDE;
            double x = car.centerX + side * (car.width / 2 + sideMm), half = car.length / 2 + WALL_PAST_MM;
            for (int j = 0; j <= WALL_ROWS; j++) for (int i = 0; i <= WALL_COLS; i++) {
                double up = j / (double) WALL_ROWS, y = 2.0 * i / WALL_COLS - 1;
                vertex(x + side * 60 * up, car.centerY + y * half, -WALL_TOP_MM * up, (1 - smooth(0.70, 1, up)) * (1 - smooth(0.72, 1, Math.abs(y))));
            }
            n = grid(n, first, WALL_ROWS, WALL_COLS, side < 0);
        }
    }

    /** First ring at least this far from the body. */
    int ring(double mm) { return Math.max(0, Math.min(RINGS - 1, (int) Math.ceil((RINGS - 1) * Math.pow(Math.max(0, mm - INNER_MM) / (OUTER_MM - INNER_MM), 1 / 1.8)))); }

    private void vertex(double x, double y, double z, double seen) {
        vertices[o] = (float) x; vertices[o + 1] = (float) y; vertices[o + 2] = (float) z;
        double[] own = Bowl.preference(car, x, y, car.front(), car.rear(), car.width / 2);
        double sum = 0;
        for (int k = 0; k < 4; k++) {
            cameras[k].projectWorld(x, y, z, p);
            vertices[o + 3 + 2 * k] = (float) (p[0] / 720);
            vertices[o + 4 + 2 * k] = (float) (p[1] / 480);
            w[k] = cameras[k].validity(p, Bowl.MAX_THETA_DEG) * (own[k] + 0.002);
            sum += w[k];
        }
        for (int k = 0; k < 4; k++) vertices[o + 11 + k] = (float) (sum > 0 ? w[k] / sum * seen : 0);
        o += Bowl.STRIDE;
    }

    private int grid(int n, int first, int rows, int cols, boolean flip) {
        for (int j = 0; j < rows; j++) for (int i = 0; i < cols; i++) {
            int a = first + j * (cols + 1) + i, c = a + cols + 1;
            int b = flip ? c : a + 1, e = flip ? a + 1 : c;
            indices[n++] = (short) a; indices[n++] = (short) e; indices[n++] = (short) b;
            indices[n++] = (short) b; indices[n++] = (short) e; indices[n++] = (short) (c + 1);
        }
        return n;
    }

    private static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** Point at {@code share} of the way round the body outline moved outwards by {@code d}; starts right, turns to the rear. */
    static void outline(CarFrame car, double d, double share, double[] out) {
        double hx = car.width / 2 + d, hy = car.length / 2 + d, r = Math.max(120, CORNER_MM + d);
        double sx = hx - r, sy = hy - r, quarter = Math.PI / 2;
        // Fixed shares per section keep neighbouring rings aligned. The second half mirrors the first.
        double x, y;
        double q = share < 0.5 ? share : share - 0.5, sign = share < 0.5 ? 1 : -1;
        if (q < 0.15) { x = hx; y = sy * q / 0.15; }
        else if (q < 0.21) { double a = (q - 0.15) / 0.06 * quarter; x = sx + r * Math.cos(a); y = sy + r * Math.sin(a); }
        else if (q < 0.29) { x = sx - 2 * sx * (q - 0.21) / 0.08; y = hy; }
        else if (q < 0.35) { double a = quarter + (q - 0.29) / 0.06 * quarter; x = -sx + r * Math.cos(a); y = sy + r * Math.sin(a); }
        else { x = -hx; y = sy * (0.5 - q) / 0.15; }
        out[0] = car.centerX + sign * x;
        out[1] = car.centerY + sign * y;
    }
}
