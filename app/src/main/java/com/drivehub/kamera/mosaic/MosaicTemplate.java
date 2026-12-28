package com.drivehub.kamera.mosaic;

/** Ready-made cell arrangements. Cells are {x, y, width, height} in thousandths of the image area. */
public enum MosaicTemplate {
    DUO("duo", new int[][]{{0, 0, 340, 1000}, {340, 0, 660, 1000}}),
    DUO_FLIPPED("duo_flipped", new int[][]{{660, 0, 340, 1000}, {0, 0, 660, 1000}}),
    TRIO("trio", new int[][]{{0, 0, 260, 1000}, {260, 0, 480, 1000}, {740, 0, 260, 1000}}),
    FOCUS("focus", new int[][]{{0, 0, 260, 1000}, {260, 0, 460, 1000}, {720, 0, 280, 500}, {720, 500, 280, 500}}),
    CORNERS("corners", new int[][]{{340, 0, 320, 1000}, {0, 0, 340, 500}, {660, 0, 340, 500},
            {0, 500, 340, 500}, {660, 500, 340, 500}}),
    FULL("full", new int[][]{{0, 0, 1000, 1000}});

    public final String id;
    final int[][] cells;
    MosaicTemplate(String id, int[][] cells) { this.id = id; this.cells = cells; }

    public int size() { return cells.length; }

    /** Share of the image area, in thousandths. */
    public int area(int cell) { return cells[cell][2] * cells[cell][3] / 1000; }

    public int largest() {
        int best = 0;
        for (int i = 1; i < cells.length; i++) if (area(i) > area(best)) best = i;
        return best;
    }

    /** Pixel rectangle {x, y, w, h}; neighbours are separated by exactly {@code gap} pixels. */
    public int[] rect(int cell, int left, int top, int width, int height, int gap) {
        int[] c = cells[cell];
        int x0 = edge(left, width, c[0], gap, false), x1 = edge(left, width, c[0] + c[2], gap, true);
        int y0 = edge(top, height, c[1], gap, false), y1 = edge(top, height, c[1] + c[3], gap, true);
        return new int[]{x0, y0, x1 - x0, y1 - y0};
    }

    private static int edge(int origin, int size, int thousandth, int gap, boolean end) {
        if (thousandth == 0) return origin;
        if (thousandth == 1000) return origin + size;
        int middle = origin + Math.round(size * thousandth / 1000f);
        return end ? middle - gap / 2 : middle + gap - gap / 2;
    }

    public static MosaicTemplate fromId(String id) {
        for (MosaicTemplate t : values()) if (t.id.equals(id)) return t;
        return null;
    }
}
