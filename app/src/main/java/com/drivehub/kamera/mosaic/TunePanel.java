package com.drivehub.kamera.mosaic;

/**
 * Settings next to the live picture: the picture is large on the left, the few options that change it on the right, the
 * subjects along the top. Nothing to confirm; whatever is touched is seen at once.
 */
public final class TunePanel {
    private static final int BASE = 0xFF0B0E12, CARD = 0xFF151A21, HOLE = 0xFF080A0D, INK = 0xFF0A1420;
    private static final TileKind[] VIEWS = {TileKind.REAR, TileKind.TOP, TileKind.ORBIT};
    private final MosaicState mini = new MosaicState();

    /** What to try next to the options: nothing, the steering wheel or an obstacle. */
    private static int trial(MosaicState m) { Opt.Page p = m.tunePage; return p == Opt.Page.PATHS || p == Opt.Page.MARKS && m.tune != null && m.tune.get(Opt.TOW) == 2 ? 1 : p == Opt.Page.ZOOM ? 2 : p == Opt.Page.PICTURE ? 3 : 0; }
    static boolean paged(Opt.Page p) { return p != Opt.Page.PROFILE; }
    static TileKind firstView(Opt.Page p) {
        if (p == Opt.Page.ALIGN) return TileKind.TOP;
        for (Opt o : p.options()) if (o.view != null) return o.view;
        return null;
    }

    // ---- turning the cameras until the lines meet ----
    static final int COARSE = 10, COMPARE = 11;
    static boolean aligning(MosaicState m) { return m.screen == MosaicState.Screen.TUNE && m.tunePage == Opt.Page.ALIGN; }
    /** Close to the camera in question, with both of its seams in the picture. */
    static float alignSpanMm(MosaicState m) { return m.alignCamera >= 2 ? 5000 : 7600; }
    static float alignShiftMm(MosaicState m) { return m.alignCamera == 2 ? -2700 : m.alignCamera == 3 ? 2700 : 0; }
    /** Camera order of the buttons: front, rear, left, right. */
    private static final int[] ORDER = {2, 3, 0, 1};
    /** 0 up, 1 down, 2 left, 3 right, 4 turn left, 5 turn right. */
    private static float[] pad(int i, int width, float s) {
        float x = split(width, s) + 20 * s, y = 210 * s, k = 108 * s, g = 10 * s;
        switch (i) {
            case 0: return new float[]{x + k + g, y, k, k};
            case 1: return new float[]{x + k + g, y + 2 * (k + g), k, k};
            case 2: return new float[]{x, y + k + g, k, k};
            case 3: return new float[]{x + 2 * (k + g), y + k + g, k, k};
            default: return new float[]{x + 3 * (k + g) + 26 * s + (i - 4) * (k + 30 * s + g), y, k + 30 * s, k};
        }
    }
    private static float[] alignChoice(int width, float s) { return new float[]{split(width, s), 80 * s, 740 * s, 60 * s}; }
    private static float[] below(int i, int width, float s) { return new float[]{split(width, s) + 400 * s, (328 + i * 76) * s, 320 * s, 64 * s}; }
    private static MosaicChrome.Hit alignHit(int width, float s, float x, float y) {
        float[] c = alignChoice(width, s);
        if (in(c, x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.ALIGN, ORDER[Math.max(0, Math.min(3, choice(c, 4, x)))]);
        for (int i = 0; i < 6; i++) if (in(pad(i, width, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.ALIGN, 4 + i);
        for (int i = 0; i < 2; i++) if (in(below(i, width, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.ALIGN, i == 0 ? COARSE : COMPARE);
        return new MosaicChrome.Hit(MosaicChrome.Action.NONE, -1);
    }
    private static String degrees(int tenths, boolean fr) { return (tenths < 0 ? "-" : tenths > 0 ? "+" : "") + Math.abs(tenths) / 10 + (fr ? "," : ".") + Math.abs(tenths) % 10 + "°"; }
    private void align(Painter p, MosaicState m, int width, float s) {
        boolean fr = m.french;
        int camera = 0;
        while (ORDER[camera] != m.alignCamera) camera++;
        choices(p, alignChoice(width, s), fr ? new String[]{"Avant", "Arrière", "Gauche", "Droite"} : new String[]{"Front", "Rear", "Left", "Right"}, camera, m.tune.accent(), s);
        float x0 = split(width, s) + 20 * s;
        p.text(fr ? "Glisse l’image de cette caméra" : "Slide this camera’s picture", x0, 178 * s, 22 * s, true, Painter.LEFT, MosaicChrome.TEXT);
        p.text(fr ? "Tourne-la" : "Turn it", pad(4, width, s)[0], 178 * s, 22 * s, true, Painter.LEFT, MosaicChrome.TEXT);
        for (int i = 0; i < 6; i++) {
            float[] r = pad(i, width, s);
            float cx = r[0] + r[2] / 2, cy = r[1] + r[3] / 2, d = 20 * s;
            p.fillRound(r[0], r[1], r[2], r[3], 22 * s, MosaicChrome.KEY);
            if (i < 4) {
                float ux = i == 2 ? -1 : i == 3 ? 1 : 0, uy = i == 0 ? -1 : i == 1 ? 1 : 0;
                p.polyline(new float[]{cx - ux * d / 2 - uy * d, cy - uy * d / 2 - ux * d, cx + ux * d / 2, cy + uy * d / 2, cx - ux * d / 2 + uy * d, cy - uy * d / 2 + ux * d}, false, 7 * s, MosaicChrome.TEXT);
            } else {
                float way = i == 4 ? -1 : 1;
                float[] arc = new float[26];
                for (int k = 0; k < 13; k++) { double a = Math.toRadians(-90 + way * (-130 + k * 20)); arc[2 * k] = cx + (float) Math.cos(a) * 26 * s; arc[2 * k + 1] = cy + (float) Math.sin(a) * 26 * s; }
                p.polyline(arc, false, 6 * s, MosaicChrome.TEXT);
                float ex = arc[24], ey = arc[25];
                double a = Math.toRadians(-90 + way * 110), tx = -Math.sin(a) * way, ty = Math.cos(a) * way, nx = Math.cos(a), ny = Math.sin(a);
                p.fillPolygon(new float[]{ex + (float) (tx * 16 * s), ey + (float) (ty * 16 * s), ex + (float) (nx * 13 * s), ey + (float) (ny * 13 * s), ex - (float) (nx * 13 * s), ey - (float) (ny * 13 * s)}, MosaicChrome.TEXT);
            }
        }
        button(p, below(0, width, s), m.alignCoarse ? fr ? "Grands pas (0,5°)" : "Large steps (0.5°)" : fr ? "Petits pas (0,1°)" : "Small steps (0.1°)", m.alignCoarse, 0xFFF2F5F8, s);
        button(p, below(1, width, s), m.alignOff ? fr ? "Tu vois : sans réglage" : "Showing: without" : fr ? "Comparer sans réglage" : "Compare without", m.alignOff, MosaicChrome.AMBER, s);
        Alignment a = m.align;
        p.text((fr ? "Côté " : "Side ") + degrees(a.get(m.alignCamera, 0), fr) + (fr ? "   Avant/arrière " : "   Fore/aft ") + degrees(a.get(m.alignCamera, 1), fr) + (fr ? "   Tour " : "   Turn ") + degrees(a.get(m.alignCamera, 2), fr), below(0, width, s)[0], 498 * s, 18 * s, false, Painter.LEFT, 0xFFC2CCD6);
        String[] say = fr ? new String[]{"Gare-toi bien droit sur un sol plat avec des lignes peintes.", "La calibration de la voiture n’est jamais modifiée."} : new String[]{"Stand on flat ground with painted lines.", "The car’s own calibration is never changed."};
        for (int i = 0; i < 2; i++) p.text(say[i], x0, (582 + i * 30) * s, 20 * s, false, Painter.LEFT, MosaicChrome.MUTED);
    }

    // ---- geometry ----
    private static float[] tab(int i, int width, float s) { int n = Opt.Page.values().length; float w = (width - 24 * s) / n; return new float[]{12 * s + i * w, 8 * s, w - 6 * s, 54 * s}; }
    private static float split(int width, float s) { return width - 752 * s; }
    private static float[] stage(int width, int height, float s) { return new float[]{12 * s, 74 * s, split(width, s) - 24 * s, height - 150 * s}; }
    /** The last row leads to the window with cameras, storage and banners. */
    private static boolean more(MosaicState m) { return m.tunePage == Opt.Page.DASHCAM; }
    private static float[] row(MosaicState m, int i, int width, float s) {
        int n = m.tunePage.options().length + (trial(m) > 0 || more(m) ? 1 : 0);
        float pitch = Math.min(80, 560f / n);
        return new float[]{split(width, s), (74 + i * pitch) * s, 740 * s, (pitch - 7) * s};
    }
    /** The part of a row that is touched: choices, switch, slider or colours. */
    private static float[] control(Opt.Kind kind, float[] r, float s) {
        switch (kind) {
            case SWITCH: return new float[]{r[0] + r[2] - 112 * s, r[1] + r[3] / 2 - 22 * s, 92 * s, 44 * s};
            case SLIDER: return new float[]{r[0] + 330 * s, r[1] + r[3] / 2 - 26 * s, 270 * s, 52 * s};
            case COLOR: return new float[]{r[0] + r[2] - 408 * s, r[1] + r[3] / 2 - 28 * s, 396 * s, 56 * s};
            default: return new float[]{r[0] + r[2] - 432 * s, r[1] + r[3] / 2 - 27 * s, 422 * s, 54 * s};
        }
    }
    private static float[] profile(int i, int width, float s) { return new float[]{split(width, s), 74 * s + i * 176 * s, 740 * s, 164 * s}; }
    private static float[] foot(int i, int width, int height, float s) {
        float[] w = {160, 122, 122, 92, 140, 240};
        float x = 12 * s;
        for (int k = 0; k < i; k++) x += (w[k] + (k == 0 || k == 3 ? 24 : 8)) * s;
        return new float[]{x, height - 64 * s, w[i] * s, 54 * s};
    }
    private static boolean in(float[] r, float x, float y) { return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]; }
    private static boolean chips(Opt.Page p) { return p == Opt.Page.PATHS || p == Opt.Page.MARKS || p == Opt.Page.PICTURE; }

    /** The whole screen in small keeps its proportions. */
    private int[] small(int width, int height, float s) {
        float[] st = stage(width, height, s);
        float w = st[2], h = w * height / width;
        if (h > st[3]) { h = st[3]; w = h * width / height; }
        return new int[]{Math.round(st[0] + (st[2] - w) / 2), Math.round(st[1] + (st[3] - h) / 2), Math.round(w), Math.round(h)};
    }
    int[][] cells(MosaicState m, MosaicChrome model, int width, int height, float s) {
        if (m.tuneView != null) {
            float[] st = stage(width, height, s);
            if (whole(m)) { float h = Math.min(st[3], st[2] * 0.5f), y = st[1] + (st[3] - h) / 2, g = 10 * s, w = st[2] * 0.34f; return new int[][]{{Math.round(st[0]), Math.round(y), Math.round(w), Math.round(h)}, {Math.round(st[0] + w + g), Math.round(y), Math.round(st[2] - w - g), Math.round(h)}}; }
            if (m.tunePage == Opt.Page.SIGNAL) { float w = st[2] * 0.62f, h = st[3] * 0.66f; return new int[][]{{Math.round(st[0] + 40 * s), Math.round(st[1] + 70 * s), Math.round(w), Math.round(h)}}; }
            return new int[][]{{Math.round(st[0]), Math.round(st[1]), Math.round(st[2]), Math.round(st[3])}};
        }
        int[] at = small(width, height, s);
        copy(m);
        model.size(at[2], at[3]);
        int[][] out = model.cells(mini);
        for (int[] c : out) { c[0] += at[0]; c[1] += at[1]; }
        return out;
    }
    /** Indicator page with the whole screen chosen: from above and the side, next to each other. */
    private static boolean whole(MosaicState m) { return m.tunePage == Opt.Page.SIGNAL && m.tune.get(Opt.SIGNAL) == 2; }
    static TileKind kind(MosaicState m, int cell) { if (whole(m) && m.tuneView != null) return cell == 0 ? TileKind.TOP : TileKind.LEFT; return m.tuneView != null ? m.tuneView : shown(m).tile(cell); }
    /** Cells of the small screen: what is on show when the camera is opened by hand. */
    private static MosaicLayout shown(MosaicState m) { return m.layout; }
    private void copy(MosaicState m) {
        mini.tune = m.tune; mini.french = m.french; mini.layout = shown(m); mini.rec = m.rec; mini.cameras = m.cameras; mini.scene = MosaicScene.MANUAL;
        // The small screen forgets its driver again and again, so that fading can be seen.
        mini.idle = m.idle % 10;
        mini.toast = m.tune.on(Opt.SAFETY) && m.idle % 10 < 4 ? MosaicController.safety(m.french) : "";
    }

    // ---- touch ----
    MosaicChrome.Hit hit(MosaicState m, MosaicChrome model, int width, int height, float s, float x, float y) {
        for (int i = 0; i < Opt.Page.values().length; i++) if (in(tab(i, width, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_PAGE, i);
        if (in(foot(0, width, height, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.BACK, -1);
        if (chips(m.tunePage)) for (int i = 0; i < 3; i++) if (in(foot(i + 1, width, height, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_VIEW, i);
        if (in(foot(4, width, height, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_UNDO, -1);
        if (paged(m.tunePage) && in(foot(5, width, height, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_RESET, -1);
        if (aligning(m)) return alignHit(width, s, x, y);
        if (!paged(m.tunePage)) { for (int i = 0; i < 3; i++) if (in(profile(i, width, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_PROFILE, i); return new MosaicChrome.Hit(MosaicChrome.Action.NONE, -1); }
        int[][] pictures = cells(m, model, width, height, s);
        for (int i = 0; i < pictures.length; i++) if (kind(m, i) == TileKind.ORBIT && in(new float[]{pictures[i][0], pictures[i][1], pictures[i][2], pictures[i][3]}, x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.CELL, i);
        Opt[] all = m.tunePage.options();
        for (int i = 0; i < all.length; i++) {
            float[] r = row(m, i, width, s);
            if (in(r, x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_SET, all[i].ordinal(), value(m, all[i], r, s, x));
        }
        if (more(m) && in(row(m, all.length, width, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_MORE, -1);
        if (trial(m) > 0) {
            float[] r = row(m, all.length, width, s);
            if (in(r, x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TUNE_TRY, trial(m), tried(trial(m), r, s, x));
        }
        return new MosaicChrome.Hit(MosaicChrome.Action.NONE, -1);
    }
    private static int tried(int what, float[] r, float s, float x) {
        if (what == 2) return tryCm(r, s, x);
        int n = what == 1 ? 3 : 2, at = Math.max(0, Math.min(n - 1, choice(control(Opt.Kind.CHOICE, r, s), n, x)));
        return what == 1 ? at - 1 : at;
    }
    private static int tryCm(float[] r, float s, float x) { float[] c = control(Opt.Kind.SLIDER, r, s); return Math.round((20 + 140 * Math.max(0, Math.min(1, (x - c[0]) / c[2]))) / 5) * 5; }
    private static int choice(float[] c, int n, float x) { return (int) Math.floor((x - c[0]) / (c[2] / n)); }
    /** Tapping anywhere on a switch row flips it; a tap beside the choices steps to the next one. */
    private static int value(MosaicState m, Opt o, float[] r, float s, float x) {
        float[] c = control(o.kind, r, s);
        int now = m.tune.get(o);
        switch (o.kind) {
            case SWITCH: return 1 - now;
            case SLIDER: return x < c[0] - 24 * s ? now : o.fit(Math.round(o.min + (o.max - o.min) * Math.max(0, Math.min(1, (x - c[0]) / c[2]))));
            case COLOR: return x < c[0] ? now : Math.max(o.min, Math.min(o.max, choice(c, o.max + 1, x)));
            default: return x < c[0] ? (now + 1) % (o.max + 1) : Math.max(0, Math.min(o.max, choice(c, o.max + 1, x)));
        }
    }
    /** Finger moving along a slider or a row of choices; the hit tells which one. */
    MosaicChrome.Hit drag(MosaicState m, MosaicChrome.Hit started, int width, float s, float x) {
        Opt[] all = m.tunePage.options();
        if (started.action == MosaicChrome.Action.TUNE_TRY) {
            float[] r = row(m, all.length, width, s);
            return new MosaicChrome.Hit(started.action, started.index, tried(started.index, r, s, x));
        }
        for (int i = 0; i < all.length; i++) if (all[i].ordinal() == started.index && all[i].kind == Opt.Kind.SLIDER) return new MosaicChrome.Hit(started.action, started.index, value(m, all[i], row(m, i, width, s), s, Math.max(x, control(Opt.Kind.SLIDER, row(m, i, width, s), s)[0])));
        return null;
    }

    // ---- drawing ----
    void draw(Painter p, MosaicState m, MosaicChrome model, int width, int height, float s) {
        boolean fr = m.french;
        int[][] cells = cells(m, model, width, height, s);
        // Everything but the live picture.
        int[] hole = whole(m) ? new int[]{cells[0][0], cells[0][1], cells[1][0] + cells[1][2] - cells[0][0], cells[0][3]} : m.tuneView != null ? cells[0] : small(width, height, s);
        p.fillRound(0, 0, width, hole[1], 0, BASE);
        p.fillRound(0, hole[1] + hole[3], width, height - hole[1] - hole[3], 0, BASE);
        p.fillRound(0, hole[1], hole[0], hole[3], 0, BASE);
        p.fillRound(hole[0] + hole[2], hole[1], width - hole[0] - hole[2], hole[3], 0, BASE);
        if (m.tuneView == null) {
            model.draw(new Shifted(p, hole[0], hole[1]), mini);
            p.cornerMask(hole[0], hole[1], hole[2], hole[3], 16 * s, BASE);
            p.strokeRound(hole[0], hole[1], hole[2], hole[3], 16 * s, 2 * s, 0xFF2C3540);
        } else if (whole(m)) {
            p.fillRound(cells[0][0] + cells[0][2], cells[0][1], cells[1][0] - cells[0][0] - cells[0][2], cells[0][3], 0, BASE);
            for (int[] c : cells) p.cornerMask(c[0], c[1], c[2], c[3], 16 * s, BASE);
        } else picture(p, m, cells[0], width, height, s);

        for (int i = 0; i < Opt.Page.values().length; i++) {
            float[] r = tab(i, width, s);
            boolean on = m.tunePage == Opt.Page.values()[i];
            if (on) p.fillRound(r[0], r[1], r[2], r[3], 18 * s, 0xFF222A34);
            fit(p, Opt.Page.values()[i].label(fr), r[0] + r[2] / 2, r[1] + r[3] / 2, 21 * s, r[2] - 12 * s, on, Painter.CENTER, on ? MosaicChrome.TEXT : MosaicChrome.MUTED);
            if (Opt.Page.values()[i] == Opt.Page.OTHER && !m.update.isEmpty()) p.circle(r[0] + r[2] - 10 * s, r[1] + 14 * s, 7 * s, m.tune.accent());
            if (on) p.fillRound(r[0] + r[2] / 2 - 18 * s, r[1] + r[3] - 5 * s, 36 * s, 4 * s, 2 * s, m.tune.accent());
        }
        if (aligning(m)) align(p, m, width, s);
        else if (!paged(m.tunePage)) profiles(p, m, width, s);
        else {
            Opt[] all = m.tunePage.options();
            for (int i = 0; i < all.length; i++) option(p, m, all[i], row(m, i, width, s), s);
            if (trial(m) > 0) trial(p, m, row(m, all.length, width, s), s);
            if (more(m)) button(p, row(m, all.length, width, s), fr ? "Caméras filmées, stockage, bandeaux…" : "Cameras, storage, banners…", false, 0, s);
        }
        button(p, foot(0, width, height, s), fr ? "Terminé" : "Done", true, m.tune.accent(), s);
        if (chips(m.tunePage)) for (int i = 0; i < 3; i++) button(p, foot(i + 1, width, height, s), i == 2 ? "3D" : i == 1 ? fr ? "Dessus" : "Above" : VIEWS[i].label(fr), m.tuneView == VIEWS[i], 0xFFF2F5F8, s);
        button(p, foot(4, width, height, s), fr ? "Annuler" : "Undo", false, (aligning(m) ? m.alignUndo : m.tune.canUndo()) ? 0 : -1, s);
        if (paged(m.tunePage)) button(p, foot(5, width, height, s), m.sure ? fr ? "Sûr ? Touche encore" : "Sure? Tap again" : fr ? "Page d’origine" : "Reset this page", m.sure, MosaicChrome.AMBER, s);
    }
    static TileKind view(int i) { return VIEWS[i]; }

    private static void fit(Painter p, String text, float x, float y, float size, float wide, boolean strong, int align, int color) {
        float w = p.measure(text, size, strong);
        p.text(text, x, y, w > wide ? size * wide / w : size, strong, align, color);
    }
    private static void button(Painter p, float[] r, String text, boolean on, int color, float s) {
        p.fillRound(r[0], r[1], r[2], r[3], 16 * s, on ? color : MosaicChrome.KEY);
        fit(p, text, r[0] + r[2] / 2, r[1] + r[3] / 2, 21 * s, r[2] - 16 * s, true, Painter.CENTER, on ? INK : color == -1 ? 0xFF5A6673 : MosaicChrome.TEXT);
    }
    private void picture(Painter p, MosaicState m, int[] c, int width, int height, float s) {
        boolean fr = m.french;
        if (m.tunePage == Opt.Page.SIGNAL) {
            float[] st = stage(width, height, s);
            float round = Math.min(c[2], c[3]) * 0.05f * m.tune.get(Opt.SIGNAL_ROUND);
            p.cornerMask(c[0], c[1], c[2], c[3], Math.max(1, round), BASE);
            p.strokeRound(st[0], st[1], st[2], st[3], 16 * s, 2 * s, 0xFF2C3540);
            p.text(fr ? "Par-dessus la carte, la radio…" : "On top of the map, the radio…", st[0] + 40 * s, st[1] + 36 * s, 22 * s, false, Painter.LEFT, MosaicChrome.MUTED);
            if (!m.tune.on(Opt.SIGNAL)) { p.fillRound(c[0], c[1], c[2], c[3], round, 0xD80B0E12); p.text(fr ? "Rien ne s’ouvre" : "Nothing opens", c[0] + c[2] / 2f, c[1] + c[3] / 2f, 28 * s, true, Painter.CENTER, MosaicChrome.TEXT); }
            return;
        }
        p.cornerMask(c[0], c[1], c[2], c[3], 16 * s, BASE);
        if (aligning(m)) {
            String text = m.alignOff ? fr ? "Calibration d’origine de la voiture" : "As the car is calibrated" : fr ? "Fais se rejoindre les lignes peintes aux coins" : "Make the painted lines meet at the corners";
            float w = p.measure(text, 22 * s, true) + 40 * s;
            p.fillRound(c[0] + 16 * s, c[1] + 16 * s, w, 48 * s, 24 * s, 0xE60C0F13);
            p.text(text, c[0] + 36 * s, c[1] + 40 * s, 22 * s, true, Painter.LEFT, m.alignOff ? MosaicChrome.AMBER : MosaicChrome.TEXT);
        }
        if (m.tunePage == Opt.Page.PARK && m.tune.on(Opt.WHERE)) {
            p.fillRound(c[0] + 16 * s, c[1] + c[3] - 96 * s, c[2] - 32 * s, 80 * s, 18 * s, 0xE60C0F13);
            fit(p, fr ? "Au contact coupé, les 4 vues partent sur ton téléphone. Dans l’app ntfy, abonne-toi à :" : "When you switch off, the 4 views go to your phone. In the ntfy app, subscribe to:", c[0] + 34 * s, c[1] + c[3] - 72 * s, 19 * s, c[2] - 68 * s, false, Painter.LEFT, 0xFFC2CCD6);
            p.text(m.channel, c[0] + 34 * s, c[1] + c[3] - 40 * s, 25 * s, true, Painter.LEFT, m.tune.accent());
        }
        if (m.tunePage == Opt.Page.DASHCAM) loop(p, m, c, s);
        if (m.tunePage == Opt.Page.PARK && m.tune.on(Opt.P_BUTTON)) parkButton(p, c[0] + c[2] - 90 * s, c[1] + 90 * s, 22 + 6 * m.tune.get(Opt.P_SIZE), s);
        if (m.tuneView == TileKind.KERB) MosaicChrome.kerb(p, m, c, s);
        if (m.tunePage == Opt.Page.ZOOM) MosaicChrome.distance(p, c[0] + 120 * s, c[1] + c[3] - 52 * s, m.tryCm, s);
    }

    /** The button as it floats above other apps. */
    private static void parkButton(Painter p, float x, float y, float r, float s) {
        p.circle(x, y, (r + 2) * s, 0x66FFFFFF); p.circle(x, y, r * s, 0xE60C0F13);
        p.text("P", x, y, r * 1.25f * s, true, Painter.CENTER, MosaicChrome.TEXT);
    }
    static final int[] LENGTHS = {30, 60, 120, 180, 300};
    public static int clipSeconds(int choice) { return LENGTHS[Math.max(0, Math.min(LENGTHS.length - 1, choice))]; }
    /** What the choices add up to. */
    static String[] total(int seconds, int clips, boolean fr) {
        int minutes = seconds * clips / 60;
        String time = minutes < 60 ? minutes + " min" : minutes / 60 + " h" + (minutes % 60 == 0 ? "" : (minutes % 60 < 10 ? " 0" : " ") + minutes % 60);
        // 9 Mbit/s for all four cameras together.
        long tenths = Math.round(seconds * (double) clips * 9 / 8 / 100);
        return new String[]{time, (fr ? "environ " : "about ") + (tenths >= 100 ? Long.toString((tenths + 5) / 10) : tenths / 10 + (fr ? "," : ".") + tenths % 10) + (fr ? " Go sur la clé" : " GB on the stick")};
    }
    private static void loop(Painter p, MosaicState m, int[] c, float s) {
        String[] t = total(clipSeconds(m.tune.get(Opt.DASH_LENGTH)), m.tune.get(Opt.DASH_COUNT), m.french);
        float x = c[0] + 24 * s, y = c[1] + c[3] - 150 * s, w = c[2] - 48 * s;
        p.fillRound(x, y, w, 126 * s, 20 * s, 0xE60C0F13);
        p.text((m.french ? "Tu gardes " : "You keep ") + t[0], x + 24 * s, y + 40 * s, 34 * s, true, Painter.LEFT, MosaicChrome.TEXT);
        fit(p, t[1] + (m.french ? ". Les vidéos verrouillées s’ajoutent." : ". Locked videos come on top."), x + 24 * s, y + 88 * s, 22 * s, w - 48 * s, false, Painter.LEFT, 0xFFC2CCD6);
    }

    private static final String[][] PROFILES = {
            {"Simple", "Simple", "Juste les caméras, deux lignes et les capteurs.", "Just the cameras, two lines and the sensors.", "Rien d’autre à l’écran.", "Nothing else on the screen."},
            {"Complet", "Complete", "Trajectoire remplie, distances sur l’image,", "Filled path, distances on the picture,", "zoom automatique à 80 cm.", "automatic zoom at 80 cm."},
            {"Parking serré", "Tight car park", "Place pour les portières et le coffre,", "Room for the doors and the boot,", "zoom à fond dès 1,10 m.", "maximum zoom from 1.10 m."}};
    private void profiles(Painter p, MosaicState m, int width, float s) {
        int now = m.tune.profile(), at = m.french ? 0 : 1;
        for (int i = 0; i < 3; i++) {
            float[] r = profile(i, width, s);
            p.fillRound(r[0], r[1], r[2], r[3], 22 * s, CARD);
            if (now == i) p.strokeRound(r[0] + 2 * s, r[1] + 2 * s, r[2] - 4 * s, r[3] - 4 * s, 20 * s, 4 * s, m.tune.accent());
            p.text(PROFILES[i][at], r[0] + 30 * s, r[1] + 42 * s, 30 * s, true, Painter.LEFT, MosaicChrome.TEXT);
            p.text(PROFILES[i][2 + at], r[0] + 30 * s, r[1] + 86 * s, 22 * s, false, Painter.LEFT, 0xFFC2CCD6);
            p.text(PROFILES[i][4 + at], r[0] + 30 * s, r[1] + 118 * s, 22 * s, false, Painter.LEFT, 0xFFC2CCD6);
            if (now == i) p.text(m.french ? "En service" : "In use", r[0] + r[2] - 30 * s, r[1] + 42 * s, 21 * s, true, Painter.RIGHT, m.tune.accent());
        }
        if (now < 0) p.text(m.french ? "Tu as ton propre mélange : un profil le remplacera." : "You have your own mixture: a profile replaces it.", profile(0, width, s)[0], 74 * s + 3 * 176 * s + 10 * s, 20 * s, false, Painter.LEFT, MosaicChrome.MUTED);
    }

    private void option(Painter p, MosaicState m, Opt o, float[] r, float s) {
        int v = m.tune.get(o);
        float[] c = control(o.kind, r, s);
        // Without what it belongs to, an option has no effect: it steps back.
        boolean idle = (o == Opt.NIGHT_POWER && !m.tune.on(Opt.NIGHT)) || (o.page == Opt.Page.PATHS && o != Opt.GUIDES && o != Opt.WASH && !m.tune.on(Opt.GUIDES)) || o == Opt.TOW_LEN && m.tune.get(Opt.TOW) != 2
                || (o.page == Opt.Page.ZOOM && o != Opt.ZOOM_REAR && m.tune.zoomCm() == 0) || o == Opt.CLOSE_KMH && !m.tune.on(Opt.CLOSE) || (o == Opt.P_KMH || o == Opt.P_SIZE) && !m.tune.on(Opt.P_BUTTON) || o.page == Opt.Page.SIGNAL && o != Opt.SIGNAL && !m.tune.on(Opt.SIGNAL) || (o == Opt.SIGNAL_ROUND || o == Opt.SIGNAL_TURN) && m.tune.get(Opt.SIGNAL) == 2;
        int text = idle ? 0xFF66727F : MosaicChrome.TEXT, accent = idle ? 0xFF46515D : m.tune.accent();
        p.fillRound(r[0], r[1], r[2], r[3], 18 * s, CARD);
        fit(p, o.label(m.french), r[0] + 22 * s, r[1] + r[3] / 2, 22 * s, (o.kind == Opt.Kind.SLIDER ? 290 * s : c[0] - r[0] - 36 * s), true, Painter.LEFT, text);
        switch (o.kind) {
            case SWITCH:
                p.fillRound(c[0], c[1], c[2], c[3], c[3] / 2, v == 1 ? accent : 0xFF39434E);
                p.circle(v == 1 ? c[0] + c[2] - c[3] / 2 : c[0] + c[3] / 2, c[1] + c[3] / 2, c[3] / 2 - 5 * s, v == 1 ? INK : 0xFFC2CCD6);
                break;
            case SLIDER: slider(p, c, (v - o.min) / (float) (o.max - o.min), o.text(v, m.french), r, accent, text, s); break;
            case COLOR:
                int n = o.max + 1;
                for (int i = 0; i < n; i++) {
                    float w = c[2] / n, cx = c[0] + (i + 0.5f) * w, radius = Math.min(w / 2 - 5 * s, 23 * s);
                    p.circle(cx, c[1] + c[3] / 2, radius, o == Opt.PAINT ? Tune.PAINTS[i] : Tune.ACCENTS[i]);
                    p.ring(cx, c[1] + c[3] / 2, radius, 2 * s, 0xFF46515D);
                    if (v == i) p.ring(cx, c[1] + c[3] / 2, radius + 2 * s, 5 * s, 0xFFF2F5F8);
                }
                break;
            default: choices(p, c, o.choices(m.french), v, accent, s);
        }
    }
    private static void choices(Painter p, float[] c, String[] names, int v, int accent, float s) {
        p.fillRound(c[0], c[1], c[2], c[3], 15 * s, HOLE);
        float w = c[2] / names.length;
        for (int i = 0; i < names.length; i++) {
            if (i == v) p.fillRound(c[0] + i * w + 4 * s, c[1] + 4 * s, w - 8 * s, c[3] - 8 * s, 12 * s, accent);
            fit(p, names[i], c[0] + (i + 0.5f) * w, c[1] + c[3] / 2, 20 * s, w - 20 * s, true, Painter.CENTER, i == v ? INK : 0xFFC2CCD6);
        }
    }
    private static void slider(Painter p, float[] c, float at, String value, float[] r, int accent, int text, float s) {
        float y = c[1] + c[3] / 2;
        p.fillRound(c[0], y - 4 * s, c[2], 8 * s, 4 * s, 0xFF313A45);
        p.fillRound(c[0], y - 4 * s, Math.max(8 * s, c[2] * at), 8 * s, 4 * s, accent);
        p.circle(c[0] + c[2] * at, y, 16 * s, 0xFFF2F5F8);
        fit(p, value, r[0] + r[2] - 18 * s, y, 22 * s, 104 * s, true, Painter.RIGHT, text);
    }
    private void trial(Painter p, MosaicState m, float[] r, float s) {
        boolean fr = m.french, wheel = trial(m) == 1, dark = trial(m) == 3;
        p.strokeRound(r[0] + s, r[1] + s, r[2] - 2 * s, r[3] - 2 * s, 18 * s, 2 * s, 0xFF313A45);
        fit(p, dark ? fr ? "Pour essayer : lumière" : "Try it: light" : wheel ? fr ? "Pour essayer : volant" : "Try it: steering wheel" : fr ? "Pour essayer : obstacle à" : "Try it: obstacle at", r[0] + 22 * s, r[1] + r[3] / 2, 22 * s, 280 * s, false, Painter.LEFT, 0xFFC2CCD6);
        if (dark) choices(p, control(Opt.Kind.CHOICE, r, s), fr ? new String[]{"Maintenant", "Comme la nuit"} : new String[]{"As it is", "Like at night"}, m.tryNight ? 1 : 0, 0xFFC2CCD6, s);
        else if (wheel) choices(p, control(Opt.Kind.CHOICE, r, s), fr ? new String[]{"À gauche", "Droit", "À droite"} : new String[]{"Left", "Straight", "Right"}, m.tryWheel + 1, 0xFFC2CCD6, s);
        else slider(p, control(Opt.Kind.SLIDER, r, s), (m.tryCm - 20) / 140f, m.tryCm + " cm", r, 0xFFC2CCD6, MosaicChrome.TEXT, s);
    }

    /** The same drawing somewhere else. */
    private static final class Shifted implements Painter {
        private final Painter to; private final float dx, dy;
        Shifted(Painter to, float dx, float dy) { this.to = to; this.dx = dx; this.dy = dy; }
        private float[] move(float[] v) { float[] o = new float[v.length]; for (int i = 0; i < v.length; i += 2) { o[i] = v[i] + dx; o[i + 1] = v[i + 1] + dy; } return o; }
        @Override public void fillRound(float x, float y, float w, float h, float r, int c) { to.fillRound(x + dx, y + dy, w, h, r, c); }
        @Override public void strokeRound(float x, float y, float w, float h, float r, float l, int c) { to.strokeRound(x + dx, y + dy, w, h, r, l, c); }
        @Override public void cornerMask(float x, float y, float w, float h, float r, int c) { to.cornerMask(x + dx, y + dy, w, h, r, c); }
        @Override public void circle(float x, float y, float r, int c) { to.circle(x + dx, y + dy, r, c); }
        @Override public void ring(float x, float y, float r, float l, int c) { to.ring(x + dx, y + dy, r, l, c); }
        @Override public void polyline(float[] v, boolean closed, float l, int c) { to.polyline(move(v), closed, l, c); }
        @Override public void fillPolygon(float[] v, int c) { to.fillPolygon(move(v), c); }
        @Override public void gradientDown(float x, float y, float w, float h, int a, int b) { to.gradientDown(x + dx, y + dy, w, h, a, b); }
        @Override public void text(String t, float x, float y, float size, boolean strong, int align, int c) { to.text(t, x + dx, y + dy, size, strong, align, c); }
        @Override public boolean image(String name, float x, float y, float w, float h) { return to.image(name, x + dx, y + dy, w, h); }
        @Override public float measure(String t, float size, boolean strong) { return to.measure(t, size, strong); }
    }
}
