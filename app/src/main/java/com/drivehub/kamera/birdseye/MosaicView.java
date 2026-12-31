package com.drivehub.kamera.birdseye;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import com.drivehub.kamera.CameraProbe;
import com.drivehub.kamera.camera.CameraHandoffController;
import com.drivehub.kamera.camera.CameraIndex;
import com.drivehub.kamera.dashcam.ClipKeeper;
import com.drivehub.kamera.dashcam.RecordingService;
import com.drivehub.kamera.guard.AbsenceReport;
import com.drivehub.kamera.guard.PhoneAlert;
import com.drivehub.kamera.helper.vehiclesensors.VehicleSpeedReader;
import com.drivehub.kamera.mosaic.AndroidPainter;
import com.drivehub.kamera.mosaic.MosaicChrome;
import com.drivehub.kamera.mosaic.MosaicController;
import com.drivehub.kamera.mosaic.MosaicScene;
import com.drivehub.kamera.mosaic.MosaicState;
import com.drivehub.kamera.mosaic.MosaicTemplate;
import com.drivehub.kamera.mosaic.Opt;
import com.drivehub.kamera.mosaic.ParkPanel;
import com.drivehub.kamera.mosaic.TileKind;
import com.drivehub.kamera.mosaic.Tune;
import com.drivehub.kamera.mosaic.VideosPanel;
import com.drivehub.kamera.park.LineFinder;
import com.drivehub.kamera.parking.PdcGeometry;
import com.drivehub.kamera.parking.PdcReader;
import com.drivehub.kamera.parking.PdcSnapshot;
import com.drivehub.kamera.settings.UiPrefs;
import com.drivehub.kamera.signal.SignalService;
import com.drivehub.kamera.steering.GearSnapshot;
import com.drivehub.kamera.steering.GuidelinePolicy;
import com.drivehub.kamera.steering.SteeringGuidance;
import com.drivehub.kamera.steering.SteeringSnapshot;

import java.nio.ByteBuffer;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** The whole camera screen. Cameras and calibration are handled off the UI and GL threads. */
@SuppressLint("ViewConstructor")
public final class MosaicView extends FrameLayout {
    public interface Host { void close(); void settings(boolean dashcam); }

    private static final ScheduledThreadPoolExecutor IO = new ScheduledThreadPoolExecutor(1);
    /** Attempts to open the cameras while pictures are missing, and once they are all there. */
    private static final long EAGER_MS = 120, CALM_MS = 2000;
    private static final java.util.concurrent.ExecutorService MODELS = java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(r, "MosaicModel"));
    static { IO.setRemoveOnCancelPolicy(true); }
    private static final long CHROME_MS = 100, PARK_MS = 40, TOAST_MS = 3500;

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final Source source = new Source(BirdseyeOwnerIds.next());
    private final MosaicRenderer renderer = new MosaicRenderer(source);
    private final GLSurfaceView gl;
    private final Chrome overlay;
    private final MosaicChrome chrome = new MosaicChrome();
    private final MosaicController controller;
    private final MosaicState state;
    private final PdcGeometry pdc = new PdcGeometry();
    private final SteeringGuidance guidance = new SteeringGuidance();
    private SteeringSnapshot steering = SteeringSnapshot.EMPTY;
    private ScheduledFuture<?> task;
    private volatile int generation;
    private long handoff, toastUntil;
    private boolean resumed, surfaceReady, blocked, failed, modelRequested;
    private volatile boolean calibrationMissing;
    private int routedCamera = CameraIndex.FRONT.getVideoIndex(), lastContext;
    private String shownToast = "";
    private long parkMs, linesMs;
    private java.util.List<VideoLibrary.Film> films = new java.util.ArrayList<>();
    private VideoLibrary.Film absence;
    private ReplaySource replay;
    private final java.util.Map<String, android.graphics.Bitmap> pictures = new java.util.LinkedHashMap<String, android.graphics.Bitmap>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, android.graphics.Bitmap> eldest) { return size() > 24; }
    };
    private final java.util.Set<String> asked = new java.util.HashSet<>();
    private static final java.util.concurrent.ExecutorService FILES = java.util.concurrent.Executors.newSingleThreadExecutor(r -> new Thread(r, "VideoFiles"));
    private com.drivehub.kamera.park.ParkAssist.Phase parkPhase;
    private boolean parkStop;
    /** Last sensor reading, and the made-up one next to the settings. */
    private PdcSnapshot sensors = PdcSnapshot.EMPTY, trial;
    private final com.drivehub.kamera.steering.SteeringModel wheel = new com.drivehub.kamera.steering.SteeringModel();
    private long idleMs;
    private final com.drivehub.kamera.helper.vehiclesensors.FineSpeed fine;
    private android.media.ToneGenerator tone;

    public MosaicView(Context context, Host host) {
        super(context);
        this.host = host;
        setClickable(true);
        prefs = UiPrefs.getPrefs(context);
        fine = new com.drivehub.kamera.helper.vehiclesensors.FineSpeed(context);
        step = new com.drivehub.kamera.helper.vehiclesensors.SpeedStep(prefs.getString(KEY_STEP, ""));
        controller = new MosaicController(new TuneStore(prefs));
        state = controller.state;
        aligned = state.align.format(); // The first picture already has it.
        state.zoneMs = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis());
        state.french = "fr".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        renderer.setPdcGeometry(pdc);
        renderer.setTune(controller.tune);
        gl = new GLSurfaceView(context) {
            @Override public void surfaceCreated(SurfaceHolder holder) { super.surfaceCreated(holder); surfaceReady = true; if (resumed) startSource(); }
            @Override public void surfaceDestroyed(SurfaceHolder holder) { surfaceReady = false; stopSource(); super.surfaceDestroyed(holder); }
        };
        gl.setEGLContextClientVersion(2);
        // Shaders, model and textures stay ready while another app is in front.
        gl.setPreserveEGLContextOnPause(true);
        gl.setEGLConfigChooser(new MosaicEglConfig());
        gl.setRenderer(renderer);
        gl.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        addView(gl, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        overlay = new Chrome(context);
        overlay.painter.setPictures(this::picture);
        renderer.setGlass(state.glass);
        state.phone = PhoneAlert.channel(context);
        if (controller.tune.on(Opt.WHERE)) state.channel = PhoneAlert.name(context);
        addView(overlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    // ---- inputs from the activity ----
    public void setPdcSnapshot(PdcSnapshot snapshot) {
        if (state.screen == MosaicState.Screen.TUNE && !snapshot.equals(trial)) return;
        sensors = snapshot;
        pdc.set(snapshot);
        long now = SystemClock.elapsedRealtime();
        boolean fresh = snapshot.fresh(now);
        state.rearCm = fresh ? snapshot.closestCm : -1;
        state.frontCm = fresh ? snapshot.frontClosestCm : -1;
        overlay.invalidate();
    }
    public void setSteeringSnapshot(SteeringSnapshot snapshot) { steering = snapshot; }
    public void setPdcEnabled(boolean enabled) { pdc.setEnabled(enabled); if (!enabled) state.rearCm = state.frontCm = -1; }
    public void setRoutedCamera(int videoIndex) { routedCamera = videoIndex; if (resumed) followVehicle(); }
    public void setRecording(String status) {
        if (status == null || RecordingService.STATUS_OFF.equals(status)) state.rec = MosaicState.Rec.OFF;
        else if (RecordingService.STATUS_RECORDING.equals(status)) state.rec = MosaicState.Rec.RECORDING;
        else if (RecordingService.STATUS_STARTING.equals(status)) state.rec = MosaicState.Rec.STARTING;
        else if (RecordingService.STATUS_PAUSED_OEM.equals(status)) state.rec = MosaicState.Rec.PAUSED;
        else {
            if (state.rec != MosaicState.Rec.ERROR && RecordingService.lacksUsb(getContext())) state.toast = state.french ? "Pas de clé USB utilisable : rien n’est filmé" : "No usable USB stick: nothing is being filmed";
            state.rec = MosaicState.Rec.ERROR;
        }
        overlay.invalidate();
    }
    /** The marks for a parking are being worked out or shown. */
    public boolean scoring() { return resumed && state.screen == MosaicState.Screen.CAMERAS && controller.scoring(); }
    /** @return true if Back only closed a sheet or the arranging mode */
    public boolean back() {
        if (viewer != null) { closeViewer(); return true; }
        if (state.screen != MosaicState.Screen.CAMERAS) { controller.back(); if (state.screen != MosaicState.Screen.REPLAY) closeReplay(); }
        else if (state.park != null) controller.togglePark();
        else if (state.choosing >= 0) state.choosing = -1;
        else if (state.editing) controller.leaveEditing();
        else if (state.zoomed >= 0) state.zoomed = -1;
        else return false;
        plan();
        return true;
    }

    // ---- lifecycle ----
    private void applyOrbit() {
        android.content.SharedPreferences p = UiPrefs.getPrefs(getContext());
        renderer.orbit.invert(p.getBoolean(UiPrefs.KEY_ORBIT_INVERT_X, false), p.getBoolean(UiPrefs.KEY_ORBIT_INVERT_Y, false));
    }
    /** Settings, videos or parking help in use: not to be closed by an indicator that goes out. */
    public boolean busy() { return state.screen != MosaicState.Screen.CAMERAS || state.park != null || state.editing; }
    public void resumeDisplay() {
        applyOrbit();
        if (resumed) return;
        resumed = true; failed = false; renderer.error = null;
        openedMs = SystemClock.elapsedRealtime(); renderer.firstMs = renderer.allMs = 0; timed = false;
        controller.opened();
        if (SignalService.takeLeaving()) controller.cameFromP();
        openPark();
        CameraHandoffController.demand("mosaic", true);
        prefs.registerOnSharedPreferenceChangeListener(preferences);
        applyPreferences();
        gl.onResume();
        fine.start();
        updateBlocked();
        if (!state.reversing) com.drivehub.kamera.ota.OtaWatch.check(getContext(), version -> {
            state.update = version;
            if (resumed && !state.reversing && state.toast.isEmpty()) state.toast = state.french ? "Version " + version + " disponible : Réglages, Mise à jour" : "Version " + version + " available: Settings, Update";
        });
        loadAbsence();
        followVehicle();
        plan();
        if (otherCameraApp()) state.toast = state.french ? "360 Cam est encore installée : les deux apps se disputent les caméras" : "360 Cam is still installed: both apps fight for the cameras";
        main.post(tick);
    }
    /** The floating button was tapped; asked for when the screen opens and when it already is open. */
    public void openPark() {
        int wanted = SignalService.takePark();
        if (wanted == 0) return;
        if (state.screen == MosaicState.Screen.REPLAY) closeReplay();
        controller.openPark(wanted == 2);
    }
    private boolean otherCameraApp() {
        try { getContext().getPackageManager().getPackageInfo("com.drivehub.kamera", 0); return !"com.drivehub.kamera".equals(getContext().getPackageName()); }
        catch (android.content.pm.PackageManager.NameNotFoundException absent) { return false; }
    }
    public void pauseDisplay() {
        if (!resumed) return;
        journalPace(true);
        resumed = false;
        forgetEject();
        closeViewer();
        closeReplay();
        main.removeCallbacks(tick);
        prefs.unregisterOnSharedPreferenceChangeListener(preferences);
        CameraHandoffController.demand("mosaic", false);
        steering = SteeringSnapshot.EMPTY;
        guidance.reset();
        fine.stop();
        if (tone != null) { tone.release(); tone = null; }
        gl.onPause();
        stopSource();
    }
    public void prepareForClose(Consumer<SurfaceView> capture) {
        if (resumed && !blocked && surfaceReady && renderer.displayMask != 0) capture.accept(gl);
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener preferences = (p, key) -> {
        if (UiPrefs.KEY_ORBIT_INVERT_X.equals(key) || UiPrefs.KEY_ORBIT_INVERT_Y.equals(key)) applyOrbit();
        if (UiPrefs.KEY_OEM_CAMERA_ACCESS_BLOCKED.equals(key) || UiPrefs.KEY_OEM_AVM_ACTIVE.equals(key)
                || UiPrefs.KEY_OEM_AVM_COEXIST.equals(key) || UiPrefs.KEY_EXTERNAL_CAMERA_PAUSED.equals(key)) updateBlocked();
        else applyPreferences();
    };
    private void applyPreferences() {
        controller.tune.load();
        state.glass = controller.tune.get(Opt.GLASS);
        renderer.setGlass(state.glass);
        renderer.setCarColor(UiPrefs.getBirdseyeCarColor(prefs));
        applyOrbit();
    }
    private void updateBlocked() {
        blocked = UiPrefs.isOemCameraAccessBlocked(prefs) || CameraProbe.isOemCameraAccessBlocked();
        if (blocked) stopSource(); else if (resumed) startSource();
    }

    /** Follow gear, speed, indicator and sensors; everything the driver sees changes from here without a touch. */
    private void followVehicle() {
        long now = SystemClock.elapsedRealtime();
        GearSnapshot gear = SignalService.guidanceGear();
        boolean known = gear.gear != 0 && now - gear.readElapsedMs <= 1000, reversing = SignalService.isReverseActive();
        float kmh = VehicleSpeedReader.readSpeedKmhOrNaN();
        if (controller.vehicle(known ? gear.gear : 0, reversing, kmh, routedCamera == CameraIndex.LEFT.getVideoIndex(),
                routedCamera == CameraIndex.RIGHT.getVideoIndex())) plan();
        SteeringGuidance.Frame frame = guidance.update(steering, gear, resumed && !blocked && !failed, now);
        // Below about 0.3 km/h the car says nothing: the cameras watch the ground instead.
        boolean still = kmh == 0, player = state.screen == MosaicState.Screen.REPLAY;
        renderer.setStill(still && !player, gear.gear != 1 && !player);
        double finer = pace(kmh, reversing, player);
        double exact = !Float.isFinite(kmh) ? Double.NaN : still && !fine.active() ? renderer.crawlKmh() : reversing ? -finer : finer;
        if (replay != null && !player) closeReplay();
        park(exact, frame, now);
        controller.dirty(renderer.dirtyCamera());
        renderer.steering.setSolution(frame.wheels, frame.guidanceAvailable, frame.direction);
        Tune tune = controller.tune;
        boolean slow = GuidelinePolicy.visible(true, true, tune.get(Opt.GUIDE_KMH), SignalService.vehicleMotion(), now), tuning = state.screen == MosaicState.Screen.TUNE;
        renderer.setGuides(slow && tune.on(Opt.GUIDES), UiPrefs.getParkingGuideWidthMm(prefs));
        renderer.setMarks(tuning || reversing || slow && !player && gear.gear == 1, tuning || slow && !player && !reversing);
        com.drivehub.kamera.tow.TrailerEstimate.Frame trailer = com.drivehub.kamera.tow.TrailerRuntime.snapshot();
        renderer.setTrailer(trailer);
        state.trailerAsks = tune.get(Opt.TOW) == 2 && trailer.active && !trailer.valid && trailer.resetAvailable;
        renderer.setSpeedKmh(player || !Float.isFinite(kmh) ? 0 : reversing ? -(float) finer : (float) finer);
        if (player) { renderer.setGuides(false, UiPrefs.getParkingGuideWidthMm(prefs)); pdc.set(PdcSnapshot.EMPTY); }
        renderer.setDim(tuning && state.tunePage == Opt.Page.PICTURE && state.tryNight);
        if (tuning) tryOut(now);
        else if (!PdcReader.pdcWindow()) setPdcSnapshot(PdcSnapshot.EMPTY);
        state.wheelAngle = (float) Math.atan((tuning && state.tuneView == TileKind.KERB ? 0 : renderer.steering.angles().curvaturePerMm) * com.drivehub.kamera.steering.VehicleGeometry.MG4.wheelbaseMm);
        state.kerbFront = renderer.kerbCm(true); state.kerbRear = renderer.kerbCm(false);
        double seconds = idleMs == 0 ? 0 : Math.min(1, (now - idleMs) / 1000.0);
        idleMs = now;
        controller.rolled(still && exact == 0 ? 0 : exact, frame.steeringAvailable ? frame.wheels.curvaturePerMm : Double.NaN, seconds);
        renderer.watchKerb(controller.wantKerb());
        if (player && replay != null) replayed();
        state.film = FilmMaker.share(); state.filmWaits = FilmMaker.waiting();
        int told = FilmMaker.news();
        if (told > 0) { state.toast = told == 1 ? state.french ? "Ton film est dans l’album" : "Your film is in the album" : told == 3 ? state.french ? "Film perdu : pas de clé USB" : "Film lost: no USB stick" : state.french ? "Le film n’a pas pu être fait" : "The film could not be made"; if (state.screen == MosaicState.Screen.VIDEOS && state.tab == 3) list(3); }
        align();
        boolean again = controller.idle((float) seconds);
        again |= controller.nearest(sensors.spatialLevels(), sensors.frontSpatialLevels(), kmh, (float) seconds);
        again |= controller.corner(tuning || !frame.steeringAvailable ? Double.NaN : frame.wheels.curvaturePerMm, kmh, (float) seconds);
        if (tuning) state.corner = renderer.corner();
        renderer.setTouching(state.cornerGap < 3);
        if (again) plan();
        state.cross = state.reversing && !player ? PdcReader.crossing() : 0;
        renderer.setNear(state.rearCm, state.frontCm, state.kerbRight);
        renderer.setZoom(state.zoomCm, state.zoomFront, state.zoomSide);
    }

    /** Speed with decimals: from the car if it has one, else from the ground beside the doors, else what the whole number usually hides. */
    private double pace(float kmh, boolean reversing, boolean player) {
        boolean walking = Float.isFinite(kmh) && kmh >= 1 && kmh <= 7 && !player;
        renderer.measureRoll(reversing ? -kmh : kmh, walking && !fine.active() && (state.park != null || !step.known()));
        if (!Float.isFinite(kmh) || player) return kmh;
        double own = fine.kmh(kmh), seen = renderer.rollKmh();
        if (walking) {
            if (fine.active()) step.feed(kmh, own); else if (Double.isFinite(seen)) step.feed(kmh, seen);
            if (step.news()) { prefs.edit().putString(KEY_STEP, step.format()).apply(); com.drivehub.kamera.dev.DevRuntimeLog.add("Vitesse", "arrondi du compteur " + step.format() + (fine.active() ? " (voiture)" : " (caméras)")); }
        }
        if (fine.active()) return own;
        return walking && Double.isFinite(seen) ? Math.max(kmh - 0.6, Math.min(kmh + 1.1, Math.abs(seen))) : step.best(kmh);
    }
    private static final String KEY_STEP = "speedStep";
    private final com.drivehub.kamera.helper.vehiclesensors.SpeedStep step;

    /** Speed and wheels as they were when this was filmed. */
    private void replayed() {
        double at = replay.position();
        int i = 0;
        while (i + 1 < replayBegins.length && replayBegins[i + 1] <= at) i++;
        float[] then = replayTraces == null || i >= replayTraces.length || replayTraces[i] == null ? null : replayTraces[i].at(replayStarts[i] + Math.round((at - replayBegins[i]) * 1000));
        state.kmh = then == null ? Float.NaN : Math.abs(then[0]); state.gear = then == null ? 0 : Math.round(then[2]);
        renderer.setSpeedKmh(then == null || !replay.playing() ? 0 : then[0]);
        if (then != null) renderer.steering.setSolution(wheel.solve(then[1]), false);
    }
    private com.drivehub.kamera.fun.DriveTrace[] replayTraces;
    private double[] replayBegins = {0}, replaySeconds = {0};
    private long[] replayStarts = {0};
    private java.io.File[] replayFiles = {};

    /** The cameras were turned by hand: work the picture out again, always for the latest touch only. */
    private String aligned = "";
    private boolean aligning;
    private void align() {
        String wanted = (state.alignOff ? "off" : "") + state.align.format();
        if (aligned.equals(wanted) || aligning || !source.ready) return;
        aligned = wanted; aligning = true;
        boolean off = state.alignOff;
        MODELS.execute(() -> {
            MosaicRenderer.Surroundings next = null;
            try { CalibrationStore store = CalibrationStore.get(getContext()); next = MosaicRenderer.quick(off ? store.loadUntouched() : store.loadVehicle()); }
            catch (java.io.IOException | RuntimeException absent) { Log.w("Mosaic", "Alignment", absent); }
            MosaicRenderer.Surroundings ready = next;
            main.post(() -> { aligning = false; if (ready != null) renderer.realign(ready); });
        });
    }

    /** Next to the settings the car stands still: a wheel angle and an obstacle to look at. */
    private void tryOut(long now) {
        com.drivehub.kamera.steering.SteeringModel.Solution turned = wheel.fromCurvature(state.tryWheel * (state.tunePage == Opt.Page.MARKS ? 0.00005 : 0.00012));
        renderer.steering.setSolution(turned, true, state.tuneView == TileKind.FRONT ? com.drivehub.kamera.steering.WheelGuides.Direction.FORWARD : com.drivehub.kamera.steering.WheelGuides.Direction.REVERSE);
        renderer.setGuides(state.tunePage == Opt.Page.PATHS && controller.tune.on(Opt.GUIDES), UiPrefs.getParkingGuideWidthMm(prefs));
        int cm = state.tunePage == Opt.Page.ZOOM ? state.tryCm : 110, level = 1;
        while (level < 9 && com.drivehub.kamera.parking.PdcDistanceTable.cmForLevel(level) < cm) level++;
        trial = new PdcSnapshot(new int[]{0, 0, level, level}, cm, 0, now);
        setPdcSnapshot(trial);
    }

    /** Feeds the parking help: how far the car rolled since last time and with which wheel angle. */
    private void park(double kmh, SteeringGuidance.Frame frame, long now) {
        double seconds = parkMs == 0 ? 0 : (now - parkMs) / 1000.0;
        parkMs = now;
        if (state.park == null) { parkPhase = null; return; }
        com.drivehub.kamera.park.GroundPatch here = controller.takeHere();
        if (here != null) FILES.execute(() -> { double[] place = controller.way().locate(here); main.post(() -> controller.way().begin(place)); });
        controller.drive(kmh, frame.steeringAvailable ? frame.wheels.curvaturePerMm : Double.NaN, seconds);
        LineFinder.Result found = renderer.takeLines();
        if (found != null) controller.lines(found);
        if (now - linesMs > 200) { LineFinder.Request wanted = controller.wantLines(); if (wanted != null) { renderer.findLines(wanted); linesMs = now; } }
        boolean stop = state.park.brake() || state.park.obstacle();
        if (parkPhase != null && (stop && !parkStop || state.park.phase() != parkPhase)) beep(stop);
        if (state.park.phase() != parkPhase) Log.i("Mosaic", "park " + state.park.phase() + " " + state.park.distance() + " m, " + kmh + " km/h");
        parkStop = stop; parkPhase = state.park.phase();
    }
    private void beep(boolean stop) {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 70);
            tone.startTone(stop ? android.media.ToneGenerator.TONE_PROP_BEEP2 : android.media.ToneGenerator.TONE_PROP_BEEP, stop ? 220 : 90);
        } catch (RuntimeException silent) { Log.w("Mosaic", "No tone", silent); }
    }

    private final Runnable tick = new Runnable() {
        private int count;
        @Override public void run() {
            if (!resumed) return;
            followVehicle();
            if (lastContext != renderer.contextGeneration) { lastContext = renderer.contextGeneration; failed = false; }
            if (renderer.error != null && !failed) { failed = true; Log.e("Mosaic", "Renderer failed: " + renderer.error); stopSource(); }
            if (surfaceReady && !blocked && !failed) startSource();
            if (!timed && renderer.allMs != 0) { timed = true; com.drivehub.kamera.dev.DevRuntimeLog.add("Ouverture", "première image " + (renderer.firstMs - openedMs) + " ms, quatre caméras " + (renderer.allMs - openedMs) + " ms" + (RecordingService.isRunning() ? ", dashcam en marche" : "")); }
            boolean live = SystemClock.elapsedRealtime() - renderer.lastDrawElapsedMs <= 500 && source.ready;
            CameraHandoffController.ready("mosaic", live && !blocked && !failed && renderer.freshMask != 0, handoff);
            state.cameras = live ? renderer.displayMask : 0;
            if (replay != null) { state.replayAt = replay.position(); state.playing = replay.playing(); }
            state.message = replay == null ? message() : replay.error == null ? "" : state.french ? "Cette vidéo ne peut pas être lue ici" : "This video cannot be played here";
            if (!state.toast.equals(shownToast)) { shownToast = state.toast; toastUntil = SystemClock.elapsedRealtime() + TOAST_MS; }
            if (!shownToast.isEmpty() && SystemClock.elapsedRealtime() > toastUntil) state.toast = shownToast = "";
            journalPace(false);
            overlay.invalidate();
            main.postDelayed(this, state.park != null ? PARK_MS : CHROME_MS);
        }
    };

    private String message() {
        boolean fr = state.french;
        if (blocked) return fr ? "La caméra d’origine est active" : "The original camera is active";
        if (failed) return fr ? "Affichage impossible, referme et rouvre l’app" : "Display failed, close and reopen the app";
        if (calibrationMissing) return fr ? "Calibration de la voiture introuvable" : "Vehicle calibration not found";
        return state.cameras == 0 ? fr ? "Ouverture des caméras…" : "Opening cameras…" : "";
    }

    private void plan() {
        if (overlay.getWidth() == 0) return;
        int[][] cells = state.zoomed >= 0 ? new int[][]{chrome.fullCell(state)} : chrome.cells(state);
        TileKind[] kinds = new TileKind[cells.length];
        for (int i = 0; i < kinds.length; i++) kinds[i] = state.kind(state.zoomed >= 0 ? state.zoomed : i);
        renderer.setPlan(new MosaicRenderer.Plan(kinds, cells, state.reversing || state.screen == MosaicState.Screen.TUNE, chrome.topSpanMm(state), chrome.topShiftMm(state)));
        gl.requestRender();
        overlay.invalidate();
    }

    // ---- videos ----
    private void loadAbsence() {
        FILES.execute(() -> {
            AbsenceReport report = ParkedGuard.load(getContext());
            VideoLibrary.Film film = report == null ? null : VideoLibrary.absence(ParkedGuard.folder(getContext()), report.from, report.to);
            main.post(() -> {
                absence = film;
                state.absence = report;
                if (report == null || !prefs.getBoolean(ParkedGuard.KEY_NEW, false) || RecordingService.isSurveillanceActive(getContext())) return;
                prefs.edit().putBoolean(ParkedGuard.KEY_NEW, false).apply();
                // Never in the way of a manoeuvre.
                if (state.reversing || state.park != null) { state.unseen = report.notable(); return; }
                controller.returned(report);
                plan();
            });
        });
    }
    private void openVideos(int tab) {
        controller.openVideos(tab);
        if (tab > 0) list(tab);
    }
    /** Reads the stick again; whatever was marked is forgotten. */
    private void list(int tab) {
        FILES.execute(() -> {
            java.util.List<VideoLibrary.Film> found = tab == 3 ? VideoLibrary.album(getContext()) : VideoLibrary.scan(getContext(), tab == 2);
            VideosPanel.Clip[] cards = new VideosPanel.Clip[found.size()];
            for (int i = 0; i < cards.length; i++) cards[i] = VideoLibrary.card(found.get(i));
            main.post(() -> { if (state.tab != tab) return; films = found; controller.clips(cards); overlay.invalidate(); });
        });
    }
    /** Lock, unlock or delete what the controller says; the list is read again afterwards. */
    private void keep(boolean delete) {
        java.util.List<VideoLibrary.Film> these = new java.util.ArrayList<>();
        for (int i : controller.chosen()) if (i < films.size()) these.add(films.get(i));
        boolean lock = controller.wantLock();
        int tab = state.tab;
        if (delete && state.screen == MosaicState.Screen.REPLAY) { controller.back(); closeReplay(); }
        FILES.execute(() -> {
            int failed = 0;
            for (VideoLibrary.Film f : these) {
                if (delete && f.locked) continue;
                if (!(delete ? ClipKeeper.delete(f.folder(), f.files) : ClipKeeper.lock(f.folder(), f.files, lock))) failed++;
            }
            int bad = failed;
            java.util.List<VideoLibrary.Film> found = tab == 3 ? VideoLibrary.album(getContext()) : VideoLibrary.scan(getContext(), tab == 2);
            VideosPanel.Clip[] cards = new VideosPanel.Clip[found.size()];
            for (int i = 0; i < cards.length; i++) cards[i] = VideoLibrary.card(found.get(i));
            main.post(() -> {
                String watching = state.watched >= 0 && state.watched < films.size() ? films.get(state.watched).id : "";
                films = found; controller.clips(cards);
                state.watched = -1;
                for (int i = 0; i < cards.length; i++) if (cards[i].id.equals(watching)) state.watched = i;
                state.picking = false;
                state.toast = bad > 0 ? state.french ? "Impossible pour " + bad + " vidéo" + (bad > 1 ? "s" : "") + " : clé retirée ou séquence en cours" : "Not possible for " + bad + ": stick gone or still recording"
                        : delete ? state.french ? "Supprimé" : "Deleted" : lock ? state.french ? "Verrouillé : jamais effacé tout seul" : "Locked: never deleted by itself" : state.french ? "Déverrouillé" : "Unlocked";
                plan();
            });
        });
    }
    private void openCard(int index) {
        if (state.tab == 3) { if (index < films.size()) openViewer(films.get(index)); return; }
        if (state.tab > 0) {
            state.watched = index;
            if (index < films.size()) watch(films.get(index), 0, VideosPanel.time(state, films.get(index).at), new long[0]);
            return;
        }
        state.watched = -1;
        AbsenceReport.Event e = state.absence.ranked()[index];
        if (absence == null) { state.toast = state.french ? "La vidéo n’est plus sur la clé, il reste la photo" : "The video is gone, only the picture is left"; return; }
        renderer.orbit.look(e.side);
        java.util.List<Long> knocks = new java.util.ArrayList<>();
        for (AbsenceReport.Event k : state.absence.ranked()) if (k.shock) knocks.add(k.at);
        long[] marks = new long[knocks.size()];
        for (int i = 0; i < marks.length; i++) marks[i] = knocks.get(i);
        watch(absence, e.at - 4000, VideosPanel.time(state, e.at) + " · " + AbsenceReport.side(e.side, state.french), marks);
    }
    // ---- films and pictures of the album, above everything ----
    private FrameLayout viewer;
    private android.widget.VideoView player;
    private void openViewer(VideoLibrary.Film f) {
        closeViewer();
        viewer = new FrameLayout(getContext());
        viewer.setBackgroundColor(0xFF000000);
        viewer.setOnClickListener(v -> closeViewer());
        LayoutParams middle = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, android.view.Gravity.CENTER);
        if (f.sort == 1) {
            player = new android.widget.VideoView(getContext());
            player.setZOrderOnTop(true);
            player.setAudioFocusRequest(android.media.AudioManager.AUDIOFOCUS_NONE);
            player.setOnPreparedListener(p -> p.setLooping(true));
            player.setOnErrorListener((p, a, b) -> { closeViewer(); state.toast = state.french ? "Ce film ne peut pas être lu" : "This film cannot be played"; return true; });
            player.setVideoPath(f.files[0].getAbsolutePath());
            viewer.addView(player, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, android.view.Gravity.CENTER));
            player.start();
        } else {
            android.widget.ImageView image = new android.widget.ImageView(getContext());
            viewer.addView(image, middle);
            FILES.execute(() -> { android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(f.files[0].getAbsolutePath()); main.post(() -> image.setImageBitmap(b)); });
        }
        addView(viewer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        state.toast = state.french ? "Touche l’image pour revenir" : "Tap the picture to go back";
    }
    private void closeViewer() {
        if (viewer == null) return;
        if (player != null) { player.stopPlayback(); player = null; }
        removeView(viewer); viewer = null;
    }
    private void shoot() {
        TileKind kind = state.look == 1 ? TileKind.TOP : state.look == 2 ? TileKind.PLANET : state.look == 3 ? TileKind.GAME : TileKind.ORBIT;
        boolean phone = !state.phone.isEmpty() || controller.tune.on(Opt.WHERE);
        PictureTaker.take(renderer, kind, picture -> {
            byte[] jpeg = picture == null ? null : Album.jpeg(picture, 92);
            java.io.File file = Album.add(getContext(), kind == TileKind.PLANET ? "planete" : kind == TileKind.GAME ? "jeu" : "vue", jpeg);
            if (file != null && phone) PhoneAlert.picture(getContext(), kind == TileKind.PLANET ? "Mini planete" : "MG4Eye", file, null);
            main.post(() -> state.toast = file == null ? state.french ? "Pas de clé USB : photo non gardée" : "No USB stick: picture not kept" : phone ? state.french ? "Photo dans l’album et sur ton téléphone" : "Picture in the album and on your phone" : state.french ? "Photo dans l’album" : "Picture in the album");
        });
    }
    /** Closes the clip, waits for the stick and says when it may be pulled out. */
    private android.content.BroadcastReceiver ejected;
    private void eject() {
        forgetEject();
        ejected = new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, android.content.Intent i) {
                forgetEject();
                boolean safe = i.getBooleanExtra(RecordingService.EXTRA_USB_EJECT_SAFE_TO_REMOVE, false);
                state.toast = safe ? state.french ? "C’est bon : tu peux retirer la clé" : "Done: you can pull out the stick" : getResources().getString(i.getIntExtra(RecordingService.EXTRA_USB_EJECT_MESSAGE_RES, com.drivehub.kamera.R.string.settings_dashcam_storage_eject_unavailable_message));
                overlay.invalidate();
            }
        };
        androidx.core.content.ContextCompat.registerReceiver(getContext(), ejected, new android.content.IntentFilter(RecordingService.ACTION_USB_EJECT_READY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        state.toast = state.french ? "Je termine la vidéo, attends…" : "Finishing the clip, please wait…";
        RecordingService.requestUsbEject(getContext());
    }
    private void forgetEject() { if (ejected != null) { getContext().unregisterReceiver(ejected); ejected = null; } }

    /** Draws when a camera has something new, not sixty times a second: the recorder needs the machine as well. */
    private final BirdseyeFramePacing pacing = new BirdseyeFramePacing();
    private final long[] newestUs = new long[4], askedUs = new long[4];
    private long askedAtUs, paceMs;
    private boolean pacingOn;
    private final android.view.Choreographer.FrameCallback onFrame = new android.view.Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            if (!pacingOn) return;
            android.view.Choreographer.getInstance().postFrameCallback(this);
            if (!BirdseyeNative.latest(source.owner, newestUs)) return;
            long now = BirdseyeNative.clockUs();
            if (!pacing.shouldDraw(newestUs, askedUs, now, askedAtUs)) return;
            System.arraycopy(newestUs, 0, askedUs, 0, 4); askedAtUs = now;
            gl.requestRender();
        }
    };
    private void live(boolean on) {
        if (on == pacingOn) return;
        pacingOn = on;
        android.view.Choreographer.getInstance().removeFrameCallback(onFrame);
        if (on) { pacing.reset(); java.util.Arrays.fill(askedUs, 0); renderer.restartPace(); paceMs = SystemClock.elapsedRealtime(); android.view.Choreographer.getInstance().postFrameCallback(onFrame); }
    }
    /** Recordings bring their own rhythm; live pictures follow the cameras. */
    private void rhythm(boolean active) {
        boolean continuous = active && replay != null;
        gl.setRenderMode(continuous ? GLSurfaceView.RENDERMODE_CONTINUOUSLY : GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        live(active && !continuous);
    }
    private void journalPace(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!pacingOn || !force && now - paceMs < 10_000) return;
        paceMs = now;
        String line = renderer.pace();
        if (!line.isEmpty()) com.drivehub.kamera.dev.DevRuntimeLog.add("Fluidité", line + (RecordingService.isRunning() ? ", dashcam en marche" : ", dashcam arrêtée") + ", " + (state.zoomed >= 0 ? "1 vue" : state.layout.size() + " vues") + ", " + state.scene.id);
    }

    private void film() {
        if (replay == null || replayFiles.length == 0) return;
        TileKind kind = state.replayFlat || state.look == 0 ? TileKind.ORBIT : state.look == 1 ? TileKind.TOP : state.look == 2 ? TileKind.PLANET : TileKind.GAME;
        boolean on = FilmMaker.start(getContext(), replayFiles, replaySeconds, kind, renderer.orbit.values(), controller.tune, UiPrefs.getBirdseyeCarColor(prefs), MosaicRenderer.ready());
        state.toast = on ? state.french ? "Je prépare ton film, tu peux continuer" : "Making your film, carry on" : state.french ? "Un film est déjà en préparation" : "Another film is being made";
    }

    /** @param from wall clock, 0 for the beginning */
    private void watch(VideoLibrary.Film film, long from, String title, long[] marks) {
        closeReplay();
        FILES.execute(() -> {
            double[] seconds = new double[film.files.length], begins = new double[film.files.length];
            long[] starts = new long[film.files.length];
            com.drivehub.kamera.fun.DriveTrace[] traces = new com.drivehub.kamera.fun.DriveTrace[film.files.length];
            double start = 0, sum = 0;
            float[] at = new float[marks.length];
            for (int i = 0; i < seconds.length; i++) {
                seconds[i] = VideoLibrary.seconds(film.files[i]);
                long begin = VideoLibrary.start(film.files[i]);
                begins[i] = sum; starts[i] = begin; traces[i] = VideoLibrary.trace(getContext(), film.files[i]);
                if (from >= begin) start = sum + Math.min(seconds[i], (from - begin) / 1000.0);
                for (int k = 0; k < marks.length; k++) if (marks[k] >= begin) at[k] = (float) (sum + Math.min(seconds[i], (marks[k] - begin) / 1000.0));
                sum += seconds[i];
            }
            double first = start, length = sum;
            main.post(() -> {
                if (!resumed || state.screen != MosaicState.Screen.VIDEOS) return;
                if (length < 0.5) { state.toast = state.french ? "Vidéo illisible" : "Unreadable video"; return; }
                replayFiles = film.files; replaySeconds = seconds; replayBegins = begins; replayStarts = starts; replayTraces = traces;
                replay = new ReplaySource(film.files, seconds, first);
                source.replay = replay;
                controller.play(title, first, length, at);
                renderer.invalidateFrames();
                rhythm(true);
                plan();
            });
        });
    }
    private void closeReplay() {
        if (replay == null) return;
        source.replay = null;
        replay.close(); replay = null;
        rhythm(resumed && source.active);
        renderer.invalidateFrames();
        plan();
    }
    private android.graphics.Bitmap picture(String name) {
        android.graphics.Bitmap b = pictures.get(name);
        if (b == null && asked.add(name)) FILES.execute(() -> {
            android.graphics.Bitmap loaded = VideoLibrary.picture(name, ParkedGuard.folder(getContext()));
            main.post(() -> { asked.remove(name); if (loaded != null) { pictures.put(name, loaded); overlay.invalidate(); } else asked.add(name); });
        });
        return b;
    }

    // ---- cameras ----
    private long openedMs;
    private boolean timed;
    private void startSource() {
        if (!surfaceReady || blocked || task != null && !task.isDone()) return;
        handoff = CameraHandoffController.generation();
        int token = ++generation;
        source.active = true;
        renderer.invalidateFrames();
        CalibrationStore store = CalibrationStore.get(getContext());
        String[] used = {null};
        MosaicRenderer.Surroundings known = MosaicRenderer.ready();
        if (known != null) {
            renderer.setSurroundings(known);
            source.ready = true;
            rhythm(true);
        }
        long[] nextMs = {0}, nextCalibrationMs = {0};
        if (!modelRequested) {
            modelRequested = true;
            MODELS.execute(() -> {
                try { renderer.setModel(RivelaAssets.model(getContext().getAssets())); }
                catch (Exception | OutOfMemoryError error) { modelRequested = false; Log.w("Mosaic", "Car model unavailable, cameras keep working", error); }
            });
        }
        task = IO.scheduleWithFixedDelay(() -> {
            if (generation != token || !source.active) return;
            long now = SystemClock.elapsedRealtime();
            if (now < nextMs[0]) return;
            nextMs[0] = now + (renderer.displayMask == 15 ? CALM_MS : EAGER_MS);
            // Cameras first: whatever else has to be worked out goes on while they start.
            // One failing camera must not stop the others.
            for (int i = 0; i < 4 && generation == token && source.active; i++) {
                try { BirdseyeNative.attach(source.owner, i); }
                catch (RuntimeException error) { Log.w("Mosaic", "Camera " + i, error); }
            }
            if (used[0] != null && now < nextCalibrationMs[0]) return;
            nextCalibrationMs[0] = now + CALM_MS;
            try {
                BirdseyeCalibration calibration = store.loadVehicle();
                if (!calibration.sha256.equals(used[0])) {
                    MosaicRenderer.Surroundings around = MosaicRenderer.prepare(calibration);
                    if (generation != token) return;
                    if (used[0] == null) renderer.setSurroundings(around); else renderer.realign(around);
                    used[0] = calibration.sha256;
                }
                calibrationMissing = false;
                source.ready = true;
                main.post(() -> { if (generation == token) rhythm(true); });
            } catch (java.io.IOException | RuntimeException error) {
                if (used[0] == null) calibrationMissing = true;
                Log.w("Mosaic", "Calibration: " + error.getMessage());
            }
        }, 0, EAGER_MS, TimeUnit.MILLISECONDS);
    }
    private void stopSource() {
        generation++;
        source.active = source.ready = false;
        rhythm(false);
        renderer.invalidateFrames();
        if (task != null) { task.cancel(false); task = null; }
        IO.execute(() -> BirdseyeNative.detach(source.owner));
    }

    private static final class Source implements MosaicRenderer.Frames {
        final int owner;
        volatile boolean active, ready;
        /** While set, a recording takes the place of the live pictures. */
        volatile ReplaySource replay;
        Source(int owner) { this.owner = owner; }
        @Override public long copy(int camera, ByteBuffer output, long afterUs) { ReplaySource r = replay; return r != null ? r.copy(camera, output, afterUs) : allowed() ? BirdseyeNative.copy(owner, camera, output, afterUs) : 0; }
        @Override public long clockUs() { ReplaySource r = replay; return r != null ? r.clockUs() : BirdseyeNative.clockUs(); }
        @Override public boolean allowed() { return replay != null || active && ready && !CameraProbe.isOemCameraAccessBlocked(); }
    }

    // ---- touch and drawing ----
    @SuppressLint("ClickableViewAccessibility")
    private final class Chrome extends View {
        final AndroidPainter painter = new AndroidPainter();
        private final GestureDetector gestures;
        private final ScaleGestureDetector pinch;
        private int pressed = -1;
        private boolean onOrbit, sliding;
        private MosaicChrome.Hit started;

        Chrome(Context context) {
            super(context);
            setContentDescription(state.french ? "Caméras" : "Cameras");
            pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) { if (onOrbit) renderer.orbit.zoom(d.getScaleFactor()); return true; }
            });
            pinch.setQuickScaleEnabled(false);
            gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) {
                    state.grip = chrome.parkGrip(state, e.getX(), e.getY());
                    MosaicChrome.Hit hit = chrome.hit(state, e.getX(), e.getY());
                    started = hit; sliding = false;
                    pressed = hit.action == MosaicChrome.Action.CELL ? hit.index : -1;
                    onOrbit = pressed >= 0 && !state.editing && state.kind(pressed).spins();
                    return true;
                }
                // Buttons answer at once; only a camera cell waits for a possible second tap.
                @Override public boolean onSingleTapUp(MotionEvent e) { act(chrome.hit(state, e.getX(), e.getY())); return true; }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (pressed >= 0 && !state.editing) {
                        if (onOrbit && state.zoomed >= 0) renderer.orbit.reset();
                        if (controller.zoom(pressed)) plan();
                    }
                    return true;
                }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                    if (state.screen == MosaicState.Screen.TUNE && !onOrbit) {
                        MosaicChrome.Hit moved = started == null ? null : chrome.drag(state, started, b.getX());
                        if (moved != null) { controller.tap(moved, !sliding); sliding = true; plan(); }
                    } else if (state.park != null) {
                        if (state.grip != ParkPanel.Grip.NONE) controller.parkMoved(chrome.parkDrag(state, state.grip, -dx, -dy));
                        invalidate();
                    } else if (state.editing && state.choosing < 0 && pressed >= 0 && a != null
                            && Math.hypot(b.getX() - a.getX(), b.getY() - a.getY()) > 24 * getHeight() / 640f) {
                        state.dragging = pressed; state.dragX = b.getX(); state.dragY = b.getY(); invalidate();
                    } else if (onOrbit && b.getPointerCount() == 1 && !pinch.isInProgress()) renderer.orbit.rotate(-dx, -dy);
                    return true;
                }
            });
        }
        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { chrome.size(w, h); plan(); }
        @Override protected void onDraw(Canvas canvas) { painter.begin(canvas); chrome.draw(painter, state); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            pinch.onTouchEvent(e);
            gestures.onTouchEvent(e);
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) state.grip = ParkPanel.Grip.NONE;
            if (state.dragging >= 0 && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                int from = state.dragging;
                state.dragging = -1;
                MosaicChrome.Hit hit = chrome.hit(state, e.getX(), e.getY());
                if (action == MotionEvent.ACTION_UP && hit.action == MosaicChrome.Action.CELL) controller.swap(from, hit.index);
                plan();
            }
            return true;
        }
    }

    /** Shows the code for the phone; the page behind it is prepared aside. */
    private void share() {
        if (state.share != null) { state.share = null; return; }
        state.toast = state.french ? "Un instant…" : "One moment…";
        boolean fr = state.french;
        Context app = getContext().getApplicationContext();
        new Thread(() -> {
            MosaicState.Share s;
            try { s = com.drivehub.kamera.share.PhoneShare.open(app, fr); }
            catch (RuntimeException odd) { s = new MosaicState.Share(); s.problem = fr ? "Le partage n’a pas pu démarrer" : "Sharing could not start"; Log.w("MosaicView", "No sharing", odd); }
            MosaicState.Share found = s;
            main.post(() -> { state.toast = ""; if (state.screen == MosaicState.Screen.VIDEOS) state.share = found; overlay.invalidate(); });
        }, "PhoneShare").start();
    }

    private void act(MosaicChrome.Hit hit) {
        boolean hidden = hit.action == MosaicChrome.Action.WAKE;
        controller.touched();
        if (hidden || controller.tap(hit, true)) {
            if (hit.action == MosaicChrome.Action.TUNE_SET && controller.tune.on(Opt.WHERE) && state.channel.isEmpty()) state.channel = PhoneAlert.name(getContext());
            plan(); return;
        }
        switch (hit.action) {
            case CLOSE: host.close(); return;
            case SETTINGS: controller.openTune(state.tunePage); break;
            case TUNE_PAGE: host.settings(false); return;
            case TUNE_MORE: host.settings(true); return;
            case DASHCAM: controller.openTune(Opt.Page.DASHCAM); break;
            case CLIP_LOCK: keep(false); break;
            case CLIP_DELETE: keep(true); break;
            case TRAILER: com.drivehub.kamera.tow.TrailerRuntime.resetAligned(); state.trailerAsks = false; break;
            case SAVE_EVENT:
                if (state.rec == MosaicState.Rec.OFF) state.toast = state.french ? "Dashcam arrêtée : active-la dans les réglages" : "Dashcam is off: turn it on in settings";
                else { RecordingService.triggerEventSaveOrFutureOnly(getContext()); state.toast = state.french ? "Séquence et dossier sauvegardés" : "Saving this clip"; }
                break;
            case KERB: controller.toggleKerb(); break;
            case VIDEOS: openVideos(state.absence != null && state.absence.size() > 0 ? 0 : 1); break;
            case BACK: controller.back(); if (state.screen != MosaicState.Screen.REPLAY) closeReplay(); break;
            case TAB: openVideos(hit.index); break;
            case PAGE: controller.page(hit.index); break;
            case CARD: openCard(hit.index); break;
            case PLAY: if (replay != null) replay.play(!replay.playing()); break;
            case SKIP: if (replay != null) replay.seek(replay.position() + hit.index); break;
            case SEEK: if (replay != null) replay.seek(replay.length() * hit.index / 1000); break;
            case FLAT: state.replayFlat = !state.replayFlat; break;
            case EJECT: eject(); break;
            case SHOT: shoot(); break;
            case FILM: film(); break;
            case GLASS: controller.glass(); renderer.setGlass(state.glass); break;
            case SHARE: share(); break;
            case PHONE: state.phone = PhoneAlert.toggle(getContext()); state.toast = state.phone.isEmpty() ? state.french ? "Alertes téléphone coupées" : "Phone alerts off" : ""; break;
            case PARK_AGAIN: controller.wayAgain(); break;
            case PARK: controller.togglePark(); break;
            case PARK_KIND: controller.parkKind(); break;
            case PARK_SIDE: controller.parkSide(); break;
            case PARK_GO: controller.parkGo(); break;
            case ARRANGE: controller.startEditing(); break;
            case DONE: controller.leaveEditing(); followVehicle(); break;
            case SCENE: controller.editScene(MosaicScene.values()[hit.index]); break;
            case TEMPLATE: controller.template(MosaicTemplate.values()[hit.index]); break;
            case CHOICE: controller.choose(TileKind.values()[hit.index]); break;
            case DISMISS: state.choosing = -1; break;
            case CELL: if (!state.editing) return; state.choosing = hit.index; break;
            default: return;
        }
        plan();
    }
}
