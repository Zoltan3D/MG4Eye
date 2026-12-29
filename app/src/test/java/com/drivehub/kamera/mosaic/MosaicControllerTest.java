package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;
import java.util.HashMap;
import org.junit.Test;

public class MosaicControllerTest {
    private final HashMap<String, String> saved = new HashMap<>();
    private MosaicController controller() {
        return new MosaicController(new MosaicController.Store() {
            @Override public String get(String key) { return saved.get(key); }
            @Override public void put(String key, String value) { saved.put(key, value); }
        });
    }

    @Test public void reverseOpensAndClosesByItself() {
        MosaicController c = controller();
        assertTrue(c.vehicle(2, true, 0, false, false));
        assertEquals(MosaicScene.REVERSE, c.state.scene);
        assertFalse(c.vehicle(2, true, 3, false, false));
        assertTrue(c.vehicle(4, false, 3, false, false));
        assertEquals(MosaicScene.MANUAL, c.state.scene);
    }

    @Test public void reverseBeatsTheIndicator() {
        MosaicController c = controller();
        c.vehicle(4, false, 10, true, false);
        assertEquals(MosaicScene.TURN_LEFT, c.state.scene);
        c.vehicle(2, true, 2, true, false);
        assertEquals(MosaicScene.REVERSE, c.state.scene);
    }

    @Test public void hazardLightsAreNotAnIndicator() { assertEquals(MosaicScene.MANUAL, MosaicScene.select(false, true, true, false)); }

    @Test public void arrangingNeedsAParkedCarAndStopsAtOnceInReverse() {
        MosaicController c = controller();
        c.vehicle(4, false, 0, false, false);
        assertFalse(c.startEditing());
        c.vehicle(1, false, 0, false, false);
        assertTrue(c.startEditing());
        c.state.choosing = 0;
        c.vehicle(2, true, 0, false, false);
        assertFalse(c.state.editing);
        assertEquals(-1, c.state.choosing);
        assertEquals(MosaicScene.REVERSE, c.state.scene);
    }

    @Test public void unknownVehicleDataNeverAllowsArranging() {
        MosaicController c = controller();
        c.vehicle(0, false, Float.NaN, false, false);
        assertFalse(c.state.canEdit);
        c.vehicle(3, false, Float.NaN, false, false);
        assertFalse(c.state.canEdit);
        c.vehicle(3, false, 0, false, false);
        assertTrue(c.state.canEdit);
    }

    @Test public void eachSituationRemembersItsOwnLayout() {
        MosaicController c = controller();
        c.vehicle(1, false, 0, false, false);
        c.startEditing();
        c.editScene(MosaicScene.REVERSE);
        c.template(MosaicTemplate.TRIO);
        c.leaveEditing();
        c.vehicle(1, false, 0, false, false);
        assertEquals(MosaicTemplate.DUO, c.state.layout.template);
        MosaicController again = controller();
        again.vehicle(2, true, 0, false, false);
        assertEquals(MosaicTemplate.TRIO, again.state.layout.template);
    }

    @Test public void onlyTheRearCameraFillsTheScreenInReverse() {
        MosaicController c = controller();
        c.vehicle(2, true, 0, false, false);
        assertFalse(c.zoom(c.state.layout.find(TileKind.TOP)));
        assertTrue(c.zoom(c.state.layout.find(TileKind.REAR)));
    }

    @Test public void reverseKeepsTheParkingHelpAndHidesTheRest() {
        MosaicController c = controller();
        MosaicChrome chrome = new MosaicChrome();
        chrome.size(1780, 640);
        c.vehicle(2, true, 0, false, false);
        boolean parking = false;
        for (int y = 0; y < 640; y += 4) {
            MosaicChrome.Action a = chrome.hit(c.state, 40, y).action;
            assertTrue(a.name(), a == MosaicChrome.Action.NONE || a == MosaicChrome.Action.CLOSE || a == MosaicChrome.Action.SAVE_EVENT || a == MosaicChrome.Action.KERB || a == MosaicChrome.Action.PARK);
            parking |= a == MosaicChrome.Action.PARK;
        }
        assertTrue(parking);
    }

    @Test public void floatingButtonStopAndReverseIsAllItTakes() {
        MosaicController c = controller();
        c.vehicle(4, false, 6, false, true);
        c.openPark(false);
        for (int i = 0; i < 40; i++) { c.vehicle(4, false, 6, false, true); c.drive(6, 0, 0.05); }
        assertTrue(c.state.park.following());
        for (int i = 0; i < 20; i++) { c.vehicle(4, false, 0, false, false); c.drive(0, 0, 0.05); }
        assertFalse(c.state.park.following());
        c.vehicle(2, true, 0, false, false);
        for (int i = 0; i < 40; i++) c.drive(0, 0, 0.05);
        assertTrue("reverse starts the help", c.state.park.guiding());
    }
    @Test public void floatingButtonInPShowsTheWayOut() {
        MosaicController c = controller();
        c.vehicle(1, false, 0, false, false);
        c.openPark(true);
        assertTrue(c.state.park.spot().leaving);
        c.vehicle(2, true, 0, false, false);
        assertFalse("getting out is started by hand", c.state.park.guiding());
    }
}
