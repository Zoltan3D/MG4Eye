package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;
import org.junit.Test;

public class MosaicLayoutTest {
    @Test public void everyDefaultRoundTripsAndIsSafe() {
        for (MosaicScene scene : MosaicScene.values()) {
            MosaicLayout layout = MosaicLayout.defaultFor(scene);
            assertEquals(layout.format(), layout.safeFor(scene).format());
            assertEquals(layout.format(), MosaicLayout.parse(layout.format(), scene).format());
        }
    }

    @Test public void damagedTextFallsBackToTheDefault() {
        for (String text : new String[]{null, "", "duo", "duo top", "duo top nonsense", "unknown top rear", "duo top rear front"})
            assertEquals(MosaicLayout.defaultFor(MosaicScene.REVERSE).format(), MosaicLayout.parse(text, MosaicScene.REVERSE).format());
    }

    /** The rule that matters most: whatever is chosen, reversing always shows a large rear camera. */
    @Test public void reverseAlwaysKeepsALargeRearCamera() {
        for (MosaicScene scene : new MosaicScene[]{MosaicScene.REVERSE, MosaicScene.KERB})
            for (MosaicTemplate template : MosaicTemplate.values())
                for (int cell = 0; cell < template.size(); cell++)
                    for (TileKind kind : TileKind.values()) {
                        MosaicLayout wanted = MosaicLayout.defaultFor(scene).withTemplate(template).with(cell, kind), safe = wanted.safeFor(scene);
                        int rear = safe.find(TileKind.REAR);
                        assertTrue(wanted.format(), rear >= 0);
                        assertTrue(wanted.format(), safe.template.area(rear) >= MosaicLayout.REAR_MIN_AREA);
                    }
    }

    @Test public void choosingAVisibleViewSwapsInsteadOfDuplicating() {
        MosaicLayout layout = MosaicLayout.parse("trio top front orbit", MosaicScene.MANUAL).with(0, TileKind.ORBIT);
        assertEquals("trio orbit front top", layout.format());
    }

    @Test public void changingTemplateNeverShowsAViewTwice() {
        for (MosaicTemplate from : MosaicTemplate.values()) for (MosaicTemplate to : MosaicTemplate.values()) {
            MosaicLayout layout = MosaicLayout.defaultFor(MosaicScene.KERB).withTemplate(from).withTemplate(to);
            for (int i = 0; i < layout.size(); i++) assertEquals(i, layout.find(layout.tile(i)));
        }
    }

    @Test public void cellsNeverOverlapNorLeaveTheScreen() {
        for (MosaicTemplate t : MosaicTemplate.values()) for (int a = 0; a < t.size(); a++) {
            int[] r = t.rect(a, 96, 0, 1684, 640, 8);
            assertTrue(r[0] >= 96 && r[1] >= 0 && r[0] + r[2] <= 1780 && r[1] + r[3] <= 640 && r[2] > 200 && r[3] > 200);
            for (int b = 0; b < a; b++) {
                int[] q = t.rect(b, 96, 0, 1684, 640, 8);
                assertTrue(t + " " + a + "/" + b, r[0] >= q[0] + q[2] + 8 || q[0] >= r[0] + r[2] + 8 || r[1] >= q[1] + q[3] + 8 || q[1] >= r[1] + r[3] + 8);
            }
        }
    }
}
