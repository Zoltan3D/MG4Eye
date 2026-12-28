package com.drivehub.kamera.park;
import static org.junit.Assert.*;
import java.util.Random;
import org.junit.Test;
public class ManeuverTest {
    private static final double LOCK = 1 / 4.175;
    /** An invented floor with lines, stains and joints. */
    private static double floor(double x, double y) {
        double v = 100 + 14 * Math.sin(x * 2.1 + Math.sin(y * 1.3)) + 10 * Math.sin(y * 3.7 - x);
        if (Math.abs(y - 1.7) < 0.06 || Math.abs(x + 2.3) < 0.06 || Math.abs(x - y * 0.4 - 2) < 0.07) v += 90;
        if (Math.hypot(x + 1, y + 2.2) < 0.5) v -= 60;
        return v;
    }
    private static GroundPatch patch(double x, double y, double h, Random n, double light) {
        return GroundPatch.take((f, s) -> Math.abs(s) < 0.95 && f > -0.8 && f < 3.6 ? -1 : (int) (floor(x + f * Math.cos(h) - s * Math.sin(h), y + f * Math.sin(h) + s * Math.cos(h)) * light + n.nextGaussian() * 4));
    }
    @Test public void theGroundTellsWhereTheCarStands() {
        Random n = new Random(4);
        GroundPatch a = GroundPatch.parse(patch(0, 0, 0, n, 1).format());
        for (double[] p : new double[][]{{0, 0, 0}, {0.7, -0.4, 6}, {-1.1, 0.5, -9}, {0.3, 1.2, 4}}) {
            double[] r = GroundPatch.locate(a, patch(p[0], p[1], Math.toRadians(p[2]), n, 0.8));
            assertEquals(p[0], r[0], 0.06); assertEquals(p[1], r[1], 0.06); assertEquals(p[2], Math.toDegrees(r[2]), 1.2);
            assertTrue("sure " + r[3], r[3] > 0.5);
        }
        double[] other = GroundPatch.locate(a, GroundPatch.take((f, s) -> 90 + n.nextInt(30)));
        assertTrue("another place " + other[3], other[3] < 0.4);
    }
    @Test public void aShownManoeuvreIsDrivenAgainFromSlightlyElsewhere() {
        Random n = new Random(5);
        double[][] moves = {{4, 0}, {3, 0.7}, {-5, -0.9}, {-3.5, 0}};
        double worst = 0;
        for (double[] off : new double[][]{{0, 0, 0}, {0.3, 0.25, 4}, {-0.3, -0.25, -4}}) {
            Maneuver m = new Maneuver(LOCK);
            m.learn(patch(0, 0, 0, n, 1));
            double x = 0, y = 0, h = 0, wheel = 0;
            for (double[] mv : moves) {
                while (Math.abs(wheel - mv[1]) > 0.01) { wheel += Math.max(-0.05, Math.min(0.05, mv[1] - wheel)); m.update(0, wheel * LOCK, 0.05); }
                for (double d = 0; d < Math.abs(mv[0]); d += 0.02) { double run = Math.signum(mv[0]) * 0.02, k = wheel * LOCK; x += run * Math.cos(h + k * run / 2); y += run * Math.sin(h + k * run / 2); h += k * run; m.update(run / 0.05 * 3.6, k, 0.05); }
            }
            assertTrue(m.finish());
            Maneuver again = new Maneuver(LOCK);
            again.load(m.format());
            assertEquals(Maneuver.Phase.SAVED, again.phase());
            double tx = off[0], ty = off[1], th = Math.toRadians(off[2]), v = 0; wheel = 0;
            again.look();
            again.begin(again.locate(patch(tx, ty, th, n, 0.9)));
            for (int i = 0; i < 40000 && again.phase() == Maneuver.Phase.FOLLOW; i++) {
                double d = again.distance(), want = Math.abs(d) < 0.05 || Math.abs(again.wheel() - again.wantedWheel()) > 0.35 ? 0 : Math.signum(d) * Math.min(2.5, 0.5 + 3 * Math.abs(d));
                v += Math.max(-0.3, Math.min(0.3, want - v));
                wheel += Math.max(-0.03, Math.min(0.03, again.wantedWheel() - wheel));
                double run = v / 3.6 * 0.05, k = wheel * LOCK; tx += run * Math.cos(th + k * run / 2); ty += run * Math.sin(th + k * run / 2); th += k * run;
                again.update(v * 1.02, k, 0.05);
            }
            assertEquals(Maneuver.Phase.DONE, again.phase());
            worst = Math.max(worst, Math.hypot(tx - x, ty - y));
            assertEquals(Math.toDegrees(h), Math.toDegrees(th), 5);
        }
        System.out.println("manoeuvre again: worst end " + Math.round(worst * 100) + " cm");
        assertTrue("" + worst, worst < 0.35);
    }
}
