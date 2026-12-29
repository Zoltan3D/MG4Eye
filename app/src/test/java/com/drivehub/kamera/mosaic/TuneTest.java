package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class TuneTest {
    private final Map<String, String> saved = new HashMap<>();
    private final MosaicController.Store store = new MosaicController.Store() {
        @Override public String get(String key) { return saved.get(key); }
        @Override public void put(String key, String value) { saved.put(key, value); }
    };

    @Test public void everyValueStaysInRangeAndSurvivesARestart() {
        Tune t = new Tune(store);
        for (Opt o : Opt.values()) {
            assertTrue(o.name(), o.normal >= o.min && o.normal <= o.max && o.fit(o.normal) == o.normal);
            if (o.kind == Opt.Kind.CHOICE) { assertEquals(o.name(), o.max + 1, o.choices(true).length); assertEquals(o.name(), o.max + 1, o.choices(false).length); }
            t.set(o, 9999);
            assertEquals(o.fit(o.max), t.get(o));
            assertFalse(o.text(o.max, true).isEmpty());
        }
        Tune again = new Tune(store);
        for (Opt o : Opt.values()) assertEquals(t.get(o), again.get(o));
        saved.put(Tune.key(Opt.LENGTH), "broken");
        assertEquals(Opt.LENGTH.normal, new Tune(store).get(Opt.LENGTH));
    }
    @Test public void undoGoesBackStepByStepAndAPageCanBeReset() {
        Tune t = new Tune(store);
        t.mark(); t.set(Opt.LENGTH, 45); t.set(Opt.LENGTH, 50);
        t.mark(); t.set(Opt.STYLE, 0);
        assertTrue(t.undo()); assertEquals(Opt.STYLE.normal, t.get(Opt.STYLE)); assertEquals(50, t.get(Opt.LENGTH));
        assertTrue(t.undo()); assertEquals(30, t.get(Opt.LENGTH));
        assertFalse(t.undo());
        t.set(Opt.LENGTH, 50); t.set(Opt.NAMES, 0); t.reset(Opt.Page.PATHS);
        assertEquals(30, t.get(Opt.LENGTH)); assertEquals(0, t.get(Opt.NAMES));
    }
    @Test public void profilesAreRecognised() {
        Tune t = new Tune(store);
        assertEquals(1, t.profile());
        for (int i = 0; i < 3; i++) { t.profile(i); assertEquals(i, t.profile()); }
        t.set(Opt.LENGTH, 45);
        assertEquals(-1, t.profile());
    }
    @Test public void zoomTakesAViewOnlyWhenItIsNeeded() {
        saved.put("mosaicLayout_reverse", "duo rear orbit");
        MosaicController c = new MosaicController(store);
        int[] none = {0, 0, 0, 0}, right = {0, 0, 0, 2};
        c.vehicle(2, true, 1, false, false);
        c.state.rearCm = 140;
        assertFalse(c.nearest(none, none, 1, 0.1f));
        assertEquals(TileKind.ORBIT, c.state.kind(1));
        c.state.rearCm = 60;
        assertTrue(c.nearest(right, none, 1, 1));
        assertEquals(TileKind.TOP, c.state.kind(1)); assertEquals(TileKind.REAR, c.state.kind(0));
        assertTrue(c.state.zoomSide > 0.5f);
        // Neither one missing reading nor 10 cm more make it jump.
        c.state.rearCm = -1; assertFalse(c.nearest(none, none, 1, 0.1f));
        c.state.rearCm = 90; assertFalse(c.nearest(right, none, 1, 0.1f));
        assertEquals(TileKind.TOP, c.state.kind(1));
        c.state.rearCm = 140; c.nearest(none, none, 1, 0.5f); assertTrue(c.nearest(none, none, 1, 0.5f));
        assertEquals(TileKind.ORBIT, c.state.kind(1));
        c.tune.set(Opt.ZOOM_REAR, 10); c.state.rearCm = 20;
        assertFalse(c.nearest(right, none, 1, 1));
    }
    @Test public void reversingLeavesTheSettings() {
        MosaicController c = new MosaicController(store);
        c.openTune(Opt.Page.PICTURE);
        assertEquals(MosaicState.Screen.TUNE, c.state.screen);
        c.vehicle(2, true, 1, false, false);
        assertEquals(MosaicState.Screen.CAMERAS, c.state.screen);
    }
    @Test public void kerbViewClosesWhenDriving() {
        MosaicController c = new MosaicController(store);
        c.vehicle(4, false, 3, false, false);
        c.toggleKerb();
        assertEquals(MosaicScene.KERB, c.state.scene);
        c.vehicle(4, false, 14, false, false);
        assertEquals(MosaicScene.KERB, c.state.scene);
        c.vehicle(4, false, 16, false, false);
        assertNotEquals(MosaicScene.KERB, c.state.scene);
    }
    @Test public void arrangingCanBeUndoneAndResetAsksFirst() {
        MosaicController c = new MosaicController(store);
        c.vehicle(1, false, 0, false, false);
        c.startEditing(); c.editScene(MosaicScene.TURN_RIGHT);
        String before = c.state.layout.format();
        c.template(MosaicTemplate.FOCUS);
        String changed = c.state.layout.format();
        assertNotEquals(before, changed);
        c.editScene(MosaicScene.MANUAL);
        c.tap(new MosaicChrome.Hit(MosaicChrome.Action.UNDO, -1), true);
        assertEquals(MosaicScene.TURN_RIGHT, c.state.scene); assertEquals(before, c.state.layout.format());
        c.template(MosaicTemplate.FOCUS);
        MosaicChrome.Hit reset = new MosaicChrome.Hit(MosaicChrome.Action.RESET, -1);
        c.tap(reset, true); assertEquals(changed, c.state.layout.format());
        c.idle(5); c.tap(reset, true); assertEquals(changed, c.state.layout.format());
        c.tap(reset, true); assertNotEquals(changed, c.state.layout.format());
        c.leaveEditing(); c.startEditing();
        assertEquals(MosaicScene.TURN_RIGHT, c.state.scene);
    }
    @Test public void everyPageFitsAndEveryControlAnswers() {
        MosaicController c = new MosaicController(store);
        MosaicChrome chrome = new MosaicChrome();
        chrome.size(1780, 640);
        for (Opt.Page page : Opt.Page.values()) {
            if (page == Opt.Page.OTHER) continue;
            c.openTune(page);
            java.util.Set<Integer> found = new java.util.HashSet<>();
            boolean back = false, undo = false;
            for (int y = 2; y < 640; y += 6) for (int x = 2; x < 1780; x += 9) {
                MosaicChrome.Hit h = chrome.hit(c.state, x, y);
                if (h.action == MosaicChrome.Action.TUNE_SET) { found.add(h.index); Opt o = Opt.values()[h.index]; assertEquals(o.fit(h.value), h.value); assertEquals(page, o.page); }
                back |= h.action == MosaicChrome.Action.BACK; undo |= h.action == MosaicChrome.Action.TUNE_UNDO;
            }
            assertEquals(page.name(), page.options().length, found.size());
            assertTrue(back && undo);
        }
    }
}
