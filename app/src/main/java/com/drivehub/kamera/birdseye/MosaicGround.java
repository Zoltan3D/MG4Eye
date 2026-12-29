package com.drivehub.kamera.birdseye;

import com.drivehub.kamera.rivela.Bowl;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;

/**
 * Ground and wall around the car, same vertex layout and camera ownership as {@link Bowl}. Points are spread evenly
 * along rounded rectangles and denser near the car, so painted lines stay straight close to the bumpers.
 */
final class MosaicGround {
    static final int AROUND = 288, RINGS = 72;
    /** Starts under the body edge: rounded corners never leave a black gap. */
    static final double INNER_MM = -260, OUTER_MM = 11000, CORNER_MM = 420, CURVE_MM = 1500;
    final float[] vertices;
    final short[] indices;
    final int groundCount = AROUND * (RINGS - 1) * 6;
    private final FisheyeCamera[] cameras;
    private final CarFrame car;
    private final double[] p = new double[3], w = new double[4];
    private int o;

    /** Open space: flat ground up to {@code flatMm}, then the bowl. */
    MosaicGround(FisheyeCamera[] cameras, CarFrame car, double flatMm) {
        this.cameras = cameras;
        this.car = car;
        vertices = new float[(AROUND + 1) * RINGS * Bowl.STRIDE];
        double[] at = new double[2];
        for (int j = 0; j < RINGS; j++) {
            double d = distance(j), over = Math.max(0, d - flatMm), z = -over * over / (2 * CURVE_MM);
            for (int i = 0; i <= AROUND; i++) {
                outline(car, d, i / (double) AROUND, at);
                vertex(at[0], at[1], z, (1 - smooth(OUTER_MM * 0.64, OUTER_MM, d)) * (1 - smooth(2600, 4200, -z)));
            }
        }
        indices = gridIndices();
    }
    /** Ground kept on the little planet, how high the scenery on its edge stands, and how the surface bends. */
    static final double PLANET_GROUND = 6200, PLANET_SCENE = 5200, PLANET_RADIUS = 3500, PLANET_FLAT = 1400, PLANET_BEND = 3000;
    private static final int PLANET_RINGS = 50;
    /**
     * The surroundings rolled up into a small ball with the car standing on top. What the cameras see above the ground
     * at its edge stands out around it.
     */
    static MosaicGround planet(FisheyeCamera[] cameras, CarFrame car) { return new MosaicGround(cameras, car); }
    private MosaicGround(FisheyeCamera[] cameras, CarFrame car) {
        this.cameras = cameras;
        this.car = car;
        vertices = new float[(AROUND + 1) * RINGS * Bowl.STRIDE];
        double[] at = new double[2], edge = new double[3];
        for (int j = 0; j < RINGS; j++) {
            double d = j == 0 ? -780 : j < PLANET_RINGS ? INNER_MM + (PLANET_GROUND - INNER_MM) * Math.pow(j / (double) (PLANET_RINGS - 1), 1.6) : PLANET_GROUND;
            double up = j < PLANET_RINGS ? 0 : PLANET_SCENE * (j - PLANET_RINGS + 1) / (RINGS - PLANET_RINGS);
            for (int i = 0; i <= AROUND; i++) {
                outline(car, d, i / (double) AROUND, at);
                // From the shape of the car to a circle.
                double rx = at[0] - car.centerX, ry = at[1] - car.centerY, here = Math.max(1, Math.hypot(rx, ry)), round = smooth(0, 4200, d), far = (here + (car.length / 2 + d - here) * round) / here;
                at[0] = car.centerX + rx * far; at[1] = car.centerY + ry * far;
                vertex(at[0], at[1], -up, 1 - smooth(PLANET_SCENE * 0.40, PLANET_SCENE * 0.96, up));
                double x = at[0] - car.centerX, y = at[1] - car.centerY, away = Math.max(1, Math.hypot(x, y));
                planetEdge(away, edge);
                // Out along the surface normal.
                double out = edge[0] + up * 0.62 * Math.sin(edge[2]), down = edge[1] - up * 0.62 * Math.cos(edge[2]);
                int k = o - Bowl.STRIDE;
                vertices[k] = (float) (car.centerX + x / away * out); vertices[k + 1] = (float) (car.centerY + y / away * out); vertices[k + 2] = (float) down;
            }
        }
        indices = gridIndices();
    }
    /** Walks this far over the ball from its top: distance from the axis, depth, and the angle there. */
    static void planetEdge(double away, double[] out) {
        double r = Math.min(away, PLANET_FLAT), z = 0, angle = 0, step = 100;
        for (double s = PLANET_FLAT; s < away; s += step) {
            double ds = Math.min(step, away - s);
            angle += ds / PLANET_RADIUS * smooth(PLANET_FLAT, PLANET_BEND, s);
            angle = Math.min(angle, Math.toRadians(118));
            r += ds * Math.cos(angle); z += ds * Math.sin(angle);
        }
        out[0] = r; out[1] = z; out[2] = angle;
    }
    /** The first ring closes the hole under the car. */
    static double distance(int ring) { return ring == 0 ? -780 : INNER_MM + (OUTER_MM - INNER_MM) * Math.pow(ring / (double) (RINGS - 1), 1.8); }
    static short[] gridIndices() {
        short[] indices = new short[AROUND * (RINGS - 1) * 6];
        int n = 0;
        for (int j = 0; j < RINGS - 1; j++) for (int i = 0; i < AROUND; i++) {
            int a = j * (AROUND + 1) + i, b = a + 1, c = a + AROUND + 1;
            indices[n++] = (short) a; indices[n++] = (short) c; indices[n++] = (short) b;
            indices[n++] = (short) b; indices[n++] = (short) c; indices[n++] = (short) (c + 1);
        }
        return indices;
    }
    /**
     * Which camera shows a place. Two cameras see the same car from different spots: mixed widely it turns into two
     * ghosts, so the pictures meet in a narrow strip at the corners.
     */
    static double[] owners(CarFrame car, double x, double y) {
        double[] own = new double[4];
        double beside = Math.abs(x - car.centerX) - car.width / 2, front = car.front() - y, past = Math.max(front, y - car.rear());
        int side = x < car.centerX ? Bowl.LEFT : Bowl.RIGHT, end = front > 0 ? Bowl.FRONT : Bowl.REAR;
        double share = past <= 0 ? 0 : beside <= 0 ? 1 : smooth(0.44, 0.56, Math.atan2(past, beside) / (Math.PI / 2));
        own[end] = share; own[side] = 1 - share;
        return own;
    }

    /** First ring at least this far from the body. */
    int ring(double mm) { return Math.max(0, Math.min(RINGS - 1, (int) Math.ceil((RINGS - 1) * Math.pow(Math.max(0, mm - INNER_MM) / (OUTER_MM - INNER_MM), 1 / 1.8)))); }

    private void vertex(double x, double y, double z, double seen) {
        vertices[o] = (float) x; vertices[o + 1] = (float) y; vertices[o + 2] = (float) z;
        double[] own = owners(car, x, y);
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
