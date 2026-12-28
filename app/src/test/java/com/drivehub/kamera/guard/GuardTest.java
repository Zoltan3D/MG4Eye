package com.drivehub.kamera.guard;

import static org.junit.Assert.*;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

public class GuardTest {
    @Test public void worstComesFirstAndTextSurvives() {
        AbsenceReport r = new AbsenceReport(1000);
        r.add(new AbsenceReport.Event(2000, 3, 1, 40, 2, false, "a.jpg"));
        r.add(new AbsenceReport.Event(3000, 40, 3, 60, 3, false, ""));
        r.add(new AbsenceReport.Event(4000, 2, -1, 0, 3, true, "c.jpg"));
        r.add(new AbsenceReport.Event(5000, 9, 2, 10, 1, false, "d.jpg"));
        AbsenceReport back = AbsenceReport.parse(r.format() + "garbage;x\n");
        assertEquals(4, back.size());
        AbsenceReport.Event[] e = back.ranked();
        assertTrue(e[0].shock);
        assertEquals(2, e[1].level());
        assertEquals("a.jpg", e[3].photo);
        assertEquals(1, back.count(AbsenceReport.PASSED));
        assertNull(AbsenceReport.parse("hello"));
        assertNull(AbsenceReport.parse(null));
    }

    @Test public void aKnockIsFeltButNotTheWind() {
        ApproachWatch.Knock k = new ApproachWatch.Knock(0.6);
        Random random = new Random(1);
        int hits = 0;
        for (int i = 0; i < 2000; i++) {
            double push = i == 1500 ? 1.4 : 0;
            if (k.feel(0.2 + random.nextGaussian() * 0.04 + push, 9.7 + random.nextGaussian() * 0.04, 1.1, i * 20L)) { hits++; assertEquals(1500, i); }
        }
        assertEquals(1, hits);
    }

    /** Cameras looking straight down from the car's edges are enough to test the logic. */
    private static FisheyeCamera[] cameras(CarFrame car) {
        double[][] at = {{-car.width / 2, 0}, {car.width / 2, 0}, {0, -car.length / 2}, {0, car.length / 2}};
        FisheyeCamera[] out = new FisheyeCamera[4];
        for (int i = 0; i < 4; i++) {
            double[] R = {1, 0, 0, 0, 1, 0, 0, 0, 1};
            out[i] = new FisheyeCamera(720, 480, 190, 190, 360, 240, new double[]{0, 0, 0, 0}, R, new double[]{-at[i][0], -at[i][1], 900});
        }
        return out;
    }

    @Test public void somebodyWalkingUpIsOneEventAndLightChangesAreNone() {
        CarFrame car = new CarFrame(0, 0, 4287, 1836);
        List<AbsenceReport.Event> events = new ArrayList<>();
        int[] photos = {0};
        ApproachWatch w = new ApproachWatch(cameras(car), car, new ApproachWatch.Listener() {
            @Override public void photo(int camera, String name) { photos[0]++; assertEquals(1, camera); }
            @Override public void finished(AbsenceReport.Event e) { events.add(e); }
        });
        Random random = new Random(2);
        ByteBuffer b = ByteBuffer.allocate(720 * 480 * 2);
        FisheyeCamera right = cameras(car)[1];
        double[] p = new double[3];
        for (int t = 0; t < 400; t++) {
            // Clouds: the whole picture gets brighter and darker.
            int light = 90 + (int) (25 * Math.sin(t / 30.0));
            for (int k = 0; k < 4; k++) {
                for (int i = 1; i < b.capacity(); i += 2) b.put(i, (byte) (light + (i * 7919 % 23) + random.nextInt(5)));
                if (k == 1 && t >= 200 && t < 240) {
                    // Legs at 35 cm from the right side, hiding everything further out.
                    right.projectWorld(car.width / 2 + 350, 0, 0, p);
                    for (int v = (int) p[1] - 25; v < p[1] + 25; v++) for (int u = (int) p[0]; u < 720; u++) b.put((v * 720 + u) * 2 + 1, (byte) 30);
                }
                w.sample(k, b);
            }
            w.step(t * 250L, 1_000_000 + t * 250L);
        }
        w.close();
        assertEquals(1, events.size());
        AbsenceReport.Event e = events.get(0);
        assertEquals(2, e.side);
        assertTrue("near " + e.nearCm, e.nearCm >= 25 && e.nearCm <= 50);
        assertTrue("seconds " + e.seconds, e.seconds >= 8 && e.seconds <= 12);
        assertTrue(photos[0] >= 1);
    }

    @Test public void mudOnOneLensIsNoticed() {
        LensCheck c = new LensCheck();
        Random random = new Random(3);
        ByteBuffer b = ByteBuffer.allocate(720 * 480 * 2);
        for (int t = 0; t < 130; t++) for (int k = 0; k < 4; k++) {
            for (int i = 1; i < b.capacity(); i += 2) {
                int x = i / 2 % 720;
                b.put(i, (byte) (k == 3 && x > 200 && x < 560 ? 90 : 60 + random.nextInt(90)));
            }
            c.sample(k, b);
        }
        assertEquals(3, c.dirty());
        assertTrue(c.covered(0) < 0.05);
    }
}
