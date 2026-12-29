package com.drivehub.kamera.fun;

import static org.junit.Assert.*;
import com.drivehub.kamera.log.DriveLog;
import org.junit.Test;

public class DriveTraceTest {
    private static DriveLog.Sample at(long t, float kmh, int gear) { return new DriveLog.Sample(t, kmh, 90, gear, false, false, Double.NaN, Double.NaN); }
    @Test public void thereAndBack() {
        DriveTrace t = DriveTrace.parse(DriveTrace.format(new DriveLog.Sample[]{at(1000, 10, 4), at(2000, 20, 4), at(3000, Float.NaN, 1), at(4000, 5, 2)}) + "broken line\n1 2 3 x\n");
        assertEquals(4, t.size());
        assertEquals(15, t.at(1500)[0], 0.01); assertEquals(90, t.at(1500)[1], 0.01);
        assertEquals("backwards is negative", -5, t.at(4000)[0], 0.01);
        assertNull(t.at(9000)); assertNull(DriveTrace.parse("").at(5));
    }
    @Test public void tyresLeaveMarksOnlyInBends() {
        TireTrail t = new TireTrail();
        for (int i = 0; i < 100; i++) t.move(20, 0, 0.05);
        for (int i = 0; i < t.size(); i++) assertEquals(0, t.black(i), 0);
        for (int i = 0; i < 60; i++) t.move(20, 0.15, 0.05);
        assertTrue(t.black(t.size() - 1) > 0.5);
        double[] p = new double[2]; t.point(t.size() - 1, 0, p); assertEquals(0, p[0], 0.5);
    }
}
