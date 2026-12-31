package com.drivehub.kamera.park;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.drivehub.kamera.steering.SteeringModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/** Several free kerb spaces behind each other, painted on a grainy ground and seen from a car that drives past. */
public class RowTest {
    /** A car stands in this one: bright and dark parts instead of plain ground. */
    private static int occupied = -1;
    private static final double[] LINES = {0, 6.0, 12.1, 17.9, 30};
    /** Side line 2.6 - 1 m beside the car's middle, cross lines from it to the kerb or only a short T. */
    private static LineFinder.Ground ground(double road, double angle, double side, double tee, boolean along, long seed) {
        Random r = new Random(seed);
        double c = Math.cos(angle), n = Math.sin(angle);
        return (f, s) -> {
            // The row lies straight; the car stands turned in front of it.
            double a = road + f * c - s * n, b = f * n + s * c;
            int v = 78 + (int) (r.nextGaussian() * 5);
            if (occupied >= 0 && a > LINES[occupied] + 0.6 && a < LINES[occupied + 1] - 0.6 && b > side + 0.15 && b < side + 2) v = Math.sin(a * 9) * Math.sin(b * 7) > 0 ? 150 : 35;
            if (along && Math.abs(b - side) < 0.05) v = 170;
            if (b > side && b < side + tee) for (double l : LINES) if (Math.abs(a - l) < 0.05) v = 170;
            return v;
        };
    }
    /**
     * The street where the driver parks most: a dashed line along the road, full lines across, and the edge of a sharp
     * shadow running slowly over the lane.
     */
    private static LineFinder.Ground street(double road, double angle, double side, double shade, long seed) {
        Random r = new Random(seed);
        double c = Math.cos(angle), n = Math.sin(angle);
        return (f, s) -> {
            double a = road + f * c - s * n, b = f * n + s * c;
            boolean dark = b < shade + 0.04 * a;
            double v = (dark ? 45 : 112) + r.nextGaussian() * 6;
            if (Math.abs(b - side) < 0.05 && ((a % 1 + 1) % 1) < 0.5) v = dark ? 85 : 205;
            if (b > side && b < side + 2) for (double l : LINES) if (Math.abs(a - l) < 0.06) v = dark ? 85 : 205;
            return (int) v;
        };
    }
    @Test public void dashesAndASharpShadowDoNotConfuse() {
        for (double angle : new double[]{0, 0.06, -0.06}) for (double shade : new double[]{-9, 0.4, 1.1, 1.9, 2.8, 9}) {
            int seen = 0, looks = 0;
            for (double road = 4; road < 21; road += 0.5) {
                LineFinder.Result r = LineFinder.look(street(road, angle, 1.5, shade - 0.4, (long) (road * 10)), new LineFinder.Request(ParkSpot.suggest(true, true), false));
                looks++;
                boolean good = false;
                for (ParkSpot s : r.row) {
                    double at = road + s.forward * Math.cos(angle) - s.side * Math.sin(angle);
                    for (double l : LINES) assertTrue("line inside at " + road + " shade " + shade + " angle " + angle + ": " + (at - s.length / 2) + ".." + (at + s.length / 2), Math.abs(l - at) > s.length / 2 - 0.5);
                    int i = space(road, s, angle);
                    good |= i >= 0 && i < 9;
                }
                if (good) seen++;
            }
            System.out.println("street: shade " + shade + " angle " + angle + ": " + seen + " of " + looks);
            assertTrue("shade " + shade + " angle " + angle + ": " + seen + " of " + looks, seen > looks * 0.7);
        }
    }
    private static int space(double road, ParkSpot s, double angle) {
        double at = road + s.forward * Math.cos(angle) - s.side * Math.sin(angle);
        for (int i = 0; i + 1 < LINES.length; i++) if (Math.abs(at - (LINES[i] + LINES[i + 1]) / 2) < 0.35) return i;
        // Before the first and behind the last line there is ground nobody painted.
        return at < LINES[0] ? 90 : at > LINES[4] ? 99 : -1;
    }

    @Test public void theFrameNeverLiesAcrossALine() {
        for (double tee : new double[]{0.7, 2}) for (boolean along : new boolean[]{true, false}) for (double angle : new double[]{0, 0.07, -0.07}) {
            int seen = 0;
            for (double road = 3; road < 22; road += 0.4) {
                LineFinder.Result r = LineFinder.look(ground(road, angle, 1.6, tee, along, (long) (road * 10)), new LineFinder.Request(ParkSpot.suggest(true, true), false));
                assertNotNull(r);
                for (ParkSpot s : r.row) {
                    double at = road + s.forward * Math.cos(angle) - s.side * Math.sin(angle);
                    for (double l : LINES) assertTrue("line inside at " + road + ": " + (at - s.length / 2) + ".." + (at + s.length / 2), Math.abs(l - at) > s.length / 2 - 0.5);
                    int i = space(road, s, angle); if (i >= 0 && i < 9) seen++;
                }
            }
            assertTrue("found " + seen + " with T " + tee + " side line " + along + " angle " + angle, seen > 45);
        }
    }

    /** Drives past at walking pace, looking three times a second; each picture is worked out 0.2 s later. */
    private static List<Integer> drive(double[][] plan, List<Double> lengths) {
        ParkAssist a = new ParkAssist(new SteeringModel().maxCurvaturePerMm() * 1000);
        a.begin(true, true);
        double road = 3;
        List<Integer> chosen = new ArrayList<>();
        double[] pose = null; LineFinder.Result seen = null;
        int i = 0;
        for (double[] part : plan) for (double t = 0; t < part[1]; t += 0.05, i++) {
            boolean before = a.following() || a.caught();
            a.update(part[0], 0, -1, -1, 0.05); road += part[0] / 3.6 * 0.05;
            if (before && !a.following() && !a.caught()) {
                LineFinder.Result r = LineFinder.look(ground(road, 0, 1.6, 2, true, i), new LineFinder.Request(a.spot(), false));
                a.place(a.pick(r.row, r.taken));
                chosen.add(-space(road, a.spot(), 0));
            }
            if (i % 7 == 0 && (a.following() || a.caught())) { pose = a.whereabouts(); seen = LineFinder.look(ground(road, 0, 1.6, 2, true, i), new LineFinder.Request(a.home(), false)); }
            if (i % 7 == 4 && pose != null) { ParkSpot[] row = seen.row.clone(); for (int k = 0; k < row.length; k++) row[k] = a.since(pose, row[k]); a.offer(row, seen.taken); pose = null; }
            if (a.caught()) {
                int s = space(road, a.spot(), 0);
                lengths.add(a.spot().length);
                assertTrue("between two spaces at " + road, s >= 0);
                if (chosen.isEmpty() || Math.abs(chosen.get(chosen.size() - 1)) != s) chosen.add(s);
            }
        }
        return chosen;
    }
    @Test public void theFrameGoesOnToTheNextSpace() {
        List<Double> lengths = new ArrayList<>();
        List<Integer> chosen = drive(new double[][]{{5, 12}}, lengths);
        assertTrue(chosen.toString(), chosen.contains(1) && chosen.contains(2));
        for (double l : lengths) assertEquals("one space only", 6, l, 0.35);
    }
    /** Stopped beside the first space, then driven on: the next one is meant, and sooner than otherwise. */
    @Test public void drivingOnAfterAStopMeansTheNextOne() {
        List<Double> lengths = new ArrayList<>();
        List<Integer> chosen = drive(new double[][]{{5, 3.2}, {0, 1}, {4, 2.6}, {0, 1}}, lengths);
        assertEquals(chosen.toString(), 1, Math.abs(chosen.get(chosen.size() - 1)));
    }
    @Test public void aParkedCarIsNoFreeSpace() {
        occupied = 1;
        try {
            List<Integer> chosen = drive(new double[][]{{5, 12}}, new ArrayList<>());
            assertTrue(chosen.toString(), !chosen.contains(1) && chosen.contains(2));
            // Shade or a puddle can look like a car: whoever stops right beside it gets it all the same.
            chosen = drive(new double[][]{{5, 7.4}, {0, 1}}, new ArrayList<>());
            assertEquals(chosen.toString(), -1, (int) chosen.get(chosen.size() - 1));
        } finally { occupied = -1; }
    }
    /** Stopped between a free space and an occupied one: never the occupied one, even if it is a little closer. */
    @Test public void betweenTwoTheFreeOneIsMeant() {
        ParkAssist a = new ParkAssist(new SteeringModel().maxCurvaturePerMm() * 1000);
        a.begin(true, true);
        ParkSpot h = a.home();
        ParkSpot[] row = {h.movedTo(-6.5, h.side), h.movedTo(-0.6, h.side), h.movedTo(5.3, h.side)};
        assertEquals(-0.6, a.pick(row, new boolean[]{true, false, false}).forward, 1e-9);
        assertEquals(-6.5, a.pick(row, new boolean[3]).forward, 1e-9);
        assertEquals("right beside it", -4.3, a.pick(new ParkSpot[]{h.movedTo(-4.3, h.side), h.movedTo(1.6, h.side)}, new boolean[]{true, false}).forward, 1e-9);
    }
}
