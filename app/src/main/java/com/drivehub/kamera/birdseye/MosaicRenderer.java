package com.drivehub.kamera.birdseye;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.SystemClock;
import com.drivehub.kamera.mosaic.ExposureBalance;
import com.drivehub.kamera.mosaic.KerbFrame;
import com.drivehub.kamera.mosaic.Opt;
import com.drivehub.kamera.mosaic.TileKind;
import com.drivehub.kamera.mosaic.Tune;
import com.drivehub.kamera.park.LineFinder;
import com.drivehub.kamera.parking.PdcGeometry;
import com.drivehub.kamera.steering.WheelGuides;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Every view of the screen in one OpenGL surface. The four camera pictures are uploaded once per frame and shared by
 * all cells, so a second view of the same camera costs almost nothing.
 */
public final class MosaicRenderer implements GLSurfaceView.Renderer {
    /** One frame's worth of cells; replaced as a whole from the UI thread. */
    public static final class Plan {
        final TileKind[] kinds;
        final int[][] rects;
        final boolean reverse;
        /** Ground shown from top to bottom of the view from above, and how far its middle lies behind the car's; 0: usual framing. */
        final float topSpanMm, topShiftMm;
        public Plan(TileKind[] kinds, int[][] rects, boolean reverse) { this(kinds, rects, reverse, 0, 0); }
        public Plan(TileKind[] kinds, int[][] rects, boolean reverse, float topSpanMm, float topShiftMm) {
            this.topSpanMm = topSpanMm; this.topShiftMm = topShiftMm;
            if (kinds.length != rects.length) throw new IllegalArgumentException("One rectangle per view");
            this.kinds = kinds.clone(); this.rects = rects.clone(); this.reverse = reverse;
        }
    }

    /** Camera pictures: 720x480 UYVY, left/right/front/rear, one monotonic clock. */
    public interface Frames {
        /** Copies a picture newer than {@code afterUs} and returns its time, or 0. */
        long copy(int camera, ByteBuffer destination, long afterUs);
        long clockUs();
        boolean allowed();
    }

    /** Everything derived from one calibration. Immutable. */
    public static final class Surroundings {
        final RivelaScene scene;
        final com.drivehub.kamera.rivela.FisheyeCamera[] cameras;
        final MosaicGround flat;
        private MosaicGround bowl, planet;
        private Surroundings(BirdseyeCalibration calibration) {
            scene = new RivelaScene(calibration);
            scene.validateBowlLenses();
            cameras = new com.drivehub.kamera.rivela.FisheyeCamera[]{scene.camera(0), scene.camera(1), scene.camera(2), scene.camera(3)};
            flat = new MosaicGround(cameras, scene.car, RivelaScene.GUIDANCE_FLAT_MM);
        }
        /** Only what is looked at gets worked out: turning a camera has to answer at once. */
        synchronized MosaicGround bowl() { if (bowl == null) bowl = new MosaicGround(cameras, scene.car, ORBIT_FLAT_MM); return bowl; }
        synchronized MosaicGround planet() { if (planet == null) planet = MosaicGround.planet(cameras, scene.car); return planet; }
    }

    /** Flat ground around the car in the 3D view before the wall rises. */
    static final double ORBIT_FLAT_MM = 3200;
    private static final float[] FOG = {0.075f, 0.086f, 0.106f}, HAZE = {0.30f, 0.335f, 0.375f}, ZENITH = {0.19f, 0.22f, 0.26f};

    private final Frames frames;
    /** When the first and all four pictures were drawn since the last opening. */
    volatile long firstMs, allMs;
    private final ByteBuffer upload = ByteBuffer.allocateDirect(720 * 480 * 2).order(ByteOrder.nativeOrder());
    private final long[] capturedUs = new long[4];
    private final int[] textures = new int[5];
    /** The next picture goes where the graphics unit is not reading any more: otherwise both wait for each other. */
    private final int[] spare = new int[4];
    private final GuidelineAnimation guideAnimation;
    private final GuidelineFrame guideFrame = new GuidelineFrame();
    private final float[] projection = new float[16], view = new float[16], mvp = new float[16];

    public final MosaicOrbit orbit = new MosaicOrbit();
    public final WheelSteering steering = new WheelSteering();
    private volatile Plan plan;
    private volatile Surroundings surroundings;
    private volatile VehicleModel model;
    private volatile BirdseyeCarColor color = BirdseyeCarColor.PICCADILLY_BLUE;
    private volatile PdcGeometry pdc;
    private volatile boolean guides = true, bodyMask = true;
    private volatile int guideWidthMm = com.drivehub.kamera.steering.GuidelineWidth.DEFAULT_MM;
    private volatile float speedKmh;
    private volatile int resetGeneration;
    private volatile LineFinder.Request lineRequest;
    private volatile LineFinder.Result lineResult;
    private LineFinder lineFinder;
    private RivelaScene lineScene;
    private int appliedGeneration;

    public volatile int freshMask, displayMask, contextGeneration;
    public volatile long renderedFrames, lastDrawElapsedMs, lastDrawCpuUs;
    public volatile String error;

    private int spaceProgram, groundProgram, lensProgram, skyProgram, carProgram, skyBuffer, carBuffer, lensIndices, surfaceHeight;
    private Ground flatGround, orbitGround, planetGround;
    private Lens[] lenses = new Lens[0];
    private Plan lensPlan;
    private RivelaScene lensScene;
    private VehicleModel uploadedModel;
    private VehicleModel.Paint uploadedPaint;
    private ExposureBalance balance;
    private RivelaScene balanceScene;
    private float[] gains = {1, 1, 1, 1};
    private SoftBandPass bandPass;
    private WheelGuidePass guidePass;
    private boolean overlaysFailed;
    private long previousMs;
    private double rolling;
    private GroundMemory memory;
    private boolean memoryFailed;
    private int memoryProgram, footprint;
    private RivelaScene footprintScene;
    private final com.drivehub.kamera.park.GroundTracker tracker = new com.drivehub.kamera.park.GroundTracker();
    private volatile Tune tune;
    private volatile int zoomCm, nearRear, nearFront;
    private volatile boolean zoomFront, kerbRight = true, marksBehind, marksAhead;
    private volatile float zoomSide;
    private volatile boolean dim;
    private volatile com.drivehub.kamera.tow.TrailerEstimate.Frame trailer;
    private volatile com.drivehub.kamera.park.KerbFinder kerbFinder;
    private RivelaScene kerbScene;
    private volatile long kerbMs;
    private StreetPass street;
    private float[] streetEnds;
    /** Haze behind the 3D view instead of a black hole; darker at night. */
    private final float[] haze = new float[3], zenith = new float[3];
    private RivelaScene streetScene;
    private boolean streetFailed, nightFailed;
    private NightPass nightPass;
    /** Middle and height of the view from above, gliding towards what is wanted. */
    private double topX, topY, topSpan;
    private long topMs;
    private double night;
    private volatile int glass;
    private volatile boolean still, watchGround, measureRoll;
    private volatile double rollKmh = Double.NaN, reportedKmh;
    private volatile double crawlKmh;
    private double nowKmh, nowSeconds;
    private final com.drivehub.kamera.guard.LensCheck lensCheck = new com.drivehub.kamera.guard.LensCheck();
    private long lensMs;
    private volatile int lensPaceMs = 500;
    private int lensDue;
    private volatile int dirtyCamera = -1;

    private static final class Ground {
        final MosaicGround mesh;
        final int[] buffers = new int[2];
        Ground(MosaicGround mesh) { this.mesh = mesh; }
    }
    private static final class Lens {
        final MosaicCamera camera;
        final int[] buffer = new int[1];
        Lens(MosaicCamera camera) { this.camera = camera; }
    }

    public MosaicRenderer(Frames frames) { this(frames, GuidelineAnimation.DURATION_MS); }
    MosaicRenderer(Frames frames, long guideDurationMs) {
        this.frames = frames;
        guideAnimation = new GuidelineAnimation(guideDurationMs);
    }

    public void setPlan(Plan plan) { this.plan = plan; }
    public void setModel(VehicleModel model) { this.model = model; }
    public void setCarColor(BirdseyeCarColor color) { this.color = color == null ? BirdseyeCarColor.PICCADILLY_BLUE : color; }
    public void setPdcGeometry(PdcGeometry pdc) { this.pdc = pdc; }
    public void setGuides(boolean enabled, int widthMm) {
        guides = enabled;
        guideWidthMm = com.drivehub.kamera.steering.GuidelineWidth.validOrDefault(widthMm);
    }
    /** The rear bumper mask was drawn from real MG4 pictures; other sources can turn it off. */
    public void setBodyMask(boolean enabled) { bodyMask = enabled; }
    /** What the driver chose; without it the usual picture is drawn. */
    public void setTune(Tune tune) { this.tune = tune; }
    /** Obstacle the view from above comes closer to, in cm, 0 for the usual framing. */
    public void setZoom(int cm, boolean front, float side) { zoomFront = front; zoomSide = side; zoomCm = cm; }
    /** Nearest obstacles in cm, below 1 when there is none, and the side of the kerb view. */
    public void setNear(int rear, int front, boolean kerbRight) { nearRear = rear; nearFront = front; this.kerbRight = kerbRight; }
    /** Lines measured from the bumpers belong to a manoeuvre, not to the road. */
    public void setMarks(boolean behind, boolean ahead) { marksBehind = behind; marksAhead = ahead; }
    public void setTrailer(com.drivehub.kamera.tow.TrailerEstimate.Frame frame) { trailer = frame; }
    /** Body to kerb next to an axle in cm, 0 while nothing is certain. */
    public int kerbCm(boolean front) {
        com.drivehub.kamera.park.KerbFinder k = kerbFinder;
        double mm = k == null || SystemClock.elapsedRealtime() - kerbMs > 1500 ? Double.NaN : front ? k.front : k.rear;
        return mm > 0 ? (int) Math.max(1, Math.round(mm / 10)) : 0;
    }
    /** Measure this kerb although nobody looks at it: 1 right, -1 left, 0 only what is on screen. */
    public void watchKerb(int side) { kerbWatch = side; }
    private volatile int kerbWatch;
    /** Marks of the tyres, and how far the camera of the game swings out in a bend. */
    private final com.drivehub.kamera.fun.TireTrail trail = new com.drivehub.kamera.fun.TireTrail();
    private double swing;
    /** Called on the picture thread after a frame with all four cameras; may draw one view again with {@link #alone}. */
    public interface After { void drawn(MosaicRenderer renderer); }
    private volatile After after;
    private Surroundings lastAround;
    private int lastVisible, lastFresh;
    public void after(After next) { after = next; }
    /** One view into whatever is bound now, in the size given. */
    void alone(TileKind kind, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        float aspect = width / (float) height;
        if (kind == TileKind.PLANET) drawPlanet(lastAround, aspect, lastVisible);
        else if (kind == TileKind.TOP) drawTop(lastAround, aspect, plan, lastVisible, lastFresh);
        else drawOrbit(lastAround, aspect, kind == TileKind.GAME, lastVisible, lastFresh);
    }
    /** Next to the settings: the picture as dark as at night. */
    public void setDim(boolean dim) { this.dim = dim; }
    private int set(Opt o) { Tune t = tune; return t == null ? o.normal : t.get(o); }
    public void setSpeedKmh(float kmh) { speedKmh = Float.isFinite(kmh) ? Math.max(-60, Math.min(60, kmh)) : 0; }
    /** Look for painted lines in the next pictures; the answer is fetched with {@link #takeLines()}. */
    public void findLines(LineFinder.Request request) { lineRequest = request; }
    public LineFinder.Result takeLines() { LineFinder.Result r = lineResult; lineResult = null; return r; }
    public boolean wantsPixels(int camera) { return lightDue(camera) || lineRequest != null || lineFinder != null && lineFinder.wants(camera) || (watchGround || measureRoll) && camera < 2 || kerbDue(camera) || (lensDue >> camera & 1) != 0; }
    /** 0 solid, 1 see-through, 2 nearly gone. Pinching close in the 3D view does the same for a moment. */
    public void setGlass(int level) { glass = level; }
    /** The car reports no speed below about 0.3 km/h: the cameras then measure the movement themselves. */
    public void setStill(boolean reportedStill, boolean inGear) { still = reportedStill; watchGround = reportedStill && inGear; if (!watchGround) crawlKmh = 0; }
    /** Speed seen by the cameras while the car reports none; negative backwards. */
    public double crawlKmh() { return crawlKmh; }
    /** @param signedKmh what the car says, negative in reverse @param wanted compare it with the ground */
    public void measureRoll(double signedKmh, boolean wanted) { reportedKmh = signedKmh; measureRoll = wanted; if (!wanted) rollKmh = Double.NaN; }
    /** The same measured on the ground at walking pace, or NaN. */
    public double rollKmh() { return rollKmh; }
    /** Shorter only for trying it out: normally a dirty lens is judged over a minute of driving. */
    void setLensPace(int ms) { lensPaceMs = ms; }
    /** Camera with something on its lens, or -1. */
    public int dirtyCamera() { return dirtyCamera; }
    public void invalidateFrames() { resetGeneration++; freshMask = 0; displayMask = 0; }

    /** Worker thread: both ground surfaces for one calibration. */
    private static volatile Surroundings prepared;
    private static String preparedFor;
    /** Worked out once per calibration, usually at start-up, and kept for every later opening. */
    public static Surroundings prepare(BirdseyeCalibration calibration) { Surroundings s = quick(calibration); s.bowl(); return s; }
    /** Enough for the view from above. */
    public static synchronized Surroundings quick(BirdseyeCalibration calibration) {
        if (prepared == null || !calibration.sha256.equals(preparedFor)) { prepared = new Surroundings(calibration); preparedFor = calibration.sha256; }
        return prepared;
    }
    /** What an earlier opening or the start-up left ready, or null. */
    static Surroundings ready() { return prepared; }
    /** Another calibration of the same cameras: the pictures on screen stay. */
    void realign(Surroundings next) { surroundings = next; }
    public void setSurroundings(Surroundings prepared) { surroundings = prepared; invalidateFrames(); }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        flatGround = orbitGround = planetGround = null; spaceProgram = 0; lenses = new Lens[0]; lensPlan = null; uploadedModel = null; uploadedPaint = null;
        bandPass = null; guidePass = null; street = null; streetFailed = nightFailed = false; nightPass = null; memory = null; memoryFailed = false; footprintScene = null; overlaysFailed = false; error = null; previousMs = 0;
        guideAnimation.reset(); guideFrame.reset();
        Arrays.fill(capturedUs, 0); freshMask = displayMask = 0;
        try {
            groundProgram = GlPrograms.link(MosaicShaders.GROUND_VERTEX, MosaicShaders.GROUND_FRAGMENT);
            lensProgram = GlPrograms.link(MosaicShaders.LENS_VERTEX, MosaicShaders.LENS_FRAGMENT);
            skyProgram = GlPrograms.link(MosaicShaders.SKY_VERTEX, MosaicShaders.SKY_FRAGMENT);
            memoryProgram = GlPrograms.link(MosaicShaders.MEMORY_VERTEX, MosaicShaders.MEMORY_FRAGMENT);
            carProgram = GlPrograms.link(MosaicShaders.CAR_VERTEX, MosaicShaders.CAR_FRAGMENT);
            int[] b = new int[4];
            GLES20.glGenBuffers(4, b, 0);
            footprint = b[3];
            skyBuffer = b[0]; carBuffer = b[1]; lensIndices = b[2];
            store(GLES20.GL_ARRAY_BUFFER, skyBuffer, floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}), 32);
            short[] idx = MosaicCamera.indices();
            store(GLES20.GL_ELEMENT_ARRAY_BUFFER, lensIndices, shorts(idx), idx.length * 2);
            GLES20.glGenTextures(5, textures, 0);
            GLES20.glGenTextures(4, spare, 0);
            int filter = PackedUyvyShader.textureFilter();
            for (int k = 0; k < 9; k++) {
                int i = k < 4 ? k : k < 8 ? k - 4 : 4;
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + i);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, k < 4 ? spare[i] : textures[i]);
                int f = i < 4 ? filter : GLES20.GL_LINEAR;
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, f);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, f);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                if (i < 4) GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 360, 480, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            }
            GlPrograms.check();
        } catch (RuntimeException e) { error = String.valueOf(e.getMessage()); }
        finally { contextGeneration++; }
    }

    @Override public void onSurfaceChanged(GL10 gl, int width, int height) { surfaceHeight = height; }

    @Override public void onDrawFrame(GL10 gl) {
        long start = System.nanoTime();
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        GLES20.glClearColor(0.031f, 0.037f, 0.047f, 1);
        GLES20.glDepthMask(true);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        Plan p = plan;
        Surroundings around = surroundings;
        if (error != null || p == null || around == null) return;
        RivelaScene flat = around.scene;
        try {
            int generation = resetGeneration;
            if (generation != appliedGeneration) { Arrays.fill(capturedUs, 0); appliedGeneration = generation; trail.clear(); swing = 0; }
            if (balanceScene != flat) {
                balance = new ExposureBalance(around.cameras, flat.car);
                balanceScene = flat;
            }
            boolean allowed = frames.allowed();
            if (allowed) { lines(around); uploadCameras(around); }
            int fresh = 0, visible = 0, recent = 0;
            if (allowed && frames.allowed() && generation == resetGeneration) {
                long now = frames.clockUs();
                fresh = BirdseyeFrameHealth.freshMask(capturedUs, now);
                visible = BirdseyeFrameHealth.displayMask(capturedUs, now);
                recent = BirdseyeFrameHealth.guidanceMask(capturedUs, now);
            }
            if (fresh == 15) { gains = balance.update(); if (dim) { gains = gains.clone(); for (int i = 0; i < 4; i++) gains[i] *= 0.2f; } }
            night();
            animate(flat, recent);
            remember(around, nowKmh, nowSeconds, recent);
            if (lensPlan != p || lensScene != flat) rebuildLenses(p, flat);
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
            for (int i = 0; i < p.kinds.length; i++) {
                int[] r = p.rects[i];
                int y = surfaceHeight - r[1] - r[3];
                GLES20.glViewport(r[0], y, r[2], r[3]);
                GLES20.glScissor(r[0], y, r[2], r[3]);
                float aspect = r[2] / (float) Math.max(1, r[3]);
                if (p.kinds[i] == TileKind.TOP) drawTop(around, aspect, p, visible, fresh);
                else if (p.kinds[i] == TileKind.KERB) for (int end = 0; end < 2; end++) {
                    int[] q = KerbFrame.part(r, end == 0);
                    GLES20.glViewport(q[0], surfaceHeight - q[1] - q[3], q[2], q[3]);
                    GLES20.glScissor(q[0], surfaceHeight - q[1] - q[3], q[2], q[3]);
                    drawKerb(around, q[2] / (float) Math.max(1, q[3]), end == 0, visible);
                }
                else if (p.kinds[i] == TileKind.CORNER) drawCorner(around, aspect, corner, p.reverse, visible, r[3], true);
                else if (p.kinds[i] == TileKind.CORNERS) for (int k = 0; k < 4; k++) {
                    int w = r[2] / 2, h = r[3] / 2, left = r[0] + (k % 2) * (r[2] - w), low = surfaceHeight - r[1] - (k < 2 ? h : r[3]);
                    GLES20.glViewport(left, low, w, h);
                    GLES20.glScissor(left, low, w, h);
                    drawCorner(around, w / (float) Math.max(1, h), k, p.reverse, visible, h, false);
                }
                else if (p.kinds[i] == TileKind.ORBIT || p.kinds[i] == TileKind.GAME) drawOrbit(around, aspect, p.kinds[i] == TileKind.GAME, visible, fresh);
                else if (p.kinds[i] == TileKind.PLANET) drawPlanet(around, aspect, visible);
                else drawLens(lenses[i], p.kinds[i], flat, visible, recent, fresh);
            }
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
            After then = after;
            if (then != null && visible == 15) { after = null; lastAround = around; lastVisible = visible; lastFresh = fresh; then.drawn(this); }
            GlPrograms.check();
            freshMask = fresh; displayMask = visible;
            if (firstMs == 0 && visible != 0) firstMs = SystemClock.elapsedRealtime();
            if (allMs == 0 && visible == 15) allMs = SystemClock.elapsedRealtime();
            renderedFrames++;
            lastDrawElapsedMs = SystemClock.elapsedRealtime();
        } catch (RuntimeException e) { error = String.valueOf(e.getMessage()); freshMask = displayMask = 0; }
        lastDrawCpuUs = (System.nanoTime() - start) / 1000;
        count(lastDrawCpuUs);
    }

    private void uploadCameras(Surroundings around) {
        long nowMs = SystemClock.elapsedRealtime();
        // Twice a second while driving: a parked car always sees the same wall.
        if (Math.abs(speedKmh) > 3 && nowMs - lensMs > lensPaceMs) { lensMs = nowMs; lensDue = 15; }
        for (int i = 0; i < 4; i++) {
            upload.position(0);
            long captured = frames.copy(i, upload, capturedUs[i]);
            if (captured <= capturedUs[i]) continue;
            upload.position(0);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + i);
            int next = spare[i]; spare[i] = textures[i]; textures[i] = next;
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, next);
            GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, 360, 480, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, upload);
            calm(i);
            if (lightDue(i)) { balance.measure(i, upload); lightMs[i] = nowMs; }
            if (lineFinder != null) lineFinder.sample(i, upload);
            if ((watchGround || measureRoll) && i < 2) crawl(around, i, captured / 1000);
            if (kerbDue(i)) kerb(around, i);
            if ((lensDue >> i & 1) != 0) { lensDue &= ~(1 << i); lensCheck.sample(i, upload); if (lensDue == 0) dirtyCamera = lensCheck.dirty(); }
            capturedUs[i] = captured; uploaded[i]++;
        }
    }
    /** Counters for the journal: pictures taken over from each camera, and the work of the picture thread. */
    private final int[] uploaded = new int[4];
    private int drawn;
    private long drawUs, slowestUs, longestGapMs, countedMs, drawnMs;
    private void count(long cpuUs) {
        long now = SystemClock.elapsedRealtime();
        if (drawnMs != 0 && now - drawnMs < 5000) longestGapMs = Math.max(longestGapMs, now - drawnMs);
        drawnMs = now; drawn++; drawUs += cpuUs; slowestUs = Math.max(slowestUs, cpuUs);
        if (countedMs == 0) countedMs = now;
    }
    /** One line about the seconds since the last call, or empty. Rough on purpose: another thread reads it. */
    String pace() {
        long now = SystemClock.elapsedRealtime(), ms = now - countedMs;
        if (countedMs == 0 || drawn < 5 || ms < 500) return "";
        String s = "écran " + drawn * 10000L / ms / 10.0 + " images/s, caméras";
        for (int i : new int[]{0, 1, 2, 3}) s += " " + uploaded[i] * 10000L / ms / 10.0;
        s += " images/s, calcul " + drawUs / Math.max(1, drawn) / 100 / 10.0 + " ms (max " + slowestUs / 1000 + "), plus longue attente " + longestGapMs + " ms, nuit " + Math.round(night * 100) + " %";
        restartPace();
        return s;
    }
    void restartPace() { drawn = 0; drawUs = slowestUs = longestGapMs = drawnMs = countedMs = 0; Arrays.fill(uploaded, 0); }

    private void lines(Surroundings around) {
        if (lineFinder != null) {
            LineFinder.Result found = lineFinder.finish();
            if (found != null) lineResult = found;
        }
        LineFinder.Request wanted = lineRequest;
        if (wanted == null) return;
        if (lineScene != around.scene) { lineFinder = new LineFinder(around.cameras, around.scene.car); lineScene = around.scene; }
        lineFinder.start(wanted);
        lineRequest = null;
    }

    private void animate(RivelaScene scene, int recent) {
        long now = SystemClock.elapsedRealtime();
        double seconds = previousMs == 0 ? 0 : Math.min(0.1, (now - previousMs) / 1000.0);
        previousMs = now;
        double kmh = still ? crawlKmh : speedKmh;
        nowKmh = kmh; nowSeconds = seconds;
        double bend = steering.angles().curvaturePerMm;
        corner = com.drivehub.kamera.steering.BodyOutline.swinging(bend, corner);
        trail.move(kmh, bend * 1000, seconds);
        swing += ((Double.isFinite(bend) ? bend : 0) * 1000 * Math.min(1, Math.abs(kmh) / 12) * Math.signum(kmh) - swing) * Math.min(1, seconds * 2.5);
        rolling = WheelRoll.next(rolling, kmh, seconds);
        WheelSteering.Angles angles = steering.angles();
        WheelGuides.Direction direction = angles.guidanceDirection == null ? WheelGuides.Direction.REVERSE : angles.guidanceDirection;
        boolean cameraReady = (recent & (direction == WheelGuides.Direction.FORWARD ? 4 : 8)) != 0;
        guideAnimation.update(guides, angles.guidanceAvailable && cameraReady, direction, now);
        int style = set(Opt.STYLE);
        guideFrame.update(angles, style == 0 ? WheelGuides.Style.LINES : style == 1 ? WheelGuides.Style.OUTER_LINES : WheelGuides.Style.SIMPLE, guideWidthMm,
                set(Opt.GEOMETRY) == 0 ? WheelGuides.Geometry.AXLES : WheelGuides.Geometry.FRONT_BUMPER, direction, guideAnimation);
    }

    /** Dark ground asks for more light; one passing lamp does not switch it. */
    private void night() {
        int mode = set(Opt.NIGHT);
        double dark = mode == 0 ? 0 : mode == 2 ? 1 : Math.max(0, Math.min(1, (52 - balance.brightness() * (dim ? 0.2 : 1)) / 26));
        night += (dark - night) * Math.min(1, nowSeconds * (mode != 1 ? 8 : dark > night ? 0.8 : 3));
    }
    private float lift() { return (float) (night * set(Opt.NIGHT_POWER) * 1.25); }

    /** Grain is averaged away before it gets brightened. */
    private void calm(int camera) {
        if (nightFailed) return;
        if (night * set(Opt.NIGHT_POWER) < 0.15) { if (nightPass != null) nightPass.forget(); return; }
        try {
            if (nightPass == null) nightPass = new NightPass(PackedUyvyShader.textureFilter());
            disableAttributes();
            nightPass.add(camera, textures[camera], (float) night);
        } catch (RuntimeException optional) { nightFailed = true; nightPass = null; GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); while (GLES20.glGetError() != GLES20.GL_NO_ERROR) { } }
    }
    private int picture(int camera) { return nightPass == null ? textures[camera] : nightPass.picture(camera, textures[camera]); }

    private final long[] lightMs = new long[4];
    private boolean lightDue(int camera) { return SystemClock.elapsedRealtime() - lightMs[camera] >= 300; }

    private boolean kerbDue(int camera) {
        Plan p = plan;
        if (p == null || SystemClock.elapsedRealtime() - kerbMs < 180) return false;
        if (kerbWatch != 0) return camera == (kerbWatch > 0 ? 1 : 0);
        if (camera != (kerbRight ? 1 : 0) || set(Opt.KERB_CM) == 0) return false;
        for (TileKind k : p.kinds) if (k == TileKind.KERB) return true;
        return false;
    }
    private void kerb(Surroundings around, int camera) {
        if (kerbFinder == null || kerbScene != around.scene) { kerbFinder = new com.drivehub.kamera.park.KerbFinder(around.cameras, around.scene.car); kerbScene = around.scene; }
        kerbFinder.sample(camera == 1, upload);
        kerbMs = SystemClock.elapsedRealtime();
    }

    private void crawl(Surroundings around, int camera, long taken) {
        long now = SystemClock.elapsedRealtime();
        tracker.prepare(around.cameras, around.scene.car);
        tracker.expect(watchGround ? 0 : reportedKmh, steering.angles().curvaturePerMm);
        tracker.sample(camera, upload, taken, now);
        if (watchGround) crawlKmh = tracker.kmh(now); else rollKmh = tracker.rolling(now);
    }

    private void remember(Surroundings around, double kmh, double seconds, int recent) {
        if (memoryFailed) return;
        try {
            if (memory == null) memory = new GroundMemory();
            boolean slow = memory.move(kmh, steering.angles().curvaturePerMm, seconds);
            if (!slow || recent != 15 || !memory.due()) return;
            flatGround = ground(around.flat, flatGround);
            RivelaScene scene = around.scene;
            // The first rings of the ground mesh: about a metre around the body.
            memory.remember(scene.car, m -> drawGround(flatGround, scene, m, recent, true));
            GLES20.glClearColor(0.031f, 0.037f, 0.047f, 1);
        } catch (RuntimeException optional) {
            memoryFailed = true;
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            for (int i = 0; i < 16 && GLES20.glGetError() != GLES20.GL_NO_ERROR; i++) { }
            android.util.Log.w("Mosaic", "No ground memory", optional);
        }
    }

    /** How solid the car is drawn; the top view follows the chosen setting, the 3D view also the pinch. */
    private float solid(boolean threeD) {
        float chosen = glass == 2 ? 0.12f : glass == 1 ? 0.45f : 1;
        return threeD ? Math.min(chosen, 1 - 0.85f * orbit.close()) : chosen;
    }

    private void drawMemory(RivelaScene scene, float[] matrix, float solid) {
        if (memory == null || memoryFailed || solid > 0.99f) return;
        if (footprintScene != scene) {
            float x0 = (float) (scene.car.centerX - scene.car.width / 2 + 40), x1 = (float) (scene.car.centerX + scene.car.width / 2 - 40), y0 = (float) scene.car.front() + 40, y1 = (float) scene.car.rear() - 40;
            store(GLES20.GL_ARRAY_BUFFER, footprint, floats(new float[]{x0, y0, x1, y0, x0, y1, x1, y1}), 32);
            footprintScene = scene;
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDisable(GLES20.GL_BLEND); GLES20.glDisable(GLES20.GL_CULL_FACE);
        disableAttributes();
        GLES20.glUseProgram(memoryProgram);
        memory.bind();
        float[] at = memory.lookup(scene.car);
        GLES20.glUniform1i(uniform(memoryProgram, "tex"), 5);
        GLES20.glUniformMatrix4fv(uniform(memoryProgram, "uMvp"), 1, false, matrix, 0);
        GLES20.glUniform3f(uniform(memoryProgram, "uU"), at[0], at[1], at[2]);
        GLES20.glUniform3f(uniform(memoryProgram, "uV"), at[3], at[4], at[5]);
        GLES20.glUniform3fv(uniform(memoryProgram, "uFog"), 1, FOG, 0);
        GLES20.glUniform1f(uniform(memoryProgram, "uShade"), solid);
        GLES20.glUniform1f(uniform(memoryProgram, "uNight"), lift());
        GLES20.glUniform1f(uniform(memoryProgram, "uCrisp"), set(Opt.CONTRAST) * 0.45f);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, footprint);
        attribute(memoryProgram, "aPos", 2, 8, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        disableAttributes();
    }

    private void drawTop(Surroundings around, float aspect, Plan p, int visible, int fresh) {
        RivelaScene scene = around.scene;
        float cx = (float) scene.car.centerX, cy = (float) scene.car.centerY;
        float height = p.topSpanMm > 0 ? p.topSpanMm : Math.max((float) scene.car.length + 2500, ((float) scene.car.width + 1700) / aspect), width = height * aspect;
        // In reverse the free ground belongs behind the car.
        if (p.topSpanMm > 0) cy += p.topShiftMm;
        else if (p.reverse) cy += 520;
        int cm = zoomCm;
        if (p.topSpanMm <= 0) {
            double wantX = cx, wantY = cy, want = height;
            // Room for the trailer and the way it will take.
            if (set(Opt.TOW) == 2 && marksBehind && cm <= 0) { want = scene.car.length + 900 + set(Opt.TOW_LEN) * 100 + 3600; wantY = scene.car.front() - 500 + want / 2; }
            if (cm > 0) {
                int power = set(Opt.ZOOM_POWER);
                // The gap itself fills most of the picture; a strip of the bumper stays as the reference.
                want = Math.min(height, Math.max(power == 0 ? 3000 : power == 1 ? 1900 : 1150, (cm * 10 + 180) / 0.62));
                double seen = want * aspect, room = Math.max(0, scene.car.width / 2 + 150 - seen / 2);
                wantX = scene.car.centerX + (set(Opt.ZOOM_SIDE) == 0 ? 0 : Math.max(-1, Math.min(1, zoomSide)) * room);
                wantY = zoomFront ? scene.car.front() - want * 0.24 : scene.car.rear() + want * 0.24;
            }
            long now = SystemClock.elapsedRealtime();
            double step = topSpan <= 0 || now - topMs > 700 ? 1 : 1 - Math.exp(-(now - topMs) / 220.0);
            topMs = now;
            topX += (wantX - topX) * step; topY += (wantY - topY) * step;
            topSpan = topSpan <= 0 ? want : topSpan * Math.pow(want / topSpan, step);
            cx = (float) topX; cy = (float) topY; height = (float) topSpan; width = height * aspect;
        }
        // Reversed depth range: world Z points down, the roof must win over the ground.
        Matrix.orthoM(mvp, 0, cx - width / 2, cx + width / 2, cy + height / 2, cy - height / 2, 9000, -9000);
        flatGround = ground(around.flat, flatGround);
        drawGround(flatGround, scene, mvp, visible);
        drawMemory(scene, mvp, solid(false));
        // The parking help draws its own target; the corridor of the present wheel angle would only confuse.
        overlays(mvp, scene, fresh, true, p.topSpanMm <= 0);
        if (p.topSpanMm <= 0) marks(mvp, scene, marksBehind, marksAhead, true);
        if (p.reverse && turned()) limits(mvp, scene, Math.max(22, height / 260), false, 1 << corner);
        drawCar(scene, mvp, (float) scene.car.centerX, (float) scene.car.centerY + 1500, -9000, solid(false));
    }

    /** Front corner that swings out with the wheels as they stand. */
    private volatile int corner;
    public int corner() { return corner; }
    private volatile boolean touching;
    /** This corner would go over the kerb. */
    public void setTouching(boolean on) { touching = on; }
    private boolean turned() { return Math.abs(steering.angles().curvaturePerMm) * 4100 > 0.2; }

    /** The ground around one corner of the car, straight from above and close, with the exact end of the body and the way this corner goes. */
    private void drawCorner(Surroundings around, float aspect, int which, boolean back, int visible, int pixels, boolean body) {
        RivelaScene scene = around.scene;
        boolean right = (which & 1) != 0, rear = which >= 2;
        // Most of the picture lies on the side the car goes to.
        float h = Math.max(2500, 2150 / Math.max(0.3f, aspect)), w = h * aspect, shift = (rear == back ? 0.12f : 0.26f) * h * (back ? 1 : -1);
        float cx = (float) scene.car.centerX + (right ? 1 : -1) * ((float) scene.car.width / 2 + w * 0.13f), cy = (float) (rear ? scene.car.rear() : scene.car.front()) + shift;
        Matrix.orthoM(mvp, 0, cx - w / 2, cx + w / 2, cy + h / 2, cy - h / 2, 9000, -9000);
        flatGround = ground(around.flat, flatGround);
        drawGround(flatGround, scene, mvp, visible);
        drawMemory(scene, mvp, 1);
        // The car itself four times over would be too much for the head unit; there its outline has to do.
        if (body) drawCar(scene, mvp, (float) scene.car.centerX, (float) scene.car.centerY + 1500, -9000, solid(false));
        // At the end that follows, only the side that leaves the way of the other end matters.
        boolean follows = rear != back, outer = right == ((corner & 1) != 0);
        limits(mvp, scene, Math.max(12, h * 4.5 / Math.max(1, pixels)), true, !follows || outer != rear ? 1 << which : 0);
    }

    /**
     * The exact end of the body on the ground, and where its corners go. Drawn into every picture that shows the ground.
     * @param thin width of the lines in mm @param line the body itself @param corners one bit for each of {@link com.drivehub.kamera.steering.BodyOutline}
     */
    private void limits(float[] matrix, RivelaScene scene, double thin, boolean line, int corners) {
        if (overlaysFailed || set(Opt.LIMITS) == 0) return;
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        disableAttributes();
        try {
            if (bandPass == null) bandPass = new SoftBandPass();
            bandPass.begin(matrix);
            if (line) bandPass.band(onRoad(scene, com.drivehub.kamera.steering.BodyOutline.line()), (float) thin, 0xF0F2F5F8, (float) thin / 3);
            Plan p = plan;
            boolean back = steering.angles().guidanceDirection == null ? p != null && p.reverse : steering.angles().guidanceDirection == WheelGuides.Direction.REVERSE;
            double bend = steering.angles().curvaturePerMm;
            if (Double.isFinite(bend)) for (int i = 0; i < 4; i++)
                if ((corners >> i & 1) != 0) bandPass.band(onRoad(scene, com.drivehub.kamera.steering.BodyOutline.path(i, bend, back ? -2.6 : 2.6, 18)), (float) thin * 1.7f, touching && i == corner ? 0xF5FF4B4B : 0xF0FFC23D, (float) thin / 2);
            bandPass.end();
        } catch (RuntimeException optional) {
            overlaysFailed = true;
            for (int i = 0; i < 16 && GLES20.glGetError() != GLES20.GL_NO_ERROR; i++) { }
            android.util.Log.w("Mosaic", "Overlays disabled", optional);
        }
        disableAttributes();
        GLES20.glDisable(GLES20.GL_BLEND);
    }
    private static double[] onRoad(RivelaScene scene, double[] xy) { for (int i = 0; i < xy.length; i += 2) { xy[i] += scene.car.centerX; xy[i + 1] += scene.car.centerY; } return xy; }
    /** In the picture of one camera: the end of the body, and only the ways that begin there. */
    private void limits(float[] matrix, RivelaScene scene, TileKind kind) {
        int outer = corner, ways = 0;
        Plan p = plan;
        if (turned()) switch (kind) {
            // Backwards the lines for the wheels are behind the car; the front has none.
            case FRONT: if (p != null && p.reverse) ways = 1 << outer; break;
            case LEFT: ways = outer == 0 ? 1 : 1 << 2; break;
            case RIGHT: ways = outer == 1 ? 1 << 1 : 1 << 3; break;
            default:
        }
        limits(matrix, scene, 24, true, ways);
    }

    /** The ground next to one wheel, straight from above and three times as large as in the view from above. */
    private void drawKerb(Surroundings around, float aspect, boolean front, int visible) {
        RivelaScene scene = around.scene;
        KerbFrame f = new KerbFrame(kerbRight, front, aspect);
        float cx = (float) (scene.car.centerX + f.x), cy = (float) (scene.car.centerY + f.y), w = (float) f.width / 2, h = (float) f.height / 2;
        Matrix.orthoM(mvp, 0, cx - w, cx + w, cy + h, cy - h, 9000, -9000);
        flatGround = ground(around.flat, flatGround);
        drawGround(flatGround, scene, mvp, visible);
        if (bandPass == null) bandPass = new SoftBandPass();
        double side = kerbRight ? 1 : -1, from = cy - h - 60, to = cy + h + 60;
        bandPass.begin(mvp);
        for (int mark = 600; mark >= 0; mark -= 200) {
            double x = scene.car.centerX + side * (scene.car.width / 2 + mark);
            bandPass.band(new double[]{x, from, x, cy, x, to}, mark == 0 ? 16 : 7, mark == 0 ? 0xF5FF4B4B : mark == 200 ? 0xE6FFC23D : 0xB0F2F5F8, 4);
        }
        bandPass.end();
        disableAttributes();
    }

    /** A small ball in space with the car on top. */
    private void drawPlanet(Surroundings around, float aspect, int visible) {
        RivelaScene scene = around.scene;
        float cx = (float) scene.car.centerX, cy = (float) scene.car.centerY;
        float[] pose = orbit.values();
        // Seen from too low, the ball would be hollow.
        double yaw = Math.toRadians(pose[0]), pitch = Math.toRadians(Math.max(50, Math.min(86, pose[1] + 37))), distance = pose[2] * 2.65 * (aspect < 1 ? 1 / Math.max(0.4, aspect) : 1);
        float ex = cx + (float) (Math.sin(yaw) * Math.cos(pitch) * distance), ey = cy + (float) (Math.cos(yaw) * Math.cos(pitch) * distance), ez = 2700 - (float) (Math.sin(pitch) * distance);
        Matrix.perspectiveM(projection, 0, 36, aspect, 400, 90000);
        Matrix.setLookAtM(view, 0, ex, ey, ez, cx, cy + (float) (Math.cos(yaw) * 700), 2700, 0, 0, -1);
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0);
        if (spaceProgram == 0) spaceProgram = GlPrograms.link(MosaicShaders.SPACE_VERTEX, MosaicShaders.SPACE_FRAGMENT);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        disableAttributes();
        GLES20.glUseProgram(spaceProgram);
        GLES20.glUniform2f(uniform(spaceProgram, "uAt"), aspect, (float) (yaw * 0.35));
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, skyBuffer);
        attribute(spaceProgram, "aPos", 2, 8, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        planetGround = ground(around.planet(), planetGround);
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        float[] keep = haze.clone();
        haze[0] = SPACE[0]; haze[1] = SPACE[1]; haze[2] = SPACE[2];
        rounded = true;
        drawGround(planetGround, scene, mvp, visible);
        rounded = false;
        for (int i = 0; i < 3; i++) haze[i] = keep[i];
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        drawCar(scene, mvp, ex, ey, ez, 1);
    }
    private static final float[] SPACE = {0.027f, 0.035f, 0.055f};
    /** The ground hides parts of itself. */
    private boolean rounded;

    /** Dark marks where the rear tyres went through bends. */
    private void tyres(RivelaScene scene) {
        int n = trail.size();
        if (n < 3 || overlaysFailed) return;
        double axle = com.drivehub.kamera.steering.VehicleGeometry.MG4.rearAxleY(scene.car.centerY), half = 0.775;
        double[] at = new double[2];
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        disableAttributes();
        if (bandPass == null) bandPass = new SoftBandPass();
        bandPass.beginDark(mvp);
        for (int side = -1; side <= 1; side += 2) for (int from = 0; from < n - 1; from += 6) {
            int to = Math.min(n - 1, from + 6);
            double black = 0;
            for (int i = from; i <= to; i++) black += trail.black(i);
            black /= to - from + 1;
            if (black < 0.06 || to - from < 2) continue;
            double[] xy = new double[2 * (to - from + 1)];
            boolean near = true;
            for (int i = from; i <= to; i++) { trail.point(i, side * half, at); xy[2 * (i - from)] = scene.car.centerX + at[1] * 1000; xy[2 * (i - from) + 1] = axle - at[0] * 1000; near &= Math.abs(at[0]) < 11 && Math.abs(at[1]) < 9; }
            if (near) bandPass.band(xy, 190, (int) Math.round(black * 215) << 24 | 0x0C0D0F, 70);
        }
        bandPass.end();
        disableAttributes();
    }

    private void drawOrbit(Surroundings around, float aspect, boolean game, int visible, int fresh) {
        RivelaScene scene = around.scene;
        float cx = (float) scene.car.centerX, cy = (float) scene.car.centerY;
        float[] pose = orbit.values();
        double yaw = Math.toRadians(pose[0]), pitch = Math.toRadians(pose[1]), distance = pose[2] * (aspect < 1.2 ? 1.2 / Math.max(0.5, aspect) : 1);
        // Low behind the car, swinging out in bends, and drawn back a little by speed.
        if (game) { yaw = Math.max(-0.5, Math.min(0.5, -swing * 3.2)); pitch = Math.toRadians(17); distance = 7300 + Math.min(60, Math.abs(nowKmh)) * 22; }
        float ahead = game ? 1500 : 0;
        float ex = cx + (float) (Math.sin(yaw) * Math.cos(pitch) * distance), ey = cy + (float) (Math.cos(yaw) * Math.cos(pitch) * distance),
                ez = -(float) (Math.sin(pitch) * distance);
        Matrix.perspectiveM(projection, 0, game ? (float) (42 + Math.min(60, Math.abs(nowKmh)) * 0.16) : 36, aspect, 200, 60000);
        Matrix.setLookAtM(view, 0, ex, ey, ez, cx, cy - ahead, game ? -700 : -420, 0, 0, -1);
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0);
        for (int i = 0; i < 3; i++) { double day = 1 - 0.8 * night; haze[i] = (float) (HAZE[i] * day); zenith[i] = (float) (ZENITH[i] * day); }
        sky();
        // The bowl winds towards its outside: draw the inside only and look through the near wall.
        GLES20.glFrontFace(GLES20.GL_CW);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        boolean straight = set(Opt.SHAPE) == 1 && !streetFailed;
        if (straight) try {
            if (street == null || streetScene != scene) { if (street != null) street.close(); street = new StreetPass(around.cameras, scene.car); streetScene = scene; }
            prepareGround(street.program(), scene, mvp, visible, false, false, 0.82f * solid(true));
            streetEnds = StreetPass.ends(nearFront, nearRear, streetEnds, Math.min(1, nowSeconds * 4));
            street.draw(StreetPass.rise(yaw), streetEnds);
            GlPrograms.check();
        } catch (RuntimeException driver) {
            // An unusual graphics driver: the round shape always works.
            streetFailed = true; straight = false; street = null;
            android.util.Log.w("Mosaic", "Street shape disabled", driver);
            while (GLES20.glGetError() != GLES20.GL_NO_ERROR) { }
        }
        if (!straight) { orbitGround = ground(around.bowl(), orbitGround); drawGround(orbitGround, scene, mvp, visible); }
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glFrontFace(GLES20.GL_CCW);
        drawMemory(scene, mvp, solid(true));
        if (game) tyres(scene); else overlays(mvp, scene, fresh, true);
        Plan p = plan;
        if (!game && p != null && p.reverse && turned()) limits(mvp, scene, 34, false, 1 << corner);
        drawCar(scene, mvp, ex, ey, ez, game ? 1 : solid(true));
    }

    private void drawLens(Lens lens, TileKind kind, RivelaScene scene, int visible, int recent, int fresh) {
        int camera = kind.camera();
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(lensProgram);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + camera);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture(camera));
        GLES20.glUniform1i(uniform(lensProgram, "tex"), camera);
        GLES20.glUniform1f(uniform(lensProgram, "uGain"), gains[camera]);
        GLES20.glUniform1f(uniform(lensProgram, "uNight"), lift());
        GLES20.glUniform1f(uniform(lensProgram, "uCrisp"), set(Opt.CONTRAST) * 0.45f);
        GLES20.glUniform1f(uniform(lensProgram, "uLive"), (visible >> camera) & 1);
        GLES20.glUniform3fv(uniform(lensProgram, "uFog"), 1, FOG, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, lens.buffer[0]);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, lensIndices);
        disableAttributes();
        attribute(lensProgram, "aLens", 4, 20, 0);
        attribute(lensProgram, "aUsable", 1, 20, 16);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, MosaicCamera.COLS * MosaicCamera.ROWS * 6, GLES20.GL_UNSIGNED_SHORT, 0);
        disableAttributes();
        // Lines over a frozen picture would be a lie.
        if (((recent >> camera) & 1) != 0 && (kind == TileKind.REAR || kind == TileKind.FRONT))
            overlays(lens.camera.mvp, scene, kind == TileKind.REAR ? fresh & 8 : fresh & 4, false);
        if (((recent >> camera) & 1) != 0) limits(lens.camera.mvp, scene, kind);
        if (((recent >> camera) & 1) != 0) marks(lens.camera.mvp, scene, kind == TileKind.REAR && marksBehind, kind == TileKind.FRONT && marksAhead, false);
    }

    private void overlays(float[] matrix, RivelaScene scene, int fresh, boolean maskBody) { overlays(matrix, scene, fresh, maskBody, true); }
    private void overlays(float[] matrix, RivelaScene scene, int fresh, boolean maskBody, boolean corridor) {
        if (overlaysFailed) return;
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        try {
            boolean washing = set(Opt.WASH) == 1 && steering.angles().guidanceDirection == WheelGuides.Direction.FORWARD;
            if (corridor && !washing && guideFrame.visible()) {
                if (guidePass == null) { guidePass = new WheelGuidePass(); guidePass.setFillOpacity(0.38f); }
                guidePass.setLengthMm(set(Opt.LENGTH) * 100);
                guidePass.draw(matrix, scene, guideFrame, maskBody);
            }
            PdcGeometry sensors = pdc;
            if (sensors != null && set(Opt.SENSORS) == 1 && sensors.isEnabled() && (fresh & 12) != 0) {
                if (bandPass == null) bandPass = new SoftBandPass();
                long now = SystemClock.elapsedRealtime();
                bandPass.begin(matrix);
                if ((fresh & 8) != 0) bandPass.bars(sensors.bars(scene.car, now));
                if ((fresh & 4) != 0) bandPass.bars(sensors.frontBars(scene.car, now));
                bandPass.end();
            }
        } catch (RuntimeException optional) {
            // Never lose the camera picture because of a decoration.
            overlaysFailed = true;
            for (int i = 0; i < 16 && GLES20.glGetError() != GLES20.GL_NO_ERROR; i++) { }
            android.util.Log.w("Mosaic", "Overlays disabled", optional);
        }
        disableAttributes();
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    /** Fixed lines on the ground around the car: distances, boot, doors, hitch, trailer, car wash rails. */
    private void marks(float[] matrix, RivelaScene scene, boolean behind, boolean ahead, boolean above) {
        if (overlaysFailed) return;
        double cx = scene.car.centerX, half = com.drivehub.kamera.steering.VehicleGeometry.MG4.widthWithMirrorsMm / 2, thin = above ? Math.max(22, topSpan / 260) : 34;
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        disableAttributes();
        try {
            if (bandPass == null) bandPass = new SoftBandPass();
            bandPass.begin(matrix);
            if (set(Opt.WASH) == 1 && ahead) rails(scene);
            for (int end = 0; end < 2; end++) {
                if (end == 0 ? !behind : !ahead) continue;
                double sign = end == 0 ? 1 : -1, bumper = end == 0 ? scene.car.rear() : scene.car.front();
                if (set(Opt.LINES) == 1 && !(end == 1 && set(Opt.WASH) == 1)) for (int mm : new int[]{2000, 1000, 500}) {
                    double y = bumper + sign * mm;
                    bandPass.band(new double[]{cx - half, y, cx, y, cx + half, y}, (float) (thin * (mm == 2000 ? 1.5 : 1.1)), mm == 500 ? 0xF0FF4B4B : mm == 1000 ? 0xE6FFC23D : 0xC8F2F5F8, (float) thin / 3);
                }
                int boot = set(Opt.BOOT) * 10;
                if (end == 0 && boot > 0) {
                    boolean tight = nearRear > 0 && nearRear * 10 < boot;
                    double w = 620, y = bumper + boot;
                    int color = tight ? 0xF5FF4B4B : 0xE6F2F5F8;
                    bandPass.band(new double[]{cx - w, bumper + 60, cx - w, y}, (float) thin, color, (float) thin / 3);
                    bandPass.band(new double[]{cx + w, bumper + 60, cx + w, y}, (float) thin, color, (float) thin / 3);
                    bandPass.band(new double[]{cx - w, y, cx, y, cx + w, y}, (float) thin * 1.6f, color, (float) thin / 3);
                }
                if (end == 0 && set(Opt.TOW) == 1) {
                    double ball = bumper + 90;
                    bandPass.band(new double[]{cx, ball + 90, cx, ball + 900, cx, ball + 2200}, (float) thin * 1.2f, 0xE6F2F5F8, (float) thin / 3);
                    for (int mm = 500; mm <= 2000; mm += 500) bandPass.band(new double[]{cx - 130, ball + mm, cx + 130, ball + mm}, (float) thin, 0xC8F2F5F8, (float) thin / 3);
                    bandPass.band(circle(cx, ball, 95), (float) thin * 1.2f, 0xF0FFC23D, (float) thin / 3);
                }
            }
            int doors = set(Opt.DOORS) * 10;
            if (above && doors > 0) for (int side = -1; side <= 1; side += 2) {
                double x = cx + side * scene.car.width / 2, out = x + side * doors, y0 = scene.car.centerY - 820, y1 = scene.car.centerY + 1180;
                bandPass.band(new double[]{x + side * 40, y0, out, y0}, 22, 0xC8F2F5F8, 7);
                bandPass.band(new double[]{x + side * 40, y1, out, y1}, 22, 0xC8F2F5F8, 7);
                bandPass.band(new double[]{out, y0, out, (y0 + y1) / 2, out, y1}, 32, 0xE6F2F5F8, 8);
            }
            if (behind && set(Opt.TOW) == 2) trailer(scene, thin);
            bandPass.end();
        } catch (RuntimeException optional) {
            overlaysFailed = true;
            for (int i = 0; i < 16 && GLES20.glGetError() != GLES20.GL_NO_ERROR; i++) { }
            android.util.Log.w("Mosaic", "Overlays disabled", optional);
        }
        disableAttributes();
        GLES20.glDisable(GLES20.GL_BLEND);
    }
    /** The trailer as it stands, the way its two wheels will take, and where it ends up. */
    private void trailer(RivelaScene scene, double thin) {
        com.drivehub.kamera.tow.TrailerEstimate.Frame frame = trailer;
        double length = set(Opt.TOW_LEN) * 100, half = 780, bx = scene.car.centerX, by = scene.car.rear() + 90;
        for (com.drivehub.kamera.rivela.PdcBars.Bar path : com.drivehub.kamera.tow.TrailerPath.bars(frame, scene.car)) {
            int color = frame.warning ? 0xF5FF4B4B : 0xF040D9FF, all = path.xy.length / 2, n = (all + 3) / 4;
            double[] left = new double[2 * n], right = new double[2 * n];
            double hx = 0, hy = 1;
            for (int i = 0; i < n; i++) {
                int k = Math.min(all - 1, 4 * i), q = Math.min(all - 1, k + 1), p = Math.max(0, q - 1);
                double x = path.xy[2 * k], y = path.xy[2 * k + 1], dx = path.xy[2 * q] - path.xy[2 * p], dy = path.xy[2 * q + 1] - path.xy[2 * p + 1], d = Math.hypot(dx, dy);
                if (d > 1) { hx = dx / d; hy = dy / d; if (dy < 0) { hx = -hx; hy = -hy; } }
                left[2 * i] = x - hy * half; left[2 * i + 1] = y + hx * half; right[2 * i] = x + hy * half; right[2 * i + 1] = y - hx * half;
                if (i == n - 1 && n > 2) box(x, y, hx, hy, length, half, thin, 0x99F2F5F8);
            }
            if (n > 2) { bandPass.band(left, (float) thin * 1.6f, color, (float) thin / 3); bandPass.band(right, (float) thin * 1.6f, color, (float) thin / 3); }
            double ax = path.xy[0], ay = path.xy[1], d = Math.max(1, Math.hypot(ax - bx, ay - by));
            bandPass.band(new double[]{bx, by, ax, ay}, (float) thin * 1.3f, 0xF0F2F5F8, (float) thin / 3);
            box(ax, ay, (ax - bx) / d, (ay - by) / d, length, half, thin, 0xF0F2F5F8);
        }
    }
    /** Outline of the load area; the axle stands a little behind its middle. */
    private void box(double x, double y, double hx, double hy, double length, double half, double thin, int color) {
        double ahead = Math.min(length * 0.62, 2600), behind = Math.min(length * 0.42, 1700);
        double[][] c = {{x - hx * ahead - hy * half, y - hy * ahead + hx * half}, {x + hx * behind - hy * half, y + hy * behind + hx * half}, {x + hx * behind + hy * half, y + hy * behind - hx * half}, {x - hx * ahead + hy * half, y - hy * ahead - hx * half}};
        for (int i = 0; i < 4; i++) { double[] a = c[i], b = c[(i + 1) % 4]; bandPass.band(new double[]{a[0], a[1], (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, b[0], b[1]}, (float) thin * 1.2f, color, (float) thin / 3); }
    }
    private static double[] circle(double x, double y, double r) {
        double[] xy = new double[50];
        for (int i = 0; i < 25; i++) { xy[2 * i] = x + r * Math.cos(i * Math.PI / 12); xy[2 * i + 1] = y + r * Math.sin(i * Math.PI / 12); }
        return xy;
    }
    /** The strip each front tyre is about to roll over: both edges, with a tick every metre. */
    private void rails(RivelaScene scene) {
        com.drivehub.kamera.steering.SteeringModel.Solution pose = new com.drivehub.kamera.steering.SteeringModel().fromCurvature(steering.angles().curvaturePerMm);
        java.util.List<com.drivehub.kamera.rivela.PdcBars.Bar> all = new WheelGuides().lines(pose, scene.car.centerX, scene.car.centerY, WheelGuides.Direction.FORWARD);
        if (all.size() < 2) return;
        for (int wheel = 0; wheel < 2; wheel++) {
            double[] xy = all.get(wheel).xy;
            int n = xy.length / 2;
            double[] a = new double[xy.length], b = new double[xy.length];
            for (int i = 0; i < n; i++) {
                int p = Math.max(0, i - 1), q = Math.min(n - 1, i + 1);
                double dx = xy[2 * q] - xy[2 * p], dy = xy[2 * q + 1] - xy[2 * p + 1], len = Math.max(1e-6, Math.hypot(dx, dy)), nx = -dy / len * 125, ny = dx / len * 125;
                a[2 * i] = xy[2 * i] - nx; a[2 * i + 1] = xy[2 * i + 1] - ny; b[2 * i] = xy[2 * i] + nx; b[2 * i + 1] = xy[2 * i + 1] + ny;
            }
            bandPass.band(xy, 235, 0x44F2F5F8, 20);
            bandPass.band(a, 34, 0xF0F2F5F8, 10);
            bandPass.band(b, 34, 0xF0F2F5F8, 10);
        }
    }

    private void sky() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        disableAttributes();
        GLES20.glUseProgram(skyProgram);
        GLES20.glUniform3fv(uniform(skyProgram, "uFog"), 1, haze, 0);
        GLES20.glUniform3fv(uniform(skyProgram, "uTop"), 1, zenith, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, skyBuffer);
        attribute(skyProgram, "aPos", 2, 8, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private void drawGround(Ground ground, RivelaScene scene, float[] matrix, int visible) { drawGround(ground, scene, matrix, visible, false); }
    /** Everything the two kinds of ground have in common. */
    private void prepareGround(int program, RivelaScene scene, float[] matrix, int visible, boolean keep, boolean hatch, float shade) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        disableAttributes();
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(uniform(program, "uMvp"), 1, false, matrix, 0);
        GLES20.glUniform4f(uniform(program, "uLive"), visible & 1, (visible >> 1) & 1, (visible >> 2) & 1, (visible >> 3) & 1);
        GLES20.glUniform4fv(uniform(program, "uGain"), 1, gains, 0);
        GLES20.glUniform4f(uniform(program, "uCar"), (float) scene.car.centerX, (float) scene.car.centerY,
                (float) scene.car.width / 2, (float) scene.car.length / 2);
        GLES20.glUniform1f(uniform(program, "uBodyMask"), bodyMask ? 1 : 0);
        GLES20.glUniform3fv(uniform(program, "uFog"), 1, program == groundProgram ? FOG : haze, 0);
        for (int i = 0; i < 4; i++) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + i);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture(i));
            GLES20.glUniform1i(uniform(program, "tex" + i), i);
        }
        GLES20.glUniform1f(uniform(program, "uNight"), lift());
        GLES20.glUniform1f(uniform(program, "uCrisp"), set(Opt.CONTRAST) * 0.45f);
        GLES20.glUniform1f(uniform(program, "uHatch"), hatch ? 1 : 0);
        GLES20.glUniform1f(uniform(program, "uKeep"), keep ? 1 : 0);
        GLES20.glUniform1f(uniform(program, "uShade"), shade);
    }
    private void drawGround(Ground ground, RivelaScene scene, float[] matrix, int visible, boolean keep) {
        prepareGround(groundProgram, scene, matrix, visible, keep, ground == flatGround && visible != 15 && visible != 0, 0.82f * solid(ground == orbitGround));
        if (rounded) { GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glDepthFunc(GLES20.GL_LEQUAL); GLES20.glDepthMask(true); GLES20.glUniform3fv(uniform(groundProgram, "uFog"), 1, haze, 0); }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ground.buffers[0]);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ground.buffers[1]);
        attribute(groundProgram, "aPos", 3, 60, 0);
        for (int i = 0; i < 4; i++) attribute(groundProgram, "aT" + i, 2, 60, 12 + 8 * i);
        attribute(groundProgram, "aW", 4, 60, 44);
        if (keep) { int first = ground.mesh.ring(60), last = ground.mesh.ring(1100); GLES20.glDrawElements(GLES20.GL_TRIANGLES, (last - first) * MosaicGround.AROUND * 6, GLES20.GL_UNSIGNED_SHORT, first * MosaicGround.AROUND * 12); disableAttributes(); return; }
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, ground.mesh.groundCount, GLES20.GL_UNSIGNED_SHORT, 0);
        if (rounded) GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        disableAttributes();
    }

    private Ground ground(MosaicGround mesh, Ground current) {
        if (current != null && current.mesh == mesh) return current;
        if (current != null) GLES20.glDeleteBuffers(2, current.buffers, 0);
        Ground g = new Ground(mesh);
        GLES20.glGenBuffers(2, g.buffers, 0);
        store(GLES20.GL_ARRAY_BUFFER, g.buffers[0], floats(mesh.vertices), mesh.vertices.length * 4);
        store(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.buffers[1], shorts(mesh.indices), mesh.indices.length * 2);
        return g;
    }

    private void rebuildLenses(Plan p, RivelaScene scene) {
        for (Lens lens : lenses) if (lens != null) GLES20.glDeleteBuffers(1, lens.buffer, 0);
        lenses = new Lens[p.kinds.length];
        for (int i = 0; i < lenses.length; i++) {
            int camera = p.kinds[i].camera();
            if (camera < 0) continue;
            Lens lens = new Lens(new MosaicCamera(p.kinds[i], scene.camera(camera), scene.car, p.rects[i][2] / (float) Math.max(1, p.rects[i][3])));
            GLES20.glGenBuffers(1, lens.buffer, 0);
            store(GLES20.GL_ARRAY_BUFFER, lens.buffer[0], floats(lens.camera.vertices), lens.camera.vertices.length * 4);
            lenses[i] = lens;
        }
        lensPlan = p; lensScene = scene;
    }

    private void drawCar(RivelaScene scene, float[] matrix, float eyeX, float eyeY, float eyeZ, float solid) {
        VehicleModel car = model;
        if (car == null) return;
        if (car != uploadedModel) {
            FloatBuffer data = car.vertices.duplicate();
            data.position(0);
            store(GLES20.GL_ARRAY_BUFFER, carBuffer, data, data.remaining() * 4);
            uploadedModel = car; uploadedPaint = null;
        }
        VehicleModel.Paint paint = car.paint(color);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE4);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[4]);
        if (paint != uploadedPaint) { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, paint.atlas, 0); uploadedPaint = paint; }
        float cx = (float) scene.car.centerX, cy = (float) scene.car.centerY;
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        disableAttributes();
        GLES20.glUseProgram(carProgram);
        GLES20.glUniform1i(uniform(carProgram, "uAtlas"), 4);
        GLES20.glUniformMatrix4fv(uniform(carProgram, "uMvp"), 1, false, matrix, 0);
        GLES20.glUniform3f(uniform(carProgram, "uCenter"), cx, cy, 0);
        GLES20.glUniform3f(uniform(carProgram, "uEye"), eyeX - cx, eyeY - cy, eyeZ);
        GLES20.glUniform2f(uniform(carProgram, "uFinish"), paint.metallic, paint.roughness);
        GLES20.glUniform3f(uniform(carProgram, "uGlow"), 0.55f, 0.65f, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, carBuffer);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        attribute(carProgram, "aPos", 3, 32, 0);
        attribute(carProgram, "aNormal", 3, 32, 12);
        attribute(carProgram, "aUv", 2, 32, 24);
        GLES20.glUniform1f(uniform(carProgram, "uAlpha"), solid);
        WheelSteering.Angles angles = steering.angles();
        // See-through: depth first, so that only the outside shows and not every seat and wire behind it.
        for (int pass = solid < 0.99f ? 0 : 1; pass < 2; pass++) {
        if (solid < 0.99f) {
            GLES20.glColorMask(pass == 1, pass == 1, pass == 1, pass == 1);
            if (pass == 1) { GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ZERO, GLES20.GL_ONE); }
        }
        for (VehicleModel.Part part : car.parts) {
            double turn = Math.toRadians(angles.forPart(part.name)), roll = "body".equals(part.name) ? 0 : rolling;
            GLES20.glUniform3f(uniform(carProgram, "uPivot"), part.pivotX, part.pivotY, part.pivotZ);
            GLES20.glUniform4f(uniform(carProgram, "uTurn"), (float) Math.cos(turn), (float) Math.sin(turn), (float) Math.cos(roll), (float) Math.sin(roll));
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, part.firstVertex, part.vertexCount);
        }
        }
        GLES20.glDisable(GLES20.GL_BLEND);
        disableAttributes();
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
    }

    private static void disableAttributes() { for (int i = 0; i < 8; i++) GLES20.glDisableVertexAttribArray(i); }
    private static int uniform(int program, String name) { return GLES20.glGetUniformLocation(program, name); }
    private static void attribute(int program, String name, int size, int stride, int offset) {
        int a = GLES20.glGetAttribLocation(program, name);
        if (a < 0) return;
        GLES20.glEnableVertexAttribArray(a);
        GLES20.glVertexAttribPointer(a, size, GLES20.GL_FLOAT, false, stride, offset);
    }
    private static void store(int target, int buffer, java.nio.Buffer data, int bytes) {
        GLES20.glBindBuffer(target, buffer);
        GLES20.glBufferData(target, bytes, data, GLES20.GL_STATIC_DRAW);
    }
    private static FloatBuffer floats(float[] v) {
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).flip();
        return b;
    }
    private static ShortBuffer shorts(short[] v) {
        ShortBuffer b = ByteBuffer.allocateDirect(v.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        b.put(v).flip();
        return b;
    }
}
