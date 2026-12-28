package com.drivehub.kamera.mosaic;

import java.util.Arrays;

/** Immutable template plus one view per cell. */
public final class MosaicLayout {
    /** While reversing, the rear camera keeps at least this share of the image area. */
    public static final int REAR_MIN_AREA = 300;

    public final MosaicTemplate template;
    private final TileKind[] tiles;

    public MosaicLayout(MosaicTemplate template, TileKind... tiles) {
        if (template == null || tiles.length != template.size()) throw new IllegalArgumentException("One view per cell required");
        for (TileKind kind : tiles) if (kind == null) throw new IllegalArgumentException("Empty cell");
        this.template = template;
        this.tiles = tiles.clone();
    }

    public int size() { return tiles.length; }
    public TileKind tile(int cell) { return tiles[cell]; }

    public int find(TileKind kind) {
        for (int i = 0; i < tiles.length; i++) if (tiles[i] == kind) return i;
        return -1;
    }

    /** Choosing a view already on screen swaps the two cells instead of showing it twice. */
    public MosaicLayout with(int cell, TileKind kind) {
        int existing = find(kind);
        if (existing >= 0) return swap(cell, existing);
        TileKind[] next = tiles.clone();
        next[cell] = kind;
        return new MosaicLayout(template, next);
    }

    public MosaicLayout swap(int a, int b) {
        TileKind[] next = tiles.clone();
        next[a] = tiles[b];
        next[b] = tiles[a];
        return new MosaicLayout(template, next);
    }

    /** Keep the current views, biggest first, and complete new cells with views not on screen yet. */
    public MosaicLayout withTemplate(MosaicTemplate next) {
        if (next == template) return this;
        TileKind[] out = new TileKind[next.size()];
        boolean[] used = new boolean[TileKind.values().length];
        Integer[] from = bySize(template), to = bySize(next);
        int count = Math.min(from.length, to.length);
        for (int i = 0; i < count; i++) {
            out[to[i]] = tiles[from[i]];
            used[tiles[from[i]].ordinal()] = true;
        }
        TileKind[] fill = {TileKind.TOP, TileKind.REAR, TileKind.ORBIT, TileKind.FRONT, TileKind.LEFT, TileKind.RIGHT};
        for (int i = count, f = 0; i < to.length; i++) {
            while (used[fill[f].ordinal()]) f++;
            out[to[i]] = fill[f];
            used[fill[f].ordinal()] = true;
        }
        return new MosaicLayout(next, out);
    }

    private static Integer[] bySize(MosaicTemplate t) {
        Integer[] order = new Integer[t.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> t.area(b) != t.area(a) ? t.area(b) - t.area(a) : a - b);
        return order;
    }

    /** Reverse safety: the rear camera can be moved and shrunk, never removed or made tiny.
     * Kerb parking is mostly done in reverse, so it follows the same rule. */
    public MosaicLayout safeFor(MosaicScene scene) {
        if (scene != MosaicScene.REVERSE && scene != MosaicScene.KERB) return this;
        int rear = find(TileKind.REAR), largest = template.largest();
        if (rear >= 0 && template.area(rear) >= REAR_MIN_AREA) return this;
        if (template.area(largest) < REAR_MIN_AREA) return defaultFor(scene);
        return with(largest, TileKind.REAR);
    }

    public String format() {
        StringBuilder s = new StringBuilder(template.id);
        for (TileKind kind : tiles) s.append(' ').append(kind.id);
        return s.toString();
    }

    /** Any damaged or outdated text falls back to the default instead of failing in the car. */
    public static MosaicLayout parse(String text, MosaicScene scene) {
        if (text != null) {
            String[] parts = text.trim().split(" ");
            MosaicTemplate template = MosaicTemplate.fromId(parts[0]);
            if (template != null && parts.length == template.size() + 1) {
                TileKind[] tiles = new TileKind[template.size()];
                boolean valid = true;
                for (int i = 0; i < tiles.length; i++) valid &= (tiles[i] = TileKind.fromId(parts[i + 1])) != null;
                if (valid) return new MosaicLayout(template, tiles).safeFor(scene);
            }
        }
        return defaultFor(scene);
    }

    public static MosaicLayout defaultFor(MosaicScene scene) {
        switch (scene) {
            case REVERSE: return new MosaicLayout(MosaicTemplate.DUO, TileKind.TOP, TileKind.REAR);
            case TURN_LEFT: return new MosaicLayout(MosaicTemplate.DUO, TileKind.TOP, TileKind.LEFT);
            case TURN_RIGHT: return new MosaicLayout(MosaicTemplate.DUO, TileKind.TOP, TileKind.RIGHT);
            case KERB: return new MosaicLayout(MosaicTemplate.FOCUS, TileKind.TOP, TileKind.REAR, TileKind.WHEEL_FR, TileKind.WHEEL_RR);
            default: return new MosaicLayout(MosaicTemplate.DUO, TileKind.TOP, TileKind.ORBIT);
        }
    }
}
