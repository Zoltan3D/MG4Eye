package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.guard.AbsenceReport;
import com.drivehub.kamera.park.GroundPatch;
import com.drivehub.kamera.park.LineFinder;
import com.drivehub.kamera.park.Maneuver;
import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkScore;
import com.drivehub.kamera.park.ParkSpot;
import com.drivehub.kamera.steering.SteeringModel;

/** Every decision of the screen without Android: situations, arranging, safety. UI thread only. */
public final class MosaicController {
    /** Small text store; the car uses the app preferences. */
    public interface Store { String get(String key); void put(String key, String value); }

    public static final String KEY_LAYOUT = "mosaicLayout_", KEY_PARKED = "mosaicParkedKerb", KEY_GLASS = "mosaicGlass", KEY_WAY = "mosaicWay_", KEY_KIND = "mosaicParkKind",
            KEY_ALIGN = "mosaicAlign", KEY_POST = "mosaicPost", KEY_BEST = "mosaicBest_", KEY_PARKED_TIMES = "mosaicScored";
    private static final int UNKNOWN = 0, P = 1, R = 2, N = 3;
    public final MosaicState state = new MosaicState();
    private final Store store;
    public final Tune tune;
    private static final float SURE_SECONDS = 4;
    private float sureFor;
    /** Arrangements before each change: scene and layout. */
    private final java.util.ArrayList<Object[]> edits = new java.util.ArrayList<>();
    private MosaicScene lastEdited;
    private float zoomHold;
    private boolean kerb, left, right;
    private int gear = UNKNOWN;
    /** In P since the last real drive, and the way out not offered yet. */
    private boolean stoodStill, offered;
    /** Side of the kerb when the help parked the car, or empty. */
    private String parkedKerb;
    private String outSensors = "";
    /** Last indicator used: usually the side of the space. */
    private boolean lastLeft, settled = true, stubborn;
    private final Maneuver way = new Maneuver(new SteeringModel().maxCurvaturePerMm() * 1000);
    private boolean wantGround;
    /** Seconds since the last look for lines while rolling, and where the car was then. */
    private double lookedFor;
    private double[] seenFrom;
    private int dirtyTold = -1;
    private GroundPatch here;
    private final ParkAssist park = new ParkAssist(new SteeringModel().maxCurvaturePerMm() * 1000);

    private final ParkScore score = new ParkScore();
    private static final float SCORE_SECONDS = 9;
    private int lastGear = UNKNOWN;
    /** Alignments before each touch. */
    private final java.util.ArrayList<Alignment> turns = new java.util.ArrayList<>();

    public MosaicController(Store store) {
        this.store = store;
        tune = new Tune(store);
        state.tune = tune;
        state.glass = tune.get(Opt.GLASS);
        String kerbSide = store.get(KEY_PARKED);
        parkedKerb = kerbSide == null ? "" : kerbSide;
        state.align = Alignment.parse(store.get(KEY_ALIGN));
        load(MosaicScene.MANUAL);
    }

    /** @return true when the camera cells must be rebuilt */
    public boolean vehicle(int gear, boolean reversing, float kmh, boolean left, boolean right) {
        // Reversing always brings the cameras back, whatever was being watched.
        boolean interrupted = reversing && state.screen != MosaicState.Screen.CAMERAS;
        if (interrupted) { state.screen = MosaicState.Screen.CAMERAS; state.playing = false; }
        if (left != right) lastLeft = left;
        // Looking for a space: the indicator says on which side.
        if (state.park != null && state.way == null && left != right && (left != this.left || right != this.right)) { park.side(right); state.onLines = false; }
        // The gear is unknown for a moment now and then.
        if (gear == P && lastGear != P && lastGear != UNKNOWN) marks();
        if (gear != UNKNOWN) lastGear = gear;
        this.left = left; this.right = right; this.gear = gear;
        state.kmh = kmh; state.gear = gear;
        boolean changed = state.reversing != reversing;
        state.reversing = reversing;
        // N is reported now and then while parked, so a measured standstill is accepted too.
        boolean still = !(kmh > 0.5f);
        state.canEdit = !reversing && still && (gear == P || gear == N && kmh >= 0);
        if (state.editing && !state.canEdit) { leaveEditing(); changed = true; }
        if (reversing && changed) {
            state.zoomed = -1;
            // Reverse beside a chosen space says it all: no button needed.
            if (tune.on(Opt.P_AUTO) && state.park != null && state.way == null && state.grip == ParkPanel.Grip.NONE && park.phase() == ParkAssist.Phase.PLACE && !park.spot().leaving) startIn = 1.5;
        }
        if (kerb && kmh > tune.get(Opt.KERB_KMH)) { kerb = false; state.toast = state.french ? "Vue trottoir fermée : tu roules" : "Kerb view closed: you are driving"; }
        int side = tune.get(Opt.KERB_SIDE);
        state.kerbRight = side == 1 || side == 0 && !lastLeft;
        changed |= leaving(kmh, still);
        return refresh() | changed | interrupted;
    }

    public void opened() { state.look = 0; state.share = null; state.cornerOn = false; state.score = null; state.alignOff = false; kerb = false; state.park = null; state.way = null; state.screen = MosaicState.Screen.CAMERAS; state.playing = false; state.zoomed = -1; leaveEditing(); state.idle = 0; state.zoomCm = 0; state.toast = tune.on(Opt.SAFETY) ? safety(state.french) : ""; refresh(); }
    static String safety(boolean french) { return french ? "Regarde aussi autour de toi" : "Look around you as well"; }

    // ---- marks for parking ----
    /** Every bit of driving, with or without the parking help. */
    public void rolled(double signedKmh, double curvaturePerMm, double seconds) {
        if (state.screen != MosaicState.Screen.REPLAY) score.update(signedKmh, curvaturePerMm * 1000, seconds);
        if (state.score != null && ((state.scoreFor -= (float) seconds) <= 0 || Math.abs(signedKmh) > 3)) state.score = null;
    }
    /** Side whose kerb should be measured for the marks: 1 right, -1 left, 0 none. */
    public int wantKerb() { return facing() ? park.spot().right ? -1 : 1 : state.cornerOn ? (state.corner & 1) != 0 ? 1 : -1 : tune.on(Opt.SCORE) ? score.kerbSide() : 0; }
    /** Before the first move the kerb on the other side of the street counts. */
    private boolean facing() { return state.park != null && state.way == null && park.phase() == ParkAssist.Phase.PLACE && park.spot().parallel && !park.spot().leaving; }
    private double facingFor;
    private boolean facingRight;
    /** The screen has something to show before it closes in P. */
    public boolean scoring() { return tune.on(Opt.SCORE) && (state.score != null || gear != P && score.running()); }
    private void marks() {
        ParkScore.Result r = score.finish(state.kerbFront, state.kerbRear);
        if (r == null || !tune.on(Opt.SCORE)) return;
        String key = KEY_BEST + (r.kerb ? "kerb" : "bay");
        int best = number(store.get(key)), turn = number(store.get(KEY_PARKED_TIMES)) + 1;
        store.put(KEY_PARKED_TIMES, String.valueOf(turn));
        state.scoreRecord = r.tenths > best;
        if (state.scoreRecord) store.put(key, String.valueOf(r.tenths));
        state.scoreBest = Math.max(best, r.tenths);
        state.scoreWords = ParkScore.words(r.tenths, turn, state.french);
        state.score = r; state.scoreFor = SCORE_SECONDS;
        state.park = null; state.way = null;
    }
    private static int number(String s) { return s != null && s.matches("[0-9]{1,6}") ? Integer.parseInt(s) : 0; }

    // ---- turning the cameras ----
    /** What the picture should be drawn with now. */
    public Alignment alignment() { return state.alignOff ? Alignment.NONE : state.align; }
    private void align(Alignment next) { state.align = next; state.alignUndo = !turns.isEmpty(); store.put(KEY_ALIGN, next.format()); }
    private void align(int what) {
        if (what < 4) { state.alignCamera = what; return; }
        if (what == TunePanel.COARSE) { state.alignCoarse = !state.alignCoarse; return; }
        if (what == TunePanel.COMPARE) { state.alignOff = !state.alignOff; return; }
        state.alignOff = false;
        turns.add(state.align);
        int step = state.alignCoarse ? 5 : 1, axis = what < 6 ? 1 : what < 8 ? 0 : 2;
        align(state.align.moved(state.alignCamera, axis, (what & 1) == 0 ? -step : step));
    }

    public boolean toggleKerb() { kerb = !kerb; state.zoomed = -1; return refresh(); }

    /** Says it once per drive: a dirty lens makes every picture useless. */
    public void dirty(int camera) {
        if (camera < 0 || dirtyTold == camera || state.screen != MosaicState.Screen.CAMERAS) return;
        dirtyTold = camera;
        String[] fr = {"gauche", "droite", "avant", "arrière"}, en = {"left", "right", "front", "rear"};
        state.toast = state.french ? "Caméra " + fr[camera] + " sale ou bouchée : un coup de chiffon" : "The " + en[camera] + " camera is dirty: please wipe it";
    }

    // ---- videos ----
    public void openVideos(int tab) { state.picking = false; state.share = null; state.screen = MosaicState.Screen.VIDEOS; state.tab = tab; state.page = 0; state.unseen = false; state.zoomed = -1; leaveEditing(); }
    /** One step back; false when the cameras are already on screen. */
    public boolean back() {
        if (state.screen == MosaicState.Screen.CAMERAS) return false;
        if (state.share != null) { state.share = null; return true; }
        if (state.screen == MosaicState.Screen.VIDEOS && state.picking) { state.picking = false; return true; }
        state.playing = false; state.alignOff = false; state.look = 0;
        state.screen = state.screen == MosaicState.Screen.REPLAY ? MosaicState.Screen.VIDEOS : MosaicState.Screen.CAMERAS;
        return true;
    }
    /** A fresh list from the stick; the marks belong to the old one. */
    public void clips(VideosPanel.Clip[] now) { state.clips = now; state.picked = new boolean[now.length]; if (now.length == 0) state.picking = false; page(0); }
    /** The clips a button is about: those with a mark, or the one being watched. */
    public int[] chosen() {
        if (state.screen == MosaicState.Screen.REPLAY) return state.watched >= 0 && state.watched < state.clips.length ? new int[]{state.watched} : new int[0];
        int[] out = new int[VideosPanel.picked(state)];
        int n = 0;
        for (int i = 0; i < state.picked.length; i++) if (state.picked[i]) out[n++] = i;
        return out;
    }
    /** True when a tap on the lock should close it. */
    public boolean wantLock() { for (int i : chosen()) if (!state.clips[i].locked) return true; return false; }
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
        state.sure = false;
        state.screen = MosaicState.Screen.REPLAY; state.playing = true; state.replayFlat = false; state.replayTitle = title;
        state.replayAt = at; state.replayLength = length; state.replayMarks = marks;
    }
    public void glass() { tune.set(Opt.GLASS, (state.glass + 1) % 3); state.glass = tune.get(Opt.GLASS); }

    // ---- settings ----
    public void openTune(Opt.Page page) {
        if (state.screen != MosaicState.Screen.TUNE) { tune.forget(); turns.clear(); state.alignUndo = false; }
        state.alignOff = false;
        state.screen = MosaicState.Screen.TUNE; state.tunePage = page; state.tuneView = TunePanel.firstView(page); state.tryNight = false; state.tryWheel = page == Opt.Page.MARKS ? 0 : 1; state.sure = false; state.idle = 0;
        state.zoomed = -1; state.park = null; state.way = null; leaveEditing();
        // The small screen shows what comes up when the cameras are opened by hand.
        load(MosaicScene.MANUAL);
    }
    /** Everything that only concerns the screen itself; false when the owner has to do it. @param first false while a finger keeps sliding */
    public boolean tap(MosaicChrome.Hit h, boolean first) {
        if (h.action != MosaicChrome.Action.RESET && h.action != MosaicChrome.Action.TUNE_RESET && h.action != MosaicChrome.Action.CLIP_DELETE && h.action != MosaicChrome.Action.EJECT) state.sure = false;
        switch (h.action) {
            case TUNE_PAGE:
                if (Opt.Page.values()[h.index].apart()) return false;
                openTune(Opt.Page.values()[h.index]); return true;
            case TUNE_SET:
                Opt o = Opt.values()[h.index];
                if (first) tune.mark();
                tune.set(o, h.value);
                if (o.view != state.tuneView && (o.view != null || state.tuneView != null)) state.tuneView = o.view;
                state.glass = tune.get(Opt.GLASS); state.idle = 0;
                // By day nobody would see what this does.
                if (o == Opt.NIGHT || o == Opt.NIGHT_POWER) state.tryNight = true;
                return true;
            case TUNE_TRY: if (h.index == 1) state.tryWheel = h.value; else if (h.index == 2) state.tryCm = h.value; else state.tryNight = h.value == 1; return true;
            case TUNE_VIEW: state.tuneView = TunePanel.view(h.index); return true;
            case ALIGN: align(h.index); return true;
            case LOOK: state.look = h.index; return true;
            case SCORE_OK: state.score = null; return true;
            case PARK_AT: parkAt(h.index / 1000.0, h.value / 1000.0); return true;
            case PARK_POST: if (state.park != null) { park.postAt(h.index / 1000.0, h.value / 1000.0); double[] at = park.post(); store.put(KEY_POST, Math.round(at[0] * 100) + " " + Math.round(at[1] * 100)); } return true;
            case TUNE_UNDO: if (state.tunePage == Opt.Page.ALIGN) { if (!turns.isEmpty()) align(turns.remove(turns.size() - 1)); return true; } tune.undo(); state.glass = tune.get(Opt.GLASS); return true;
            case TUNE_RESET: if (certain()) { if (state.tunePage == Opt.Page.ALIGN) { turns.add(state.align); align(Alignment.NONE); return true; } tune.mark(); tune.reset(state.tunePage); state.glass = tune.get(Opt.GLASS); } return true;
            case TUNE_PROFILE: tune.mark(); tune.profile(h.index); state.idle = 0; return true;
            case UNDO: undoEdit(); return true;
            case RESET: if (certain()) resetLayout(); else state.toast = (state.french ? "Remettre d’origine : " : "Back to original: ") + state.scene.label(state.french) + (state.french ? " ? Touche encore" : "? Tap again"); return true;
            case PICK: state.picking = true; state.picked = new boolean[state.clips.length]; return true;
            case PICK_ALL: boolean all = VideosPanel.picked(state) < state.picked.length; for (int i = 0; i < state.picked.length; i++) state.picked[i] = all; return true;
            case CARD: if (!state.picking || h.index >= state.picked.length) return false; state.picked[h.index] = !state.picked[h.index]; return true;
            case CLIP_LOCK: return chosen().length == 0;
            case CLIP_DELETE:
                int shut = 0;
                int[] these = chosen();
                for (int i : these) if (state.clips[i].locked) shut++;
                if (these.length == 0) return true;
                if (shut == these.length) { state.sure = false; state.toast = state.french ? "Verrouillé : déverrouille d’abord" : "Locked: unlock it first"; return true; }
                if (certain()) return false;
                state.toast = shut > 0 ? state.french ? shut + " verrouillée" + (shut > 1 ? "s" : "") + " : je n’y touche pas" : shut + " locked: left alone" : state.french ? "Suppression définitive : touche encore" : "Gone for good: tap again";
                return true;
            case EJECT:
                if (certain()) return false;
                state.toast = state.french ? "La dashcam va s’arrêter pour retirer la clé : touche encore" : "The dashcam stops so that the stick can go: tap again";
                return true;
            case WAKE: state.idle = 0; return true;
            default: return false;
        }
    }
    private boolean certain() { boolean go = state.sure; state.sure = !go; sureFor = 0; return go; }
    public void touched() { state.idle = 0; }
    /** Time passes: names and buttons fade, a question is withdrawn. @return true when the cells have to be laid out again */
    public boolean idle(float seconds) {
        boolean before = state.barHidden();
        state.idle += seconds;
        if (state.sure && (sureFor += seconds) > SURE_SECONDS) state.sure = false;
        return before != state.barHidden();
    }

    /**
     * Automatic zoom of the view from above on the last centimetres.
     * @param rear four sectors from left to right, small numbers are close, below 0: nothing
     * @return true when a cell changes its view
     */
    public boolean nearest(int[] rear, int[] front, float kmh, float seconds) {
        int was = state.borrowed(), limit = tune.zoomCm();
        if (state.screen == MosaicState.Screen.TUNE) {
            boolean show = state.tunePage == Opt.Page.ZOOM && limit > 0 && state.tryCm <= limit;
            state.zoomCm = show ? state.tryCm : 0; state.zoomFront = false; state.zoomSide = 0.6f;
            return false;
        }
        boolean back = state.reversing, usable = limit > 0 && state.screen == MosaicState.Screen.CAMERAS && state.park == null && !state.editing;
        int cm = back ? state.rearCm : tune.on(Opt.ZOOM_FRONT) && kmh < 8 && gear != P ? state.frontCm : -1;
        // A little further out again before it lets go, and never flickering when one reading is missing.
        boolean close = usable && cm > 0 && cm <= limit + (state.zoomCm > 0 ? 15 : 0);
        if (close) { state.zoomCm = cm; state.zoomFront = !back; zoomHold = 0; state.zoomSide += (aside(back ? rear : front) - state.zoomSide) * Math.min(1, seconds * 3); }
        else if (state.zoomCm > 0 && ((zoomHold += seconds) > 0.8f || !usable || state.zoomFront == back)) state.zoomCm = 0;
        return was != state.borrowed();
    }
    private float cornerFor;
    /**
     * Steering while reversing swings the front out to the other side, where nobody looks.
     * @param curvature per mm, positive right, NaN when unknown
     * @return true when the cells have to be laid out again
     */
    public boolean corner(double curvature, float kmh, float seconds) {
        boolean was = state.cornerOn;
        if (Double.isFinite(curvature)) state.corner = com.drivehub.kamera.steering.BodyOutline.swinging(curvature, state.corner);
        boolean may = tune.on(Opt.CORNER) && state.screen == MosaicState.Screen.CAMERAS && !state.editing && !(kmh > 10)
                && (state.park != null ? state.way == null && park.guiding() : state.reversing);
        double much = Double.isFinite(curvature) ? Math.abs(curvature) * 4100 : 0;
        // Comes when the wheels are clearly turned, and stays while they are turned over to the other side.
        cornerFor = !may ? 0 : (much > 0.4) == was ? 0 : !was || much < 0.2 ? cornerFor + seconds : 0;
        if (!may) state.cornerOn = false;
        else if (cornerFor > (was ? 2.5f : 0.25f)) { state.cornerOn = !was; cornerFor = 0; }
        measureCorner(curvature, seconds);
        return was != state.cornerOn;
    }
    private int gapOf = -1;
    private double gapFor;
    /** Does the front go over the kerb on this side if the wheels stay as they are? */
    private void measureCorner(double curvature, double seconds) {
        state.cornerGap = MosaicState.UNKNOWN;
        if (!state.cornerOn || !Double.isFinite(curvature)) { gapFor = 0; return; }
        // The first moments after a change still belong to the other side.
        if (gapOf != state.corner) { gapOf = state.corner; gapFor = 0; } else gapFor += seconds;
        double axle = com.drivehub.kamera.steering.VehicleGeometry.MG4.rearAxleY(0), half = com.drivehub.kamera.steering.VehicleGeometry.MG4.widthMm / 2;
        double[] line = null;
        boolean right = (state.corner & 1) != 0;
        if (state.park != null && !Double.isNaN(park.edge()) && park.spot().right != right) {
            double[] e = park.edgeLine();
            if (e != null) line = new double[]{e[1] * 1000, axle - e[0] * 1000, e[3] * 1000, axle - e[2] * 1000};
        }
        if (line == null && gapFor > 1.2 && state.kerbFront > 0 && state.kerbRear > 0) {
            double side = right ? 1 : -1;
            line = new double[]{side * (half + state.kerbFront * 10), com.drivehub.kamera.steering.VehicleGeometry.MG4.frontAxleY(0), side * (half + state.kerbRear * 10), axle};
        }
        if (line == null) return;
        double gap = com.drivehub.kamera.steering.BodyOutline.gap(state.corner, curvature, state.reversing || state.park != null && park.distance() < 0 ? -2.6 : 2.6, line) / 10;
        if (gap < 150) state.cornerGap = (int) Math.floor(gap);
    }
    private static float aside(int[] sectors) {
        int best = -1; float sum = 0; int n = 0;
        for (int v : sectors) if (v > 0 && (best < 0 || v < best)) best = v;
        for (int i = 0; i < sectors.length; i++) if (sectors[i] == best && best > 0) { sum += i; n++; }
        return n == 0 ? 0 : (sum / n - 1.5f) / 1.5f;
    }

    // ---- parking help ----
    /** Parked at the kerb and the indicator points to the road: show the way out without a single tap. */
    private boolean leaving(float kmh, boolean still) {
        if (gear == P) { if (!stoodStill) offered = false; stoodStill = true; }
        if (kmh > 8) { stoodStill = false; if (!parkedKerb.isEmpty()) remember(""); }
        if (!stoodStill || !still || offered || state.park != null || state.editing || left == right || state.screen != MosaicState.Screen.CAMERAS) return false;
        // Indicating left means that the kerb is on the right.
        boolean kerbRight = left;
        boolean close = metres(state.frontCm) > 0 || metres(state.rearCm) > 0;
        if (!close && !parkedKerb.equals(kerbRight ? "right" : "left")) return false;
        offered = true;
        state.park = park; state.way = null; charge(false);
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

    /** Straight from the floating button: looking for a space, or getting out of the one the car stands in. */
    public void openPark(boolean out) {
        if (state.park != null) return;
        state.screen = MosaicState.Screen.CAMERAS; state.playing = false;
        togglePark();
        if (out) { charge(false); park.begin(true, parkedKerb.isEmpty() ? !lastLeft : parkedKerb.equals("right")); measureOut(); offered = true; }
    }
    public void togglePark() {
        state.zoomed = -1;
        leaveEditing();
        if (state.park != null) { state.park = null; state.way = null; return; }
        state.way = null;
        state.park = park;
        state.onLines = false; settled = true;
        // The same kind as last time: nothing to choose while someone waits behind.
        String kind = store.get(KEY_KIND);
        if (kind == null) kind = "";
        park.begin(kind.isEmpty() || kind.equals("kerb"), !lastLeft);
        charge(kind.equals("charge"));
    }
    /** The post stays where it was the last time, seen from the space. */
    private void charge(boolean on) {
        state.charging = on;
        double[] at = {-2.9, -0.9};
        String[] kept = String.valueOf(store.get(KEY_POST)).split(" ");
        if (kept.length == 2 && kept[0].matches("-?[0-9]{1,4}") && kept[1].matches("-?[0-9]{1,4}")) { at[0] = Integer.parseInt(kept[0]) / 100.0; at[1] = Integer.parseInt(kept[1]) / 100.0; }
        park.setPost(on ? at : null);
    }
    /** @param signedKmh negative in reverse, NaN when unknown @param curvaturePerMm positive right, NaN when unknown */
    public void drive(double signedKmh, double curvaturePerMm, double seconds) {
        if (state.way != null) { way.update(signedKmh, curvaturePerMm * 1000, seconds); return; }
        if (state.park == null) return;
        // Sensors often wake up only when the car leaves P: follow them until the driver sets the ends by hand.
        if (park.phase() == ParkAssist.Phase.PLACE && park.spot().leaving && !outSensors.isEmpty() && !outSensors.equals(state.frontCm + "/" + state.rearCm)) measureOut();
        ParkAssist.Phase before = park.phase();
        boolean followed = park.following(), held = park.caught();
        // Reverse was selected: go as soon as the lines have been looked at, and after a moment in any case.
        if (startIn > 0) {
            startIn -= seconds;
            boolean looked = state.onLines && !followed && !held || settled && tries >= (park.spot().parallel ? 0 : 2) && !followed;
            if (!state.reversing || park.phase() != ParkAssist.Phase.PLACE) startIn = 0;
            else if (looked || startIn <= 0) { startIn = 0; park.confirm(); }
        }
        if (!facing() || facingRight != park.spot().right) { facingFor = 0; facingRight = park.spot().right; }
        else if ((facingFor += seconds) > 1.5 && Math.abs(signedKmh) < 0.3 && state.kerbFront > 0 && state.kerbRear > 0) {
            // Next to both axles; the nearer end counts.
            double side = park.spot().right ? -1 : 1, half = com.drivehub.kamera.steering.VehicleGeometry.MG4.widthMm / 2000, base = com.drivehub.kamera.steering.VehicleGeometry.MG4.wheelbaseMm / 1000;
            park.seeEdge(Math.min(park.edgeAt(base, side * (half + state.kerbFront / 100.0)), park.edgeAt(0, side * (half + state.kerbRear / 100.0))));
        }
        park.update(signedKmh, curvaturePerMm * 1000, state.rearCm, state.frontCm, seconds);
        // Stopped: one careful look at the lines from here. Driving on: the old lines are gone.
        if (followed && !park.following() || held && !park.caught() && !park.following()) { settled = false; stubborn = false; tries = 0; }
        if (park.following()) { state.onLines = false; lookedFor += seconds; }
        else if (park.caught()) lookedFor += seconds;
        if (park.phase() != before && park.phase() == ParkAssist.Phase.DONE && park.spot().parallel) remember(park.spot().right ? "right" : "left");
    }
    /** Kerb, bay, getting out, and round again. */
    public void parkKind() {
        ParkSpot s = park.spot();
        state.onLines = false; settled = true;
        if (state.way != null) { way.cancel(); state.way = null; store.put(KEY_KIND, "kerb"); park.begin(true, s.right); }
        else if (s.leaving) { state.way = way; way.load(store.get(KEY_WAY + state.waySlot)); }
        else if (s.parallel) { store.put(KEY_KIND, "bay"); park.begin(false, s.right); }
        else if (!state.charging) { store.put(KEY_KIND, "charge"); park.begin(false, s.right); charge(true); }
        else { charge(false); park.begin(true, s.right); measureOut(); }
    }
    /** The finger moves the space; lines are looked for once it lets go. */
    public void parkMoved(ParkSpot spot) {
        if (spot == null) return;
        // Moved again right after it jumped onto a line: the driver knows better.
        if (state.onLines) stubborn = true;
        outSensors = "";
        park.place(spot); state.onLines = false; settled = false; tries = 2;
    }
    /** A tap on the ground: this space, please. */
    private void parkAt(double forward, double side) {
        if (state.park == null || park.phase() != ParkAssist.Phase.PLACE || park.spot().leaving) return;
        ParkSpot s = park.spot();
        // Tapped into the frame itself: it already is the one.
        if (Math.abs(forward - s.forward) < (s.parallel ? s.length / 2 : 1.1) && Math.abs(side - s.side) < (s.parallel ? 1.1 : s.length / 2)) return;
        parkMoved(s.movedTo(forward, Math.abs(side) < 1.2 ? s.side : side));
        tries = 0; stubborn = false;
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
        if (park.phase() != ParkAssist.Phase.PLACE) return null;
        if (park.following() || park.caught()) {
            if (lookedFor < 0.35) return null;
            lookedFor = 0; seenFrom = park.whereabouts();
            // Bays follow each other closely: look at the one beside the car and at the next one in turn.
            probe++;
            // A kerb row is read as a whole, always from where the driver is.
            return new LineFinder.Request(park.home().parallel ? park.home() : park.caught() ? park.spot() : beside(park.home(), probe % 2 == 0 ? 0 : 0.9), false);
        }
        if (settled) return null;
        settled = true;
        if (stubborn) { stubborn = false; return null; }
        return new LineFinder.Request(beside(park.spot(), tries == 0 ? 0 : tries == 1 ? 0.9 : -0.9), false);
    }
    /** Stopped between two bays: first here, then the one ahead, then the one behind. */
    private int tries, probe;
    /** Seconds until the help starts by itself, 0 when it was not asked to. */
    private double startIn;
    private static ParkSpot beside(ParkSpot s, double ahead) { return s.parallel || ahead == 0 ? s : s.movedTo(s.forward + ahead, s.side); }
    public void lines(LineFinder.Result found) {
        if (found.ground != null) { if (state.way != null) { if (way.phase() == Maneuver.Phase.LOOKING) here = found.ground; else way.learn(found.ground); } return; }
        if (state.park != null && found.spot == null && !found.request.follow() && settled && park.phase() == ParkAssist.Phase.PLACE && !park.following() && !park.caught() && !park.spot().parallel && tries < 2) { tries++; settled = false; return; }
        if (state.park == null || found.spot == null || state.grip != ParkPanel.Grip.NONE) return;
        if (found.request.follow()) park.correct(found.request.guess(), found.spot, 0.35);
        else if (park.following() || park.caught()) {
            if (seenFrom == null) return;
            ParkSpot[] row = found.row.length > 0 ? found.row.clone() : found.request.guess().parallel ? new ParkSpot[0] : new ParkSpot[]{found.spot};
            for (int i = 0; i < row.length; i++) row[i] = park.since(seenFrom, row[i]);
            park.offer(row, found.taken);
            state.onLines = park.caught();
        }
        else if (park.phase() == ParkAssist.Phase.PLACE && settled) { park.place(found.row.length > 0 ? park.pick(found.row, found.taken) : found.spot); state.onLines = true; }
    }
    private static double metres(int cm) { return cm > 0 && cm < 150 ? cm / 100.0 : -1; }
    public void parkSide() {
        if (state.way != null) { state.waySlot = (state.waySlot + 1) % 3; way.load(store.get(KEY_WAY + state.waySlot)); return; }
        park.place(park.spot().otherSide()); state.onLines = false; settled = stubborn = false; tries = 0;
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
        state.scene = scene; state.zoomed = -1; state.idle = 0;
        state.layout = MosaicLayout.parse(store.get(KEY_LAYOUT + scene.id), scene);
    }

    public boolean startEditing() {
        if (!state.canEdit) { state.toast = state.french ? "Mets-toi en P pour réorganiser" : "Select P to arrange the screen"; return false; }
        state.editing = true; state.zoomed = -1; state.choosing = -1; state.dragging = -1;
        edits.clear(); state.canUndo = false;
        // Back where the driver was busy last time.
        if (lastEdited != null) load(lastEdited);
        return true;
    }

    /** While arranging, step through the driving situations so each one can be prepared in P. */
    public void editScene(MosaicScene scene) { if (state.editing) { state.choosing = -1; lastEdited = scene; load(scene); } }

    public void leaveEditing() { state.editing = false; state.sure = false; state.choosing = -1; state.dragging = -1; }

    public void choose(TileKind kind) { apply(state.layout.with(state.choosing, kind)); state.choosing = -1; }
    public void template(MosaicTemplate template) { apply(state.layout.withTemplate(template)); }
    public void swap(int a, int b) { if (a != b) apply(state.layout.swap(a, b)); }
    public void resetLayout() { apply(MosaicLayout.defaultFor(state.scene)); }

    private void apply(MosaicLayout wanted) {
        MosaicLayout safe = wanted.safeFor(state.scene);
        if (!safe.format().equals(wanted.format()))
            state.toast = state.french ? "La caméra arrière reste visible en marche arrière" : "The rear camera stays visible in reverse";
        if (state.editing && !safe.format().equals(state.layout.format())) { edits.add(new Object[]{state.scene, state.layout}); state.canUndo = true; lastEdited = state.scene; }
        state.layout = safe;
        store.put(KEY_LAYOUT + state.scene.id, safe.format());
    }

    /** One change back, also on another screen than the present one. */
    public void undoEdit() {
        if (edits.isEmpty()) return;
        Object[] last = edits.remove(edits.size() - 1);
        state.canUndo = !edits.isEmpty();
        state.choosing = -1; state.scene = (MosaicScene) last[0]; state.layout = (MosaicLayout) last[1]; lastEdited = state.scene;
        store.put(KEY_LAYOUT + state.scene.id, state.layout.format());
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
