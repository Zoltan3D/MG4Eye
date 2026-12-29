package com.drivehub.kamera.birdseye;

/** How far the wheels of the car model have turned. In the model the front is -Y and Z points down. */
final class WheelRoll {
    private static final double RADIUS_M = 0.35;
    private WheelRoll() { }

    /** @param kmh positive forwards, negative backwards. The top of a wheel moves the way the car goes. */
    static double next(double angle, double kmh, double seconds) {
        return (angle - kmh / 3.6 * seconds / RADIUS_M) % (2 * Math.PI);
    }
}
