package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;
import org.junit.Test;

public class KerbFrameTest {
    @Test public void bothWheelsAreShownWithTheGroundBesideThem() {
        for (int[] cell : new int[][]{{100, 0, 400, 640}, {100, 0, 1600, 640}}) for (boolean right : new boolean[]{true, false}) for (boolean front : new boolean[]{true, false}) {
            int[] part = KerbFrame.part(cell, front);
            assertTrue(part[0] >= cell[0] && part[0] + part[2] <= cell[0] + cell[2] && part[1] >= 0 && part[1] + part[3] <= 640);
            KerbFrame f = KerbFrame.of(right, front, part);
            float body = f.px(part, f.beside(0)), far = f.px(part, f.beside(600));
            assertTrue(right ? far > body : far < body);
            assertTrue(far >= part[0] && far <= part[0] + part[2]);
            double[] tyre = f.tyre(0);
            for (int i = 0; i < 4; i++) { float y = f.py(part, tyre[2 * i + 1]); assertTrue(y > part[1] && y < part[1] + part[3]); }
            // Turned right, the front of the wheel moves right.
            assertTrue(f.tyre(.4)[0] > tyre[0]);
        }
    }
}
