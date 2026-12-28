package com.drivehub.kamera.guard;

import java.nio.ByteBuffer;

/**
 * Notices mud, water or a sticker on a lens: a part of the picture that stays soft while the car drives past things
 * and the other parts are sharp. Judged over minutes, never from one picture.
 */
public final class LensCheck {
    private static final int COLS = 8, ROWS = 6, NEEDED = 120;
    private final float[][] sharp = new float[4][COLS * ROWS];
    private final int[] n = new int[4];

    /** Only while driving slowly to normally: a parked car always sees the same wall. */
    public void sample(int camera, ByteBuffer uyvy) {
        float[] s = sharp[camera];
        for (int r = 0; r < ROWS; r++) for (int c = 0; c < COLS; c++) {
            int most = 0;
            for (int i = 0; i < 6; i++) for (int j = 0; j < 8; j++) {
                int x = c * 90 + 5 + j * 10, y = r * 80 + 6 + i * 12, at = (y * 720 + x) * 2 + 1, v = uyvy.get(at) & 255;
                most = Math.max(most, Math.max(Math.abs(v - (uyvy.get(at + 6) & 255)), Math.abs(v - (uyvy.get(at + 4320) & 255))));
            }
            // Remembers the sharpest detail and forgets it slowly.
            s[r * COLS + c] = Math.max(most, s[r * COLS + c] * 0.985f);
        }
        n[camera]++;
    }
    /** Share of the picture that is covered, 0..1; -1 while too little was seen. */
    public double covered(int camera) {
        if (n[camera] < NEEDED) return -1;
        float[] s = sharp[camera];
        int soft = 0, used = 0;
        for (int r = 1; r < ROWS - 1; r++) for (int c = 1; c < COLS - 1; c++) {
            // The other cameras show what this place normally looks like; corners and body edges differ.
            float usual = 0;
            for (int k = 0; k < 4; k++) if (k != camera && n[k] >= NEEDED) usual = Math.max(usual, sharp[k][r * COLS + c]);
            if (usual < 24) continue;
            used++;
            if (s[r * COLS + c] < Math.min(12, usual * 0.3)) soft++;
        }
        return used < 8 ? -1 : soft / (double) used;
    }
    /** Dirtiest camera, or -1. */
    public int dirty() {
        int worst = -1; double most = 0.25;
        for (int k = 0; k < 4; k++) { double c = covered(k); if (c > most) { most = c; worst = k; } }
        return worst;
    }
}
