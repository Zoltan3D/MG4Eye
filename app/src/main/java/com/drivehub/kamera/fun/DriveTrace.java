package com.drivehub.kamera.fun;

import com.drivehub.kamera.log.DriveLog;

/** Speed, gear and steering that belong to a recording: a small text beside it, so that wheels turn again in a replay. */
public final class DriveTrace {
    /** Time, km/h, steering wheel degrees, gear; three numbers each after the time. */
    private final long[] at;
    private final float[] value;
    private DriveTrace(long[] at, float[] value) { this.at = at; this.value = value; }

    public static String format(DriveLog.Sample[] all) {
        StringBuilder s = new StringBuilder();
        for (DriveLog.Sample q : all) s.append(q.at).append(' ').append(whole(q.kmh * 10)).append(' ').append(whole(q.wheelDegrees)).append(' ').append(q.gear).append('\n');
        return s.toString();
    }
    private static int whole(float v) { return v == v ? Math.round(v) : 0; }

    public static DriveTrace parse(String text) {
        String[] lines = text.split("\n");
        long[] at = new long[lines.length];
        float[] value = new float[3 * lines.length];
        int n = 0;
        for (String line : lines) {
            String[] v = line.trim().split(" ");
            if (v.length != 4) continue;
            try {
                long time = Long.parseLong(v[0]);
                float kmh = Integer.parseInt(v[1]) / 10f, wheel = Integer.parseInt(v[2]);
                int gear = Integer.parseInt(v[3]);
                at[n] = time; value[3 * n] = kmh; value[3 * n + 1] = wheel; value[3 * n + 2] = gear; n++;
            } catch (NumberFormatException damaged) { /* the next line may be fine */ }
        }
        return new DriveTrace(java.util.Arrays.copyOf(at, n), java.util.Arrays.copyOf(value, 3 * n));
    }
    public int size() { return at.length; }
    /** {signed km/h, wheel degrees, gear}, or null when nothing is known about this moment. */
    public float[] at(long wall) {
        int low = 0, high = at.length - 1;
        if (high < 0 || wall < at[0] - 1500 || wall > at[high] + 1500) return null;
        while (low < high) { int m = (low + high + 1) / 2; if (at[m] <= wall) low = m; else high = m - 1; }
        int k = Math.min(at.length - 1, low + 1);
        if (Math.abs(at[low] - wall) > 3000) return null;
        float t = at[k] > at[low] ? Math.max(0, Math.min(1, (wall - at[low]) / (float) (at[k] - at[low]))) : 0;
        float kmh = value[3 * low] + (value[3 * k] - value[3 * low]) * t, wheel = value[3 * low + 1] + (value[3 * k + 1] - value[3 * low + 1]) * t, gear = value[3 * low + 2];
        return new float[]{gear == 2 ? -kmh : kmh, wheel, gear};
    }
}
