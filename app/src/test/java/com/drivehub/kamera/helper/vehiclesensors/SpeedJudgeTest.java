package com.drivehub.kamera.helper.vehiclesensors;

import static org.junit.Assert.*;

import org.junit.Test;

public class SpeedJudgeTest {
    private static double real(int i) { return 12 + 11 * Math.sin(i / 60.0); }

    @Test public void aFinerReadingIsUsedOnceItAgrees() {
        for (double unit : new double[]{3.6, 1}) for (boolean cut : new boolean[]{true, false}) {
            SpeedJudge j = new SpeedJudge();
            assertEquals("not before", 3, j.best(3, 3.4 / unit), 0);
            for (int i = 0; i < 300; i++) j.feed(cut ? Math.floor(real(i)) : Math.rint(real(i)), real(i) / unit);
            assertTrue(j.trusted());
            assertEquals(unit, j.unit(), 0);
            assertEquals(3.4, j.best(3, 3.4 / unit), 1e-9);
            assertEquals("backwards as well", 3.4, j.best(3, -3.4 / unit), 1e-9);
            assertEquals("never far away from the usual one", 3, j.best(3, 6 / unit), 0);
            assertEquals(3, j.best(3, Double.NaN), 0);
        }
    }
    @Test public void nothingElseIsBelieved() {
        SpeedJudge same = new SpeedJudge(), wrong = new SpeedJudge(), still = new SpeedJudge(), dead = new SpeedJudge();
        for (int i = 0; i < 600; i++) {
            double r = real(i);
            same.feed(Math.floor(r), Math.floor(r));
            wrong.feed(Math.floor(r), r * 1.4);
            still.feed(3, 3.3 / 3.6);
            dead.feed(Math.floor(r), 0);
        }
        assertFalse("no decimals, nothing gained", same.trusted());
        assertFalse(wrong.trusted());
        assertFalse("one speed proves no unit", still.trusted());
        assertFalse(dead.trusted());
    }
    @Test public void aReadingThatStopsAgreeingIsDropped() {
        SpeedJudge j = new SpeedJudge();
        for (int i = 0; i < 300; i++) j.feed(Math.floor(real(i)), real(i) / 3.6);
        assertTrue(j.trusted());
        for (int i = 0; i < 1000; i++) j.feed(Math.floor(real(i)), 0);
        assertFalse(j.trusted());
        assertEquals(5, j.best(5, 0), 0);
    }
}
