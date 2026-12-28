package com.drivehub.kamera.mosaic;

/** Every decision of the screen without Android: situations, arranging, safety. UI thread only. */
public final class MosaicController {
    /** Small text store; the car uses the app preferences. */
    public interface Store { String get(String key); void put(String key, String value); }

    public static final String KEY_LAYOUT = "mosaicLayout_", KEY_PANELS = "mosaicTightParking";
    private static final int UNKNOWN = 0, P = 1, R = 2, N = 3;
    public final MosaicState state = new MosaicState();
    private final Store store;
    private boolean kerb, left, right;
    private int gear = UNKNOWN;

    public MosaicController(Store store) {
        this.store = store;
        state.panels = "on".equals(store.get(KEY_PANELS));
        load(MosaicScene.MANUAL);
    }

    /** @return true when the camera cells must be rebuilt */
    public boolean vehicle(int gear, boolean reversing, float kmh, boolean left, boolean right) {
        this.left = left; this.right = right; this.gear = gear;
        boolean changed = state.reversing != reversing;
        state.reversing = reversing;
        // N is reported now and then while parked, so a measured standstill is accepted too.
        boolean still = !(kmh > 0.5f);
        state.canEdit = !reversing && still && (gear == P || gear == N && kmh >= 0);
        if (state.editing && !state.canEdit) { leaveEditing(); changed = true; }
        if (reversing && changed) { state.zoomed = -1; }
        return refresh() | changed;
    }

    public void opened() { kerb = false; state.zoomed = -1; leaveEditing(); state.toast = ""; refresh(); }

    public boolean toggleKerb() { kerb = !kerb; state.zoomed = -1; return refresh(); }

    private boolean refresh() {
        if (state.editing) return false;
        MosaicScene next = MosaicScene.select(state.reversing, left, right, kerb);
        if (next == state.scene) return false;
        load(next);
        return true;
    }

    private void load(MosaicScene scene) {
        state.scene = scene; state.zoomed = -1;
        state.layout = MosaicLayout.parse(store.get(KEY_LAYOUT + scene.id), scene);
    }

    public boolean startEditing() {
        if (!state.canEdit) { state.toast = state.french ? "Mets-toi en P pour réorganiser" : "Select P to arrange the screen"; return false; }
        state.editing = true; state.zoomed = -1; state.choosing = -1; state.dragging = -1;
        return true;
    }

    /** While arranging, step through the driving situations so each one can be prepared in P. */
    public void editScene(MosaicScene scene) { if (state.editing) { state.choosing = -1; load(scene); } }

    public void leaveEditing() { state.editing = false; state.choosing = -1; state.dragging = -1; }

    public void choose(TileKind kind) { apply(state.layout.with(state.choosing, kind)); state.choosing = -1; }
    public void template(MosaicTemplate template) { apply(state.layout.withTemplate(template)); }
    public void swap(int a, int b) { if (a != b) apply(state.layout.swap(a, b)); }
    public void resetLayout() { apply(MosaicLayout.defaultFor(state.scene)); }
    public void togglePanels() { state.panels = !state.panels; store.put(KEY_PANELS, state.panels ? "on" : "off"); }

    private void apply(MosaicLayout wanted) {
        MosaicLayout safe = wanted.safeFor(state.scene);
        if (!safe.format().equals(wanted.format()))
            state.toast = state.french ? "La caméra arrière reste visible en marche arrière" : "The rear camera stays visible in reverse";
        state.layout = safe;
        store.put(KEY_LAYOUT + state.scene.id, safe.format());
    }

    /** Double tap: enlarge a view and back. In reverse only the rear camera may fill the screen. */
    public boolean zoom(int cell) {
        if (state.editing) return false;
        if (state.zoomed >= 0) { state.zoomed = -1; return true; }
        if (state.layout.size() == 1 || state.reversing && state.layout.tile(cell) != TileKind.REAR) return false;
        state.zoomed = cell;
        return true;
    }
    public int gear() { return gear; }
}
