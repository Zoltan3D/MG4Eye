package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.steering.VehicleGeometry;

/** Which strip of ground the kerb view shows: straight from above, along one side of the car. Shared by picture and labels. */
public final class KerbFrame {
    /** Beyond the bumpers, and how much of the body stays in sight. */
    private static final double AROUND = 450, BODY = 0.34;
    /** Middle of the picture and its size on the ground, relative to the middle of the car, in mm; y towards the rear. */
    public final double x, y, width, height;
    public final boolean right;

    public KerbFrame(boolean right, double aspect) {
        this.right = right;
        VehicleGeometry car = VehicleGeometry.MG4;
        height = Math.max(car.lengthMm + 2 * AROUND, 1900 / Math.max(0.2, aspect));
        width = height * aspect;
        y = 0;
        // The edge of the body stands at one third: the rest is for the ground beside it.
        double edge = car.widthMm / 2, middle = edge + width * (0.5 - BODY);
        x = right ? middle : -middle;
    }
    public float px(int[] cell, double mm) { return (float) (cell[0] + cell[2] * ((mm - x) / width + 0.5)); }
    public float py(int[] cell, double mm) { return (float) (cell[1] + cell[3] * ((mm - y) / height + 0.5)); }
    /** Distance from the body in mm, to the outside. */
    public double beside(double mm) { return (right ? 1 : -1) * (VehicleGeometry.MG4.widthMm / 2 + mm); }
    public static double frontAxle() { return VehicleGeometry.MG4.frontAxleY(0); }
    public static double rearAxle() { return VehicleGeometry.MG4.rearAxleY(0); }
}
