package com.drivehub.kamera.log;

import static org.junit.Assert.*;

import java.util.Random;
import org.junit.Test;

public class HardStopTest {
    /** Four readings a second, whole km/h, up to 0.1 s late. */
    private static int drive(double from, double lostPerSecond, long seed) {
        HardStop stop = new HardStop();
        Random r = new Random(seed);
        int found = 0;
        for (int i = 0; i < 80; i++) {
            double t = i * 0.25, seen = t - r.nextDouble() * 0.1, v = Math.max(0, from - Math.max(0, seen - 5) * lostPerSecond);
            if (stop.feed(1000 + Math.round(t * 1000), (float) Math.floor(v))) found++;
        }
        return found;
    }
    @Test public void onlyEmergencyBrakingCounts() {
        for (int seed = 0; seed < 50; seed++) {
            for (double from : new double[]{35, 50, 90, 130}) {
                assertEquals("0.9 g from " + from, 1, drive(from, 32, seed));
                assertEquals("firm braking from " + from, 0, drive(from, 17, seed));
            }
            assertEquals("while manoeuvring", 0, drive(18, 40, seed));
        }
    }
    @Test public void anImpactCounts() {
        HardStop stop = new HardStop();
        for (int i = 0; i < 20; i++) assertFalse(stop.feed(i * 250, 50));
        int told = 0;
        for (int i = 20; i < 80; i++) if (stop.feed(i * 250, i == 20 ? 22 : 0)) told++;
        assertEquals(1, told);
    }
    /** The signal drops to zero for a moment and is back: nothing happened. */
    @Test public void aGapInTheSignalIsNoImpact() {
        HardStop stop = new HardStop();
        for (int i = 0; i < 60; i++) assertFalse(stop.feed(i * 250, i % 20 == 10 || i % 20 == 11 ? 0 : 50));
    }
    @Test public void aLostSignalIsNoAccident() {
        HardStop stop = new HardStop();
        for (int i = 0; i < 10; i++) stop.feed(i * 250, 90);
        assertFalse(stop.feed(2500, Float.NaN));
        assertFalse(stop.feed(2750, 40));
        assertFalse("a gap", stop.feed(9000, 0));
    }
}
