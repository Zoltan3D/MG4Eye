package com.drivehub.kamera.park;

import static org.junit.Assert.*;
import java.util.Random;
import org.junit.Test;

public class GroundTrackerTest {
    private static float[] strip(Random texture, double[][] world, double mm, Random noise, double light) {
        float[] a = new float[150 * 28];
        for (int i = 0; i < 150; i++) for (int j = 0; j < 28; j++) {
            double at = i + 40 - mm / 20; int k = (int) Math.floor(at); double f = at - k;
            a[i * 28 + j] = (float) (light + world[k][j] * (1 - f) + world[k + 1][j] * f + noise.nextGaussian() * 1.5);
        }
        return a;
    }
    @Test public void creepingIsMeasuredThroughNoiseAndLight() {
        Random r = new Random(1), n = new Random(2);
        double[][] w = new double[260][28];
        for (double[] row : w) for (int j = 0; j < 28; j++) row[j] = r.nextGaussian() * 9;
        for (double mm = -90; mm <= 90; mm += 15) {
            double seen = GroundTracker.shift(strip(r, w, 0, n, 90), strip(r, w, mm, n, 97));
            assertEquals(mm, seen, 6);
        }
    }
    @Test public void smoothGroundGivesNoAnswer() {
        Random n = new Random(2);
        double[][] w = new double[260][28];
        assertTrue(Double.isNaN(GroundTracker.shift(strip(n, w, 0, n, 90), strip(n, w, 40, n, 90))));
    }
}
