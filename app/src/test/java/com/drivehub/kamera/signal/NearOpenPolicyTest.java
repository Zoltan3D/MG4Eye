package com.drivehub.kamera.signal;

import static org.junit.Assert.*;
import org.junit.Test;

public class NearOpenPolicyTest {
    @Test public void opensOnceAndOnlyAfterItWasClear() {
        NearOpenPolicy p = new NearOpenPolicy();
        assertFalse(p.onSample(80, 60, 3, true, false));
        assertFalse(p.onSample(80, -1, 3, true, false));
        assertFalse(p.onSample(80, 100, 3, true, false));
        assertFalse("standing in a queue", p.onSample(80, 70, 0, true, false));
        assertTrue(p.onSample(80, 70, 3, true, false));
        assertFalse(p.onSample(80, 50, 3, true, true));
        assertFalse("closed by hand", p.onSample(80, 50, 3, true, false));
        p.onSample(80, 150, 3, true, false);
        assertFalse(p.onSample(80, 60, 25, true, false));
        assertFalse(p.onSample(0, 60, 3, true, false));
        assertFalse(p.onSample(80, 60, Float.NaN, true, false));
    }
}
