package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;
import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkSpot;
import java.util.HashMap;
import org.junit.Test;

public class ParkPanelTest {
    private static MosaicController controller() {
        HashMap<String, String> saved = new HashMap<>();
        return new MosaicController(new MosaicController.Store() {
            @Override public String get(String key) { return saved.get(key); }
            @Override public void put(String key, String value) { saved.put(key, value); }
        });
    }

    @Test public void theFrameFollowsTheFingerAndStaysWhereItWasPut() {
        MosaicController c = controller();
        MosaicChrome chrome = new MosaicChrome();
        chrome.size(1780, 640);
        c.togglePark();
        ParkSpot before = c.state.park.spot();
        ParkSpot moved = chrome.parkDrag(c.state, ParkPanel.Grip.WHOLE, 0, 100);
        assertEquals(before.forward - 100 * ParkPanel.SPAN_MM / 640000, moved.forward, 1e-4);
        ParkSpot longer = chrome.parkDrag(c.state, ParkPanel.Grip.REAR, 0, 40);
        assertEquals(before.forward + before.length / 2, longer.forward + longer.length / 2, 1e-6);
        assertTrue(longer.length > before.length);
    }

    @Test public void lastIndicatorChoosesTheSideAndSpeedStopsTheHelp() {
        MosaicController c = controller();
        c.vehicle(4, false, 0, true, false);
        c.vehicle(4, false, 0, false, false);
        c.togglePark();
        assertFalse(c.state.park.spot().right);
        c.parkSide();
        assertTrue(c.state.park.spot().right);
        c.state.park.place(new ParkSpot(true, true, -4.2, 2.6, 7));
        c.parkGo();
        assertTrue(c.state.park.guiding());
        c.drive(30, 0, 0.1);
        assertEquals(ParkAssist.Phase.LOST, c.state.park.phase());
        c.opened();
        assertNull(c.state.park);
    }

    @Test public void theIndicatorOpensTheWayOutOnceAfterStandingInP() {
        MosaicController c = controller();
        c.vehicle(4, false, 0, true, false);
        c.state.frontCm = 60;
        c.vehicle(4, false, 0, true, false);
        assertNull("waiting at a red light", c.state.park);
        c.vehicle(1, false, 0, false, false);
        c.vehicle(1, false, 0, true, false);
        assertNotNull(c.state.park);
        assertTrue(c.state.park.spot().leaving);
        assertTrue("indicating left: kerb on the right", c.state.park.spot().right);
        assertEquals(4.287 + 0.6 + 0.7, c.state.park.spot().length, 0.01);
        c.state.rearCm = 90;
        c.drive(0, 0, 0.1);
        assertEquals(4.287 + 0.6 + 0.9, c.state.park.spot().length, 0.01);
        c.togglePark();
        c.vehicle(4, false, 0, true, false);
        assertNull("closed by the driver: not again", c.state.park);
    }

    @Test public void withoutNeighboursTheIndicatorOnlyShowsTheSideView() {
        MosaicController c = controller();
        c.vehicle(1, false, 0, false, false);
        c.vehicle(4, false, 0, false, true);
        assertNull(c.state.park);
        assertEquals(MosaicScene.TURN_RIGHT, c.state.scene);
    }

    @Test public void theRearCameraStaysOnScreenAndCannotBeHidden() {
        MosaicController c = controller();
        MosaicChrome chrome = new MosaicChrome();
        chrome.size(1780, 640);
        c.togglePark();
        c.vehicle(2, true, 0, false, false);
        int[][] cells = chrome.cells(c.state);
        assertEquals(TileKind.REAR, c.state.kind(1));
        assertTrue(cells[1][2] * cells[1][3] >= 0.29 * 1684 * 640);
        assertFalse(c.zoom(0));
    }

    @Test public void shapesNeverLeaveTheirCell() {
        int[] cell = {100, 0, 700, 640};
        float[] out = ParkPanel.clip(cell, new float[]{600, 200, 1200, 200, 1200, 900, 600, 900});
        for (int i = 0; i < out.length; i += 2) {
            assertTrue(out[i] >= 100 && out[i] <= 800);
            assertTrue(out[i + 1] >= 0 && out[i + 1] <= 640);
        }
        assertNull(ParkPanel.clip(cell, new float[]{900, 0, 1000, 0, 1000, 50, 900, 50}));
    }
}
