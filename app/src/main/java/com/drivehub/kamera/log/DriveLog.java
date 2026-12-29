package com.drivehub.kamera.log;

/** The last minutes of driving data, and a report an insurer can read. One thread. */
public final class DriveLog {
    public static final class Sample {
        public final long at;
        /** NaN when unknown. */
        public final float kmh, wheelDegrees;
        /** 1 P, 2 R, 3 N, 4 D, 0 unknown. */
        public final int gear;
        public final boolean left, right;
        public final double latitude, longitude;
        public Sample(long at, float kmh, float wheelDegrees, int gear, boolean left, boolean right, double latitude, double longitude) {
            this.at = at; this.kmh = kmh; this.wheelDegrees = wheelDegrees; this.gear = gear; this.left = left; this.right = right; this.latitude = latitude; this.longitude = longitude;
        }
    }
    private static final int SIZE = 1800;
    private static final long EVERY_MS = 200;
    private final Sample[] ring = new Sample[SIZE];
    private int next, used;
    private long last;

    public void add(Sample s) {
        if (used > 0 && s.at - last < EVERY_MS && s.at >= last) return;
        last = s.at; ring[next] = s; next = (next + 1) % SIZE; used = Math.min(SIZE, used + 1);
    }
    public Sample[] since(long from) {
        int n = 0;
        for (int i = 0; i < used; i++) if (get(i).at >= from) n++;
        Sample[] out = new Sample[n];
        for (int i = used - n; i < used; i++) out[i - used + n] = get(i);
        return out;
    }
    private Sample get(int i) { return ring[(next - used + i + 2 * SIZE) % SIZE]; }

    private static final String[] GEARS = {"?", "P", "R", "N", "D"};
    /**
     * One self-contained page. It states what the car reported and what it does not know, and draws no conclusion.
     * @param times {date and time of the event, first sample} as text @param photos file names beside the page
     */
    public static String report(Sample[] s, long event, String when, long zoneMs, String[] photos, String[] videos, boolean fr) {
        StringBuilder h = new StringBuilder("<!DOCTYPE html><html lang=\"").append(fr ? "fr" : "en").append("\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\"><title>")
                .append(fr ? "Dossier d’accident" : "Accident file").append("</title><style>body{font:16px/1.5 system-ui,sans-serif;max-width:980px;margin:24px auto;padding:0 16px;color:#16202b}h1{margin:0}table{border-collapse:collapse;width:100%}td,th{border-bottom:1px solid #d5dce3;padding:4px 8px;text-align:left}.p{display:grid;grid-template-columns:1fr 1fr;gap:8px}.p img{width:100%;border-radius:8px}svg{width:100%;height:auto;background:#f3f6f9;border-radius:8px}.n{color:#5b6b7d}@media print{body{margin:0}}</style>");
        h.append("<h1>").append(fr ? "Dossier d’accident" : "Accident file").append("</h1><p><b>").append(text(when)).append("</b></p>");
        Sample now = null;
        for (Sample q : s) if (now == null || Math.abs(q.at - event) < Math.abs(now.at - event)) now = q;
        h.append("<h2>").append(fr ? "Au moment de l’enregistrement" : "At the moment of saving").append("</h2><table>");
        row(h, fr ? "Vitesse" : "Speed", now == null || !finite(now.kmh) ? "?" : Math.round(now.kmh) + " km/h");
        row(h, fr ? "Rapport" : "Gear", now == null ? "?" : GEARS[Math.max(0, Math.min(4, now.gear))]);
        row(h, fr ? "Clignotant" : "Indicator", now == null ? "?" : signal(now, fr));
        row(h, fr ? "Volant" : "Steering wheel", now == null || !finite(now.wheelDegrees) ? "?" : Math.abs(Math.round(now.wheelDegrees)) + "° " + (Math.abs(now.wheelDegrees) < 3 ? "" : now.wheelDegrees > 0 ? fr ? "à gauche" : "left" : fr ? "à droite" : "right"));
        boolean placed = now != null && finite((float) now.latitude) && (now.latitude != 0 || now.longitude != 0);
        row(h, fr ? "Lieu (GPS)" : "Place (GPS)", placed ? "<a href=\"https://www.openstreetmap.org/?mlat=" + now.latitude + "&amp;mlon=" + now.longitude + "#map=18/" + now.latitude + "/" + now.longitude + "\">" + now.latitude + ", " + now.longitude + "</a>" : fr ? "non disponible" : "not available");
        h.append("</table>");
        if (s.length > 1) chart(h, s, event, fr);
        if (photos.length > 0) { h.append("<h2>Photos</h2><div class=\"p\">"); for (String p : photos) h.append("<img src=\"").append(text(p)).append("\" alt=\"\">"); h.append("</div>"); }
        h.append("<h2>").append(fr ? "Vidéos" : "Videos").append("</h2><p>");
        if (videos.length == 0) h.append(fr ? "Dans le même dossier que cette page." : "In the same folder as this page.");
        for (String v : videos) h.append("<a href=\"").append(text(v)).append("\">").append(text(v)).append("</a><br>");
        h.append("</p><h2>").append(fr ? "Relevé, seconde par seconde" : "Data, second by second").append("</h2><table><tr><th>").append(fr ? "Heure</th><th>Vitesse</th><th>Rapport</th><th>Clignotant</th></tr>" : "Time</th><th>Speed</th><th>Gear</th><th>Indicator</th></tr>");
        long shown = -1;
        for (Sample q : s) {
            long second = (q.at + zoneMs) / 1000;
            if (second == shown) continue;
            shown = second;
            h.append(Math.abs(q.at - event) < 500 ? "<tr style=\"background:#ffe1e1\"><td>" : "<tr><td>").append(two(second / 3600 % 24)).append(':').append(two(second / 60 % 60)).append(':').append(two(second % 60)).append("</td><td>").append(finite(q.kmh) ? Math.round(q.kmh) + " km/h" : "?").append("</td><td>").append(GEARS[Math.max(0, Math.min(4, q.gear))]).append("</td><td>").append(signal(q, fr)).append("</td></tr>");
        }
        return h.append("</table><p class=\"n\">").append(fr ? "Données lues dans la voiture par MG4Eye, sans correction. Ce n’est pas un appareil de mesure homologué." : "Data read from the car by MG4Eye, uncorrected. This is not a certified measuring device.").append("</p></html>").toString();
    }
    private static void chart(StringBuilder h, Sample[] s, long event, boolean fr) {
        float top = 30;
        for (Sample q : s) if (finite(q.kmh)) top = Math.max(top, q.kmh * 1.15f);
        long a = s[0].at, b = Math.max(a + 1, s[s.length - 1].at);
        h.append("<h2>").append(fr ? "Vitesse" : "Speed").append("</h2><svg viewBox=\"0 0 960 240\"><polyline fill=\"none\" stroke=\"#1f6feb\" stroke-width=\"3\" points=\"");
        for (Sample q : s) if (finite(q.kmh)) h.append(Math.round(40 + 900.0 * (q.at - a) / (b - a))).append(',').append(Math.round(210 - 190 * q.kmh / top)).append(' ');
        long ex = Math.round(40 + 900.0 * (Math.max(a, Math.min(b, event)) - a) / (b - a));
        h.append("\"/><line x1=\"").append(ex).append("\" x2=\"").append(ex).append("\" y1=\"10\" y2=\"210\" stroke=\"#d1242f\" stroke-width=\"2\"/><text x=\"4\" y=\"24\" font-size=\"14\">").append(Math.round(top)).append("</text><text x=\"4\" y=\"214\" font-size=\"14\">0</text><text x=\"40\" y=\"232\" font-size=\"14\">-").append((b - a) / 1000).append(" s</text></svg>");
    }
    private static String two(long v) { return (v < 10 ? "0" : "") + v; }
    private static String signal(Sample q, boolean fr) { return q.left && q.right ? fr ? "warning" : "hazard" : q.left ? fr ? "gauche" : "left" : q.right ? fr ? "droite" : "right" : fr ? "aucun" : "none"; }
    private static void row(StringBuilder h, String name, String value) { h.append("<tr><th>").append(name).append("</th><td>").append(value).append("</td></tr>"); }
    private static boolean finite(float v) { return v == v && Math.abs(v) < 1e9f; }
    private static String text(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;"); }
}
