package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.park.ParkAssist;
import com.drivehub.kamera.park.ParkAssist.Phase;
import com.drivehub.kamera.park.Maneuver;
import com.drivehub.kamera.park.ParkSpot;
import com.drivehub.kamera.steering.VehicleGeometry;

/**
 * Screen of the parking help: the ground from above with the space on it, the rear camera, and one instruction at a
 * time in letters that can be read at a glance. Stateless apart from its geometry.
 */
public final class ParkPanel {
    public enum Grip { NONE, WHOLE, FRONT, REAR, EDGE }
    /** Ground shown from top to bottom, and its middle behind the middle of the car. */
    public static final float SPAN_MM = 13400, SHIFT_MM = 2500;
    private static final double AXLE_BEHIND_MIDDLE = VehicleGeometry.MG4.lengthMm / 2000 - VehicleGeometry.MG4.rearOverhangMm / 1000;
    private static final int INK = 0xFF0A1420;

    int[][] cells(int width, int height, int left, float s, boolean corner) {
        int gap = Math.round(8 * s), top = Math.round((width - left) * 0.42f), x = left + top + gap;
        if (corner) { int w = Math.round((width - x) * 0.36f), h = Math.round(height * 0.53f); return new int[][]{{left, 0, top, height}, {x, 0, width - x - w - gap, h}, {width - w, 0, w, h}}; }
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
        float[] e = edge(a, c);
        if (e != null && away(e, x, y) < 40 * s) return Grip.EDGE;
        // Anywhere else moves the space: a big finger on a small rectangle must not miss.
        return Grip.WHOLE;
    }
    /** Other side of the road on the screen; null while nothing is known about it. */
    private static float[] edge(ParkAssist a, int[] c) {
        if (a.phase() != Phase.PLACE || a.spot().leaving || a.following() || a.caught() || a.problem() != ParkAssist.Problem.NONE && Double.isNaN(a.edge())) return null;
        double[] line = a.edgeLine();
        return line == null ? null : screen(c, line);
    }
    private static float away(float[] l, float x, float y) {
        float dx = l[2] - l[0], dy = l[3] - l[1], t = ((x - l[0]) * dx + (y - l[1]) * dy) / (dx * dx + dy * dy);
        t = Math.max(0, Math.min(1, t));
        return (float) Math.hypot(l[0] + t * dx - x, l[1] + t * dy - y);
    }
    /** @return the space at its new place, null when the other side of the road was moved instead */
    ParkSpot drag(ParkAssist a, Grip grip, int[] c, float dx, float dy) {
        double forward = -dy / scale(c), side = dx / scale(c);
        ParkSpot p = a.spot();
        if (grip == Grip.EDGE) { double[] l = a.edgeLine(); if (l != null) a.setEdge(a.edgeAt((l[0] + l[2]) / 2 + forward, (l[1] + l[3]) / 2 + side)); return null; }
        switch (grip) {
            case FRONT: return p.edgeTo(true, p.forward + p.length / 2 + forward);
            case REAR: return p.edgeTo(false, p.forward - p.length / 2 + forward);
            case WHOLE: return p.movedTo(p.forward + forward, p.side + side);
            default: return p;
        }
    }

    private static float[] again(int width, int height, float rail, float s) { float[] p = panel(width, height, rail, s); return new float[]{p[0] + p[2] - 180 * s, p[1] + 18 * s, 156 * s, 62 * s}; }

    MosaicChrome.Action hit(MosaicState m, int width, int height, float rail, float s, float x, float y) {
        ParkAssist a = m.park;
        if (m.way != null) {
            Maneuver.Phase w = m.way.phase();
            boolean choose = w == Maneuver.Phase.EMPTY || w == Maneuver.Phase.SAVED || w == Maneuver.Phase.FAR;
            if (choose && in(button(0, width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_KIND;
            if (choose && in(button(1, width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_SIDE;
            if (w == Maneuver.Phase.SAVED && in(again(width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_AGAIN;
            return w != Maneuver.Phase.LOOKING && w != Maneuver.Phase.FOLLOW && in(button(2, width, height, rail, s), x, y) ? MosaicChrome.Action.PARK_GO : MosaicChrome.Action.NONE;
        }
        if (a.phase() == Phase.PLACE) {
            if (in(button(0, width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_KIND;
            if (in(button(1, width, height, rail, s), x, y)) return MosaicChrome.Action.PARK_SIDE;
        }
        return !a.guiding() && in(button(2, width, height, rail, s), x, y) ? MosaicChrome.Action.PARK_GO : MosaicChrome.Action.NONE;
    }

    /** A tap on the ground while a charger is meant: millimetres forward and right of the rear axle; null anywhere else. */
    int[] post(MosaicState m, int[] c, float x, float y) {
        if (!m.charging || m.way != null || m.park.phase() != Phase.PLACE && !m.park.guiding() || !in(new float[]{c[0], c[1], c[2], c[3]}, x, y)) return null;
        return new int[]{(int) Math.round((AXLE_BEHIND_MIDDLE - SHIFT_MM / 1000 - (y - c[1] - c[3] / 2f) / scale(c)) * 1000), (int) Math.round((x - c[0] - c[2] / 2f) / scale(c) * 1000)};
    }
    /** A tap on the ground while a space is being chosen, in the same measures; null anywhere else. */
    int[] ground(MosaicState m, int[] c, float x, float y) {
        if (m.way != null || m.charging || m.park.phase() != Phase.PLACE || m.park.spot().leaving || !in(new float[]{c[0], c[1], c[2], c[3]}, x, y)) return null;
        return new int[]{(int) Math.round((AXLE_BEHIND_MIDDLE - SHIFT_MM / 1000 - (y - c[1] - c[3] / 2f) / scale(c)) * 1000), (int) Math.round((x - c[0] - c[2] / 2f) / scale(c) * 1000)};
    }
    /** The post, the flap of the parked car and the cable between them. */
    private static void charger(Painter p, ParkAssist a, int[] c, float s) {
        double[] line = a.chargeLine();
        if (line == null) return;
        float[] at = screen(c, line);
        int color = a.cable() < 2.5 ? MosaicChrome.accent() : MosaicChrome.AMBER;
        if (within(c, at, 0) && within(c, at, 2)) p.polyline(at, false, 5 * s, color);
        if (within(c, at, 0)) p.circle(at[0], at[1], 8 * s, 0xFFFFFFFF);
        if (!within(c, at, 2)) return;
        p.circle(at[2], at[3], 22 * s, 0xFF0C0F13); p.ring(at[2], at[3], 21 * s, 4 * s, color);
        p.fillPolygon(new float[]{at[2] + 3 * s, at[3] - 13 * s, at[2] - 9 * s, at[3] + 3 * s, at[2] - 1 * s, at[3] + 3 * s, at[2] - 3 * s, at[3] + 13 * s, at[2] + 9 * s, at[3] - 3 * s, at[2] + 1 * s, at[3] - 3 * s}, 0xFFFFFFFF);
    }

    // ---- drawing ----
    void draw(Painter p, MosaicState m, int[] top, int width, int height, float rail, float s) {
        if (m.way != null) { way(p, m, top, width, height, rail, s); return; }
        ParkAssist a = m.park;
        boolean fr = m.french, placing = a.phase() == Phase.PLACE, good = a.problem() == ParkAssist.Problem.NONE;
        int color = placing && (a.following() || a.searching()) ? MosaicChrome.TEXT : !placing || good ? MosaicChrome.GREEN : MosaicChrome.AMBER;
        if (a.phase() != Phase.LOST) { space(p, a, top, color, placing, s); course(p, a, top, s); if (m.charging) charger(p, a, top, s); }
        float[] r = panel(width, height, rail, s);
        p.fillRound(r[0], r[1], r[2], r[3], 20 * s, 0xFF12161C);
        float x = r[0] + 28 * s, y = r[1];
        if (placing) {
            p.text(a.spot().leaving ? fr ? "Vérifie les deux bouts du cadre" : "Check both ends of the frame" : a.following() ? fr ? "Avance, le cadre te suit" : "Drive on, the frame comes along" : a.caught() ? fr ? "Place vue : arrête-toi" : "Space seen: stop here" : a.searching() ? fr ? "Je cherche comment entrer…" : "Looking for a way in…" : good ? a.ahead() ? fr ? "Ça passe, avance d’abord" : "It fits, forward first" : fr ? "Passe en marche arrière" : "Select reverse" : a.problem() == ParkAssist.Problem.NO_ROOM ? fr ? "Trop étroit d’ici" : "Too narrow from here" : fr ? "Touche ta place, ou glisse le cadre" : "Tap or drag the frame to the space", x, y + 46 * s, 34 * s, true, Painter.LEFT, MosaicChrome.TEXT);
            p.circle(x + 9 * s, y + 104 * s, 9 * s, color);
            String cable = (fr ? "Câble : " : "Cable: ") + metres(a.cable(), fr) + (fr ? " · touche la borne pour la placer" : " · tap the charger to place it");
            p.text(m.charging && good ? cable : (a.following() ? fr ? "Arrête-toi quand il est sur la place" : "Stop when it lies on the space" : verdict(a, fr) + (a.searching() ? "" : good && a.setting() ? (fr ? " · il faut " + metres(a.roomNeeded(), true) + " libres à " + (a.spot().right ? "gauche" : "droite") : " · needs " + metres(a.roomNeeded(), false) + " free on the " + (a.spot().right ? "left" : "right")) : m.onLines ? fr ? " · calé sur les lignes" : " · on the lines" : good && !a.spot().leaving ? fr ? " · glisse-le si besoin" : " · drag it if needed" : "")), x + 32 * s, y + 104 * s, 26 * s, false, Painter.LEFT, MosaicChrome.TEXT);
            key(p, button(0, width, height, rail, s), a.spot().leaving ? fr ? "Sortir" : "Get out" : m.charging ? fr ? "Borne" : "Charger" : a.spot().parallel ? fr ? "Créneau" : "Kerb" : fr ? "Bataille" : "Bay", false, true, s);
            key(p, button(1, width, height, rail, s), a.spot().right ? fr ? "À droite" : "Right" : fr ? "À gauche" : "Left", false, true, s);
            key(p, button(2, width, height, rail, s), fr ? "C’est parti" : "Start", true, good, s);
            return;
        }
        if (a.phase() == Phase.LOST || a.phase() == Phase.DONE || a.phase() == Phase.FREE) {
            boolean done = a.phase() != Phase.LOST, free = a.phase() == Phase.FREE;
            p.text(free ? fr ? "Tu peux y aller" : "You are out" : done ? fr ? "C’est garé" : "Parked" : fr ? "Aide arrêtée" : "Help stopped", x, y + 56 * s, 46 * s, true, Painter.LEFT, done ? MosaicChrome.GREEN : MosaicChrome.AMBER);
            p.text(free ? fr ? "Angle mort, puis redresse dans ta voie." : "Check your blind spot, then straighten up." : done ? m.charging ? fr ? "La trappe est à l’arrière gauche. Câble : " + metres(a.cable(), true) : "The flap is at the rear left. Cable: " + metres(a.cable(), false) : fr ? "Vérifie les distances, puis mets-toi en P." : "Check the distances, then select P."
                    : a.problem() != ParkAssist.Problem.NONE ? fr ? "Je ne vois plus de passage. Déplace-toi un peu et recommence." : "No way in from here. Move a little and start again."
                    : fr ? "Trop vite, ou position perdue. Continue à la caméra." : "Too fast, or position lost. Go on with the camera.", x, y + 118 * s, 26 * s, false, Painter.LEFT, MosaicChrome.TEXT);
            key(p, button(2, width, height, rail, s), fr ? "Recommencer" : "Start again", false, true, s);
            return;
        }
        guide(p, m.french, instruction(a, m.rearCm, fr), a.distance(), a.progress(), a.wheel(), a.wantedWheel(), a.wheelReady(), r, s);
    }

    /** One instruction, the distance left and the steering wheel. */
    private static void guide(Painter p, boolean fr, String[] say, double distance, double progress, double now, double want, boolean ready, float[] r, float s) {
        float x = r[0] + 28 * s, y = r[1];
        float ring = 92 * s, cx = r[0] + r[2] - ring - 34 * s, cy = y + r[3] / 2;
        boolean stop = say[2] != null;
        if (stop) p.fillRound(r[0], r[1], 12 * s, r[3], 6 * s, MosaicChrome.RED);
        float size = 50 * s, room = cx - ring - 30 * s - x, wide = p.measure(say[0], size, true);
        if (wide > room) size *= room / wide;
        p.text(say[0], x, y + 58 * s, size, true, Painter.LEFT, stop ? MosaicChrome.RED : MosaicChrome.TEXT);
        p.text(say[1], x, y + 122 * s, 27 * s, false, Painter.LEFT, ready || distance == 0 ? 0xFFC2CCD6 : MosaicChrome.AMBER);
        if (distance != 0) {
            p.text(metres(distance, fr), x, y + r[3] - 88 * s, 54 * s, true, Painter.LEFT, MosaicChrome.GREEN);
            p.fillRound(x, y + r[3] - 38 * s, room, 14 * s, 7 * s, MosaicChrome.KEY);
            if (progress > 0.02) p.fillRound(x, y + r[3] - 38 * s, room * (float) progress, 14 * s, 7 * s, MosaicChrome.GREEN);
        } else p.text(fr ? "À l’arrêt, frein appuyé" : "Standing still, brake pressed", x, y + r[3] - 52 * s, 27 * s, true, Painter.LEFT, MosaicChrome.accent());
        wheel(p, now, want, ready, cx, cy, ring, s);
    }

    private void way(Painter p, MosaicState m, int[] top, int width, int height, float rail, float s) {
        Maneuver w = m.way;
        Maneuver.Phase phase = w.phase();
        boolean fr = m.french, follow = phase == Maneuver.Phase.FOLLOW;
        if (phase == Maneuver.Phase.LEARNING || follow) {
            double[] way = w.way();
            float[] on = screen(top, way);
            for (int i = 2; i < on.length; i += 2) if (within(top, on, i - 2) && within(top, on, i)) p.polyline(new float[]{on[i - 2], on[i - 1], on[i], on[i + 1]}, false, 6 * s, MosaicChrome.accent());
            float[] goal = follow ? clip(top, screen(top, w.goal())) : null;
            if (goal != null) { p.fillPolygon(goal, 0x3053D68A); p.polyline(goal, true, 4 * s, MosaicChrome.GREEN); }
        }
        float[] r = panel(width, height, rail, s);
        p.fillRound(r[0], r[1], r[2], r[3], 20 * s, 0xFF12161C);
        if (follow) {
            double left = w.distance(), want = w.wantedWheel();
            String gear = left < 0 ? fr ? "Passe en marche arrière" : "Select reverse" : fr ? "Passe en D" : "Select D";
            String turn = w.wheelReady() ? fr ? "Garde le volant comme ça" : "Keep the wheel like this" : want > w.wheel() ? fr ? "Tourne à droite jusqu’au repère" : "Turn right to the mark" : fr ? "Tourne à gauche jusqu’au repère" : "Turn left to the mark";
            String[] say = w.brake() ? new String[]{"Stop", fr ? "Fin de cette partie" : "End of this part", ""} : w.switching() ? new String[]{gear, turn, null}
                    : new String[]{left < 0 ? fr ? "Recule doucement" : "Reverse slowly" : fr ? "Avance doucement" : "Forward slowly", turn, null};
            guide(p, fr, say, left, w.progress(), w.wheel(), want, w.wheelReady(), r, s);
            return;
        }
        String place = (fr ? "Place " : "Place ") + (m.waySlot + 1), title, text, go;
        int color = MosaicChrome.TEXT;
        switch (phase) {
            case SAVED: title = place + (fr ? " : manœuvre de " : ": manoeuvre of ") + metres(w.learnedMetres(), fr); text = fr ? "Arrête-toi à peu près au même départ." : "Stop at about the same starting place."; go = fr ? "Rejouer" : "Do it again"; break;
            case LEARNING: title = fr ? "Fais ta manœuvre, je regarde" : "Do your manoeuvre, I am watching"; text = metres(w.learnedMetres(), fr) + (fr ? " appris. Touche quand tu es garé." : " learned. Tap once parked."); go = fr ? "C’est fini" : "Finished"; color = MosaicChrome.accent(); break;
            case LOOKING: title = fr ? "Je reconnais le sol…" : "Looking at the ground…"; text = fr ? "Ne bouge pas." : "Do not move."; go = null; break;
            case FAR: title = fr ? "Je ne reconnais pas l’endroit" : "I do not know this place"; text = fr ? "Approche-toi du départ, à moins de 1,50 m." : "Get within 1.5 m of the start."; go = fr ? "Réessayer" : "Try again"; color = MosaicChrome.AMBER; break;
            case DONE: title = fr ? "C’est garé" : "Parked"; text = fr ? "Vérifie les distances, puis mets-toi en P." : "Check the distances, then select P."; go = "OK"; color = MosaicChrome.GREEN; break;
            case LOST: title = fr ? "Aide arrêtée" : "Help stopped"; text = fr ? "Trop loin du chemin appris, ou trop vite." : "Too far from the learned way, or too fast."; go = "OK"; color = MosaicChrome.AMBER; break;
            default: title = place + (fr ? " : rien d’appris" : ": nothing learned"); text = fr ? "Arrête-toi là d’où tu pars toujours, puis apprends-moi." : "Stop where you always start, then show me."; go = fr ? "Apprendre" : "Learn";
        }
        p.text(title, r[0] + 28 * s, r[1] + 48 * s, 34 * s, true, Painter.LEFT, color);
        p.text(text, r[0] + 28 * s, r[1] + 106 * s, 26 * s, false, Painter.LEFT, MosaicChrome.TEXT);
        if (phase == Maneuver.Phase.EMPTY || phase == Maneuver.Phase.SAVED || phase == Maneuver.Phase.FAR) {
            key(p, button(0, width, height, rail, s), fr ? "Mémoire" : "Memory", false, true, s);
            key(p, button(1, width, height, rail, s), place, false, true, s);
        }
        if (phase == Maneuver.Phase.SAVED) key(p, again(width, height, rail, s), fr ? "Refaire" : "Redo", false, true, s);
        if (go != null) key(p, button(2, width, height, rail, s), go, true, true, s);
    }
    private static boolean within(int[] c, float[] xy, int i) { return xy[i] > c[0] + 4 && xy[i] < c[0] + c[2] - 4 && xy[i + 1] > c[1] + 4 && xy[i + 1] < c[1] + c[3] - 4; }

    /** The way there, when it takes more than reversing, and how far out the nose will swing. */
    private static void course(Painter p, ParkAssist a, int[] c, float s) {
        if (a.setting()) {
            float[] on = screen(c, a.way());
            for (int i = 2; i < on.length; i += 2) if (within(c, on, i - 2) && within(c, on, i)) p.polyline(new float[]{on[i - 2], on[i - 1], on[i], on[i + 1]}, false, 5 * s, MosaicChrome.accent());
        }
        float[] e = edge(a, c);
        if (e == null) return;
        float dx = e[2] - e[0], dy = e[3] - e[1], l = (float) Math.hypot(dx, dy), best = 1e9f, hx = 0, hy = 0;
        boolean seen = false;
        for (float t = 0; t + 16 * s < l; t += 30 * s) {
            float[] dash = {e[0] + dx * t / l, e[1] + dy * t / l, e[0] + dx * (t + 16 * s) / l, e[1] + dy * (t + 16 * s) / l};
            if (!within(c, dash, 0) || !within(c, dash, 2)) continue;
            p.polyline(dash, false, 4 * s, 0xD0FFFFFF);
            float d = Math.abs(dash[1] - c[1] - c[3] * 0.45f) + Math.abs(dash[0] - c[0] - c[2] * 0.5f);
            if (d < best) { best = d; hx = dash[0]; hy = dash[1]; seen = true; }
        }
        if (!seen) return;
        p.circle(hx, hy, 17 * s, 0xFFFFFFFF);
        float nx = -dy / l, ny = dx / l;
        for (int i = -1; i <= 1; i += 2) p.polyline(new float[]{hx + i * nx * 4 * s - ny * 6 * s, hy + i * ny * 4 * s + nx * 6 * s, hx + i * nx * 10 * s, hy + i * ny * 10 * s, hx + i * nx * 4 * s + ny * 6 * s, hy + i * ny * 4 * s - nx * 6 * s}, false, 3 * s, INK);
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
        p.fillRound(r[0], r[1], r[2], r[3], 22 * s, main && on ? MosaicChrome.accent() : MosaicChrome.KEY);
        p.text(text, r[0] + r[2] / 2, r[1] + r[3] / 2, 27 * s, true, Painter.CENTER, !on ? 0xFF6B7885 : main ? INK : MosaicChrome.TEXT);
    }

    /** Steering wheel as held now, and the mark it has to reach. */
    private static void wheel(Painter p, double now, double want, boolean ready, float cx, float cy, float r, float s) {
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
            case TOO_CLOSE: return fr ? "Trop collé à la rangée pour tourner" : "Too close to the row to turn";
            case NO_ROOM: return fr ? "Avance un peu, ou écarte la ligne pointillée" : "Move a little, or shift the dashed line";
            case SEARCHING: return fr ? "Un instant" : "One moment";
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
            case THINK: return new String[]{fr ? "Je recalcule…" : "Working it out…", fr ? "Reste à l’arrêt" : "Stay where you are", null};
            case SET_STEER: return new String[]{wanted == 0 ? fr ? "Remets le volant droit" : "Straighten the wheel" : (fr ? "Braque à fond " : "Full lock ") + side, a.ahead() ? fr ? "Puis avance, en D" : "Then forward, in D" : fr ? "Puis recule, en R" : "Then back, in R", null};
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
