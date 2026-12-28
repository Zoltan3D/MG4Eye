package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkAssist.Phase;
import com.drivehub.kamera.park.ParkSpot;
import com.drivehub.kamera.steering.VehicleGeometry;

/**
 * Screen of the parking help: the ground from above with the space on it, the rear camera, and one instruction at a
 * time in letters that can be read at a glance. Stateless apart from its geometry.
 */
public final class ParkPanel {
    public enum Grip { NONE, WHOLE, FRONT, REAR }
    /** Ground shown from top to bottom, and its middle behind the middle of the car. */
    public static final float SPAN_MM = 13400, SHIFT_MM = 2500;
    private static final double AXLE_BEHIND_MIDDLE = VehicleGeometry.MG4.lengthMm / 2000 - VehicleGeometry.MG4.rearOverhangMm / 1000;
    private static final int INK = 0xFF0A1420;

    int[][] cells(int width, int height, int left, float s) {
        int gap = Math.round(8 * s), top = Math.round((width - left) * 0.42f), x = left + top + gap;
        return new int[][]{{left, 0, top, height}, {x, 0, width - x, Math.round(height * 0.53f)}};
    }
    private static float[] panel(int width, int height, float rail, float s) {
        float x = rail + (width - rail) * 0.42f + 8 * s, y = height * 0.53f + 8 * s;
        return new float[]{x, y, width - x, height - y};
    }
    private static float[] button(int i, int width, int height, float rail, float s) {
        float[] p = panel(width, height, rail, s);
        float gap = 14 * s, inner = p[2] - 48 * s, small = (inner - 2 * gap) * 0.29f, y = p[1] + p[3] - 100 * s;
        return new float[]{p[0] + 24 * s + i * (small + gap), y, i == 2 ? inner - 2 * (small + gap) : small, 80 * s};
    }
    private static boolean in(float[] r, float x, float y) { return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]; }

    // ---- ground <-> screen ----
    private static float scale(int[] c) { return c[3] * 1000 / SPAN_MM; }
    private static float px(int[] c, double side) { return c[0] + c[2] / 2f + (float) side * scale(c); }
    private static float py(int[] c, double forward) { return c[1] + c[3] / 2f + (float) (AXLE_BEHIND_MIDDLE - SHIFT_MM / 1000 - forward) * scale(c); }
    private static float[] screen(int[] c, double[] ground) {
        float[] out = new float[ground.length];
        for (int i = 0; i < out.length; i += 2) { out[i] = px(c, ground[i + 1]); out[i + 1] = py(c, ground[i]); }
        return out;
    }

    Grip grip(ParkAssist a, int[] c, float x, float y, float s) {
        if (a.phase() != Phase.PLACE || !in(new float[]{c[0], c[1], c[2], c[3]}, x, y)) return Grip.NONE;
        ParkSpot p = a.spot();
        if (p.parallel) {
            float front = Math.abs(y - py(c, p.forward + p.length / 2)), rear = Math.abs(y - py(c, p.forward - p.length / 2));
            if (Math.abs(x - px(c, p.side)) < 90 * s && Math.min(front, rear) < 42 * s) return front < rear ? Grip.FRONT : Grip.REAR;
        }
        if (p.leaving) return Grip.NONE;
        // Anywhere else moves the space: a big finger on a small rectangle must not miss.
        return Grip.WHOLE;
    }
    ParkSpot drag(ParkSpot p, Grip grip, int[] c, float dx, float dy) {
        double forward = -dy / scale(c), side = dx / scale(c);
        switch (grip) {
            case FRONT: return p.edgeTo(true, p.forward + p.length / 2 + forward);
            case REAR: return p.edgeTo(false, p.forward - p.length / 2 + forward);
            case WHOLE: return p.movedTo(p.forward + forward, p.side + side);
            default: return p;
        }
    }

    MosaicChrome.Action hit(ParkAssist a, int width, int height, float rail, float s, float x, float y) {
        if (a.phase() == Phase.PLACE) {
            if (in(button(0, width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_KIND;
            if (in(button(1, width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_SIDE;
        }
        return !a.guiding() && in(button(2, width, height, rail, s), x, y) ? MosaicChrome.Action.PARK_GO : MosaicChrome.Action.NONE;
    }

    // ---- drawing ----
    void draw(Painter p, MosaicState m, int[] top, int width, int height, float rail, float s) {
        ParkAssist a = m.park;
        boolean fr = m.french, placing = a.phase() == Phase.PLACE, good = a.problem() == ParkAssist.Problem.NONE;
        int color = !placing || good ? MosaicChrome.GREEN : MosaicChrome.AMBER;
        if (a.phase() != Phase.LOST) space(p, a, top, color, placing, s);
        float[] r = panel(width, height, rail, s);
        p.fillRound(r[0], r[1], r[2], r[3], 20 * s, 0xFF12161C);
        float x = r[0] + 28 * s, y = r[1];
        if (placing) {
            p.text(a.spot().leaving ? fr ? "Vérifie les deux bouts du cadre" : "Check both ends of the frame" : fr ? "Glisse le cadre sur la place" : "Drag the frame onto the space", x, y + 46 * s, 34 * s, true, Painter.LEFT, MosaicChrome.TEXT);
            p.circle(x + 9 * s, y + 104 * s, 9 * s, color);
            p.text(verdict(a, fr) + (m.onLines ? fr ? " · calé sur les lignes" : " · on the lines" : ""), x + 32 * s, y + 104 * s, 26 * s, false, Painter.LEFT, MosaicChrome.TEXT);
            key(p, button(0, width, height, rail, s), a.spot().leaving ? fr ? "Sortir" : "Get out" : a.spot().parallel ? fr ? "Créneau" : "Kerb" : fr ? "Bataille" : "Bay", false, true, s);
            key(p, button(1, width, height, rail, s), a.spot().right ? fr ? "À droite" : "Right" : fr ? "À gauche" : "Left", false, true, s);
            key(p, button(2, width, height, rail, s), fr ? "C’est parti" : "Start", true, good, s);
            return;
        }
        if (a.phase() == Phase.LOST || a.phase() == Phase.DONE || a.phase() == Phase.FREE) {
            boolean done = a.phase() != Phase.LOST, free = a.phase() == Phase.FREE;
            p.text(free ? fr ? "Tu peux y aller" : "You are out" : done ? fr ? "C’est garé" : "Parked" : fr ? "Aide arrêtée" : "Help stopped", x, y + 56 * s, 46 * s, true, Painter.LEFT, done ? MosaicChrome.GREEN : MosaicChrome.AMBER);
            p.text(free ? fr ? "Angle mort, puis redresse dans ta voie." : "Check your blind spot, then straighten up." : done ? fr ? "Vérifie les distances, puis mets-toi en P." : "Check the distances, then select P."
                    : fr ? "Trop vite, ou position perdue. Continue à la caméra." : "Too fast, or position lost. Go on with the camera.", x, y + 118 * s, 26 * s, false, Painter.LEFT, MosaicChrome.TEXT);
            key(p, button(2, width, height, rail, s), fr ? "Recommencer" : "Start again", false, true, s);
            return;
        }
        float ring = 92 * s, cx = r[0] + r[2] - ring - 34 * s, cy = y + r[3] / 2;
        String[] say = instruction(a, m.rearCm, fr);
        boolean stop = say[2] != null;
        if (stop) p.fillRound(r[0], r[1], 12 * s, r[3], 6 * s, MosaicChrome.RED);
        float size = 50 * s, room = cx - ring - 30 * s - x, wide = p.measure(say[0], size, true);
        if (wide > room) size *= room / wide;
        p.text(say[0], x, y + 58 * s, size, true, Painter.LEFT, stop ? MosaicChrome.RED : MosaicChrome.TEXT);
        p.text(say[1], x, y + 122 * s, 27 * s, false, Painter.LEFT, a.wheelReady() || a.distance() == 0 ? 0xFFC2CCD6 : MosaicChrome.AMBER);
        if (a.distance() != 0) {
            p.text(metres(a.distance(), fr), x, y + r[3] - 88 * s, 54 * s, true, Painter.LEFT, MosaicChrome.GREEN);
            p.fillRound(x, y + r[3] - 38 * s, room, 14 * s, 7 * s, MosaicChrome.KEY);
            if (a.progress() > 0.02) p.fillRound(x, y + r[3] - 38 * s, room * (float) a.progress(), 14 * s, 7 * s, MosaicChrome.GREEN);
        } else p.text(fr ? "À l’arrêt, frein appuyé" : "Standing still, brake pressed", x, y + r[3] - 52 * s, 27 * s, true, Painter.LEFT, MosaicChrome.ACCENT);
        wheel(p, a, cx, cy, ring, s);
    }

    private static void space(Painter p, ParkAssist a, int[] c, int color, boolean placing, float s) {
        float[] space = clip(c, screen(c, a.spotOutline())), goal = clip(c, screen(c, a.goalOutline()));
        if (space == null) return;
        p.fillPolygon(space, color & 0xFFFFFF | (placing ? 0x3C000000 : 0x24000000));
        p.polyline(space, true, (placing ? 5 : 3.5f) * s, color);
        if (!placing) { if (!a.spot().leaving && goal != null) p.polyline(goal, true, 2.5f * s, 0xB0FFFFFF); return; }
        ParkSpot q = a.spot();
        if (q.leaving) { ends(p, a, c, color, s); return; }
        if (q.parallel) ends(p, a, c, color, s);
        float x = Math.max(c[0] + 40 * s, Math.min(c[0] + c[2] - 40 * s, px(c, q.side))), y = py(c, q.forward);
        for (int d = -1; d <= 1; d += 2) {
            p.polyline(new float[]{x - 9 * s, y + d * 17 * s, x, y + d * 26 * s, x + 9 * s, y + d * 17 * s}, false, 4 * s, 0xFFFFFFFF);
            p.polyline(new float[]{x + d * 17 * s, y - 9 * s, x + d * 26 * s, y, x + d * 17 * s, y + 9 * s}, false, 4 * s, 0xFFFFFFFF);
        }
    }
    /** Keep a shape inside the camera cell: nothing may cover the neighbouring picture or the keys. Null when nothing is left. */
    static float[] clip(int[] c, float[] xy) {
        for (int edge = 0; edge < 4 && xy.length > 0; edge++) {
            int axis = edge / 2, sign = edge % 2 == 0 ? 1 : -1, n = xy.length;
            float limit = c[axis] + (sign > 0 ? 3 : c[axis + 2] - 3);
            float[] out = new float[2 * n + 4];
            int m = 0;
            for (int i = 0; i < n; i += 2) {
                int k = (i + 2) % n;
                float a = (xy[i + axis] - limit) * sign, b = (xy[k + axis] - limit) * sign;
                if (a >= 0) { out[m++] = xy[i]; out[m++] = xy[i + 1]; }
                if (a >= 0 != b >= 0) {
                    float t = a / (a - b);
                    out[m++] = xy[i] + (xy[k] - xy[i]) * t;
                    out[m++] = xy[i + 1] + (xy[k + 1] - xy[i + 1]) * t;
                }
            }
            xy = java.util.Arrays.copyOf(out, m);
        }
        return xy.length < 6 ? null : xy;
    }

    /** Handles on the front and rear edge. */
    private static void ends(Painter p, ParkAssist a, int[] c, int color, float s) {
        for (int end = -1; end <= 1; end += 2) {
            float[] o = screen(c, a.spotOutline());
            int i = end > 0 ? 0 : 2, k = end > 0 ? 6 : 4;
            float x = (o[i] + o[k]) / 2, y = (o[i + 1] + o[k + 1]) / 2;
            p.fillRound(x - 34 * s, y - 13 * s, 68 * s, 26 * s, 13 * s, color);
            p.polyline(new float[]{x - 12 * s, y, x + 12 * s, y}, false, 4 * s, INK);
        }
    }

    private static void key(Painter p, float[] r, String text, boolean main, boolean on, float s) {
        p.fillRound(r[0], r[1], r[2], r[3], 22 * s, main && on ? MosaicChrome.ACCENT : MosaicChrome.KEY);
        p.text(text, r[0] + r[2] / 2, r[1] + r[3] / 2, 27 * s, true, Painter.CENTER, !on ? 0xFF6B7885 : main ? INK : MosaicChrome.TEXT);
    }

    /** Steering wheel as held now, and the mark it has to reach. */
    private static void wheel(Painter p, ParkAssist a, float cx, float cy, float r, float s) {
        double now = a.wheel(), want = a.wantedWheel();
        boolean ready = a.wheelReady();
        int color = ready ? MosaicChrome.GREEN : MosaicChrome.AMBER;
        p.ring(cx, cy, r - 7 * s, 14 * s, 0xFF303A46);
        double from = Math.min(now, want), to = Math.max(now, want);
        if (!ready) {
            float[] arc = new float[26];
            for (int i = 0; i < 13; i++) point(arc, i, cx, cy, r - 7 * s, from + (to - from) * i / 12);
            p.polyline(arc, false, 14 * s, color);
        }
        float[] at = new float[4];
        point(at, 0, cx, cy, r + 10 * s, want); point(at, 1, cx, cy, r - 24 * s, want);
        p.polyline(at, false, 9 * s, color);
        // Three spokes turn with the driver's hands.
        for (int i = 0; i < 3; i++) {
            double t = now * TURN + (i - 1) * Math.PI * 0.58 + (i == 1 ? Math.PI : 0);
            float dx = (float) Math.sin(t), dy = -(float) Math.cos(t);
            p.polyline(new float[]{cx + dx * 20 * s, cy + dy * 20 * s, cx + dx * (r - 18 * s), cy + dy * (r - 18 * s)}, false, 13 * s, 0xFF5B6B7D);
        }
        p.circle(cx, cy, 26 * s, 0xFF5B6B7D);
        point(at, 0, cx, cy, r - 7 * s, now);
        p.circle(at[0], at[1], 11 * s, 0xFFFFFFFF);
    }
    /** Full lock is one and a half turns in the car; three quarters of half a turn reads better on a dial. */
    private static final double TURN = Math.toRadians(135);
    private static void point(float[] out, int i, float cx, float cy, float r, double wheel) {
        out[2 * i] = cx + r * (float) Math.sin(wheel * TURN); out[2 * i + 1] = cy - r * (float) Math.cos(wheel * TURN);
    }

    // ---- words ----
    static String metres(double distance, boolean fr) {
        long cm = Math.max(0, Math.round(Math.abs(distance) * 100));
        if (cm < 100) return cm / 10 * 10 + " cm";
        return cm / 100 + (fr ? "," : ".") + cm % 100 / 10 + " m";
    }
    private static String verdict(ParkAssist a, boolean fr) {
        switch (a.problem()) {
            case TOO_SHORT: if (a.spot().leaving) return fr ? "Trop serré pour sortir sans toucher" : "Too tight to get out without touching"; return fr ? "Place trop courte : " + metres(a.spot().length, true) : "Too short: " + metres(a.spot().length, false);
            case TOO_CLOSE: return fr ? "Tu es trop près de la rangée, écarte-toi" : "Too close to the row, move away";
            case TOO_FAR: return fr ? "La place est trop loin d’ici" : "The space is too far from here";
            case NOT_ALIGNED: return fr ? "Mets-toi parallèle à la rangée" : "Line up with the row first";
            default:
                if (a.spot().leaving) return a.moves() < 2 ? fr ? "Tu sors du premier coup" : "Out in one move" : fr ? "Tu sors en " + a.moves() + " temps" : "Out in " + a.moves() + " moves";
                String size = a.spot().parallel ? metres(a.spot().length, fr) + (fr ? ", " : ", ") : "";
                return a.moves() > 1 ? size + (fr ? "ça passe, en " + a.moves() + " temps" : "it fits, in " + a.moves() + " moves") : size + (fr ? "ça passe" : "it fits");
        }
    }
    /** Title, detail, and a non-null third entry when the driver must stop. */
    static String[] instruction(ParkAssist a, int rearCm, boolean fr) {
        if (a.obstacle()) return new String[]{fr ? "Stop, obstacle" : "Stop, obstacle", rearCm + (fr ? " cm derrière toi" : " cm behind you"), ""};
        double wanted = a.wantedWheel();
        String side = wanted > 0 ? fr ? "à droite" : "right" : fr ? "à gauche" : "left";
        String hold = wanted == 0 ? fr ? "Volant droit" : "Wheel straight" : (fr ? "Volant à fond " : "Full lock ") + side;
        if (!a.wheelReady()) hold = wanted == 0 ? fr ? "Remets le volant droit" : "Straighten the wheel" : (fr ? "Braque plus " : "Turn further ") + side;
        if (a.brake()) return new String[]{"Stop", a.moving() ? hold : wanted == 0 ? fr ? "Puis remets le volant droit" : "Then straighten the wheel" : (fr ? "Puis braque à fond " : "Then full lock ") + side, ""};
        switch (a.phase()) {
            case STEER_IN: case STEER_OUT:
                return new String[]{(fr ? "Braque à fond " : "Full lock ") + side, a.phase() == Phase.STEER_IN ? fr ? "Puis passe en marche arrière" : "Then select reverse" : fr ? "Reste en marche arrière" : "Stay in reverse", null};
            case STEER_BACK: return new String[]{(fr ? "Braque à fond " : "Full lock ") + side, fr ? "Puis passe en marche arrière" : "Then select reverse", null};
            case OUT_STEER_BACK: return new String[]{(fr ? "Braque à fond " : "Full lock ") + side, fr ? "Puis passe en marche arrière" : "Then select reverse", null};
            case STEER_FORWARD: case OUT_STEER_FORWARD: return new String[]{(fr ? "Braque à fond " : "Full lock ") + side, fr ? "Puis passe en D" : "Then select D", null};
            case STEER_STRAIGHT: case STEER_FINISH: return new String[]{fr ? "Remets le volant droit" : "Straighten the wheel", fr ? "Sans avancer ni reculer" : "Without moving", null};
            default:
                if (a.lastMove()) return new String[]{fr ? "Sors doucement" : "Pull out slowly", fr ? "Regarde derrière toi et l’angle mort" : "Look behind you and in your blind spot", null};
                String go = a.distance() > 0 ? fr ? "Avance doucement" : "Forward slowly" : fr ? "Recule doucement" : "Reverse slowly";
                return new String[]{go, hold, null};
        }
    }
}
