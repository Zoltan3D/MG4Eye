package com.drivehub.kamera.park;

/** When the floating P is on screen. */
public final class ParkButton {
    private boolean shown;
    /**
     * @param below km/h, 0 for standing still only
     * @param busy the camera screen is open, or the car reverses
     */
    public boolean update(boolean wanted, int below, float kmh, boolean busy) {
        if (!wanted || busy || Float.isNaN(kmh)) return shown = false;
        float limit = below == 0 ? 0.5f : below;
        // Goes a little later than it comes, or it would blink in slow traffic.
        return shown = kmh <= (shown ? limit + (below == 0 ? 2 : 5) : limit);
    }
}
