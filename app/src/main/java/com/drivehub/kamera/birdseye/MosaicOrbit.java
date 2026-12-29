package com.drivehub.kamera.birdseye;

/** Viewpoint of the 3D view: finger drag turns, pinch zooms, double tap comes back. */
public final class MosaicOrbit {
    private static final float YAW = 0, PITCH = 33, DISTANCE = 8900;
    private boolean mirrored, upsideDown;
    private float yaw = YAW, pitch = PITCH, distance = DISTANCE;
    /** For drivers who expect to steer the camera instead of turning the car. */
    public synchronized void invert(boolean sideways, boolean upDown) { mirrored = sideways; upsideDown = upDown; }
    /** The near side of the car follows the finger. */
    public synchronized void rotate(float dx, float dy) {
        yaw = (yaw + (mirrored ? dx : -dx) * 0.3f) % 360;
        pitch = Math.max(14, Math.min(84, pitch + (upsideDown ? -dy : dy) * 0.2f));
    }
    public synchronized void zoom(float factor) {
        if (Float.isFinite(factor) && factor > 0) distance = Math.max(4300, Math.min(15000, distance / factor));
    }
    /** Look over the car towards one of the eight places around it, clockwise from the front. */
    public synchronized void look(int side) { yaw = side < 0 ? YAW : -45 * side; pitch = 34; distance = DISTANCE; }
    public synchronized void reset() { yaw = YAW; pitch = PITCH; distance = DISTANCE; }
    public synchronized void set(float yaw, float pitch, float distance) {
        this.yaw = yaw % 360; this.pitch = Math.max(14, Math.min(84, pitch)); this.distance = Math.max(4300, Math.min(15000, distance));
    }
    /** Slow turn while a film is made. */
    synchronized void turn(float degrees) { yaw = (yaw + degrees) % 360; }
    /** 0 from the usual distance, 1 as close as it gets: the car then fades away. */
    synchronized float close() { return Math.max(0, Math.min(1, (6400 - distance) / 1700)); }
    synchronized float[] values() { return new float[]{yaw, pitch, distance}; }
}
