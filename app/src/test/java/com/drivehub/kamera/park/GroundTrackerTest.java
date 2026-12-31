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

    /** Ground with grain of a few centimetres, looked up anywhere. */
    private static final double[][] GROUND = new double[700][700];
    static { Random r = new Random(4); for (double[] row : GROUND) for (int j = 0; j < 700; j++) row[j] = r.nextGaussian() * 14; }
    private static double ground(double x, double y) {
        double a = x / 25 + 350, b = y / 25 + 350;
        int i = (int) Math.floor(a), j = (int) Math.floor(b);
        double f = a - i, g = b - j;
        return (GROUND[i][j] * (1 - g) + GROUND[i][j + 1] * g) * (1 - f) + (GROUND[i + 1][j] * (1 - g) + GROUND[i + 1][j + 1] * g) * f;
    }
    /** What one side camera sees from a car whose rear axle stands at x, y and points along heading. */
    private static float[] seen(double x, double y, double heading, double out, Random noise) {
        float[] a = new float[150 * 28];
        double c = Math.cos(heading), s = Math.sin(heading);
        for (int i = 0; i < 150; i++) for (int j = 0; j < 28; j++) {
            double f = 1100 - (i - 75) * 20, r = out < 0 ? out - j * 20 : out + j * 20;
            a[i * 28 + j] = (float) (90 + ground(x + f * c - r * s, y + f * s + r * c) + noise.nextGaussian() * 2);
        }
        return a;
    }
    /** Full lock in both directions: the two sides see quite different ways, the middle of the car went only one. */
    @Test public void aCurveIsTakenOutOfWhatTheSidesSee() {
        Random noise = new Random(3);
        for (double bend : new double[]{0, 1 / 9000.0, 1 / 4100.0, -1 / 4100.0}) for (double way : new double[]{-190, -120, 60, 150, 210}) for (double out : new double[]{-1250, 1250}) {
            double turn = way * bend, x = bend == 0 ? way : Math.sin(turn) / bend, y = bend == 0 ? 0 : (1 - Math.cos(turn)) / bend;
            double seen = GroundTracker.shift(seen(0, 0, 0, out, noise), seen(x, y, turn, out, noise), way - 60, way + 90, bend, 1100, out);
            assertEquals(bend + " " + way + " " + out, way, seen, 7);
        }
    }
    @Test public void whatTheCarCannotHaveDoneIsNoAnswer() {
        Random noise = new Random(3);
        assertTrue(Double.isNaN(GroundTracker.shift(seen(0, 0, 0, 1250, noise), seen(160, 0, 0, 1250, noise), 20, 100, 0, 1100, 1250)));
    }
}
