package com.drivehub.kamera.mosaic;

/** One view that can be placed in any cell. Ids are stored in preferences: never rename them. */
public enum TileKind {
    TOP("top", "Vue de dessus", "Top view"),
    ORBIT("orbit", "Vue 3D", "3D view"),
    REAR("rear", "Arrière", "Rear"),
    FRONT("front", "Avant", "Front"),
    LEFT("left", "Côté gauche", "Left side"),
    RIGHT("right", "Côté droit", "Right side"),
    KERB("kerb", "Trottoir", "Kerb"),
    CORNER("corner", "Coin avant", "Front corner"),
    CORNERS("corners", "Les 4 coins", "All 4 corners"),
    PLANET("planet", "Mini planète", "Little planet"),
    GAME("game", "Jeu vidéo", "Video game");

    /** A finger turns it. */
    public boolean spins() { return this == ORBIT || this == PLANET; }

    public final String id, fr, en;
    TileKind(String id, String fr, String en) { this.id = id; this.fr = fr; this.en = en; }

    public String label(boolean french) { return french ? fr : en; }

    /** Physical camera behind a single-camera view (0 left, 1 right, 2 front, 3 rear), -1 for composed views. */
    public int camera() {
        switch (this) {
            case LEFT: return 0;
            case RIGHT: return 1;
            case FRONT: return 2;
            case REAR: return 3;
            default: return -1;
        }
    }

    public static TileKind fromId(String id) {
        for (TileKind k : values()) if (k.id.equals(id)) return k;
        return null;
    }
}
