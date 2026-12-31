package com.drivehub.kamera.parking;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class CrossTrafficTest {
    private final Map<String, String> car = new HashMap<>();
    private final CrossTraffic cross = new CrossTraffic(car::get, text -> { });

    @Test public void aShortPulseStaysOnScreenAMoment() {
        car.put(CrossTraffic.NAMES[0], "0"); car.put(CrossTraffic.NAMES[1], "0");
        assertEquals(0, cross.look(0, true));
        car.put(CrossTraffic.NAMES[1], "1");
        assertEquals(CrossTraffic.RIGHT, cross.look(100, true));
        car.put(CrossTraffic.NAMES[1], "0");
        assertEquals(CrossTraffic.RIGHT, cross.look(600, true));
        assertEquals(0, cross.look(1100, true));
        car.put(CrossTraffic.NAMES[0], "2");
        assertEquals(CrossTraffic.LEFT, cross.look(1200, true));
        assertEquals("only in reverse", 0, cross.look(1300, false));
    }
    @Test public void aCarWithoutTheSignalNeverWarns() {
        assertEquals(0, cross.look(0, true));
        car.put(CrossTraffic.NAMES[0], "1"); car.put(CrossTraffic.NAMES[1], "on");
        for (int t = 0; t < 5000; t += 100) assertEquals("stuck, not a warning", 0, cross.look(t, true));
    }
}
