package com.drivehub.kamera.birdseye;
import static org.junit.Assert.assertEquals;
import org.junit.Test;
public class MosaicOrbitTest {
    /** The camera stands behind at 0 and at the right side at 90: to pull the near side right, it has to go left. */
    @Test public void nearSideFollowsTheFingerUnlessInverted() {
        MosaicOrbit o = new MosaicOrbit();
        o.set(0, 40, 8600); o.rotate(100, 10);
        assertEquals(-30, o.values()[0], .01); assertEquals(42, o.values()[1], .01);
        o.invert(true, true); o.set(0, 40, 8600); o.rotate(100, 10);
        assertEquals(30, o.values()[0], .01); assertEquals(38, o.values()[1], .01);
    }
}
