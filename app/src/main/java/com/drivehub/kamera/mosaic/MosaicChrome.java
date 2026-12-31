package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkSpot;

/**
 * Buttons, labels and the arranging mode, drawn over the camera cells. Pictures stay free of buttons: every control
 * sits on the rail next to the driver. Sizes are for the 640 px high MG4 image area and scale with the height.
 */
public final class MosaicChrome {
    public enum Action { NONE, CLOSE, ARRANGE, DONE, UNDO, RESET, KERB, SAVE_EVENT, SETTINGS, SCENE, TEMPLATE, CELL, CHOICE, DISMISS, PARK, PARK_KIND, PARK_SIDE, PARK_GO, PARK_AGAIN,
            VIDEOS, BACK, TAB, PAGE, CARD, PLAY, SKIP, SEEK, FLAT, GLASS, PHONE, DASHCAM, PICK, PICK_ALL, CLIP_LOCK, CLIP_DELETE,
            TUNE_PAGE, TUNE_SET, TUNE_TRY, TUNE_VIEW, TUNE_UNDO, TUNE_RESET, TUNE_PROFILE, TUNE_MORE, TRAILER, WAKE,
            ALIGN, LOOK, SHOT, FILM, PARK_POST, PARK_AT, SCORE_OK, EJECT, SHARE }
    public static final class Hit {
        public final Action action;
        /** Second number: the new value of a setting. */
        public final int index, value;
        Hit(Action action, int index) { this(action, index, 0); }
        Hit(Action action, int index, int value) { this.action = action; this.index = index; this.value = value; }
    }

    public static final int BACK = 0xFF080A0D, PANEL = 0xF214181F, KEY = 0xFF1B212A, LINE = 0xFF2C3540, TEXT = 0xFFF2F5F8,
            MUTED = 0xFF9AA7B5, RED = 0xFFFF4B4B, AMBER = 0xFFFFC23D, GREEN = 0xFF53D68A;
    /** Active buttons; the driver chooses it. */
    private static int accent = Tune.ACCENTS[0];
    static int accent() { return accent; }
    private static final Action[] RAIL = {Action.CLOSE, Action.SAVE_EVENT, Action.VIDEOS, Action.KERB, Action.ARRANGE, Action.SETTINGS},
            /** Arranging needs P, parking does not: they share the fourth place. */
            RAIL_DRIVE = {Action.CLOSE, Action.SAVE_EVENT, Action.VIDEOS, Action.KERB, Action.PARK, Action.SETTINGS};
    /** Reversing: only what helps to park, in the same places as before. */
    private static final Action[] RAIL_REVERSE = {Action.CLOSE, Action.SAVE_EVENT, null, Action.KERB, Action.PARK},
            RAIL_PARK = {Action.CLOSE, Action.SAVE_EVENT, null, null, Action.PARK}, RAIL_VIDEOS = {Action.BACK, null, Action.SHARE, Action.EJECT, Action.PHONE, Action.DASHCAM}, RAIL_REPLAY = {Action.BACK, Action.FILM, Action.FLAT, Action.GLASS},
            RAIL_CLIPS = {Action.BACK, Action.PICK, Action.SHARE, Action.EJECT, Action.PHONE, Action.DASHCAM}, RAIL_PICK = {Action.BACK}, RAIL_WATCH = {Action.BACK, Action.FILM, Action.FLAT, Action.GLASS, Action.CLIP_LOCK, Action.CLIP_DELETE};
    private static final Action[] RAIL_EDIT = {Action.DONE, Action.UNDO, Action.RESET};
    private static Action[] rail(MosaicState m) {
        if (m.screen != MosaicState.Screen.CAMERAS) return m.screen == MosaicState.Screen.VIDEOS ? m.picking ? RAIL_PICK : m.tab > 0 && m.clips.length > 0 ? RAIL_CLIPS : RAIL_VIDEOS : m.watched >= 0 ? RAIL_WATCH : RAIL_REPLAY;
        return m.editing ? RAIL_EDIT : m.park != null ? RAIL_PARK : m.reversing ? RAIL_REVERSE : m.canEdit ? RAIL : RAIL_DRIVE;
    }

    private int width, height;
    private final ParkPanel parkPanel = new ParkPanel();
    private final VideosPanel videos = new VideosPanel();
    private final TunePanel tuning = new TunePanel();
    /** Draws the whole screen in small next to the settings. */
    private MosaicChrome model;
    private MosaicChrome model() { if (model == null) model = new MosaicChrome(); return model; }
    private float s = 1;

    public void size(int width, int height) { this.width = width; this.height = height; s = height / 640f; }

    private boolean hidden;
    private float rail() { return hidden ? 0 : 128 * s; }
    /** Once per call from outside: the bar can be out of sight, and buttons take the driver's colour. */
    private void look(MosaicState m) { hidden = m.barHidden() || m.screen == MosaicState.Screen.TUNE; if (m.tune != null) accent = m.tune.accent(); }
    private float strip() { return 176 * s; }

    /** Camera cells in pixels; arranging leaves room below for the ready-made arrangements. */
    public int[][] cells(MosaicState m) {
        look(m);
        if (m.screen == MosaicState.Screen.TUNE) return tuning.cells(m, model(), width, height, s);
        if (m.screen == MosaicState.Screen.REPLAY) return videos.cells(m, width, height, Math.round(rail()), s);
        if (m.park != null) return parkPanel.cells(width, height, Math.round(rail()), s, m.cornerOn);
        int gap = Math.round(8 * s), left = Math.round(rail()), w = width - left, h = height - (m.editing ? Math.round(strip()) : 0);
        int[][] out = new int[m.layout.size()][];
        for (int i = 0; i < out.length; i++) out[i] = m.layout.template.rect(i, left, 0, w, h, gap);
        return out;
    }
    public int[] fullCell(MosaicState m) { look(m); int left = Math.round(rail()); return new int[]{left, 0, width - left, height}; }

    // ---- geometry shared by drawing and touch ----
    private float[] key(int i) {
        // Six fixed places: a key never moves under the finger when the situation changes.
        float h = 94 * s, gap = (height - 6 * h) / 7;
        return new float[]{7 * s, gap + i * (h + gap), 114 * s, h};
    }
    private float[] template(int i) {
        int n = MosaicTemplate.values().length;
        float w = 190 * s, gap = 16 * s, x = rail() + ((width - rail()) - n * w - (n - 1) * gap) / 2;
        return new float[]{x + i * (w + gap), height - 100 * s, w, 86 * s};
    }
    private float[] tab(int i) {
        int n = MosaicScene.values().length;
        float w = 226 * s, gap = 10 * s, x = rail() + ((width - rail()) - n * w - (n - 1) * gap) / 2;
        return new float[]{x + i * (w + gap), height - strip() + 12 * s, w, 54 * s};
    }
    private float[] sheet() { float w = 1350 * s, h = 404 * s; return new float[]{rail() + (width - rail() - w) / 2, (height - h) / 2, w, h}; }
    private float[] choice(int i) {
        float[] p = sheet();
        float w = 206 * s, h = 138 * s, gx = 14 * s;
        return new float[]{p[0] + 22 * s + (i % 6) * (w + gx), p[1] + 84 * s + (i / 6) * (h + gx), w, h};
    }
    private static boolean in(float[] r, float x, float y) { return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]; }

    /** Framing of the view from above for the renderer; 0 is the usual close one. */
    public float topSpanMm(MosaicState m) { return TunePanel.aligning(m) ? TunePanel.alignSpanMm(m) : m.park == null ? 0 : ParkPanel.SPAN_MM; }
    public float topShiftMm(MosaicState m) { return TunePanel.aligning(m) ? TunePanel.alignShiftMm(m) : ParkPanel.SHIFT_MM; }
    /** Part of the space being placed that lies under the finger. */
    public ParkPanel.Grip parkGrip(MosaicState m, float x, float y) { return m.park == null || m.way != null ? ParkPanel.Grip.NONE : parkPanel.grip(m.park, cells(m)[0], x, y, s); }
    public ParkSpot parkDrag(MosaicState m, ParkPanel.Grip grip, float dx, float dy) { return parkPanel.drag(m.park, grip, cells(m)[0], dx, dy); }

    /** A finger moving over a setting; null when nothing follows it. */
    public Hit drag(MosaicState m, Hit started, float x) { return m.screen != MosaicState.Screen.TUNE || started.action != Action.TUNE_SET && started.action != Action.TUNE_TRY ? null : tuning.drag(m, started, width, s, x); }
    private float[] trailer() { float w = 720 * s; return new float[]{rail() + (width - rail() - w) / 2, height - 104 * s, w, 84 * s}; }

    // ---- looks, dials and marks ----
    /** The looks of the big picture, then the button that takes one. */
    private float[] look(MosaicState m, int i) {
        float w = 138 * s, gap = 8 * s, shot = 168 * s, x = width - shot - 4 * (w + gap) - 14 * s;
        if (i == 0 && !offered(m, 1)) i = 1;
        return i < 4 ? new float[]{x + i * (w + gap), 14 * s, w, 60 * s} : new float[]{width - shot - 12 * s, 14 * s, shot, 60 * s};
    }
    private static final String[][] LOOKS = {{"3D", "Dessus", "Planète", "Jeu"}, {"3D", "Above", "Planet", "Game"}};
    /** From above only makes sense for a recording: live there is a view of its own. */
    private static boolean offered(MosaicState m, int look) { return look != 1 || m.screen == MosaicState.Screen.REPLAY; }
    private Hit looks(MosaicState m, float x, float y) {
        for (int i = 0; i < 5; i++) if ((i == 4 || offered(m, i)) && in(look(m, i), x, y)) return new Hit(i == 4 ? Action.SHOT : Action.LOOK, i);
        return null;
    }
    private void looks(Painter p, MosaicState m) {
        for (int i = 0; i < 5; i++) {
            if (i < 4 && !offered(m, i)) continue;
            float[] r = look(m, i);
            boolean on = m.look == i || i == 0 && !offered(m, m.look) && m.look == 1;
            p.fillRound(r[0], r[1], r[2], r[3], 20 * s, on ? accent : 0xE61B212A);
            p.text(i == 4 ? "Photo" : LOOKS[m.french ? 0 : 1][i], r[0] + r[2] / 2 + (i == 4 ? 22 * s : 0), r[1] + r[3] / 2, 23 * s, true, Painter.CENTER, on ? 0xFF0A1420 : TEXT);
            if (i == 4) {
                float cx = r[0] + 40 * s, cy = r[1] + r[3] / 2 + 1 * s;
                p.strokeRound(cx - 18 * s, cy - 12 * s, 36 * s, 26 * s, 7 * s, 3.5f * s, TEXT);
                p.ring(cx, cy + 1 * s, 7 * s, 3.5f * s, TEXT);
                p.fillRound(cx - 8 * s, cy - 18 * s, 16 * s, 7 * s, 3 * s, TEXT);
            }
        }
    }
    /** Segments of an old dial: top, upper right, lower right, bottom, lower left, upper left, middle. */
    private static final int[] SEGMENTS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
    private static void digit(Painter p, int value, float x, float y, float w, float h, int on, int off) {
        float t = w * 0.17f, m = y + h / 2, g = t * 0.6f;
        float[][] at = {{x + g, y, x + w - g, y}, {x + w, y + g, x + w, m - g}, {x + w, m + g, x + w, y + h - g}, {x + g, y + h, x + w - g, y + h}, {x, m + g, x, y + h - g}, {x, y + g, x, m - g}, {x + g, m, x + w - g, m}};
        int lit = value < 0 ? 0 : SEGMENTS[value];
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < 7; i++) if ((lit >> i & 1) == pass) p.polyline(at[i], false, t, pass == 1 ? on : off);
    }
    /** An old racing game: speed in segments, a bar that fills, the gear. */
    private void dials(Painter p, MosaicState m, int[] c) { dials(p, m.kmh, m.gear, c, Math.max(0.55f, Math.min(1, c[3] / (560 * s))) * s); }
    public static final int DIALS_WIDTH = 414, DIALS_HEIGHT = 212;
    public static void dials(Painter p, float kmh, int gearNow, int[] c, float k) {
        float w = 370 * k, h = 168 * k, x = c[0] + 22 * k, y = c[1] + c[3] - h - 22 * k;
        boolean known = kmh == kmh;
        int speed = known ? Math.min(999, Math.round(Math.abs(kmh))) : 0, ink = accent, off = 0x26FFFFFF;
        p.fillRound(x, y, w, h, 18 * k, 0xD9080A0D);
        p.strokeRound(x + 2 * k, y + 2 * k, w - 4 * k, h - 4 * k, 16 * k, 3 * k, 0xFF3A4552);
        for (int i = 0; i < 3; i++) {
            int unit = i == 0 ? 100 : i == 1 ? 10 : 1;
            digit(p, !known || unit > 1 && speed < unit ? -1 : speed / unit % 10, x + (30 + i * 72) * k, y + 26 * k, 46 * k, 76 * k, ink, off);
        }
        p.text("km/h", x + 240 * k, y + 94 * k, 20 * k, true, Painter.LEFT, MUTED);
        String gear = gearNow == 1 ? "P" : gearNow == 2 ? "R" : gearNow == 3 ? "N" : gearNow == 4 ? "D" : "-";
        p.fillRound(x + 296 * k, y + 22 * k, 54 * k, 54 * k, 10 * k, ink);
        p.text(gear, x + 323 * k, y + 49 * k, 38 * k, true, Painter.CENTER, 0xFF0A1420);
        for (int i = 0; i < 20; i++) {
            boolean lit = speed > i * 7;
            p.fillRound(x + (22 + i * 16.5f) * k, y + 126 * k, 12 * k, 22 * k, 2 * k, !lit ? off : i > 16 ? RED : i > 13 ? AMBER : ink);
        }
    }
    private float[] board() { float w = 880 * s, h = 372 * s; return new float[]{rail() + (width - rail() - w) / 2, (height - h) / 2, w, h}; }
    private static String mark(int tenths, boolean fr) { return tenths % 10 == 0 ? String.valueOf(tenths / 10) : tenths / 10 + (fr ? "," : ".") + tenths % 10; }
    private void score(Painter p, MosaicState m) {
        com.drivehub.kamera.park.ParkScore.Result q = m.score;
        boolean fr = m.french;
        float[] r = board();
        int color = q.tenths >= 80 ? GREEN : q.tenths >= 50 ? AMBER : RED;
        p.fillRound(rail(), 0, width - rail(), height, 0, 0x99050608);
        p.fillRound(r[0], r[1], r[2], r[3], 30 * s, 0xFF12161C);
        p.strokeRound(r[0], r[1], r[2], r[3], 30 * s, 3 * s, color);
        float cx = r[0] + 170 * s, cy = r[1] + r[3] / 2;
        p.ring(cx, cy, 116 * s, 14 * s, 0xFF2C3540);
        float[] arc = new float[82];
        for (int i = 0; i <= 40; i++) { double a = -Math.PI / 2 + 2 * Math.PI * i / 40 * q.tenths / 100; arc[2 * i] = cx + (float) Math.cos(a) * 116 * s; arc[2 * i + 1] = cy + (float) Math.sin(a) * 116 * s; }
        p.polyline(arc, false, 14 * s, color);
        p.text(mark(q.tenths, fr), cx, cy - 8 * s, 84 * s, true, Painter.CENTER, TEXT);
        p.text(fr ? "sur 10" : "out of 10", cx, cy + 52 * s, 24 * s, true, Painter.CENTER, MUTED);
        float x = r[0] + 330 * s, room = r[2] - 360 * s, size = 34 * s, wide = p.measure(m.scoreWords, size, true);
        p.text(q.kerb ? fr ? "Ton créneau" : "Parallel parking" : fr ? "Ta bataille" : "Bay parking", x, r[1] + 48 * s, 24 * s, true, Painter.LEFT, MUTED);
        p.text(m.scoreWords, x, r[1] + 96 * s, wide > room ? size * room / wide : size, true, Painter.LEFT, TEXT);
        String[] names = fr ? new String[]{"Manœuvres", "Trottoir", "Durée"} : new String[]{"Moves", "Kerb", "Time"};
        String[] values = {String.valueOf(q.moves), q.cm > 0 ? q.cm + " cm" + (q.degrees >= 2 ? fr ? ", de travers" : ", crooked" : fr ? ", bien droit" : ", straight") : fr ? "pas vu" : "not seen", VideosPanel.length(q.seconds, fr)};
        float y = r[1] + 158 * s;
        for (int i = 0; i < 3; i++) {
            if (i == 1 && !q.kerb) continue;
            p.text(names[i], x, y, 25 * s, false, Painter.LEFT, 0xFFC2CCD6);
            p.text(values[i], r[0] + r[2] - 32 * s, y, 27 * s, true, Painter.RIGHT, TEXT);
            y += 46 * s;
        }
        p.text(m.scoreRecord ? fr ? "Nouveau record !" : "New record!" : (fr ? "Ton record : " : "Your record: ") + mark(m.scoreBest, fr), x, r[1] + r[3] - 46 * s, 27 * s, true, Painter.LEFT, m.scoreRecord ? GREEN : accent);
    }

    public Hit hit(MosaicState m, float x, float y) {
        look(m);
        if (m.score != null && m.screen == MosaicState.Screen.CAMERAS) return new Hit(Action.SCORE_OK, -1);
        if (m.screen == MosaicState.Screen.VIDEOS && m.share != null) return new Hit(Action.SHARE, 0);
        if (m.screen == MosaicState.Screen.TUNE) return tuning.hit(m, model(), width, height, s, x, y);
        // The first touch only brings the buttons back.
        if (hidden) return new Hit(Action.WAKE, -1);
        if (m.trailerAsks && m.screen == MosaicState.Screen.CAMERAS && !m.editing && m.park == null && in(trailer(), x, y)) return new Hit(Action.TRAILER, -1);
        if (m.choosing >= 0) {
            for (int i = 0; i < TileKind.values().length; i++) if (in(choice(i), x, y)) return new Hit(Action.CHOICE, i);
            return new Hit(in(sheet(), x, y) ? Action.NONE : Action.DISMISS, -1);
        }
        Action[] rail = rail(m);
        if (x < rail()) {
            // Whole rail height is touchable: no dead zone between keys.
            int best = -1; float distance = Float.MAX_VALUE;
            for (int i = 0; i < rail.length; i++) {
                if (rail[i] == null) continue;
                float[] k = key(i); float d = Math.abs(y - k[1] - k[3] / 2);
                if (d < distance) { distance = d; best = i; }
            }
            return new Hit(distance < 54 * s ? rail[best] : Action.NONE, -1);
        }
        if (m.screen == MosaicState.Screen.VIDEOS) return videos.hit(m, width, height, rail(), s, x, y);
        if (m.looks()) { Hit look = looks(m, x, y); if (look != null) return look; }
        if (m.screen == MosaicState.Screen.REPLAY) return videos.hitPlayer(m, width, height, rail(), s, x, y);
        if (m.park != null) { int[] post = parkPanel.post(m, cells(m)[0], x, y); if (post != null) return new Hit(Action.PARK_POST, post[0], post[1]); post = parkPanel.ground(m, cells(m)[0], x, y); return post != null ? new Hit(Action.PARK_AT, post[0], post[1]) : new Hit(parkPanel.hit(m, width, height, rail(), s, x, y), -1); }
        if (m.editing) for (int i = 0; i < MosaicTemplate.values().length; i++) if (in(template(i), x, y)) return new Hit(Action.TEMPLATE, i);
        if (m.editing) for (int i = 0; i < MosaicScene.values().length; i++) if (in(tab(i), x, y)) return new Hit(Action.SCENE, i);
        if (m.zoomed >= 0) return new Hit(Action.CELL, m.zoomed);
        int[][] cells = cells(m);
        for (int i = 0; i < cells.length; i++) {
            int[] c = cells[i];
            if (x >= c[0] && x < c[0] + c[2] && y >= c[1] && y < c[1] + c[3]) return new Hit(Action.CELL, i);
        }
        return new Hit(Action.NONE, -1);
    }

    // ---- drawing ----
    public void draw(Painter p, MosaicState m) {
        look(m);
        if (m.screen == MosaicState.Screen.TUNE) { tuning.draw(p, m, model(), width, height, s); look(m); if (!m.message.isEmpty()) banner(p, m.message, height * 0.4f, AMBER); return; }
        if (m.screen != MosaicState.Screen.CAMERAS) {
            p.fillRound(0, 0, rail() - 0.5f, height, 0, BACK);
            if (m.screen == MosaicState.Screen.VIDEOS) videos.draw(p, m, width, height, rail(), s);
            else {
                int[][] shown = cells(m);
                for (int i = 0; i < shown.length; i++) {
                    p.cornerMask(shown[i][0], shown[i][1], shown[i][2], shown[i][3], 20 * s, BACK);
                    if (shown.length > 1) p.text(m.kind(i).label(m.french), shown[i][0] + 22 * s, shown[i][1] + 30 * s, 23 * s, true, Painter.LEFT, TEXT);
                }
                if (m.looks()) { looks(p, m); if (m.look == 3) dials(p, m, shown[0]); }
                videos.drawPlayer(p, m, width, height, rail(), s);
            }
            rail(p, m);
            if (!m.message.isEmpty() && m.screen == MosaicState.Screen.REPLAY) banner(p, m.message, (height - 72 * s) / 2, AMBER);
            if (m.share != null && m.screen == MosaicState.Screen.VIDEOS) share(p, m);
            if (!m.toast.isEmpty()) banner(p, m.toast, height - 100 * s, accent); else film(p, m);
            return;
        }
        p.fillRound(0, 0, rail() - 0.5f, height, 0, BACK);
        int[][] cells = m.zoomed >= 0 ? new int[][]{fullCell(m)} : cells(m);
        for (int i = 0; i < cells.length; i++) cell(p, m, cells[i], m.zoomed >= 0 ? m.zoomed : i);
        for (int i = 0; i < cells.length; i++) if (m.kind(m.zoomed >= 0 ? m.zoomed : i) == TileKind.GAME && !m.editing) dials(p, m, cells[i]);
        if (m.looks()) looks(p, m);
        if (m.park != null) parkPanel.draw(p, m, cells[0], width, height, rail(), s);
        if (m.editing) { strip(p, m); subject(p, m); }
        if (hidden) { if (m.rec == MosaicState.Rec.RECORDING) p.circle(22 * s, height - 22 * s, 7 * s, RED); } else rail(p, m);
        if (m.trailerAsks && !m.editing && m.park == null) {
            float[] t = trailer();
            p.fillRound(t[0], t[1], t[2], t[3], 24 * s, accent);
            p.text(m.french ? "Remorque bien droite ? Touche ici" : "Trailer standing straight? Tap here", t[0] + t[2] / 2, t[1] + t[3] / 2, 27 * s, true, Painter.CENTER, 0xFF0A1420);
        }
        if (m.dragging >= 0) drag(p, m);
        if (m.choosing >= 0) sheet(p, m);
        if (!m.message.isEmpty()) banner(p, m.message, (height - 72 * s) / 2, AMBER);
        if (m.score != null) score(p, m);
        else if (!m.toast.isEmpty()) banner(p, m.toast, height - 100 * s, accent);
    }
    /** The code to scan. Black on white whatever the colours of the app: that is what phones read. */
    private void share(Painter p, MosaicState m) {
        boolean fr = m.french, ok = m.share.code != null;
        float w = (ok ? 1180 : 900) * s, h = (ok ? 540 : 300) * s, x = rail() + (width - rail() - w) / 2, y = (height - h) / 2;
        p.fillRound(rail(), 0, width - rail(), height, 0, 0xB0080A0D);
        p.fillRound(x, y, w, h, 32 * s, 0xFF161C24);
        if (!ok) {
            p.text(m.share.problem, x + w / 2, y + h / 2 - 34 * s, 32 * s, true, Painter.CENTER, TEXT);
            p.text(fr ? "Partage la connexion de ton téléphone avec la voiture, puis réessaie" : "Share your phone's connection with the car, then try again", x + w / 2, y + h / 2 + 24 * s, 24 * s, false, Painter.CENTER, MUTED);
            return;
        }
        int n = m.share.code.length;
        float side = h - 72 * s, one = (float) Math.floor(side / (n + 8)), left = x + 36 * s + (side - one * n) / 2, top = y + 36 * s + (side - one * n) / 2;
        p.fillRound(x + 36 * s, y + 36 * s, side, side, 18 * s, 0xFFFFFFFF);
        for (int r = 0; r < n; r++) for (int c = 0; c < n; ) {
            int from = c;
            while (c < n && m.share.code[r][c]) c++;
            if (c > from) p.fillRound(left + from * one, top + r * one, (c - from) * one, one, 0, 0xFF000000); else c++;
        }
        float tx = x + 36 * s + side + 44 * s;
        p.text(fr ? "Tes vidéos sur ton téléphone" : "Your videos on your phone", tx, y + 92 * s, 34 * s, true, Painter.LEFT, TEXT);
        String[] steps = fr ? new String[]{"1.  Le téléphone et la voiture sur le même", "     Wi-Fi, ou le partage de connexion du téléphone", "2.  Vise ce code avec l’appareil photo", "3.  Regarde ou garde ce que tu veux"}
                : new String[]{"1.  Phone and car in the same Wi-Fi,", "     or the hotspot of the phone", "2.  Point the camera at this code", "3.  Watch or save what you like"};
        for (int i = 0; i < steps.length; i++) p.text(steps[i], tx, y + (164 + i * 44) * s, 25 * s, false, Painter.LEFT, 0xFFD5DDE5);
        String url = m.share.address.substring(Math.min(7, m.share.address.length())); // Without http://
        float size = 25 * s, room = x + w - 36 * s - tx, wide = p.measure(url, size, true);
        p.text(url, tx, y + 376 * s, wide > room ? size * room / wide : size, true, Painter.LEFT, accent);
        p.text(fr ? "Se ferme tout seul après 10 minutes sans rien faire." : "Closes by itself after ten quiet minutes.", tx, y + 432 * s, 21 * s, false, Painter.LEFT, MUTED);
        p.text(fr ? "Touche l’écran pour revenir" : "Tap the screen to go back", tx, y + 470 * s, 21 * s, false, Painter.LEFT, MUTED);
    }
    private void film(Painter p, MosaicState m) {
        if (m.film < 0) return;
        banner(p, (m.french ? "Film en préparation : " : "Making the film: ") + Math.round(m.film * 100) + " %" + (m.filmWaits ? m.french ? " · j’attends que tu t’arrêtes" : " · waiting for a stop" : ""), height - (m.screen == MosaicState.Screen.REPLAY ? 236 : 100) * s, accent);
    }

    private void cell(Painter p, MosaicState m, int[] c, int index) {
        TileKind kind = m.kind(index);
        float x = c[0], y = c[1], w = c[2], h = c[3], radius = 20 * s;
        if (m.editing) p.fillRound(x, y, w, h, 0, m.dragging == index ? 0xC0080A0D : 0x80080A0D);
        else if (m.names() > 0) p.gradientDown(x, y, w, Math.min(h, 88 * s), fade(0x99080A0D, m.names()), 0x00080A0D);
        p.cornerMask(x, y, w, h, radius, BACK);
        String label = kind.label(m.french);
        if (m.editing) {
            boolean target = m.dragging >= 0 && m.dragging != index && inside(c, m.dragX, m.dragY);
            p.strokeRound(x + 2 * s, y + 2 * s, w - 4 * s, h - 4 * s, radius - 2 * s, (target ? 5 : 3) * s, target ? accent : 0xFF5B6B7D);
            if (m.dragging != index) {
                icon(p, kind, x + w / 2, y + h / 2 - 30 * s, 34 * s, TEXT);
                p.text(label, x + w / 2, y + h / 2 + 32 * s, 26 * s, true, Painter.CENTER, TEXT);
                p.text(m.french ? "Toucher pour changer" : "Tap to change", x + w / 2, y + h / 2 + 64 * s, 20 * s, false, Painter.CENTER, 0xFFC2CCD6);
            }
            return;
        }
        boolean close = kind == TileKind.TOP && m.zoomCm > 0 && m.park == null;
        if (close) label = m.zoomFront ? m.french ? "Zoom avant" : "Front zoom" : m.french ? "Zoom arrière" : "Rear zoom";
        if (kind == TileKind.CORNER) label = (m.corner & 1) == 0 ? m.french ? "Coin avant gauche" : "Front left corner" : m.french ? "Coin avant droit" : "Front right corner";
        if (kind == TileKind.CORNERS) {
            float gap = CORNER_GAP * s;
            p.fillRound(x + (w - gap) / 2, y, gap, h, 0, BACK); p.fillRound(x, y + (h - gap) / 2, w, gap, 0, BACK);
            return;
        }
        int cm = kind == TileKind.REAR ? m.rearCm : kind == TileKind.FRONT ? m.frontCm : close ? m.zoomCm : -1;
        // One big number is enough: it belongs to the picture that zooms in.
        if (m.zoomCm > 0 && m.park == null && !close && kind == (m.zoomFront ? TileKind.FRONT : TileKind.REAR) && zoomSeen(m)) cm = -1;
        boolean fits = cm <= 0 || w > 2 * p.measure(label, 23 * s, true) + 220 * s;
        if (fits && kind != TileKind.KERB && (m.names() > 0 || close || kind == TileKind.CORNER)) p.text(label, x + 22 * s, y + 30 * s, 23 * s, true, Painter.LEFT, fade(TEXT, close || kind == TileKind.CORNER ? 1 : m.names()));
        if (kind == TileKind.KERB) kerb(p, m, c, s);
        if (cm > 0) distance(p, x + w / 2, y + 48 * s, cm, s);
        if (kind == TileKind.CORNER && m.cornerGap != MosaicState.UNKNOWN) {
            // Whoever keeps the wheel like this touches the kerb, or passes it by so much.
            String text = m.cornerGap < 3 ? m.french ? "Ça touche" : "It touches" : (m.french ? "Trottoir " : "Kerb ") + m.cornerGap + " cm";
            int color = m.cornerGap < 3 ? RED : m.cornerGap < 15 ? AMBER : TEXT;
            float tw = p.measure(text, 26 * s, true) + 44 * s;
            p.fillRound(x + (w - tw) / 2, y + h - 66 * s, tw, 50 * s, 25 * s, 0xE6101318);
            p.text(text, x + w / 2, y + h - 41 * s, 26 * s, true, Painter.CENTER, color);
        }
        if (kind.camera() == 3) for (int side = 0; side < 2; side++) if ((m.cross >> side & 1) != 0) crossing(p, side == 0 ? x + 58 * s : x + w - 58 * s, y + h / 2, side == 0 ? 1 : -1, s);
        int camera = kind.camera();
        if (camera >= 0 ? (m.cameras >> camera & 1) == 0 : m.cameras != 15) {
            String lost = camera >= 0 || m.cameras == 0 ? (m.french ? "Pas d’image" : "No picture") : (m.french ? "Caméra manquante" : "Camera missing");
            float tw = p.measure(lost, 22 * s, true) + 44 * s;
            p.fillRound(x + (w - tw) / 2, y + h - 66 * s, tw, 46 * s, 23 * s, 0xE6101318);
            p.text(lost, x + w / 2, y + h - 43 * s, 22 * s, true, Painter.CENTER, AMBER);
        }
    }

    /** Between the four corners, for a height of 640. */
    static final float CORNER_GAP = 8;
    /** Someone comes from this side: two arrows into the picture. */
    private static void crossing(Painter p, float cx, float cy, int way, float s) {
        p.fillRound(cx - 44 * s, cy - 44 * s, 88 * s, 88 * s, 26 * s, 0xE6101318);
        for (int i = 0; i < 2; i++) { float x = cx + way * (i * 24 - 20) * s; p.polyline(new float[]{x, cy - 20 * s, x + way * 18 * s, cy, x, cy + 20 * s}, false, 7 * s, AMBER); }
    }
    /** Colour bands follow the car's own sensor levels: red under 60 cm, amber under 1 m. */
    static int distanceColor(int cm) { return cm < 60 ? RED : cm < 100 ? AMBER : GREEN; }

    private static boolean zoomSeen(MosaicState m) {
        if (m.zoomed >= 0) return m.kind(m.zoomed) == TileKind.TOP;
        for (int i = 0; i < m.layout.size(); i++) if (m.kind(i) == TileKind.TOP) return true;
        return false;
    }
    static void distance(Painter p, float cx, float cy, int cm, float s) {
        String number = String.valueOf(cm);
        float nw = p.measure(number, 44 * s, true), uw = p.measure("cm", 22 * s, true), w = nw + uw + 60 * s;
        int color = distanceColor(cm);
        p.fillRound(cx - w / 2, cy - 31 * s, w, 62 * s, 31 * s, 0xEB0C0F13);
        p.strokeRound(cx - w / 2 + 1.5f * s, cy - 29.5f * s, w - 3 * s, 59 * s, 29.5f * s, 3 * s, color);
        p.text(number, cx - w / 2 + 26 * s, cy, 44 * s, true, Painter.LEFT, TEXT);
        p.text("cm", cx - w / 2 + 34 * s + nw, cy + 7 * s, 22 * s, true, Painter.LEFT, color);
    }
    static int fade(int argb, float alpha) { return (argb & 0xFFFFFF) | Math.round((argb >>> 24) * alpha) << 24; }

    /** Room between the body and the kerb next to each wheel; without a clear kerb only the fixed marks. */
    static void kerb(Painter p, MosaicState m, int[] cell, float s) {
        for (int i = 0; i < 2; i++) {
            int[] c = KerbFrame.part(cell, i == 0);
            KerbFrame f = KerbFrame.of(m.kerbRight, i == 0, c);
            float size = Math.max(0.55f, Math.min(1, c[2] / (380 * s))) * s;
            // The body, and the tyre where it touches the ground: a turned front wheel is seen turned.
            float edge = f.px(c, f.beside(0)), out = m.kerbRight ? 1 : -1;
            p.fillRound(m.kerbRight ? c[0] : edge, c[1], m.kerbRight ? edge - c[0] : c[0] + c[2] - edge, c[3], 0, 0xB3101419);
            double[] w = f.tyre(i == 0 ? m.wheelAngle : 0);
            float[] at = new float[8];
            for (int k = 0; k < 4; k++) { at[2 * k] = f.px(c, w[2 * k]); at[2 * k + 1] = f.py(c, w[2 * k + 1]); }
            p.fillPolygon(at, 0xF2262C33); p.polyline(at, true, 3 * size, 0xFFC2CCD6);
            int cm = i == 0 ? m.kerbFront : m.kerbRear;
            boolean measured = cm > 0 && m.tune != null && m.tune.on(Opt.KERB_CM);
            if (measured) {
                int color = cm < 10 ? RED : cm < 20 ? AMBER : TEXT;
                float to = f.px(c, f.beside(cm * 10)), y = c[1] + c[3] * 0.5f;
                p.polyline(new float[]{edge, y, to, y}, false, 5 * size, color);
                p.polyline(new float[]{to, y - 22 * size, to, y + 22 * size}, false, 5 * size, color);
                String text = cm + " cm";
                float wide = p.measure(text, 44 * size, true) + 40 * size, x = m.kerbRight ? Math.min(to + 22 * size, c[0] + c[2] - wide - 8 * size) : Math.max(to - 22 * size - wide, c[0] + 8 * size);
                p.fillRound(x, y - 33 * size, wide, 66 * size, 33 * size, 0xEB0C0F13);
                p.text(text, x + wide / 2, y, 44 * size, true, Painter.CENTER, color);
            }
            for (int mark = 200; mark <= 600; mark += 200) {
                float x = f.px(c, f.beside(mark));
                if (x > c[0] + 14 * s && x < c[0] + c[2] - 14 * s) p.text(String.valueOf(mark / 10), x + out * -14 * s, c[1] + c[3] - 16 * s, 19 * s, true, Painter.CENTER, 0xE6F2F5F8);
            }
            p.text(i == 0 ? m.french ? "Roue avant" : "Front wheel" : m.french ? "Roue arrière" : "Rear wheel", m.kerbRight ? c[0] + c[2] - 14 * s : c[0] + 14 * s, c[1] + (i == 0 ? 26 : 26) * s, 20 * s, true, m.kerbRight ? Painter.RIGHT : Painter.LEFT, 0xE6F2F5F8);
        }
        int[] b = KerbFrame.part(cell, false);
        if (b[0] == cell[0]) p.fillRound(cell[0], cell[1] + (cell[3] - (cell[3] - 2 * b[3])) / 2f, cell[2], cell[3] - 2 * b[3], 0, BACK);
        else p.fillRound(cell[0] + b[2], cell[1], cell[2] - 2 * b[2], cell[3], 0, BACK);
    }

    /** What is being arranged, in words. */
    private void subject(Painter p, MosaicState m) {
        if (m.choosing >= 0) return;
        String text = (m.french ? "Tu règles : " : "Arranging: ") + m.scene.label(m.french);
        float w = p.measure(text, 24 * s, true) + 56 * s, x = rail() + (width - rail() - w) / 2;
        p.fillRound(x, 14 * s, w, 52 * s, 26 * s, 0xF20E1217);
        p.text(text, x + w / 2, 40 * s, 24 * s, true, Painter.CENTER, TEXT);
    }

    private void rail(Painter p, MosaicState m) {
        Action[] rail = rail(m);
        for (int i = 0; i < rail.length; i++) {
            if (rail[i] == null) continue;
            float[] k = key(i);
            float cx = k[0] + k[2] / 2, cy = k[1] + k[3] / 2 - (rail[i] == Action.DASHCAM ? 19 : 13) * s;
            boolean on = rail[i] == Action.KERB && m.scene == MosaicScene.KERB || rail[i] == Action.DONE || (rail[i] == Action.RESET || rail[i] == Action.CLIP_DELETE || rail[i] == Action.EJECT) && m.sure || rail[i] == Action.CLIP_LOCK && locked(m) || rail[i] == Action.PARK && m.park != null || rail[i] == Action.GLASS && m.glass > 0 || rail[i] == Action.FLAT && m.replayFlat || rail[i] == Action.PHONE && !m.phone.isEmpty();
            boolean off = rail[i] == Action.ARRANGE && !m.canEdit || rail[i] == Action.UNDO && !m.canUndo;
            p.fillRound(k[0], k[1], k[2], k[3], 22 * s, on ? accent : KEY);
            int ink = on ? 0xFF0A1420 : off ? 0xFF5A6673 : TEXT;
            switch (rail[i]) {
                case CLOSE: line(p, ink, false, cx - 15 * s, cy - 15 * s, cx + 15 * s, cy + 15 * s); line(p, ink, false, cx + 15 * s, cy - 15 * s, cx - 15 * s, cy + 15 * s); break;
                case DONE: line(p, ink, false, cx - 18 * s, cy + 1 * s, cx - 5 * s, cy + 14 * s, cx + 19 * s, cy - 13 * s); break;
                case UNDO: // arrow turning back
                    float[] arc = new float[28];
                    for (int j = 0; j < 14; j++) { double a = Math.toRadians(150 - j * 20); arc[2 * j] = cx + 2 * s + (float) Math.cos(a) * 17 * s; arc[2 * j + 1] = cy + 3 * s - (float) Math.sin(a) * 17 * s; }
                    p.polyline(arc, false, 4.5f * s, ink);
                    p.fillPolygon(new float[]{cx - 25 * s, cy - 14 * s, cx - 16 * s, cy + 6 * s, cx - 3 * s, cy - 11 * s}, ink); break;
                case RESET: // the ready-made arrangement
                    p.strokeRound(cx - 24 * s, cy - 19 * s, 48 * s, 38 * s, 7 * s, 4 * s, ink);
                    p.fillRound(cx - 17 * s, cy - 12 * s, 11 * s, 24 * s, 3 * s, ink); p.fillRound(cx - 2 * s, cy - 12 * s, 19 * s, 24 * s, 3 * s, ink); break;
                case BACK: line(p, ink, false, cx + 9 * s, cy - 18 * s, cx - 10 * s, cy, cx + 9 * s, cy + 18 * s); break;
                case VIDEOS: // film strip with a play mark, and a red dot when something waits to be seen
                    p.strokeRound(cx - 25 * s, cy - 19 * s, 50 * s, 38 * s, 9 * s, 4 * s, ink);
                    p.fillPolygon(new float[]{cx - 6 * s, cy - 10 * s, cx + 11 * s, cy, cx - 6 * s, cy + 10 * s}, ink);
                    if (m.unseen) { p.circle(cx + 27 * s, cy - 25 * s, 12 * s, KEY); p.circle(cx + 27 * s, cy - 25 * s, 9 * s, RED); } break;
                case PHONE:
                    p.strokeRound(cx - 13 * s, cy - 23 * s, 26 * s, 46 * s, 7 * s, 4 * s, ink);
                    p.polyline(new float[]{cx - 4 * s, cy + 15 * s, cx + 4 * s, cy + 15 * s}, false, 3 * s, ink); break;
                case SHARE: // the corners of a code
                    for (int j = 0; j < 3; j++) { float ax = cx + (j == 1 ? 3 : -21) * s, ay = cy + (j == 2 ? 3 : -21) * s; p.strokeRound(ax, ay, 18 * s, 18 * s, 4 * s, 4 * s, ink); p.fillRound(ax + 6.5f * s, ay + 6.5f * s, 5 * s, 5 * s, 0, ink); }
                    for (int j = 0; j < 4; j++) p.fillRound(cx + (j % 2 == 0 ? 4 : 14) * s, cy + (j / 2 == 0 ? 4 : 14) * s, 6 * s, 6 * s, 0, ink); break;
                case PICK: // a list with one mark set
                    p.strokeRound(cx - 22 * s, cy - 22 * s, 44 * s, 44 * s, 10 * s, 4 * s, ink);
                    line(p, ink, false, cx - 10 * s, cy + 1 * s, cx - 2 * s, cy + 9 * s, cx + 12 * s, cy - 8 * s); break;
                case CLIP_LOCK: padlock(p, cx, cy, 1.25f * s, ink, locked(m)); break;
                case CLIP_DELETE:
                    p.polyline(new float[]{cx - 19 * s, cy - 14 * s, cx + 19 * s, cy - 14 * s}, false, 4 * s, ink);
                    p.polyline(new float[]{cx - 6 * s, cy - 20 * s, cx + 6 * s, cy - 20 * s}, false, 4 * s, ink);
                    p.polyline(new float[]{cx - 14 * s, cy - 13 * s, cx - 11 * s, cy + 20 * s, cx + 11 * s, cy + 20 * s, cx + 14 * s, cy - 13 * s}, false, 4 * s, ink);
                    for (int j = -1; j <= 1; j += 2) p.polyline(new float[]{cx + j * 4.5f * s, cy - 5 * s, cx + j * 4.5f * s, cy + 12 * s}, false, 3 * s, ink); break;
                case EJECT:
                    p.fillPolygon(new float[]{cx, cy - 18 * s, cx + 20 * s, cy + 4 * s, cx - 20 * s, cy + 4 * s}, ink);
                    p.fillRound(cx - 20 * s, cy + 10 * s, 40 * s, 7 * s, 2 * s, ink); break;
                case FILM: // clapper board
                    p.strokeRound(cx - 23 * s, cy - 8 * s, 46 * s, 28 * s, 6 * s, 4 * s, ink);
                    p.polyline(new float[]{cx - 22 * s, cy - 15 * s, cx + 20 * s, cy - 24 * s}, false, 6 * s, ink); break;
                case FLAT: // four pictures
                    for (int j = 0; j < 4; j++) p.fillRound(cx - 23 * s + (j % 2) * 25 * s, cy - 18 * s + (j / 2) * 20 * s, 21 * s, 16 * s, 4 * s, ink); break;
                case GLASS: // see-through car
                    p.strokeRound(cx - 13 * s, cy - 24 * s, 26 * s, 48 * s, 11 * s, 4 * s, ink);
                    for (int j = -1; j <= 1; j++) p.polyline(new float[]{cx - 7 * s, cy + j * 12 * s + 5 * s, cx + 7 * s, cy + j * 12 * s - 5 * s}, false, 3 * s, ink); break;
                case PARK: // the road sign
                    p.strokeRound(cx - 24 * s, cy - 24 * s, 48 * s, 48 * s, 12 * s, 4 * s, ink);
                    p.text("P", cx, cy, 36 * s, true, Painter.CENTER, ink); break;
                case KERB: icon(p, TileKind.KERB, cx, cy, 27 * s, ink); break;
                case ARRANGE:
                    float a = 11 * s, o = 5 * s;
                    p.fillRound(cx - o - 2 * a + 3 * s, cy - 19 * s, 2 * a, 38 * s, 5 * s, ink);
                    p.fillRound(cx + o, cy - 19 * s, 2 * a - 3 * s, 16 * s, 5 * s, ink); p.fillRound(cx + o, cy + 3 * s, 2 * a - 3 * s, 16 * s, 5 * s, ink); break;
                case SETTINGS: case DASHCAM:
                    for (int j = -1; j <= 1; j++) { float y = cy + j * 13 * s, knob = cx + (j == 0 ? -8 : 8) * s; p.polyline(new float[]{cx - 20 * s, y, cx + 20 * s, y}, false, 4 * s, ink); p.circle(knob, y, 7 * s, on ? accent : KEY); p.ring(knob, y, 5.5f * s, 4 * s, ink); } break;
                default: record(p, m, cx, cy);
            }
            String word = word(rail[i], m);
            float size = 19 * s, wide = p.measure(word, size, true);
            if (rail[i] == Action.DASHCAM) {
                int gap = word.indexOf(' ');
                for (int j = 0; j < 2; j++) p.text(j == 0 ? word.substring(0, gap) : word.substring(gap + 1), cx, k[1] + k[3] + (j * 17 - 29) * s, 17 * s, true, Painter.CENTER, ink);
                continue;
            }
            if (wide > k[2] - 8 * s) size *= (k[2] - 8 * s) / wide;
            p.text(word, cx, k[1] + k[3] - 17 * s, size, true, Painter.CENTER, ink);
        }
    }

    static void padlock(Painter p, float cx, float cy, float s, int ink, boolean shut) {
        p.fillRound(cx - 13 * s, cy - 2 * s, 26 * s, 20 * s, 5 * s, ink);
        float lift = shut ? 0 : -5 * s;
        float[] bow = new float[22];
        for (int i = 0; i < 9; i++) { double a = Math.toRadians(180 - i * 22.5); bow[2 + 2 * i] = cx + (float) Math.cos(a) * 8 * s; bow[3 + 2 * i] = cy - 8 * s + lift - (float) Math.sin(a) * 8 * s; }
        bow[0] = bow[2]; bow[1] = cy; bow[20] = bow[18]; bow[21] = shut ? cy : cy - 9 * s;
        p.polyline(bow, false, 4 * s, ink);
    }
    private static boolean locked(MosaicState m) { return m.watched >= 0 && m.watched < m.clips.length && m.clips[m.watched].locked; }

    /** Every key says what a tap does. */
    static String word(Action a, MosaicState m) {
        boolean fr = m.french;
        switch (a) {
            case CLOSE: return fr ? "Fermer" : "Close";
            case BACK: return fr ? "Retour" : "Back";
            case VIDEOS: return "Dashcam";
            case DASHCAM: return fr ? "Réglages dashcam" : "Dashcam settings";
            case KERB: return fr ? "Trottoir" : "Kerb";
            case PARK: return m.park != null ? fr ? "Arrêter" : "Stop" : fr ? "Se garer" : "Park";
            case ARRANGE: return fr ? "Organiser" : "Arrange";
            case SETTINGS: return fr ? "Réglages" : "Settings";
            case DONE: return fr ? "Terminé" : "Done";
            case UNDO: return fr ? "Annuler" : "Undo";
            case RESET: return m.sure ? fr ? "Sûr ?" : "Sure?" : fr ? "D’origine" : "Original";
            case GLASS: return fr ? "Transparence" : "See-through";
            case FLAT: return fr ? "4 caméras" : "4 cameras";
            case EJECT: return m.sure ? fr ? "Sûr ?" : "Sure?" : fr ? "Retirer clé" : "Eject stick";
            case FILM: return fr ? "Faire un film" : "Make a film";
            case PICK: return fr ? "Sélection" : "Select";
            case CLIP_LOCK: return locked(m) ? fr ? "Verrouillée" : "Locked" : fr ? "Verrouiller" : "Lock";
            case CLIP_DELETE: return m.sure ? fr ? "Sûr ?" : "Sure?" : fr ? "Supprimer" : "Delete";
            case PHONE: return fr ? "Alertes tél." : "Alerts";
            case SHARE: return fr ? "Code QR" : "QR code";
            default:
                switch (m.rec) {
                    case RECORDING: return fr ? "Garder clip" : "Keep clip";
                    case STARTING: return fr ? "Démarre" : "Starting";
                    case PAUSED: return fr ? "En pause" : "Paused";
                    case ERROR: return fr ? "Erreur" : "Error";
                    default: return fr ? "Pas filmé" : "Not filming";
                }
        }
    }

    private void record(Painter p, MosaicState m, float cx, float cy) {
        int color = m.rec == MosaicState.Rec.RECORDING ? RED : m.rec == MosaicState.Rec.OFF ? 0xFF5A6673 : AMBER;
        p.ring(cx, cy, 19 * s, 4 * s, color);
        if (m.rec == MosaicState.Rec.RECORDING) p.circle(cx, cy, 11 * s, color);
    }

    private void line(Painter p, int argb, boolean closed, float... xy) {
        p.polyline(xy, closed, 5 * s, argb);
    }

    private void strip(Painter p, MosaicState m) {
        p.fillRound(rail(), height - strip(), width - rail(), strip(), 0, BACK);
        MosaicScene[] scenes = MosaicScene.values();
        for (int i = 0; i < scenes.length; i++) {
            float[] r = tab(i);
            boolean on = scenes[i] == m.scene;
            if (on) p.fillRound(r[0], r[1], r[2], r[3], 27 * s, KEY);
            p.text(scenes[i].label(m.french), r[0] + r[2] / 2, r[1] + r[3] / 2, 21 * s, on, Painter.CENTER, on ? TEXT : MUTED);
        }
        MosaicTemplate[] all = MosaicTemplate.values();
        for (int i = 0; i < all.length; i++) {
            float[] r = template(i);
            boolean on = all[i] == m.layout.template;
            p.fillRound(r[0], r[1], r[2], r[3], 16 * s, KEY);
            for (int c = 0; c < all[i].size(); c++) {
                int[] q = all[i].rect(c, Math.round(r[0] + 14 * s), Math.round(r[1] + 12 * s), Math.round(r[2] - 28 * s), Math.round(r[3] - 24 * s), Math.round(5 * s));
                p.fillRound(q[0], q[1], q[2], q[3], 6 * s, on ? accent : 0xFF5B6B7D);
            }
            if (on) p.strokeRound(r[0] + 1.5f * s, r[1] + 1.5f * s, r[2] - 3 * s, r[3] - 3 * s, 15 * s, 3 * s, accent);
        }
    }

    private void drag(Painter p, MosaicState m) {
        float w = 260 * s, h = 120 * s, x = m.dragX - w / 2, y = m.dragY - h / 2;
        p.fillRound(x, y, w, h, 20 * s, PANEL);
        p.strokeRound(x, y, w, h, 20 * s, 3 * s, accent);
        icon(p, m.layout.tile(m.dragging), m.dragX, m.dragY - 18 * s, 28 * s, TEXT);
        p.text(m.layout.tile(m.dragging).label(m.french), m.dragX, m.dragY + 36 * s, 23 * s, true, Painter.CENTER, TEXT);
    }

    private void sheet(Painter p, MosaicState m) {
        p.fillRound(rail(), 0, width - rail(), height, 0, 0xB0050608);
        float[] r = sheet();
        p.fillRound(r[0], r[1], r[2], r[3], 26 * s, 0xFF12161C);
        p.strokeRound(r[0], r[1], r[2], r[3], 26 * s, 2 * s, LINE);
        p.text(m.french ? "Que veux-tu voir ici ?" : "What should be shown here?", r[0] + 26 * s, r[1] + 43 * s, 30 * s, true, Painter.LEFT, TEXT);
        TileKind[] all = TileKind.values();
        for (int i = 0; i < all.length; i++) {
            float[] c = choice(i);
            boolean on = m.layout.tile(m.choosing) == all[i], used = m.layout.find(all[i]) >= 0;
            p.fillRound(c[0], c[1], c[2], c[3], 18 * s, on ? accent : KEY);
            int ink = on ? 0xFF0A1420 : TEXT;
            icon(p, all[i], c[0] + c[2] / 2, c[1] + 54 * s, 26 * s, ink);
            p.text(all[i].label(m.french), c[0] + c[2] / 2, c[1] + 114 * s, 20 * s, true, Painter.CENTER, ink);
            if (used && !on) p.circle(c[0] + c[2] - 20 * s, c[1] + 20 * s, 6 * s, accent);
        }
    }

    private void banner(Painter p, String text, float y, int color) {
        float w = p.measure(text, 26 * s, true) + 88 * s, x = rail() + (width - rail() - w) / 2;
        p.fillRound(x, y, w, 72 * s, 36 * s, 0xF20E1217);
        p.circle(x + 36 * s, y + 36 * s, 8 * s, color);
        p.text(text, x + 58 * s, y + 36 * s, 26 * s, true, Painter.LEFT, TEXT);
    }

    /** Small car seen from above; the filled part shows what the view covers. */
    private void icon(Painter p, TileKind kind, float cx, float cy, float r, int ink) {
        if (kind == TileKind.ORBIT) {
            float a = r * 0.86f, b = r * 0.5f;
            p.polyline(new float[]{cx, cy - r, cx + a, cy - b, cx + a, cy + b, cx, cy + r, cx - a, cy + b, cx - a, cy - b}, true, r * 0.13f, ink);
            p.polyline(new float[]{cx - a, cy - b, cx, cy, cx + a, cy - b}, false, r * 0.13f, ink);
            p.polyline(new float[]{cx, cy, cx, cy + r}, false, r * 0.13f, ink);
            return;
        }
        float w = r * 0.5f, h = r * 0.92f, d = r * 1.15f;
        int soft = (ink & 0xFFFFFF) | 0x59000000;
        switch (kind) {
            case PLANET: p.ring(cx, cy + r * 0.35f, r * 0.72f, r * 0.13f, ink); p.fillRound(cx - r * 0.3f, cy - r * 0.95f, r * 0.6f, r * 0.42f, r * 0.12f, ink); p.ring(cx, cy + r * 0.35f, r * 1.1f, r * 0.06f, soft); return;
            case GAME: p.strokeRound(cx - r, cy - r * 0.6f, 2 * r, 1.25f * r, r * 0.5f, r * 0.13f, ink); p.polyline(new float[]{cx - r * 0.72f, cy, cx - r * 0.24f, cy}, false, r * 0.14f, ink); p.polyline(new float[]{cx - r * 0.48f, cy - r * 0.24f, cx - r * 0.48f, cy + r * 0.24f}, false, r * 0.14f, ink); p.circle(cx + r * 0.34f, cy + r * 0.14f, r * 0.12f, ink); p.circle(cx + r * 0.66f, cy - r * 0.12f, r * 0.12f, ink); return;
            case CORNER: case CORNERS: // the corner of a car, or all of them
                for (int i = kind == TileKind.CORNER ? 1 : 0; i < (kind == TileKind.CORNER ? 2 : 4); i++) {
                    float ax = i % 2 == 0 ? -1 : 1, ay = i < 2 ? -1 : 1, q = kind == TileKind.CORNER ? 1.5f : 0.8f, ox = kind == TileKind.CORNER ? cx - r * .75f : cx + ax * r * .12f, oy = kind == TileKind.CORNER ? cy + r * .75f : cy + ay * r * .12f;
                    p.polyline(new float[]{ox, oy + ay * q * r, ox + ax * q * r * .55f, oy + ay * q * r * .97f, ox + ax * q * r * .9f, oy + ay * q * r * .7f, ox + ax * q * r, oy + ay * q * r * .3f, ox + ax * q * r, oy}, false, r * .14f, ink);
                }
                return;
            case TOP: p.ring(cx, cy, r * 1.12f, r * 0.12f, soft); w *= 0.72f; h *= 0.72f; break;
            case REAR: p.fillPolygon(new float[]{cx - w * .8f, cy + h, cx + w * .8f, cy + h, cx + d, cy + h + r * .62f, cx - d, cy + h + r * .62f}, ink); cy -= r * .28f; break;
            case FRONT: p.fillPolygon(new float[]{cx - w * .8f, cy - h, cx + w * .8f, cy - h, cx + d, cy - h - r * .62f, cx - d, cy - h - r * .62f}, ink); cy += r * .28f; break;
            case LEFT: p.fillPolygon(new float[]{cx - w, cy - r * .5f, cx - w - r * .8f, cy - r, cx - w - r * .8f, cy + r, cx - w, cy + r * .5f}, ink); cx += r * .2f; break;
            case RIGHT: p.fillPolygon(new float[]{cx + w, cy - r * .5f, cx + w + r * .8f, cy - r, cx + w + r * .8f, cy + r, cx + w, cy + r * .5f}, ink); cx -= r * .2f; break;
            default: // car next to a kerb
                p.strokeRound(cx - w - r * .35f, cy - h, 2 * w, 2 * h, w * .75f, r * 0.13f, ink);
                p.fillRound(cx + w + r * .08f, cy - h, r * .26f, 2 * h, r * .06f, ink);
                return;
        }
        p.strokeRound(cx - w, cy - h, 2 * w, 2 * h, w * .75f, r * 0.13f, ink);
        p.polyline(new float[]{cx - w * .5f, cy - h * .38f, cx + w * .5f, cy - h * .38f}, false, r * 0.12f, ink);
    }

    static boolean inside(int[] c, float x, float y) { return x >= c[0] && x < c[0] + c[2] && y >= c[1] && y < c[1] + c[3]; }
}
