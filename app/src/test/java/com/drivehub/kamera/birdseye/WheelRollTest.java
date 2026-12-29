package com.drivehub.kamera.birdseye;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class WheelRollTest {
    /** Where the top of the tyre goes along Y, turned as in MosaicShaders.CAR_VERTEX. */
    private static double topY(double kmh) {
        double roll = WheelRoll.next(0, kmh, 0.05), y = 0, z = -350;
        return Math.cos(roll) * y - Math.sin(roll) * z;
    }
    @Test public void topOfTheWheelGoesWithTheCar() {
        assertTrue("forward is -Y", topY(5) < -1);
        assertTrue("backwards is +Y", topY(-5) > 1);
        assertEquals(0, topY(0), 1e-9);
    }
    @Test public void oneTurnPerCircumference() {
        double seconds = 2 * Math.PI * 0.35;
        assertEquals(0, Math.sin(WheelRoll.next(0, 3.6, seconds)), 1e-6);
    }
}
