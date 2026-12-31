package com.drivehub.kamera.park;

import static org.junit.Assert.*;

import com.drivehub.kamera.guard.AbsenceReport;
import com.drivehub.kamera.mosaic.MosaicChrome;
import com.drivehub.kamera.mosaic.MosaicController;
import com.drivehub.kamera.mosaic.MosaicScene;
import com.drivehub.kamera.mosaic.MosaicState;
import com.drivehub.kamera.mosaic.MosaicTemplate;
import com.drivehub.kamera.mosaic.Opt;
import com.drivehub.kamera.mosaic.Painter;
import com.drivehub.kamera.mosaic.ParkPanel;
import com.drivehub.kamera.mosaic.TileKind;
import com.drivehub.kamera.mosaic.VideosPanel;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.Test;

/** Somebody taps everywhere while the car does anything at all. Nothing may crash, vanish or draw nonsense. */
public class RandomUseTest {
    private static final class Strict implements Painter {
        int calls;
        private void ok(float... v) { calls++; for (float f : v) if (!(Math.abs(f) < 60000)) throw new IllegalStateException("drawn at " + f); }
        @Override public void fillRound(float x, float y, float w, float h, float r, int c) { ok(x, y, w, h, r); }
        @Override public void strokeRound(float x, float y, float w, float h, float r, float t, int c) { ok(x, y, w, h, r, t); }
        @Override public void cornerMask(float x, float y, float w, float h, float r, int c) { ok(x, y, w, h, r); }
        @Override public void circle(float x, float y, float r, int c) { ok(x, y, r); }
        @Override public void ring(float x, float y, float r, float w, int c) { ok(x, y, r, w); }
        @Override public void polyline(float[] xy, boolean closed, float w, int c) { ok(xy); ok(w); }
        @Override public void fillPolygon(float[] xy, int c) { ok(xy); }
        @Override public void gradientDown(float x, float y, float w, float h, int a, int b) { ok(x, y, w, h); }
        @Override public void text(String t, float x, float y, float size, boolean strong, int align, int c) { ok(x, y, size); assertNotNull(t); assertFalse(t, t.contains("null") || t.contains("NaN")); }
        @Override public boolean image(String name, float x, float y, float w, float h) { ok(x, y, w, h); return name.length() % 2 == 0; }
        @Override public float measure(String t, float size, boolean strong) { return t.length() * size * 0.55f; }
    }

    private static VideosPanel.Clip[] clips(Random r) {
        VideosPanel.Clip[] c = new VideosPanel.Clip[r.nextInt(5) == 0 ? 0 : r.nextInt(40)];
        for (int i = 0; i < c.length; i++) c[i] = new VideosPanel.Clip("c" + i, 1_790_000_000_000L + i * 60_000L, r.nextInt(400), r.nextBoolean(), r.nextInt(4) == 0, r.nextBoolean() ? "" : "p" + i, r.nextInt(3));
        return c;
    }
    private static AbsenceReport absence(Random r) {
        AbsenceReport a = new AbsenceReport(1_790_000_000_000L);
        for (int i = r.nextInt(6); i > 0; i--) a.add(new AbsenceReport.Event(1_790_000_000_000L + i * 100_000L, 1 + r.nextInt(60), r.nextInt(4), r.nextInt(130), r.nextInt(4), r.nextInt(3) == 0, ""));
        return a;
    }
    /** What the app does with taps that need more than the interface. */
    private static void act(MosaicController c, MosaicChrome.Hit h, Random r) {
        MosaicState m = c.state;
        c.touched();
        if (h.action == MosaicChrome.Action.WAKE || c.tap(h, r.nextInt(5) > 0)) return;
        switch (h.action) {
            case CLOSE: c.opened(); break;
            case SETTINGS: c.openTune(m.tunePage); break;
            case DASHCAM: c.openTune(Opt.Page.DASHCAM); break;
            case KERB: c.toggleKerb(); break;
            case VIDEOS: c.openVideos(r.nextInt(4)); c.clips(clips(r)); break;
            case BACK: c.back(); break;
            case TAB: c.openVideos(h.index); c.clips(clips(r)); break;
            case PAGE: c.page(h.index); break;
            case CARD: if (!m.picking) { double length = 5 + r.nextInt(900); m.watched = h.index; c.play("Trajet", r.nextDouble() * length, length, new float[]{1, 4}); } break;
            case PLAY: m.playing = !m.playing; break;
            case FLAT: m.replayFlat = !m.replayFlat; break;
            case GLASS: c.glass(); break;
            case SHARE:
                if (m.share != null) { m.share = null; break; }
                m.share = new MosaicState.Share(); m.share.address = "http://192.168.43.12:8360/ab3k9xyz/";
                if (r.nextBoolean()) m.share.code = com.drivehub.kamera.share.QrCode.of(m.share.address); else m.share.problem = "Pas de clé USB";
                break;
            case PARK_AGAIN: c.wayAgain(); break;
            case PARK: c.togglePark(); break;
            case PARK_KIND: c.parkKind(); break;
            case PARK_SIDE: c.parkSide(); break;
            case PARK_GO: c.parkGo(); break;
            case ARRANGE: c.startEditing(); break;
            case DONE: c.leaveEditing(); break;
            case SCENE: c.editScene(MosaicScene.values()[h.index]); break;
            case TEMPLATE: c.template(MosaicTemplate.values()[h.index]); break;
            case CHOICE: c.choose(TileKind.values()[h.index]); break;
            case DISMISS: m.choosing = -1; break;
            case CELL: if (m.editing) m.choosing = h.index; break;
            default:
        }
    }

    @Test public void nothingBreaksWhateverIsTapped() {
        Map<String, Integer> used = new HashMap<>();
        Strict painter = new Strict();
        int corners = 0, edges = 0;
        for (int seed = 0; seed < 120; seed++) {
            Random r = new Random(seed);
            Map<String, String> saved = new HashMap<>();
            MosaicController.Store store = new MosaicController.Store() {
                @Override public String get(String key) { return saved.get(key); }
                @Override public void put(String key, String value) { saved.put(key, value); }
            };
            MosaicController c = new MosaicController(store);
            MosaicChrome chrome = new MosaicChrome();
            chrome.size(1780, 640);
            c.opened();
            int gear = 4;
            double kmh = 0, bend = 0;
            StringBuilder last = new StringBuilder();
            int[] none = {-1, -1, -1, -1};
            try {
                for (int i = 0; i < 2500; i++) {
                    MosaicState m = c.state;
                    // The car.
                    if (r.nextInt(60) == 0) { gear = new int[]{0, 1, 2, 3, 4, 4, 2}[r.nextInt(7)]; kmh = 0; }
                    if (r.nextInt(15) == 0) kmh = gear == 1 ? 0 : r.nextInt(6) == 0 ? Double.NaN : r.nextInt(4) == 0 ? r.nextInt(130) : r.nextDouble() * 9;
                    if (r.nextInt(10) == 0) bend = r.nextInt(12) == 0 ? Double.NaN : (r.nextDouble() * 2 - 1) / 4100;
                    boolean reversing = gear == 2;
                    double signed = reversing ? -kmh : kmh, dt = r.nextInt(50) == 0 ? 2 : 0.1;
                    c.vehicle(gear, reversing, (float) kmh, r.nextInt(9) == 0, r.nextInt(9) == 0);
                    if (r.nextInt(4) == 0) { m.rearCm = r.nextBoolean() ? -1 : r.nextInt(160); m.frontCm = r.nextBoolean() ? -1 : r.nextInt(160); m.cross = r.nextInt(4); m.cameras = r.nextInt(6) == 0 ? r.nextInt(16) : 15; }
                    if (r.nextInt(20) == 0) { m.kerbFront = r.nextBoolean() ? 0 : 1 + r.nextInt(130); m.kerbRear = m.kerbFront == 0 ? 0 : Math.max(1, m.kerbFront + r.nextInt(30) - 15); }
                    c.corner(bend, (float) kmh, (float) dt);
                    if (m.cornerOn) corners++;
                    c.drive(signed, bend, dt);
                    if (m.park != null && m.park.edgeSeen()) edges++;
                    c.rolled(signed, bend, dt);
                    c.idle((float) dt);
                    c.nearest(r.nextBoolean() ? none : new int[]{r.nextInt(5), r.nextInt(5), r.nextInt(5), r.nextInt(5)}, none, (float) kmh, (float) dt);
                    LineFinder.Request wanted = c.wantLines();
                    if (wanted != null && wanted.guess() != null) {
                        ParkSpot g = wanted.guess();
                        LineFinder.Result found = new LineFinder.Result(wanted, r.nextInt(3) == 0 ? null : g.at(g.forward + r.nextGaussian() * 0.5, g.side + r.nextGaussian() * 0.2, r.nextGaussian() * 0.06), true, true);
                        if (g.parallel && !wanted.follow() && r.nextBoolean()) {
                            found.row = new ParkSpot[1 + r.nextInt(3)]; found.taken = new boolean[found.row.length];
                            for (int k = 0; k < found.row.length; k++) { found.row[k] = g.movedTo(g.forward + (k - 1) * 6, g.side); found.taken[k] = r.nextInt(4) == 0; }
                        }
                        c.lines(found);
                    }
                    if (r.nextInt(200) == 0) c.returned(absence(r));
                    if (r.nextInt(400) == 0) { c.opened(); last.append(" OPENED"); }
                    m.kmh = r.nextInt(5) == 0 ? Float.NaN : (float) kmh; m.gear = gear; m.film = r.nextInt(3) == 0 ? r.nextFloat() : -1; m.replayAt = Math.min(m.replayLength, m.replayAt + dt);
                    m.french = seed % 2 == 0;
                    // The finger.
                    if (r.nextInt(3) == 0) {
                        float x = r.nextInt(1780), y = r.nextInt(640);
                        ParkPanel.Grip grip = chrome.parkGrip(m, x, y);
                        if (grip != ParkPanel.Grip.NONE && r.nextBoolean()) { c.parkMoved(chrome.parkDrag(m, grip, r.nextInt(200) - 100, r.nextInt(200) - 100)); last.append(" DRAG"); }
                        else {
                            MosaicChrome.Hit h = chrome.hit(m, x, y);
                            assertNotNull(h);
                            used.merge(h.action.name(), 1, Integer::sum);
                            last.append(' ').append(h.action).append('/').append(h.index);
                            act(c, h, r);
                        }
                        if (last.length() > 500) last.delete(0, last.length() - 400);
                    }
                    chrome.draw(painter, m);
                    for (int[] cell : chrome.cells(m)) assertTrue(cell[2] > 0 && cell[3] > 0);
                    if (m.park != null) for (double v : new double[]{m.park.spot().forward, m.park.spot().side, m.park.spot().angle, m.park.distance()}) assertTrue("park " + v, Math.abs(v) < 1000);
                }
                // What was kept can be loaded again.
                new MosaicController(store).opened();
            } catch (Throwable broken) { throw new AssertionError("seed " + seed + ", last" + last, broken); }
        }
        System.out.println("tapped: " + new java.util.TreeMap<>(used) + ", drawn " + painter.calls + ", corner on screen " + corners + ", kerb kept to " + edges);
        assertTrue(corners > 100 && edges > 10);
        for (String seldom : new String[]{"PARK_AT", "PARK_GO", "TUNE_SET", "CARD", "TEMPLATE", "CHOICE"}) assertTrue(seldom, used.containsKey(seldom));
    }
}
