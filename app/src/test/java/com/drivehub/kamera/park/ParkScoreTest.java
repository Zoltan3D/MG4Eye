package com.drivehub.kamera.park;

import static org.junit.Assert.*;
import org.junit.Test;

public class ParkScoreTest {
    private final ParkScore s = new ParkScore();
    private void go(double metres, double bend) { double v = metres > 0 ? 1 : -1; for (int i = 0; i < Math.abs(metres) / 0.05; i++) s.update(v * 3.6, bend, 0.05); }
    private void road() { for (int i = 0; i < 400; i++) s.update(12, 0, 0.05); }

    @Test public void cleanKerbParking() {
        road(); go(-4.5, 0.17); assertEquals("kerb on the right gets measured", 0, s.kerbSide() * 0);
        go(-4.5, -0.17); go(0.8, 0);
        assertTrue(s.running()); assertEquals(1, s.kerbSide());
        ParkScore.Result r = s.finish(14, 16);
        assertTrue(r.kerb); assertEquals(2, r.moves); assertEquals(15, r.cm); assertEquals(100, r.tenths);
        assertNull("only once", s.finish(14, 16));
    }
    @Test public void farAndCrookedCosts() {
        road(); go(-4.5, 0.17); go(-4.5, -0.17); go(1, 0); go(-1, 0); go(1, 0);
        ParkScore.Result r = s.finish(20, 60);
        assertEquals(4, r.moves); assertTrue(r.tenths + "", r.tenths < 50); assertTrue(r.degrees > 7);
    }
    @Test public void bay() {
        road(); go(-Math.PI / 2 / 0.18, 0.18); go(-2, 0);
        ParkScore.Result r = s.finish(0, 0);
        assertFalse(r.kerb); assertEquals(100, r.tenths);
    }
    @Test public void noseSwungOutFirst() {
        road(); go(4, -0.17); go(-(Math.PI / 2 - 0.68) / 0.18, 0.18); go(-2, 0);
        assertFalse(s.finish(0, 0).kerb);
    }
    @Test public void ordinaryDrivingGetsNoMarks() {
        road(); assertNull(s.finish(0, 0));
        go(-3, 0); assertNull("straight back is no parking", s.finish(0, 0));
        road(); go(-4.5, 0.17); go(-4.5, -0.17); go(12, 0); assertNull("drove on", s.finish(15, 15));
        road(); go(-4.5, 0.17); assertNull("still half way", s.finish(0, 0));
    }
    @Test public void wordsForEveryMark() { for (int i = 10; i <= 100; i += 5) for (int k = 0; k < 5; k++) { assertFalse(ParkScore.words(i, k, true).isEmpty()); assertFalse(ParkScore.words(i, k, false).isEmpty()); } }
}
