package com.drivehub.kamera.mosaic;

/** Present values of all {@link Opt}ions. Written by the UI thread, read by the picture thread. */
public final class Tune {
    /** Active buttons: light tones only; red, amber and green keep their meaning. */
    public static final int[] ACCENTS = {0xFF8AB8FF, 0xFFF2F5F8, 0xFF6FDCE3, 0xFFBBA8FF, 0xFFFF9FCB, 0xFFA9B8C8};
    public static final int[] PAINTS = {0xFFE8E9E5, 0xFF747A80, 0xFF151719, 0xFFBA132B, 0xFFF36F14, 0xFF008BD8, 0xFFB8BDC2, 0xFF4C604D};
    private static final Opt[] PROFILE = {Opt.NAMES, Opt.GUIDES, Opt.STYLE, Opt.LENGTH, Opt.SENSORS, Opt.LINES, Opt.BOOT, Opt.DOORS, Opt.ZOOM_REAR, Opt.ZOOM_POWER};
    private static final int[][] PROFILES = {
            {2, 1, 1, 20, 1, 0, 0, 0, 50, 0},
            {1, 1, 2, 30, 1, 1, 0, 0, 80, 1},
            {1, 1, 2, 20, 1, 1, 70, 60, 110, 2}};
    private final int[] value = new int[Opt.values().length];
    private final MosaicController.Store store;
    private final java.util.ArrayList<int[]> history = new java.util.ArrayList<>();
    /** Changes whenever a value does. */
    public volatile int version;

    public Tune(MosaicController.Store store) { this.store = store; load(); }
    public void load() {
        for (Opt o : Opt.values()) {
            String s = store.get(key(o));
            int v = o.normal;
            if (s != null) try { v = o.fit(Integer.parseInt(s)); } catch (NumberFormatException damaged) { v = o.normal; }
            value[o.ordinal()] = v;
        }
        version++;
    }
    public static String key(Opt o) { return "tune_" + o.name(); }
    public int get(Opt o) { return value[o.ordinal()]; }
    public boolean on(Opt o) { return value[o.ordinal()] > 0; }
    /** Below the smallest step of the slider the zoom is switched off. */
    public int zoomCm() { int v = get(Opt.ZOOM_REAR); return v <= Opt.ZOOM_REAR.min ? 0 : v; }

    /** Call before the first change of one gesture: what {@link #undo()} goes back to. */
    public void mark() {
        if (history.size() > 40) history.remove(0);
        history.add(value.clone());
    }
    public boolean canUndo() { return !history.isEmpty(); }
    public void forget() { history.clear(); }
    public boolean undo() {
        while (!history.isEmpty()) {
            int[] old = history.remove(history.size() - 1);
            boolean different = false;
            for (Opt o : Opt.values()) if (old[o.ordinal()] != get(o)) { set(o, old[o.ordinal()]); different = true; }
            if (different) return true;
        }
        return false;
    }
    public void set(Opt o, int v) {
        int fit = o.fit(v);
        if (fit == get(o)) return;
        value[o.ordinal()] = fit;
        version++;
        store.put(key(o), String.valueOf(fit));
    }
    public void reset(Opt.Page page) { for (Opt o : page.options()) set(o, o.normal); }
    public void profile(int which) { for (int i = 0; i < PROFILE.length; i++) set(PROFILE[i], PROFILES[which][i]); }
    /** The ready-made profile in use, or -1 for the driver's own mixture. */
    public int profile() {
        for (int p = 0; p < PROFILES.length; p++) {
            boolean same = true;
            for (int i = 0; i < PROFILE.length; i++) same &= get(PROFILE[i]) == PROFILES[p][i];
            if (same) return p;
        }
        return -1;
    }
    public int accent() { return ACCENTS[get(Opt.ACCENT)]; }
}
