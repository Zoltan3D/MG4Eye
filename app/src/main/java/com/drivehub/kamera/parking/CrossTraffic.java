package com.drivehub.kamera.parking;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Something crossing behind the car while it backs out, as the car's own rear radars report it. Read only. A value that
 * never was quiet before is not a warning but something else, and is left out.
 */
final class CrossTraffic {
    public static final int LEFT = 1, RIGHT = 2;
    static final String[] NAMES = {"arcsoft.avm.mLeftRearCarWarning", "arcsoft.avm.mRightRearCarWarning"};
    private static final long HOLD_MS = 900;

    private final Function<String, String> properties;
    private final Consumer<String> journal;
    private final boolean[] quiet = new boolean[2];
    private final long[] until = new long[2];
    private String told = "";
    private int lines;
    private volatile int sides;
    CrossTraffic(Function<String, String> properties, Consumer<String> journal) { this.properties = properties; this.journal = journal; }

    /** {@link #LEFT}, {@link #RIGHT}, both or 0. */
    int sides() { return sides; }

    int look(long now, boolean reversing) {
        if (!reversing) { until[0] = until[1] = 0; return sides = 0; }
        int seen = 0;
        String all = "";
        for (int i = 0; i < 2; i++) {
            String raw = properties.apply(NAMES[i]);
            all += (i == 0 ? "gauche " : ", droite ") + raw;
            int v = raw != null && raw.trim().matches("-?[0-9]{1,4}") ? Integer.parseInt(raw.trim()) : -1;
            if (v == 0) quiet[i] = true;
            // The pulse of the car is short: it stays on screen a moment longer.
            if (v > 0 && v < 8 && quiet[i]) until[i] = now + HOLD_MS;
            if (now < until[i]) seen |= 1 << i;
        }
        if (!all.equals(told) && lines < 60) { told = all; lines++; journal.accept(all); }
        return sides = seen;
    }
}
