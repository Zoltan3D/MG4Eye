package com.drivehub.kamera.guard;

import com.drivehub.kamera.rivela.Bowl;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Watches the ground around the parked car. The cameras sit on the car, so somebody standing there hides the ground
 * from the feet outwards: the nearest hidden point is where they stand. What stays put (a car that parks next door) is
 * slowly accepted as the new normal. A few hundred bytes per picture; one thread, about four times a second.
 */
public final class ApproachWatch {
    public interface Listener {
        /** The best moment so far of the present event: keep a picture of this camera under this name. */
        void photo(int camera, String name);
        void finished(AbsenceReport.Event event);
    }
    private static final double STEP = 100, REACH = 1300;
    private static final int CALM_MS = 2500, LONGEST_MS = 90_000, SETTLE = 12, STAYS = 130;
    private final Listener listener;
    private final int[][] pixel = new int[4][];
    private final byte[][] zone = new byte[4][], near = new byte[4][];
    private final float[][] usual = new float[4][], noise = new float[4][];
    private final boolean[][] hidden = new boolean[4][];
    private final short[][] since = new short[4][];
    private final int[] seen = new int[4];
    /** Hidden points per place and per 10 cm of distance. */
    private final int[][] count = new int[8][(int) (REACH / STEP) + 1];
    private final int[] total = new int[8];

    private boolean active, shock;
    private long startMs, lastMs, startWall;
    private int streak, side, nearCm, camera, photos;
    private double best;
    private String photo = "";
    private long number;

    public ApproachWatch(FisheyeCamera[] cameras, CarFrame car, Listener listener) {
        this.listener = listener;
        int cols = (int) ((car.width / 2 + REACH) * 2 / STEP), rows = (int) ((car.length / 2 + REACH) * 2 / STEP);
        int[][] px = new int[4][cols * rows];
        byte[][] zo = new byte[4][cols * rows], ne = new byte[4][cols * rows];
        int[] n = new int[4];
        double[] p = new double[3];
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            double x = car.centerX - car.width / 2 - REACH + (c + 0.5) * STEP, y = car.centerY - car.length / 2 - REACH + (r + 0.5) * STEP;
            double ox = Math.max(0, Math.abs(x - car.centerX) - car.width / 2), oy = Math.max(0, Math.abs(y - car.centerY) - car.length / 2), d = Math.hypot(ox, oy);
            // The body edge itself trembles with every exposure change.
            if (d < 90 || d > REACH) continue;
            double[] own = Bowl.preference(car, x, y, car.front(), car.rear(), car.width / 2);
            int k = 0;
            for (int i = 1; i < 4; i++) if (own[i] > own[k]) k = i;
            cameras[k].projectWorld(x, y, 0, p);
            if (cameras[k].validity(p, 84) < 1) continue;
            int u = (int) Math.max(1, Math.min(718, Math.round(p[0]))), v = (int) Math.max(0, Math.min(479, Math.round(p[1])));
            px[k][n[k]] = (v * 720 + u) * 2 + 1;
            zo[k][n[k]] = (byte) place(ox > 0 ? x - car.centerX : 0, oy > 0 ? y - car.centerY : 0, y - car.centerY, car.length);
            ne[k][n[k]++] = (byte) Math.min(count[0].length - 1, (int) (d / STEP));
        }
        for (int k = 0; k < 4; k++) {
            pixel[k] = Arrays.copyOf(px[k], n[k]); zone[k] = Arrays.copyOf(zo[k], n[k]); near[k] = Arrays.copyOf(ne[k], n[k]);
            usual[k] = new float[n[k]]; noise[k] = new float[n[k]]; hidden[k] = new boolean[n[k]]; since[k] = new short[n[k]];
            for (int i = 0; i < n[k]; i++) total[zone[k][i]]++;
        }
    }
    private static int place(double sx, double sy, double y, double length) {
        if (sx == 0) return sy < 0 ? 0 : 4;
        // Beside the car: front third, middle, rear third.
        int part = y < -length / 6 ? -1 : y > length / 6 ? 1 : 0;
        return sx > 0 ? 2 + part : 6 - part;
    }

    /** One picture of one camera: 720x480 UYVY. */
    public void sample(int camera, ByteBuffer uyvy) {
        int[] px = pixel[camera];
        float[] use = usual[camera], wob = noise[camera];
        int n = px.length;
        if (n == 0) return;
        float[] now = new float[n];
        for (int i = 0; i < n; i++) now[i] = ((uyvy.get(px[i]) & 255) + (uyvy.get(px[i] + 2) & 255)) / 2f;
        if (seen[camera]++ == 0) { System.arraycopy(now, 0, use, 0, n); Arrays.fill(wob, 5); return; }
        // A cloud or the car's exposure changes everything at once: only what differs from the rest counts.
        float shift = middle(now, use);
        boolean learning = seen[camera] < SETTLE;
        for (int i = 0; i < n; i++) {
            float d = now[i] - use[i] - shift, size = Math.abs(d);
            boolean covered = !learning && size > Math.max(13, 4 * wob[i]);
            hidden[camera][i] = covered;
            // Hidden ground keeps its old value, so that it matches at once when the visitor leaves; after half a minute the
            // new thing belongs there.
            if (!covered) { use[i] += (d + shift) * (learning ? 0.3f : 0.04f); since[camera][i] = 0; }
            else if (++since[camera][i] > STAYS) { use[i] = now[i]; since[camera][i] = 0; }
            else use[i] += shift * 0.04f; // the light still changes with everything else
            if (!covered) wob[i] += (size - wob[i]) * 0.05f;
        }
    }
    private static float middle(float[] a, float[] b) {
        int[] bins = new int[129];
        for (int i = 0; i < a.length; i++) bins[Math.max(0, Math.min(128, Math.round((a[i] - b[i]) / 4) + 64))]++;
        int sum = 0;
        for (int i = 0; i < bins.length; i++) { sum += bins[i]; if (sum * 2 >= a.length) return (i - 64) * 4; }
        return 0;
    }

    /** After all cameras of one round. {@code nowMs} runs evenly, {@code wallMs} is the clock on the wall. */
    public void step(long nowMs, long wallMs) {
        for (int[] c : count) Arrays.fill(c, 0);
        int[] by = new int[4];
        for (int k = 0; k < 4; k++) for (int i = 0; i < hidden[k].length; i++) if (hidden[k][i]) { count[zone[k][i]][near[k][i]]++; by[k]++; }
        int place = -1, amount = 0, closest = 999;
        for (int z = 0; z < 8; z++) {
            int sum = 0, reached = -1;
            for (int d = 0; d < count[z].length; d++) { sum += count[z][d]; if (reached < 0 && sum >= 4) reached = d; }
            if (sum < Math.max(6, total[z] * 0.05)) continue;
            closest = Math.min(closest, reached * 10);
            if (sum > amount) { amount = sum; place = z; }
        }
        boolean somebody = place >= 0;
        streak = somebody ? streak + 1 : 0;
        if (!active && streak >= 2) begin(nowMs, wallMs);
        if (!active) return;
        if (somebody) {
            lastMs = nowMs;
            nearCm = Math.min(nearCm, closest);
            double worth = amount * (1 + (130 - Math.min(130, closest)) / 60.0);
            if (worth > best * 1.25 && photos < 12) {
                int k = 0;
                for (int i = 1; i < 4; i++) if (by[i] > by[k]) k = i;
                best = worth; side = place; camera = k;
                picture();
            }
        }
        if (nowMs - lastMs > CALM_MS || nowMs - startMs > LONGEST_MS) finish();
    }

    /** The car itself moved: somebody knocked into it. */
    public void shock(long nowMs, long wallMs) {
        if (!active) { begin(nowMs, wallMs); side = -1; nearCm = 0; camera = 3; }
        shock = true;
        lastMs = nowMs;
        picture();
    }
    private void picture() { photos++; if (photo.isEmpty()) photo = "photo_" + startWall + "_" + number + ".jpg"; if (listener != null) listener.photo(camera, photo); }
    private void begin(long nowMs, long wallMs) {
        active = true; shock = false; startMs = lastMs = nowMs; startWall = wallMs; nearCm = 130; side = -1; best = 0; photo = ""; photos = 0; number++;
    }
    private void finish() {
        active = false; streak = 0;
        if (listener != null) listener.finished(new AbsenceReport.Event(startWall, (int) Math.max(1, (lastMs - startMs) / 1000), side, nearCm, camera, shock, photo));
    }
    public void close() { if (active) finish(); }
    public boolean active() { return active; }

    /** Finds knocks in the accelerometer, whatever way the unit is mounted. */
    public static final class Knock {
        private final double limit;
        private double x, y, z, wobble = 0.03;
        private long quietUntil;
        private int n;
        /** @param limit m/s² above the usual trembling */
        public Knock(double limit) { this.limit = limit; }
        public boolean feel(double ax, double ay, double az, long nowMs) {
            if (n++ == 0) { x = ax; y = ay; z = az; quietUntil = nowMs + 3000; return false; }
            double d = Math.sqrt((ax - x) * (ax - x) + (ay - y) * (ay - y) + (az - z) * (az - z));
            x += (ax - x) * 0.05; y += (ay - y) * 0.05; z += (az - z) * 0.05;
            if (nowMs < quietUntil || d < Math.max(limit, wobble * 6)) { wobble += (Math.min(d, 1) - wobble) * 0.01; return false; }
            quietUntil = nowMs + 1500;
            return true;
        }
    }
}
