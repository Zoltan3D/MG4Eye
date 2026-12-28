package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkSpot;

/**
 * Buttons, labels and the arranging mode, drawn over the camera cells. Pictures stay free of buttons: every control
 * sits on the rail next to the driver. Sizes are for the 640 px high MG4 image area and scale with the height.
 */
public final class MosaicChrome {
    public enum Action { NONE, CLOSE, ARRANGE, DONE, RESET, KERB, SAVE_EVENT, SETTINGS, PANELS, SCENE, TEMPLATE, CELL, CHOICE, DISMISS, PARK, PARK_KIND, PARK_SIDE, PARK_GO, PARK_AGAIN,
            VIDEOS, BACK, TAB, PAGE, CARD, PLAY, SKIP, SEEK, FLAT, GLASS, PHONE }
    public static final class Hit {
        public final Action action;
        public final int index;
        Hit(Action action, int index) { this.action = action; this.index = index; }
    }

    public static final int BACK = 0xFF080A0D, PANEL = 0xF214181F, KEY = 0xFF1B212A, LINE = 0xFF2C3540, TEXT = 0xFFF2F5F8,
            MUTED = 0xFF9AA7B5, ACCENT = 0xFF8AB8FF, RED = 0xFFFF4B4B, AMBER = 0xFFFFC23D, GREEN = 0xFF53D68A;
    private static final Action[] RAIL = {Action.CLOSE, Action.SAVE_EVENT, Action.VIDEOS, Action.KERB, Action.ARRANGE, Action.SETTINGS},
            /** Arranging needs P, parking does not: they share the fourth place. */
            RAIL_DRIVE = {Action.CLOSE, Action.SAVE_EVENT, Action.VIDEOS, Action.KERB, Action.PARK, Action.SETTINGS};
    /** Reversing: only what helps to park, in the same places as before. */
    private static final Action[] RAIL_REVERSE = {Action.CLOSE, Action.SAVE_EVENT, null, Action.KERB, Action.PARK},
            RAIL_PARK = {Action.CLOSE, Action.SAVE_EVENT, null, null, Action.PARK}, RAIL_VIDEOS = {Action.BACK, null, null, null, null, Action.PHONE}, RAIL_REPLAY = {Action.BACK, null, Action.FLAT, Action.GLASS};
    private static final Action[] RAIL_EDIT = {Action.DONE, Action.RESET, Action.PANELS, Action.GLASS};
    private static Action[] rail(MosaicState m) {
        if (m.screen != MosaicState.Screen.CAMERAS) return m.screen == MosaicState.Screen.VIDEOS ? RAIL_VIDEOS : RAIL_REPLAY;
        return m.editing ? RAIL_EDIT : m.park != null ? RAIL_PARK : m.reversing ? RAIL_REVERSE : m.canEdit ? RAIL : RAIL_DRIVE;
    }

    private int width, height;
    private final ParkPanel parkPanel = new ParkPanel();
    private final VideosPanel videos = new VideosPanel();
    private float s = 1;

    public void size(int width, int height) { this.width = width; this.height = height; s = height / 640f; }

    private float rail() { return 128 * s; }
    private float strip() { return 176 * s; }

    /** Camera cells in pixels; arranging leaves room below for the ready-made arrangements. */
    public int[][] cells(MosaicState m) {
        if (m.screen == MosaicState.Screen.REPLAY) return videos.cells(m, width, height, Math.round(rail()), s);
        if (m.park != null) return parkPanel.cells(width, height, Math.round(rail()), s);
        int gap = Math.round(8 * s), left = Math.round(rail()), w = width - left, h = height - (m.editing ? Math.round(strip()) : 0);
        int[][] out = new int[m.layout.size()][];
        for (int i = 0; i < out.length; i++) out[i] = m.layout.template.rect(i, left, 0, w, h, gap);
        return out;
    }
    public int[] fullCell() { int left = Math.round(rail()); return new int[]{left, 0, width - left, height}; }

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
    private float[] sheet() { float w = 1130 * s, h = 404 * s; return new float[]{rail() + (width - rail() - w) / 2, (height - h) / 2, w, h}; }
    private float[] choice(int i) {
        float[] p = sheet();
        float w = 206 * s, h = 138 * s, gx = 14 * s;
        return new float[]{p[0] + 22 * s + (i % 5) * (w + gx), p[1] + 84 * s + (i / 5) * (h + gx), w, h};
    }
    private static boolean in(float[] r, float x, float y) { return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]; }

    /** Framing of the view from above for the renderer; 0 is the usual close one. */
    public float topSpanMm(MosaicState m) { return m.park == null ? 0 : ParkPanel.SPAN_MM; }
    public float topShiftMm() { return ParkPanel.SHIFT_MM; }
    /** Part of the space being placed that lies under the finger. */
    public ParkPanel.Grip parkGrip(MosaicState m, float x, float y) { return m.park == null || m.way != null ? ParkPanel.Grip.NONE : parkPanel.grip(m.park, cells(m)[0], x, y, s); }
    public ParkSpot parkDrag(MosaicState m, ParkPanel.Grip grip, float dx, float dy) { return parkPanel.drag(m.park.spot(), grip, cells(m)[0], dx, dy); }

    public Hit hit(MosaicState m, float x, float y) {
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
        if (m.screen == MosaicState.Screen.REPLAY) return videos.hitPlayer(m, width, height, rail(), s, x, y);
        if (m.park != null) return new Hit(parkPanel.hit(m, width, height, rail(), s, x, y), -1);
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
        if (m.screen != MosaicState.Screen.CAMERAS) {
            p.fillRound(0, 0, rail() - 0.5f, height, 0, BACK);
            if (m.screen == MosaicState.Screen.VIDEOS) videos.draw(p, m, width, height, rail(), s);
            else {
                int[][] shown = cells(m);
                for (int i = 0; i < shown.length; i++) {
                    p.cornerMask(shown[i][0], shown[i][1], shown[i][2], shown[i][3], 20 * s, BACK);
                    if (shown.length > 1) p.text(m.kind(i).label(m.french), shown[i][0] + 22 * s, shown[i][1] + 30 * s, 23 * s, true, Painter.LEFT, TEXT);
                }
                videos.drawPlayer(p, m, width, height, rail(), s);
            }
            rail(p, m);
            if (!m.message.isEmpty() && m.screen == MosaicState.Screen.REPLAY) banner(p, m.message, (height - 72 * s) / 2, AMBER);
            if (!m.toast.isEmpty()) banner(p, m.toast, height - 100 * s, ACCENT);
            return;
        }
        p.fillRound(0, 0, rail() - 0.5f, height, 0, BACK);
        int[][] cells = m.zoomed >= 0 ? new int[][]{fullCell()} : cells(m);
        for (int i = 0; i < cells.length; i++) cell(p, m, cells[i], m.zoomed >= 0 ? m.zoomed : i);
        if (m.park != null) parkPanel.draw(p, m, cells[0], width, height, rail(), s);
        if (m.editing) strip(p, m);
        rail(p, m);
        if (m.dragging >= 0) drag(p, m);
        if (m.choosing >= 0) sheet(p, m);
        if (!m.message.isEmpty()) banner(p, m.message, (height - 72 * s) / 2, AMBER);
        if (!m.toast.isEmpty()) banner(p, m.toast, height - 100 * s, ACCENT);
    }

    private void cell(Painter p, MosaicState m, int[] c, int index) {
        TileKind kind = m.kind(index);
        float x = c[0], y = c[1], w = c[2], h = c[3], radius = 20 * s;
        if (m.editing) p.fillRound(x, y, w, h, 0, m.dragging == index ? 0xC0080A0D : 0x80080A0D);
        else p.gradientDown(x, y, w, Math.min(h, 88 * s), 0x99080A0D, 0x00080A0D);
        p.cornerMask(x, y, w, h, radius, BACK);
        String label = kind.label(m.french);
        if (m.editing) {
            boolean target = m.dragging >= 0 && m.dragging != index && inside(c, m.dragX, m.dragY);
            p.strokeRound(x + 2 * s, y + 2 * s, w - 4 * s, h - 4 * s, radius - 2 * s, (target ? 5 : 3) * s, target ? ACCENT : 0xFF5B6B7D);
            if (m.dragging != index) {
                icon(p, kind, x + w / 2, y + h / 2 - 30 * s, 34 * s, TEXT);
                p.text(label, x + w / 2, y + h / 2 + 32 * s, 26 * s, true, Painter.CENTER, TEXT);
                p.text(m.french ? "Toucher pour changer" : "Tap to change", x + w / 2, y + h / 2 + 64 * s, 20 * s, false, Painter.CENTER, 0xFFC2CCD6);
            }
            return;
        }
        p.text(label, x + 22 * s, y + 30 * s, 23 * s, true, Painter.LEFT, TEXT);
        int cm = kind == TileKind.REAR ? m.rearCm : kind == TileKind.FRONT ? m.frontCm : -1;
        if (cm > 0) distance(p, x + w / 2, y + 48 * s, cm);
        int camera = kind.camera();
        if (camera >= 0 ? (m.cameras >> camera & 1) == 0 : m.cameras != 15) {
            String lost = camera >= 0 || m.cameras == 0 ? (m.french ? "Pas d’image" : "No picture") : (m.french ? "Caméra manquante" : "Camera missing");
            float tw = p.measure(lost, 22 * s, true) + 44 * s;
            p.fillRound(x + (w - tw) / 2, y + h - 66 * s, tw, 46 * s, 23 * s, 0xE6101318);
            p.text(lost, x + w / 2, y + h - 43 * s, 22 * s, true, Painter.CENTER, AMBER);
        }
    }

    /** Colour bands follow the car's own sensor levels: red under 60 cm, amber under 1 m. */
    static int distanceColor(int cm) { return cm < 60 ? RED : cm < 100 ? AMBER : GREEN; }

    private void distance(Painter p, float cx, float cy, int cm) {
        String number = String.valueOf(cm);
        float nw = p.measure(number, 44 * s, true), uw = p.measure("cm", 22 * s, true), w = nw + uw + 60 * s;
        int color = distanceColor(cm);
        p.fillRound(cx - w / 2, cy - 31 * s, w, 62 * s, 31 * s, 0xEB0C0F13);
        p.strokeRound(cx - w / 2 + 1.5f * s, cy - 29.5f * s, w - 3 * s, 59 * s, 29.5f * s, 3 * s, color);
        p.text(number, cx - w / 2 + 26 * s, cy, 44 * s, true, Painter.LEFT, TEXT);
        p.text("cm", cx - w / 2 + 34 * s + nw, cy + 7 * s, 22 * s, true, Painter.LEFT, color);
    }

    private void rail(Painter p, MosaicState m) {
        Action[] rail = rail(m);
        for (int i = 0; i < rail.length; i++) {
            if (rail[i] == null) continue;
            float[] k = key(i);
            float cx = k[0] + k[2] / 2, cy = k[1] + k[3] / 2 - 13 * s;
            boolean on = rail[i] == Action.KERB && m.scene == MosaicScene.KERB || rail[i] == Action.DONE || rail[i] == Action.PARK && m.park != null || rail[i] == Action.PANELS && m.panels || rail[i] == Action.GLASS && m.glass > 0 || rail[i] == Action.FLAT && m.replayFlat || rail[i] == Action.PHONE && !m.phone.isEmpty();
            boolean off = rail[i] == Action.ARRANGE && !m.canEdit;
            p.fillRound(k[0], k[1], k[2], k[3], 22 * s, on ? ACCENT : KEY);
            int ink = on ? 0xFF0A1420 : off ? 0xFF5A6673 : TEXT;
            switch (rail[i]) {
                case CLOSE: line(p, ink, false, cx - 15 * s, cy - 15 * s, cx + 15 * s, cy + 15 * s); line(p, ink, false, cx + 15 * s, cy - 15 * s, cx - 15 * s, cy + 15 * s); break;
                case DONE: line(p, ink, false, cx - 18 * s, cy + 1 * s, cx - 5 * s, cy + 14 * s, cx + 19 * s, cy - 13 * s); break;
                case RESET:
                    float[] arc = new float[34];
                    for (int j = 0; j < 17; j++) { double a = Math.toRadians(130 + j * 17.5); arc[2 * j] = cx + (float) Math.cos(a) * 18 * s; arc[2 * j + 1] = cy - (float) Math.sin(a) * 18 * s; }
                    p.polyline(arc, false, 4.5f * s, ink);
                    p.fillPolygon(new float[]{cx - 21 * s, cy - 25 * s, cx - 20 * s, cy - 5 * s, cx - 2 * s, cy - 13 * s}, ink); break;
                case PANELS: // car between two upright neighbours
                    p.strokeRound(cx - 10 * s, cy - 20 * s, 20 * s, 40 * s, 8 * s, 4 * s, ink);
                    p.fillRound(cx - 27 * s, cy - 20 * s, 7 * s, 40 * s, 3 * s, ink); p.fillRound(cx + 20 * s, cy - 20 * s, 7 * s, 40 * s, 3 * s, ink); break;
                case BACK: line(p, ink, false, cx + 9 * s, cy - 18 * s, cx - 10 * s, cy, cx + 9 * s, cy + 18 * s); break;
                case VIDEOS: // film strip with a play mark, and a red dot when something waits to be seen
                    p.strokeRound(cx - 25 * s, cy - 19 * s, 50 * s, 38 * s, 9 * s, 4 * s, ink);
                    p.fillPolygon(new float[]{cx - 6 * s, cy - 10 * s, cx + 11 * s, cy, cx - 6 * s, cy + 10 * s}, ink);
                    if (m.unseen) { p.circle(cx + 27 * s, cy - 25 * s, 12 * s, KEY); p.circle(cx + 27 * s, cy - 25 * s, 9 * s, RED); } break;
                case PHONE:
                    p.strokeRound(cx - 13 * s, cy - 23 * s, 26 * s, 46 * s, 7 * s, 4 * s, ink);
                    p.polyline(new float[]{cx - 4 * s, cy + 15 * s, cx + 4 * s, cy + 15 * s}, false, 3 * s, ink); break;
                case FLAT: // four pictures
                    for (int j = 0; j < 4; j++) p.fillRound(cx - 23 * s + (j % 2) * 25 * s, cy - 18 * s + (j / 2) * 20 * s, 21 * s, 16 * s, 4 * s, ink); break;
                case GLASS: // see-through car
                    p.strokeRound(cx - 13 * s, cy - 24 * s, 26 * s, 48 * s, 11 * s, 4 * s, ink);
                    for (int j = -1; j <= 1; j++) p.polyline(new float[]{cx - 7 * s, cy + j * 12 * s + 5 * s, cx + 7 * s, cy + j * 12 * s - 5 * s}, false, 3 * s, ink); break;
                case PARK: // the road sign
                    p.strokeRound(cx - 24 * s, cy - 24 * s, 48 * s, 48 * s, 12 * s, 4 * s, ink);
                    p.text("P", cx, cy, 36 * s, true, Painter.CENTER, ink); break;
                case KERB: icon(p, TileKind.WHEEL_FR, cx, cy, 27 * s, ink); break;
                case ARRANGE:
                    float a = 11 * s, o = 5 * s;
                    p.fillRound(cx - o - 2 * a + 3 * s, cy - 19 * s, 2 * a, 38 * s, 5 * s, ink);
                    p.fillRound(cx + o, cy - 19 * s, 2 * a - 3 * s, 16 * s, 5 * s, ink); p.fillRound(cx + o, cy + 3 * s, 2 * a - 3 * s, 16 * s, 5 * s, ink); break;
                case SETTINGS:
                    for (int j = -1; j <= 1; j++) { float y = cy + j * 13 * s, knob = cx + (j == 0 ? -8 : 8) * s; p.polyline(new float[]{cx - 20 * s, y, cx + 20 * s, y}, false, 4 * s, ink); p.circle(knob, y, 7 * s, on ? ACCENT : KEY); p.ring(knob, y, 5.5f * s, 4 * s, ink); } break;
                default: record(p, m, cx, cy);
            }
            String word = word(rail[i], m);
            float size = 19 * s, wide = p.measure(word, size, true);
            if (wide > k[2] - 8 * s) size *= (k[2] - 8 * s) / wide;
            p.text(word, cx, k[1] + k[3] - 17 * s, size, true, Painter.CENTER, ink);
        }
    }

    /** Every key says what a tap does. */
    static String word(Action a, MosaicState m) {
        boolean fr = m.french;
        switch (a) {
            case CLOSE: return fr ? "Fermer" : "Close";
            case BACK: return fr ? "Retour" : "Back";
            case VIDEOS: return fr ? "Vidéos" : "Videos";
            case KERB: return fr ? "Trottoir" : "Kerb";
            case PARK: return m.park != null ? fr ? "Arrêter" : "Stop" : fr ? "Se garer" : "Park";
            case ARRANGE: return fr ? "Organiser" : "Arrange";
            case SETTINGS: return fr ? "Réglages" : "Settings";
            case DONE: return fr ? "Terminé" : "Done";
            case RESET: return fr ? "Rétablir" : "Reset";
            case PANELS: return fr ? "Murs proches" : "Close walls";
            case GLASS: return fr ? "Transparence" : "See-through";
            case FLAT: return fr ? "4 caméras" : "4 cameras";
            case PHONE: return fr ? "Téléphone" : "Phone";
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
                p.fillRound(q[0], q[1], q[2], q[3], 6 * s, on ? ACCENT : 0xFF5B6B7D);
            }
            if (on) p.strokeRound(r[0] + 1.5f * s, r[1] + 1.5f * s, r[2] - 3 * s, r[3] - 3 * s, 15 * s, 3 * s, ACCENT);
        }
    }

    private void drag(Painter p, MosaicState m) {
        float w = 260 * s, h = 120 * s, x = m.dragX - w / 2, y = m.dragY - h / 2;
        p.fillRound(x, y, w, h, 20 * s, PANEL);
        p.strokeRound(x, y, w, h, 20 * s, 3 * s, ACCENT);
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
            p.fillRound(c[0], c[1], c[2], c[3], 18 * s, on ? ACCENT : KEY);
            int ink = on ? 0xFF0A1420 : TEXT;
            icon(p, all[i], c[0] + c[2] / 2, c[1] + 54 * s, 26 * s, ink);
            p.text(all[i].label(m.french), c[0] + c[2] / 2, c[1] + 114 * s, 20 * s, true, Painter.CENTER, ink);
            if (used && !on) p.circle(c[0] + c[2] - 20 * s, c[1] + 20 * s, 6 * s, ACCENT);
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
            case TOP: p.ring(cx, cy, r * 1.12f, r * 0.12f, soft); w *= 0.72f; h *= 0.72f; break;
            case REAR: p.fillPolygon(new float[]{cx - w * .8f, cy + h, cx + w * .8f, cy + h, cx + d, cy + h + r * .62f, cx - d, cy + h + r * .62f}, ink); cy -= r * .28f; break;
            case FRONT: p.fillPolygon(new float[]{cx - w * .8f, cy - h, cx + w * .8f, cy - h, cx + d, cy - h - r * .62f, cx - d, cy - h - r * .62f}, ink); cy += r * .28f; break;
            case LEFT: p.fillPolygon(new float[]{cx - w, cy - r * .5f, cx - w - r * .8f, cy - r, cx - w - r * .8f, cy + r, cx - w, cy + r * .5f}, ink); cx += r * .2f; break;
            case RIGHT: p.fillPolygon(new float[]{cx + w, cy - r * .5f, cx + w + r * .8f, cy - r, cx + w + r * .8f, cy + r, cx + w, cy + r * .5f}, ink); cx -= r * .2f; break;
            default:
                boolean left = kind == TileKind.WHEEL_FL || kind == TileKind.WHEEL_RL, front = kind == TileKind.WHEEL_FL || kind == TileKind.WHEEL_FR;
                float wx = cx + (left ? -w : w), wy = cy + (front ? -h * .55f : h * .55f);
                p.strokeRound(cx - w, cy - h, 2 * w, 2 * h, w * .75f, r * 0.12f, soft);
                p.fillRound(wx - r * .19f, wy - r * .36f, r * .38f, r * .72f, r * .12f, ink);
                return;
        }
        p.strokeRound(cx - w, cy - h, 2 * w, 2 * h, w * .75f, r * 0.13f, ink);
        p.polyline(new float[]{cx - w * .5f, cy - h * .38f, cx + w * .5f, cy - h * .38f}, false, r * 0.12f, ink);
    }

    static boolean inside(int[] c, float x, float y) { return x >= c[0] && x < c[0] + c[2] && y >= c[1] && y < c[1] + c[3]; }
}
