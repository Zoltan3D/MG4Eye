package com.drivehub.kamera.birdseye;

import static org.junit.Assert.*;
import org.junit.Test;

public class StreetPassTest {
    @Test public void theSideTheViewerStandsOnLiesFlat() {
        float[] behind = StreetPass.rise(0), right = StreetPass.rise(Math.PI / 2);
        assertEquals(1, behind[0], .01); assertEquals(1, behind[1], .01); assertEquals(1, behind[2], .01); assertEquals(0, behind[3], .01);
        assertEquals(0, right[0], .01); assertEquals(1, right[1], .01); assertEquals(1, right[2], .01); assertEquals(1, right[3], .01);
    }
    @Test public void theScreenStandsWhereTheSensorsFeelSomething() {
        float[] free = StreetPass.ends(-1, 0, null, 1), near = StreetPass.ends(100, -1, free, 1), half = StreetPass.ends(100, -1, free, .5);
        assertEquals(StreetPass.END_FLAT, free[0], 1); assertEquals(0, free[2], .01);
        assertEquals(750, near[0], 1); assertEquals(1, near[2], .01); assertEquals(StreetPass.END_FLAT, near[1], 1);
        assertTrue(half[0] < free[0] && half[0] > near[0]);
        assertEquals(350, StreetPass.ends(20, -1, null, 1)[0], 1);
    }
    @Test public void shaderNumbersCarryADecimalPoint() {
        assertFalse(StreetPass.VERTEX.matches("(?s).*[-,(+]\\d{2,}[,)].*"));
    }
}
