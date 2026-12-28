package com.drivehub.kamera.birdseye;

/** Viewpoint of the 3D view: finger drag turns, pinch zooms, double tap comes back. */
public final class MosaicOrbit {
    private static final float YAW = 32, PITCH = 40, DISTANCE = 8600;
    private float yaw = YAW, pitch = PITCH, distance = DISTANCE;
    public synchronized void rotate(float dx, float dy) {
        yaw = (yaw + dx * 0.3f) % 360;
        pitch = Math.max(14, Math.min(84, pitch + dy * 0.2f));
    }
    public synchronized void zoom(float factor) {
        if (Float.isFinite(factor) && factor > 0) distance = Math.max(5600, Math.min(15000, distance / factor));
    }
    public synchronized void reset() { yaw = YAW; pitch = PITCH; distance = DISTANCE; }
    public synchronized void set(float yaw, float pitch, float distance) {
        this.yaw = yaw % 360; this.pitch = Math.max(14, Math.min(84, pitch)); this.distance = Math.max(5600, Math.min(15000, distance));
    }
    synchronized float[] values() { return new float[]{yaw, pitch, distance}; }
}
