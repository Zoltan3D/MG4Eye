package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.guard.AbsenceReport;
import com.drivehub.kamera.park.GroundPatch;
import com.drivehub.kamera.park.LineFinder;
import com.drivehub.kamera.park.Maneuver;
import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkSpot;
import com.drivehub.kamera.steering.SteeringModel;

/** Every decision of the screen without Android: situations, arranging, safety. UI thread only. */
public final class MosaicController {
    /** Small text store; the car uses the app preferences. */
    public interface Store { String get(String key); void put(String key, String value); }

    public static final String KEY_LAYOUT = "mosaicLayout_", KEY_PANELS = "mosaicTightParking", KEY_PARKED = "mosaicParkedKerb", KEY_GLASS = "mosaicGlass", KEY_WAY = "mosaicWay_";
    private static final int UNKNOWN = 0, P = 1, R = 2, N = 3;
    public final MosaicState state = new MosaicState();
    private final Store store;
    private boolean kerb, left, right;
    private int gear = UNKNOWN;
    /** Last indicator used: usually the side of the space. */
    /** In P since the last real drive, and the way out not offered yet. */
    private boolean stoodStill, offered;
    /** Side of the kerb when the help parked the car, or empty. */
    private String parkedKerb;
    private String outSensors = "";
    private boolean lastLeft, settled = true, stubborn;
    private final Maneuver way = new Maneuver(new SteeringModel().maxCurvaturePerMm() * 1000);
    private boolean wantGround;
    private int dirtyTold = -1;
    private GroundPatch here;
    private final ParkAssist park = new ParkAssist(new SteeringModel().maxCurvaturePerMm() * 1000);

    public MosaicController(Store store) {
        this.store = store;
        state.panels = "on".equals(store.get(KEY_PANELS));
        String see = store.get(KEY_GLASS);
        state.glass = "2".equals(see) ? 2 : "1".equals(see) ? 1 : 0;
        String kerbSide = store.get(KEY_PARKED);
        parkedKerb = kerbSide == null ? "" : kerbSide;
        load(MosaicScene.MANUAL);
    }

    /** @return true when the camera cells must be rebuilt */
    public boolean vehicle(int gear, boolean reversing, float kmh, boolean left, boolean right) {
        // Reversing always brings the cameras back, whatever was being watched.
        boolean interrupted = reversing && state.screen != MosaicState.Screen.CAMERAS;
        if (interrupted) { state.screen = MosaicState.Screen.CAMERAS; state.playing = false; }
        if (left != right) lastLeft = left;
        this.left = left; this.right = right; this.gear = gear;
        boolean changed = state.reversing != reversing;
        state.reversing = reversing;
        // N is reported now and then while parked, so a measured standstill is accepted too.
        boolean still = !(kmh > 0.5f);
        state.canEdit = !reversing && still && (gear == P || gear == N && kmh >= 0);
        if (state.editing && !state.canEdit) { leaveEditing(); changed = true; }
        if (reversing && changed) { state.zoomed = -1; }
        changed |= leaving(kmh, still);
        return refresh() | changed | interrupted;
    }

    public void opened() { kerb = false; state.park = null; state.way = null; state.screen = MosaicState.Screen.CAMERAS; state.playing = false; state.zoomed = -1; leaveEditing(); state.toast = ""; refresh(); }

    public boolean toggleKerb() { kerb = !kerb; state.zoomed = -1; return refresh(); }

    /** Says it once per drive: a dirty lens makes every picture useless. */
    public void dirty(int camera) {
        if (camera < 0 || dirtyTold == camera || state.screen != MosaicState.Screen.CAMERAS) return;
        dirtyTold = camera;
        String[] fr = {"gauche", "droite", "avant", "arrière"}, en = {"left", "right", "front", "rear"};
        state.toast = state.french ? "Caméra " + fr[camera] + " sale ou bouchée : un coup de chiffon" : "The " + en[camera] + " camera is dirty: please wipe it";
    }

    // ---- videos ----
    public void openVideos(int tab) { state.screen = MosaicState.Screen.VIDEOS; state.tab = tab; state.page = 0; state.unseen = false; state.zoomed = -1; leaveEditing(); }
    /** One step back; false when the cameras are already on screen. */
    public boolean back() {
        if (state.screen == MosaicState.Screen.CAMERAS) return false;
        state.playing = false;
        state.screen = state.screen == MosaicState.Screen.REPLAY ? MosaicState.Screen.VIDEOS : MosaicState.Screen.CAMERAS;
        return true;
    }
    public void page(int step) { state.page = Math.max(0, Math.min(VideosPanel.pages(state) - 1, state.page + step)); }
    /** Surveillance ended: straight to the pictures when something happened, one line otherwise. */
    public void returned(AbsenceReport report) {
        state.absence = report;
        state.watching = false;
        if (report == null) return;
        if (report.notable()) { openVideos(0); state.unseen = false; }
        else state.toast = VideosPanel.summary(state, report, state.french);
    }
    public void play(String title, double at, double length, float[] marks) {
        state.screen = MosaicState.Screen.REPLAY; state.playing = true; state.replayFlat = false; state.replayTitle = title;
        state.replayAt = at; state.replayLength = length; state.replayMarks = marks;
    }
    public void glass() { state.glass = (state.glass + 1) % 3; store.put(KEY_GLASS, String.valueOf(state.glass)); }

    // ---- parking help ----
    /** Parked at the kerb and the indicator points to the road: show the way out without a single tap. */
    private boolean leaving(float kmh, boolean still) {
        if (gear == P) { if (!stoodStill) offered = false; stoodStill = true; }
        if (kmh > 8) { stoodStill = false; if (!parkedKerb.isEmpty()) remember(""); }
        if (!stoodStill || !still || offered || state.park != null || state.editing || left == right) return false;
        // Indicating left means that the kerb is on the right.
        boolean kerbRight = left;
        boolean close = metres(state.frontCm) > 0 || metres(state.rearCm) > 0;
        if (!close && !parkedKerb.equals(kerbRight ? "right" : "left")) return false;
        offered = true;
        state.park = park; state.way = null;
        state.zoomed = -1; state.onLines = false; settled = true;
        park.begin(true, kerbRight);
        measureOut();
        return true;
    }
    /** The background service saw the car standing in P before this screen existed. */
    public void cameFromP() { stoodStill = true; offered = false; }
    private void measureOut() {
        outSensors = state.frontCm + "/" + state.rearCm;
        park.place(ParkSpot.around(park.spot().right, metres(state.frontCm), metres(state.rearCm)));
    }
    private void remember(String kerbSide) { parkedKerb = kerbSide; store.put(KEY_PARKED, kerbSide); }

    public void togglePark() {
        state.zoomed = -1;
        leaveEditing();
        if (state.park != null) { state.park = null; state.way = null; return; }
        state.way = null;
        state.park = park;
        state.onLines = false; settled = true;
        park.begin(true, !lastLeft);
    }
    /** @param signedKmh negative in reverse, NaN when unknown @param curvaturePerMm positive right, NaN when unknown */
    public void drive(double signedKmh, double curvaturePerMm, double seconds) {
        if (state.way != null) { way.update(signedKmh, curvaturePerMm * 1000, seconds); return; }
        if (state.park == null) return;
        // Sensors often wake up only when the car leaves P: follow them until the driver sets the ends by hand.
        if (park.phase() == ParkAssist.Phase.PLACE && park.spot().leaving && !outSensors.isEmpty() && !outSensors.equals(state.frontCm + "/" + state.rearCm)) measureOut();
        ParkAssist.Phase before = park.phase();
        park.update(signedKmh, curvaturePerMm * 1000, state.rearCm, state.frontCm, seconds);
        if (park.phase() != before && park.phase() == ParkAssist.Phase.DONE && park.spot().parallel) remember(park.spot().right ? "right" : "left");
    }
    /** Kerb, bay, getting out, and round again. */
    public void parkKind() {
        ParkSpot s = park.spot();
        state.onLines = false; settled = true;
        if (state.way != null) { way.cancel(); state.way = null; park.begin(true, s.right); }
        else if (s.leaving) { state.way = way; way.load(store.get(KEY_WAY + state.waySlot)); }
        else if (s.parallel) park.begin(false, s.right);
        else { park.begin(true, s.right); measureOut(); }
    }
    /** The finger moves the space; lines are looked for once it lets go. */
    public void parkMoved(ParkSpot spot) {
        // Moved again right after it jumped onto a line: the driver knows better.
        if (state.onLines) stubborn = true;
        outSensors = "";
        park.place(spot); state.onLines = false; settled = false;
    }
    /** Shows the same place again, over the old one. */
    public void wayAgain() { if (state.way != null && way.phase() == Maneuver.Phase.SAVED) { way.load(null); wantGround = true; } }
    /** Set when the present place has to be recognised; {@link Maneuver#locate} takes a moment, so the owner runs it aside. */
    public GroundPatch takeHere() { GroundPatch g = here; here = null; return g; }
    public Maneuver way() { return way; }
    /** What the line finder should look at now, or null. */
    public LineFinder.Request wantLines() {
        if (state.way != null) { boolean w = wantGround; wantGround = false; return w ? LineFinder.Request.ground() : null; }
        if (state.park == null || state.grip != ParkPanel.Grip.NONE || park.spot().leaving) return null;
        if (park.guiding()) return state.onLines ? new LineFinder.Request(park.spot(), true) : null;
        if (park.phase() != ParkAssist.Phase.PLACE || settled) return null;
        settled = true;
        if (stubborn) { stubborn = false; return null; }
        return new LineFinder.Request(park.spot(), false);
    }
    public void lines(LineFinder.Result found) {
        if (found.ground != null) { if (state.way != null) { if (way.phase() == Maneuver.Phase.LOOKING) here = found.ground; else way.learn(found.ground); } return; }
        if (state.park == null || found.spot == null || state.grip != ParkPanel.Grip.NONE) return;
        if (found.request.follow()) park.correct(found.request.guess(), found.spot, 0.35);
        else if (park.phase() == ParkAssist.Phase.PLACE && settled) { park.place(found.spot); state.onLines = true; }
    }
    private static double metres(int cm) { return cm > 0 && cm < 150 ? cm / 100.0 : -1; }
    public void parkSide() {
        if (state.way != null) { state.waySlot = (state.waySlot + 1) % 3; way.load(store.get(KEY_WAY + state.waySlot)); return; }
        park.place(park.spot().otherSide()); state.onLines = false;
    }
    /** The one big button: start, or point at the space again. */
    public void parkGo() {
        if (state.way != null) {
            switch (way.phase()) {
                case EMPTY: wantGround = true; break;
                case LEARNING: if (way.finish()) store.put(KEY_WAY + state.waySlot, way.format()); break;
                case SAVED: case FAR: way.look(); wantGround = true; break;
                default: way.cancel();
            }
            return;
        } if (park.phase() == ParkAssist.Phase.PLACE) park.confirm(); else park.cancel(); }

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
        if (state.editing || state.park != null || state.screen != MosaicState.Screen.CAMERAS) return false;
        if (state.zoomed >= 0) { state.zoomed = -1; return true; }
        if (state.layout.size() == 1 || state.reversing && state.layout.tile(cell) != TileKind.REAR) return false;
        state.zoomed = cell;
        return true;
    }
    public int gear() { return gear; }
}
