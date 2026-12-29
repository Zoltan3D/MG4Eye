package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;
import org.junit.Test;

public class AlignmentTest {
    @Test public void keepsWhatWasSet() {
        Alignment a = Alignment.NONE.moved(2, 0, 5).moved(2, 1, -3).moved(0, 2, 1);
        assertEquals("0,0,1;0,0,0;5,-3,0;0,0,0", a.format());
        assertEquals(a.format(), Alignment.parse(a.format()).format());
        assertTrue(Alignment.NONE.none()); assertEquals("", a.moved(2, 0, -5).moved(2, 1, 3).moved(0, 2, -1).format());
    }
    @Test public void damagedMeansUntouched() {
        for (String s : new String[]{null, "", "1,2,3", "x;y;z;w", "1,2;1,2,3;1,2,3;1,2,3", "1,2,99999;0,0,0;0,0,0;0,0,0"}) assertTrue(Alignment.parse(s).none());
        assertEquals(Alignment.MOST, Alignment.parse("999,0,0;0,0,0;0,0,0;0,0,0").get(0, 0));
    }
}
