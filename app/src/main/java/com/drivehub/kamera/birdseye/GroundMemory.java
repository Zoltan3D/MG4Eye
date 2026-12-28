package com.drivehub.kamera.birdseye;

import android.opengl.GLES20;
import com.drivehub.kamera.rivela.CarFrame;

/**
 * Remembers the ground the cameras saw a moment ago, to show it where the car now stands. The map is fixed to the
 * ground and wraps around, so nothing is copied or blurred while driving. It is a memory: what gets under the car
 * later is not in it. GL thread only.
 */
final class GroundMemory {
    static final int SIZE = 1024;
    static final double SPAN_MM = 12000;
    private static final double FASTEST_KMH = 12;
    private final int[] texture = new int[1], buffer = new int[1];
    private double x, y, heading;
    private boolean blank = true;
    private double since, wait;

    GroundMemory() {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5);
        GLES20.glGenTextures(1, texture, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, SIZE, SIZE, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT);
        GLES20.glGenFramebuffers(1, buffer, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, buffer[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texture[0], 0);
        boolean ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (!ok) throw new IllegalStateException("Ground memory unavailable");
    }

    /** @return false when driving too fast to remember anything useful */
    boolean move(double kmh, double curvaturePerMm, double seconds) {
        if (Math.abs(kmh) > FASTEST_KMH) { blank = true; return false; }
        since += Math.abs(kmh / 3.6 * 1000 * seconds); wait += seconds;
        double run = kmh / 3.6 * 1000 * seconds, turn = (Double.isFinite(curvaturePerMm) ? curvaturePerMm : 0) * run;
        // Around the rear axle, forwards is -y of the car frame; heading grows to the right.
        double a = heading + turn / 2;
        x += run * Math.sin(a); y -= run * Math.cos(a); heading += turn;
        // Keeps the numbers small without moving the map.
        x -= Math.floor(x / SPAN_MM) * SPAN_MM; y -= Math.floor(y / SPAN_MM) * SPAN_MM;
        return true;
    }

    /** A standing car learns nothing new: spares the graphics unit. */
    boolean due() {
        if (!blank && since < 30 && wait < 0.5) return false;
        since = wait = 0;
        return true;
    }

    interface Drawing { void draw(float[] matrix); }

    /** Paints the ground close around the car into the map. */
    void remember(CarFrame car, Drawing ground) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, buffer[0]);
        GLES20.glViewport(0, 0, SIZE, SIZE);
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        if (blank) { GLES20.glClearColor(0, 0, 0, 0); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); blank = false; }
        float[] m = new float[16];
        double[] at = place(car);
        double reach = 4600;
        // Where the car stands across the edge of the map, the rest comes in on the other side.
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            double mx = at[2] + i * SPAN_MM, my = at[3] + j * SPAN_MM;
            if (mx + reach < 0 || mx - reach > SPAN_MM || my + reach < 0 || my - reach > SPAN_MM) continue;
            double k = 2 / SPAN_MM, c = Math.cos(heading), s = Math.sin(heading);
            m[0] = (float) (k * c); m[4] = (float) (-k * s); m[12] = (float) (k * (at[0] + i * SPAN_MM) - 1);
            m[1] = (float) (k * s); m[5] = (float) (k * c); m[13] = (float) (k * (at[1] + j * SPAN_MM) - 1);
            m[10] = 0; m[15] = 1;
            ground.draw(m);
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }
    /** Offset that takes car coordinates (turned by the heading) to the map, then the car's own middle on the map. */
    private double[] place(CarFrame car) {
        double axle = com.drivehub.kamera.steering.VehicleGeometry.MG4.rearAxleY(car.centerY), c = Math.cos(heading), s = Math.sin(heading);
        double ox = x - (car.centerX * c - axle * s), oy = y - (car.centerX * s + axle * c);
        return new double[]{ox, oy, ox + car.centerX * c - car.centerY * s, oy + car.centerX * s + car.centerY * c};
    }
    /** Affine from car millimetres to texture coordinates: a, b, tx, c, d, ty. */
    float[] lookup(CarFrame car) {
        double[] at = place(car);
        double k = 1 / SPAN_MM, c = Math.cos(heading), s = Math.sin(heading);
        return new float[]{(float) (k * c), (float) (-k * s), (float) (k * at[0]), (float) (k * s), (float) (k * c), (float) (k * at[1])};
    }
    void bind() { GLES20.glActiveTexture(GLES20.GL_TEXTURE5); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]); }
    void forget() { blank = true; }
}
