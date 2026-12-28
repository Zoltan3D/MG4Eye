package com.drivehub.kamera.guard;

import java.util.ArrayList;
import java.util.List;

/** What happened around the parked car, worst first. Kept as plain text next to the recordings. */
public final class AbsenceReport {
    public static final int PASSED = 1, CLOSE = 2, SHOCK = 3;
    public static final class Event {
        /** Wall clock, milliseconds. */
        public final long at;
        public final int seconds, side, nearCm, camera;
        public final boolean shock;
        /** File name of the picture, or empty. */
        public final String photo;
        public Event(long at, int seconds, int side, int nearCm, int camera, boolean shock, String photo) {
            this.at = at; this.seconds = seconds; this.side = side; this.nearCm = nearCm; this.camera = camera; this.shock = shock; this.photo = photo;
        }
        /**
         * In a row of parked cars somebody is always near. Distance alone says nothing: a knock counts most, then
         * somebody who stays or leans against the car, and plain passers-by last.
         */
        public int level() { return shock ? SHOCK : seconds >= 25 || nearCm <= 25 && seconds >= 6 ? CLOSE : PASSED; }
        int weight() { return level() * 100000 + (nearCm <= 25 ? 300 : 0) + Math.min(seconds, 600); }
    }
    /** Eight places around the car, clockwise from the front; -1 unknown. */
    private static final String[] FR = {"devant", "avant droit", "côté droit", "arrière droit", "derrière", "arrière gauche", "côté gauche", "avant gauche"},
            EN = {"in front", "front right", "right side", "rear right", "behind", "rear left", "left side", "front left"};
    public static String side(int side, boolean french) { return side < 0 ? french ? "côté inconnu" : "side unknown" : (french ? FR : EN)[side]; }

    public final long from;
    public long to;
    private final List<Event> events = new ArrayList<>();
    public AbsenceReport(long from) { this.from = from; this.to = from; }

    public void add(Event e) { events.add(e); to = Math.max(to, e.at); }
    public int size() { return events.size(); }
    public int count(int level) { int n = 0; for (Event e : events) if (e.level() == level) n++; return n; }
    /** Worth interrupting the driver on the way back. */
    public boolean notable() { return count(SHOCK) + count(CLOSE) > 0; }
    /** Worst first, then the latest. */
    public Event[] ranked() {
        Event[] out = new Event[events.size()];
        for (int i = 0; i < out.length; i++) {
            Event e = events.get(i);
            int k = i;
            while (k > 0 && (out[k - 1].weight() < e.weight() || out[k - 1].weight() == e.weight() && out[k - 1].at < e.at)) { out[k] = out[k - 1]; k--; }
            out[k] = e;
        }
        return out;
    }

    public String format() {
        StringBuilder s = new StringBuilder("mg4eye-absence 1;").append(from).append(';').append(to).append('\n');
        for (Event e : events) s.append(e.at).append(';').append(e.seconds).append(';').append(e.side).append(';').append(e.nearCm).append(';')
                .append(e.camera).append(';').append(e.shock ? 1 : 0).append(';').append(e.photo).append('\n');
        return s.toString();
    }
    /** @return null when the text is not a report; damaged lines are skipped */
    public static AbsenceReport parse(String text) {
        if (text == null || !text.startsWith("mg4eye-absence 1;")) return null;
        String[] lines = text.split("\n");
        try {
            String[] head = lines[0].split(";");
            AbsenceReport r = new AbsenceReport(Long.parseLong(head[1]));
            for (int i = 1; i < lines.length; i++) {
                String[] p = lines[i].split(";");
                if (p.length < 6) continue;
                try {
                    r.add(new Event(Long.parseLong(p[0]), Integer.parseInt(p[1]), Math.max(-1, Math.min(7, Integer.parseInt(p[2]))), Integer.parseInt(p[3]),
                            Math.max(0, Math.min(3, Integer.parseInt(p[4]))), "1".equals(p[5]), p.length > 6 ? p[6] : ""));
                } catch (RuntimeException damaged) { }
            }
            r.to = Math.max(r.to, Long.parseLong(head[2]));
            return r;
        } catch (RuntimeException damaged) { return null; }
    }
}
