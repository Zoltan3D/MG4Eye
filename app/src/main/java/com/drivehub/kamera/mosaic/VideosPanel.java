package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.guard.AbsenceReport;

/** Pictures of what happened while the car was parked, saved clips, and the player. One tap from the camera screen. */
public final class VideosPanel {
    /** A recording that can be opened. */
    public static final class Clip {
        public final String id, photo;
        public final long at;
        public final int seconds;
        public final boolean saved, locked;
        /** 0 a recording, 1 a film made from one, 2 a picture. */
        public final int sort;
        public Clip(String id, long at, int seconds, boolean saved, boolean locked, String photo) { this(id, at, seconds, saved, locked, photo, 0); }
        public Clip(String id, long at, int seconds, boolean saved, boolean locked, String photo, int sort) { this.id = id; this.at = at; this.seconds = seconds; this.saved = saved; this.locked = locked; this.photo = photo; this.sort = sort; }
    }
    static final int PER_PAGE = 8;

    private static float[] tab(int i, int width, float s) { return new float[]{width - (TABS - i) * 176 * s - 8 * s, 14 * s, 168 * s, 60 * s}; }
    static final int TABS = 4;
    /** A handful of pictures gets the whole height. */
    private static float[] card(MosaicState m, int i, int width, int height, float rail, float s) {
        if (entries(m) - m.page * PER_PAGE <= 4) {
            float gap = 14 * s, w = (width - rail - 16 * s - 3 * gap) / 4;
            return new float[]{rail + 8 * s + i * (w + gap), 112 * s, w, 0.72f * w + 72 * s};
        }
        float gap = 14 * s, w = (width - rail - 16 * s - 3 * gap) / 4, top = 92 * s, h = (height - top - 14 * s - gap) / 2;
        return new float[]{rail + 8 * s + (i % 4) * (w + gap), top + (i / 4) * (h + gap), w, h};
    }
    private static boolean in(float[] r, float x, float y) { return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]; }

    static int entries(MosaicState m) { return m.tab == 0 ? m.absence == null ? 0 : m.absence.size() : m.clips.length; }
    static int pages(MosaicState m) { return Math.max(1, (entries(m) + PER_PAGE - 1) / PER_PAGE); }

    MosaicChrome.Hit hit(MosaicState m, int width, int height, float rail, float s, float x, float y) {
        if (m.picking) for (int i = 0; i < 3; i++) if (!(i == 1 && m.tab == 3) && in(below(i, width, height, rail, s), x, y)) return new MosaicChrome.Hit(PICKED[i], -1);
        for (int i = 0; i < TABS; i++) if (in(tab(i, width, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.TAB, i);
        if (pages(m) > 1) for (int i = 0; i < 2; i++) if (in(next(i, width, height, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.PAGE, i == 0 ? -1 : 1);
        for (int i = 0; i < PER_PAGE; i++) if (m.page * PER_PAGE + i < entries(m) && in(card(m, i, width, floor(m, height, s), rail, s), x, y)) return new MosaicChrome.Hit(MosaicChrome.Action.CARD, m.page * PER_PAGE + i);
        return new MosaicChrome.Hit(MosaicChrome.Action.NONE, -1);
    }
    private static float[] next(int i, int width, int height, float s) { return new float[]{width - TABS * 176 * s - (2 - i) * 78 * s - 24 * s, 14 * s, 68 * s, 60 * s}; }

    private static final MosaicChrome.Action[] PICKED = {MosaicChrome.Action.PICK_ALL, MosaicChrome.Action.CLIP_LOCK, MosaicChrome.Action.CLIP_DELETE};
    /** While choosing, the cards make room for the buttons. */
    private static int floor(MosaicState m, int height, float s) { return m.picking ? Math.round(height - 88 * s) : height; }
    private static float[] below(int i, int width, int height, float rail, float s) { float w = (width - rail - 48 * s) / 3; return new float[]{rail + 8 * s + i * (w + 16 * s), height - 84 * s, w, 72 * s}; }
    static int picked(MosaicState m) { int n = 0; for (boolean b : m.picked) if (b) n++; return n; }
    /** Everything chosen is locked already: the button opens the locks. */
    static boolean allLocked(MosaicState m) { for (int i = 0; i < m.picked.length; i++) if (m.picked[i] && !m.clips[i].locked) return false; return picked(m) > 0; }

    void draw(Painter p, MosaicState m, int width, int height, float rail, float s) {
        boolean fr = m.french;
        p.fillRound(rail, 0, width - rail, height, 0, MosaicChrome.BACK);
        AbsenceReport a = m.absence;
        p.text(m.tab == 0 ? fr ? "Pendant ton absence" : "While you were away" : fr ? "Dashcam : tes vidéos" : "Dashcam: your videos", rail + 16 * s, 32 * s, 32 * s, true, Painter.LEFT, MosaicChrome.TEXT);
        p.text(m.tab == 0 ? a == null ? fr ? "Pas encore de surveillance enregistrée" : "No surveillance yet" : summary(m, a, fr)
                : m.picking ? fr ? "Touche les vidéos à choisir" : "Tap the videos to choose" : m.tab == 1 ? fr ? "Trajets et séquences gardées" : "Drives and kept clips" : m.tab == 3 ? fr ? "Tes films, planètes et photos de parking" : "Your films, planets and car park pictures" : fr ? "Toutes les séquences, une par une" : "Every clip, one by one", rail + 16 * s, 66 * s, 20 * s, false, Painter.LEFT, MosaicChrome.MUTED);
        String[] names = fr ? new String[]{"Absence", "Trajets", "Séquences", "Album"} : new String[]{"Away", "Drives", "Clips", "Album"};
        for (int i = 0; i < TABS; i++) {
            float[] r = tab(i, width, s);
            p.fillRound(r[0], r[1], r[2], r[3], 20 * s, m.tab == i ? MosaicChrome.accent() : MosaicChrome.KEY);
            p.text(names[i], r[0] + r[2] / 2, r[1] + r[3] / 2, 24 * s, true, Painter.CENTER, m.tab == i ? 0xFF0A1420 : MosaicChrome.TEXT);
        }
        if (pages(m) > 1) for (int i = 0; i < 2; i++) {
            float[] r = next(i, width, height, s);
            boolean on = i == 0 ? m.page > 0 : m.page < pages(m) - 1;
            float cx = r[0] + r[2] / 2, cy = r[1] + r[3] / 2, d = (i == 0 ? -9 : 9) * s;
            p.fillRound(r[0], r[1], r[2], r[3], 20 * s, MosaicChrome.KEY);
            p.polyline(new float[]{cx - d / 2, cy - 14 * s, cx + d, cy, cx - d / 2, cy + 14 * s}, false, 5 * s, on ? MosaicChrome.TEXT : 0xFF4A5561);
        }
        int n = entries(m);
        AbsenceReport.Event[] events = m.tab == 0 && a != null ? a.ranked() : null;
        for (int i = 0; i < PER_PAGE; i++) {
            int k = m.page * PER_PAGE + i;
            if (k >= n) break;
            float[] r = card(m, i, width, floor(m, height, s), rail, s);
            if (events != null) event(p, m, events[k], r, s); else {
                clip(p, m, m.clips[k], r, s);
                if (m.picking) mark(p, k < m.picked.length && m.picked[k], r, s);
            }
        }
        if (m.picking) {
            int chosen = picked(m);
            String[] words = {chosen == n ? fr ? "Rien" : "None" : fr ? "Tout" : "All", (allLocked(m) ? fr ? "Déverrouiller" : "Unlock" : fr ? "Verrouiller" : "Lock") + (chosen > 0 ? " (" + chosen + ")" : ""),
                    m.sure ? fr ? "Sûr ? Touche encore" : "Sure? Tap again" : (fr ? "Supprimer" : "Delete") + (chosen > 0 ? " (" + chosen + ")" : "")};
            for (int i = 0; i < 3; i++) {
                // Nothing in the album goes by itself: no lock needed.
                if (i == 1 && m.tab == 3) continue;
                float[] r = below(i, width, height, rail, s);
                boolean on = i == 0 || chosen > 0, hot = i == 2 && m.sure;
                p.fillRound(r[0], r[1], r[2], r[3], 20 * s, hot ? MosaicChrome.RED : MosaicChrome.KEY);
                p.text(words[i], r[0] + r[2] / 2, r[1] + r[3] / 2, 26 * s, true, Painter.CENTER, hot ? 0xFF0A1420 : on ? MosaicChrome.TEXT : 0xFF5A6673);
            }
        }
        if (!m.phone.isEmpty() && !m.picking && n - m.page * PER_PAGE <= 4) {
            p.text(fr ? "Alertes sur ton téléphone : installe l’app gratuite ntfy et abonne-toi à" : "Alerts on your phone: install the free ntfy app and subscribe to", rail + 16 * s, height - 66 * s, 22 * s, false, Painter.LEFT, MosaicChrome.MUTED);
            p.text(m.phone, rail + 16 * s, height - 32 * s, 28 * s, true, Painter.LEFT, MosaicChrome.accent());
        }
        if (n == 0) p.text(m.tab == 0 ? fr ? "Rien à regarder" : "Nothing to see" : fr ? m.tab == 3 ? "Ouvre un trajet et touche « Faire un film »" : "Aucune vidéo pour l’instant" : m.tab == 3 ? "Open a drive and tap “Make a film”" : "No videos yet", rail + (width - rail) / 2, height / 2f, 28 * s, true, Painter.CENTER, MosaicChrome.MUTED);
    }

    static String summary(MosaicState m, AbsenceReport a, boolean fr) {
        int k = a.count(AbsenceReport.SHOCK), c = a.count(AbsenceReport.CLOSE), q = a.count(AbsenceReport.PASSED);
        String when = time(m, a.from) + (fr ? " à " : " to ") + time(m, a.to) + "  ·  ";
        if (k + c == 0) return when + ((fr ? "rien à signaler" : "nothing special") + (q == 0 ? "" : ", " + (fr ? plural(q, "passage") : q + " passing by")));
String out = k > 0 ? plural(k, fr ? "choc" : "knock") : "";
        if (c > 0) out += (out.isEmpty() ? "" : ", ") + c + (fr ? " à regarder" : " to check");
        if (q > 0) out += ", " + (fr ? plural(q, "passage") : q + " passing by");
        return when + out;
    }
    private static String plural(int n, String word) { return n + " " + word + (n > 1 ? "s" : ""); }
    public static String time(MosaicState m, long wall) {
        long minutes = (wall + m.zoneMs) / 60000 % 1440;
        long h = minutes / 60, q = minutes % 60;
        return h + (m.french ? " h " : ":") + (q < 10 ? "0" : "") + q;
    }
    static String length(int seconds, boolean fr) { return seconds < 60 ? seconds + " s" : seconds / 60 + " min" + (seconds % 60 == 0 ? "" : " " + seconds % 60); }

    private static void event(Painter p, MosaicState m, AbsenceReport.Event e, float[] r, float s) {
        boolean fr = m.french;
        int level = e.level(), color = level == AbsenceReport.SHOCK ? MosaicChrome.RED : level == AbsenceReport.CLOSE ? MosaicChrome.AMBER : 0xFF6B7A8A;
        String what = level == AbsenceReport.SHOCK ? fr ? "Choc" : "Knock" : level == AbsenceReport.CLOSE ? e.seconds >= 25 ? fr ? "Resté longtemps" : "Stayed" : fr ? "Tout près" : "Very close" : fr ? "Passage" : "Passed by";
        String side = AbsenceReport.side(e.side, fr);
        card(p, m, e.photo, what, time(m, e.at) + " · " + side + " · " + length(e.seconds, fr), color, level > AbsenceReport.PASSED, r, s);
    }
    private static void mark(Painter p, boolean on, float[] r, float s) {
        float x = r[0] + 34 * s, y = r[1] + 34 * s;
        p.circle(x, y, 24 * s, on ? MosaicChrome.accent() : 0xD00B0E12);
        p.ring(x, y, 22 * s, 3 * s, 0xFFF2F5F8);
        if (on) p.polyline(new float[]{x - 10 * s, y, x - 3 * s, y + 8 * s, x + 11 * s, y - 8 * s}, false, 5 * s, 0xFF0A1420);
    }
    private static void clip(Painter p, MosaicState m, Clip c, float[] r, float s) {
        if (c.sort > 0) { card(p, m, c.photo, c.sort == 1 ? "Film" : "Photo", time(m, c.at) + (c.sort == 1 ? " · " + length(c.seconds, m.french) : ""), MosaicChrome.accent(), false, r, s); return; }
        card(p, m, c.photo, c.saved ? m.french ? "Gardée" : "Kept" : m.tab == 2 ? m.french ? "Séquence" : "Clip" : m.french ? "Trajet" : "Drive", time(m, c.at) + " · " + length(c.seconds, m.french), c.saved ? MosaicChrome.accent() : 0xFF6B7A8A, c.saved, r, s);
        if (c.locked) MosaicChrome.padlock(p, r[0] + r[2] - 30 * s, r[1] + r[3] - 40 * s, 1.1f * s, MosaicChrome.TEXT, true);
    }
    private static void card(Painter p, MosaicState m, String photo, String title, String detail, int color, boolean frame, float[] r, float s) {
        float strip = 72 * s;
        p.fillRound(r[0], r[1], r[2], r[3], 18 * s, MosaicChrome.KEY);
        if (photo.isEmpty() || !p.image(photo, r[0], r[1], r[2], r[3] - strip)) p.text(m.french ? "Pas de photo" : "No picture", r[0] + r[2] / 2, r[1] + (r[3] - strip) / 2, 21 * s, false, Painter.CENTER, MosaicChrome.MUTED);
        p.cornerMask(r[0], r[1], r[2], r[3], 18 * s, MosaicChrome.BACK);
        p.circle(r[0] + 24 * s, r[1] + r[3] - strip + 24 * s, 8 * s, color);
        p.text(title, r[0] + 42 * s, r[1] + r[3] - strip + 24 * s, 24 * s, true, Painter.LEFT, MosaicChrome.TEXT);
        p.text(detail, r[0] + 18 * s, r[1] + r[3] - 21 * s, 20 * s, false, Painter.LEFT, 0xFFC2CCD6);
        if (frame) p.strokeRound(r[0] + 2 * s, r[1] + 2 * s, r[2] - 4 * s, r[3] - 4 * s, 17 * s, 3 * s, color);
    }

    // ---- player ----
    static float bar(float s) { return 104 * s; }
    int[][] cells(MosaicState m, int width, int height, int left, float s) {
        int h = height - Math.round(bar(s)), gap = Math.round(8 * s);
        if (!m.replayFlat) return new int[][]{{left, 0, width - left, h}};
        int w = (width - left - gap) / 2, q = (h - gap) / 2;
        return new int[][]{{left, 0, w, q}, {left + w + gap, 0, w, q}, {left, q + gap, w, q}, {left + w + gap, q + gap, w, q}};
    }
    static TileKind kind(MosaicState m, int cell) { return !m.replayFlat ? m.look == 1 ? TileKind.TOP : m.look == 2 ? TileKind.PLANET : m.look == 3 ? TileKind.GAME : TileKind.ORBIT : cell == 0 ? TileKind.FRONT : cell == 1 ? TileKind.REAR : cell == 2 ? TileKind.LEFT : TileKind.RIGHT; }
    private static float[] key(int i, int width, int height, float rail, float s) { return new float[]{rail + 12 * s + i * 92 * s, height - bar(s) + 12 * s, 84 * s, 80 * s}; }
    private static float[] track(int width, int height, float rail, float s) { float x = rail + 12 * s + 3 * 92 * s + 96 * s; return new float[]{x, height - bar(s) / 2 - 8 * s, width - x - 112 * s, 16 * s}; }

    MosaicChrome.Hit hitPlayer(MosaicState m, int width, int height, float rail, float s, float x, float y) {
        if (y < height - bar(s)) return new MosaicChrome.Hit(MosaicChrome.Action.CELL, 0);
        for (int i = 0; i < 3; i++) if (in(key(i, width, height, rail, s), x, y)) return i == 1 ? new MosaicChrome.Hit(MosaicChrome.Action.PLAY, 0) : new MosaicChrome.Hit(MosaicChrome.Action.SKIP, i == 0 ? -10 : 10);
        float[] t = track(width, height, rail, s);
        return x < t[0] - 20 * s ? new MosaicChrome.Hit(MosaicChrome.Action.NONE, -1) : new MosaicChrome.Hit(MosaicChrome.Action.SEEK, Math.round(1000 * Math.max(0, Math.min(1, (x - t[0]) / t[2]))));
    }
    void drawPlayer(Painter p, MosaicState m, int width, int height, float rail, float s) {
        float top = height - bar(s);
        p.fillRound(rail, top, width - rail, bar(s), 0, MosaicChrome.BACK);
        for (int i = 0; i < 3; i++) {
            float[] r = key(i, width, height, rail, s);
            float cx = r[0] + r[2] / 2, cy = r[1] + r[3] / 2;
            p.fillRound(r[0], r[1], r[2], r[3], 22 * s, i == 1 ? MosaicChrome.accent() : MosaicChrome.KEY);
            if (i == 1) {
                if (m.playing) { p.fillRound(cx - 15 * s, cy - 18 * s, 11 * s, 36 * s, 3 * s, 0xFF0A1420); p.fillRound(cx + 4 * s, cy - 18 * s, 11 * s, 36 * s, 3 * s, 0xFF0A1420); }
                else p.fillPolygon(new float[]{cx - 12 * s, cy - 20 * s, cx + 20 * s, cy, cx - 12 * s, cy + 20 * s}, 0xFF0A1420);
            } else p.text(i == 0 ? "-10" : "+10", cx, cy, 26 * s, true, Painter.CENTER, MosaicChrome.TEXT);
        }
        float[] t = track(width, height, rail, s);
        float cy = t[1] + t[3] / 2, at = m.replayLength <= 0 ? 0 : (float) Math.max(0, Math.min(1, m.replayAt / m.replayLength));
        p.text(clock(m.replayAt), t[0] - 18 * s, cy, 24 * s, true, Painter.RIGHT, MosaicChrome.TEXT);
        p.text(clock(m.replayLength), t[0] + t[2] + 18 * s, cy, 24 * s, false, Painter.LEFT, MosaicChrome.MUTED);
        p.fillRound(t[0], t[1], t[2], t[3], t[3] / 2, MosaicChrome.KEY);
        p.fillRound(t[0], t[1], t[2] * at, t[3], t[3] / 2, MosaicChrome.accent());
        for (float mark : m.replayMarks) if (m.replayLength > 0) p.fillRound(t[0] + t[2] * (float) (mark / m.replayLength) - 3 * s, cy - 18 * s, 6 * s, 36 * s, 3 * s, MosaicChrome.RED);
        p.circle(t[0] + t[2] * at, cy, 14 * s, 0xFFFFFFFF);
        float w = p.measure(m.replayTitle, 24 * s, true) + 44 * s;
        p.fillRound(rail + (width - rail - w) / 2, top - 66 * s, w, 50 * s, 25 * s, 0xE60C0F13);
        p.text(m.replayTitle, rail + (width - rail) / 2, top - 41 * s, 24 * s, true, Painter.CENTER, MosaicChrome.TEXT);
    }
    static String clock(double seconds) { int q = (int) Math.max(0, seconds); return q / 60 + ":" + (q % 60 < 10 ? "0" : "") + q % 60; }
}
