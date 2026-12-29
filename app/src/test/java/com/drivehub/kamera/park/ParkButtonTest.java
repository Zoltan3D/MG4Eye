package com.drivehub.kamera.park;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ParkButtonTest {
    @Test public void comesBelowTheLimitAndGoesALittleLater() {
        ParkButton b = new ParkButton();
        assertFalse(b.update(true, 10, 12, false));
        assertTrue(b.update(true, 10, 9, false));
        assertTrue(b.update(true, 10, 14, false));
        assertFalse(b.update(true, 10, 16, false));
        assertFalse(b.update(true, 10, 14, false));
    }
    @Test public void standingStillOnly() {
        ParkButton b = new ParkButton();
        assertFalse(b.update(true, 0, 1, false));
        assertTrue(b.update(true, 0, 0, false));
        assertFalse(b.update(true, 0, 4, false));
    }
    @Test public void neverOverTheCamerasOrWithoutSpeed() {
        ParkButton b = new ParkButton();
        assertFalse(b.update(true, 10, 0, true));
        assertFalse(b.update(true, 10, Float.NaN, false));
        assertFalse(b.update(false, 10, 0, false));
    }
}
