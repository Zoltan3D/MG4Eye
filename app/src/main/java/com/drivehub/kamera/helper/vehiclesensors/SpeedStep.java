package com.drivehub.kamera.helper.vehiclesensors;

/**
 * How the car turns its real speed into whole km/h: cut off or rounded. Between the two lies half a km/h, which is most of
 * a metre over one parking move. Learned from anything that measures finer, kept for good.
 */
public final class SpeedStep {
    private static final int ENOUGH = 120, MOST = 2000;
    private double sum;
    private int seen, told;

    /** @param kept from {@link #format}, or anything */
    public SpeedStep(String kept) {
        String[] p = String.valueOf(kept).split(":");
        if (p.length == 2 && p[0].matches("-?[0-9]{1,3}") && p[1].matches("[0-9]{1,5}")) { seen = Math.min(MOST, Integer.parseInt(p[1])); sum = Integer.parseInt(p[0]) / 100.0 * seen; told = seen; }
    }
    /** @param usual whole km/h @param measured the same moment, better */
    public void feed(double usual, double measured) {
        double diff = Math.abs(measured) - usual;
        if (!(usual >= 1 && usual <= 8 && Math.abs(diff) < 1.3)) return;
        if (seen >= MOST) { sum /= 2; seen /= 2; told = Math.min(told, seen); }
        sum += diff; seen++;
    }
    public boolean known() { return seen >= ENOUGH; }
    /** What is missing on average, km/h; 0 until it is known. */
    public double missing() { return known() ? Math.max(-0.1, Math.min(0.6, sum / seen)) : 0; }
    /** Worth writing down again? */
    public boolean news() { if (!known() || seen < told + 200 && told >= ENOUGH) return false; told = seen; return true; }
    public String format() { return Math.round(sum / Math.max(1, seen) * 100) + ":" + seen; }
    /** Best guess without any finer measurement at this moment. */
    public double best(double usual) { return usual >= 1 ? usual + missing() : usual; }
}
