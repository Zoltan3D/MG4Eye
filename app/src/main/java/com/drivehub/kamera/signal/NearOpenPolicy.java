package com.drivehub.kamera.signal;

/** Opens the cameras once when something comes close ahead while rolling slowly; again only after it was clear. */
public final class NearOpenPolicy {
    private boolean armed;
    /** @param cm nearest obstacle ahead, below 1 for none; @param limitCm 0: switched off */
    public boolean onSample(int limitCm, int cm, float kmh, boolean drive, boolean visible) {
        if (limitCm <= 0 || !drive) { armed = false; return false; }
        if (cm < 1 || cm > limitCm + 40) { armed = true; return false; }
        if (visible) { armed = false; return false; }
        // Standing in a queue is no manoeuvre.
        if (!armed || cm > limitCm || !(kmh > 0.5f && kmh <= 10)) return false;
        armed = false;
        return true;
    }
}
