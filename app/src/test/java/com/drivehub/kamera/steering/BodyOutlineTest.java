package com.drivehub.kamera.steering;

import static org.junit.Assert.*;

import org.junit.Test;

public class BodyOutlineTest {
    private static final double K = 1 / 4100.0, AXLE = VehicleGeometry.MG4.rearAxleY(0);

    @Test public void theLineIsTheCar() {
        double[] l = BodyOutline.line();
        double left = 0, right = 0, front = 0, rear = 0;
        for (int i = 0; i < l.length; i += 2) { left = Math.min(left, l[i]); right = Math.max(right, l[i]); front = Math.min(front, l[i + 1]); rear = Math.max(rear, l[i + 1]); }
        assertEquals(VehicleGeometry.MG4.widthMm, right - left, 12);
        assertEquals(VehicleGeometry.MG4.lengthMm, rear - front, 5);
        assertEquals("closed", 0, Math.hypot(l[2] - l[l.length - 2], l[3] - l[l.length - 1]), 1e-9);
        for (int i = 2; i < l.length; i += 2) assertTrue("no jump", Math.hypot(l[i] - l[i - 2], l[i + 1] - l[i - 1]) < 2700);
    }
    @Test public void cornersGoRoundTheMiddleOfTheBend() {
        for (double k : new double[]{K, -K, K / 3}) for (int corner = 0; corner < 4; corner++) for (double way : new double[]{2.5, -2.5}) {
            double[] p = BodyOutline.path(corner, k, way, 12);
            double r = Math.hypot(p[0] - 1 / k, p[1] - AXLE);
            for (int i = 0; i < p.length; i += 2) assertEquals(r, Math.hypot(p[i] - 1 / k, p[i + 1] - AXLE), 0.01);
            assertTrue("starts on the car", Math.abs(p[0]) > 600 && Math.abs(p[0]) < 930 && Math.abs(p[1]) < 2145);
            assertEquals("right side", (corner & 1) != 0, p[0] > 0);
            assertEquals("rear end", corner >= 2, p[1] > 0);
            // Backwards means towards the rear.
            assertTrue(way < 0 ? p[p.length - 1] > p[1] : p[p.length - 1] < p[1]);
        }
    }
    /** Backing into a space on the right: the front swings out to the left, over the kerb of the other side. */
    @Test public void theFrontSwingsOutWhileBackingIn() {
        assertEquals(BodyOutline.FRONT_LEFT, BodyOutline.swinging(K, BodyOutline.FRONT_RIGHT));
        assertEquals(BodyOutline.FRONT_RIGHT, BodyOutline.swinging(-K, BodyOutline.FRONT_LEFT));
        assertEquals("straight: as before", BodyOutline.FRONT_RIGHT, BodyOutline.swinging(0, BodyOutline.FRONT_RIGHT));
        double[] p = BodyOutline.path(BodyOutline.FRONT_LEFT, K, -2, 20);
        double most = 0;
        for (int i = 0; i < p.length; i += 2) most = Math.min(most, p[i]);
        assertTrue("reaches " + most, most < p[0] - 250);
        // Nothing of the body leaves the ring between the two ways.
        double[] line = BodyOutline.line();
        double outside = Math.hypot(p[0] - 1 / K, p[1] - AXLE);
        for (int i = 0; i < line.length; i += 2) assertTrue(Math.hypot(line[i] - 1 / K, line[i + 1] - AXLE) <= outside + 0.01);
    }
    @Test public void straightAheadIsStraight() {
        double[] p = BodyOutline.path(BodyOutline.REAR_RIGHT, 0, -3, 5);
        for (int i = 0; i < 5; i++) { assertEquals(p[0], p[2 * i], 0.01); assertEquals(p[1] + 750 * i, p[2 * i + 1], 0.01); }
    }
    @Test public void theKerbOnTheOuterSideIsMeasured() {
        double half = 922;
        // A kerb along the car, half a metre to the left; backing with full lock to the right swings over it.
        double[] kerb = {-half - 500, -1300, -half - 500, 1400};
        double straight = BodyOutline.gap(BodyOutline.FRONT_LEFT, 0, -2.6, kerb), full = BodyOutline.gap(BodyOutline.FRONT_LEFT, K, -2.6, kerb), little = BodyOutline.gap(BodyOutline.FRONT_LEFT, K / 4, -2.6, kerb);
        assertEquals(500, straight, 30);
        assertTrue("full lock " + full, full < 60);
        assertTrue(little < straight && little > full);
        // The same from the other end of the line, and mirrored.
        assertEquals(full, BodyOutline.gap(BodyOutline.FRONT_LEFT, K, -2.6, new double[]{kerb[2], kerb[3], kerb[0], kerb[1]}), 1e-6);
        assertEquals(full, BodyOutline.gap(BodyOutline.FRONT_RIGHT, -K, -2.6, new double[]{-kerb[0], kerb[1], -kerb[2], kerb[3]}), 1e-6);
    }
}
