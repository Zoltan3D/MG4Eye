package com.drivehub.kamera.mosaic;

/**
 * Small turns of the four cameras, set by hand until the lines on the ground meet. The calibration of the car itself is
 * never changed. Camera order: left, right, front, rear. Unit: tenths of a degree.
 */
public final class Alignment {
    public static final int MOST = 80;
    /** Ground picture to the right, to the rear, and turned clockwise. */
    private final int[][] by;
    public static final Alignment NONE = new Alignment(new int[4][3]);
    private Alignment(int[][] by) { this.by = by; }

    public int get(int camera, int axis) { return by[camera][axis]; }
    public double radians(int camera, int axis) { return Math.toRadians(by[camera][axis] / 10.0); }
    public boolean none() { for (int[] c : by) for (int v : c) if (v != 0) return false; return true; }
    public Alignment moved(int camera, int axis, int step) {
        int[][] next = new int[4][];
        for (int i = 0; i < 4; i++) next[i] = by[i].clone();
        next[camera][axis] = Math.max(-MOST, Math.min(MOST, next[camera][axis] + step));
        return new Alignment(next);
    }
    /** Empty when nothing is changed. */
    public String format() {
        if (none()) return "";
        String s = "";
        for (int i = 0; i < 4; i++) s += (i == 0 ? "" : ";") + by[i][0] + "," + by[i][1] + "," + by[i][2];
        return s;
    }
    /** Damaged text means: as the car is calibrated. */
    public static Alignment parse(String text) {
        if (text == null || text.isEmpty()) return NONE;
        String[] cameras = text.split(";");
        if (cameras.length != 4) return NONE;
        int[][] by = new int[4][3];
        for (int i = 0; i < 4; i++) {
            String[] v = cameras[i].split(",");
            if (v.length != 3) return NONE;
            for (int k = 0; k < 3; k++) {
                if (!v[k].matches("-?[0-9]{1,3}")) return NONE;
                by[i][k] = Math.max(-MOST, Math.min(MOST, Integer.parseInt(v[k])));
            }
        }
        return new Alignment(by);
    }
}
