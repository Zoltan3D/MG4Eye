package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.steering.VehicleGeometry;

/** Two close-ups for parking along a kerb: the ground next to the front and the rear wheel, straight from above. Shared by picture and labels. */
public final class KerbFrame {
    /** Length of ground along the car in one close-up, and how much of the width still shows the body. */
    private static final double ALONG = 1250, LEAST_ACROSS = 1150, BODY = 0.34;
    static final double TYRE_LONG = 660, TYRE_WIDE = 225;
    /** Middle of the picture and its size on the ground, relative to the middle of the car, in mm; y towards the rear. */
    public final double x, y, width, height;
    public final boolean right;

    public KerbFrame(boolean right, boolean front, double aspect) {
        this.right = right;
        height = Math.max(ALONG, LEAST_ACROSS / Math.max(0.2, aspect));
        width = height * aspect;
        y = front ? frontAxle() : rearAxle();
        double edge = VehicleGeometry.MG4.widthMm / 2, middle = edge + width * (0.5 - BODY);
        x = right ? middle : -middle;
    }
    /** Front above rear like the car itself; side by side in a wide cell. */
    public static int[] part(int[] cell, boolean front) {
        int gap = Math.max(2, Math.min(cell[2], cell[3]) / 90);
        if (cell[2] > cell[3] * 1.5) { int w = (cell[2] - gap) / 2; return new int[]{front ? cell[0] : cell[0] + cell[2] - w, cell[1], w, cell[3]}; }
        int h = (cell[3] - gap) / 2;
        return new int[]{cell[0], front ? cell[1] : cell[1] + cell[3] - h, cell[2], h};
    }
    public static KerbFrame of(boolean right, boolean front, int[] part) { return new KerbFrame(right, front, part[2] / (double) Math.max(1, part[3])); }
    public float px(int[] part, double mm) { return (float) (part[0] + part[2] * ((mm - x) / width + 0.5)); }
    public float py(int[] part, double mm) { return (float) (part[1] + part[3] * ((mm - y) / height + 0.5)); }
    /** Distance from the body in mm, to the outside. */
    public double beside(double mm) { return (right ? 1 : -1) * (VehicleGeometry.MG4.widthMm / 2 + mm); }
    /** Outline of the tyre on the ground, turned by the steering angle. */
    public double[] tyre(double angle) {
        double cx = (right ? 1 : -1) * (VehicleGeometry.MG4.widthMm / 2 - TYRE_WIDE / 2 - 25), c = Math.cos(angle), s = Math.sin(angle);
        double[] out = new double[8];
        for (int i = 0; i < 4; i++) {
            double a = (i == 0 || i == 3 ? -1 : 1) * TYRE_WIDE / 2, b = (i < 2 ? -1 : 1) * TYRE_LONG / 2;
            out[2 * i] = cx + a * c - b * s; out[2 * i + 1] = y + a * s + b * c;
        }
        return out;
    }
    public static double frontAxle() { return VehicleGeometry.MG4.frontAxleY(0); }
    public static double rearAxle() { return VehicleGeometry.MG4.rearAxleY(0); }
}
