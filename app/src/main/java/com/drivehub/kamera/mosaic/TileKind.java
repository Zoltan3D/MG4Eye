package com.drivehub.kamera.mosaic;

/** One view that can be placed in any cell. Ids are stored in preferences: never rename them. */
public enum TileKind {
    TOP("top", "Vue de dessus", "Top view"),
    ORBIT("orbit", "Vue 3D", "3D view"),
    REAR("rear", "Arrière", "Rear"),
    FRONT("front", "Avant", "Front"),
    LEFT("left", "Côté gauche", "Left side"),
    RIGHT("right", "Côté droit", "Right side"),
    WHEEL_FL("wheel_fl", "Roue avant gauche", "Front left wheel"),
    WHEEL_FR("wheel_fr", "Roue avant droite", "Front right wheel"),
    WHEEL_RL("wheel_rl", "Roue arrière gauche", "Rear left wheel"),
    WHEEL_RR("wheel_rr", "Roue arrière droite", "Rear right wheel");

    public final String id, fr, en;
    TileKind(String id, String fr, String en) { this.id = id; this.fr = fr; this.en = en; }

    public String label(boolean french) { return french ? fr : en; }

    /** Physical camera behind a single-camera view (0 left, 1 right, 2 front, 3 rear), -1 for composed views. */
    public int camera() {
        switch (this) {
            case LEFT: case WHEEL_FL: case WHEEL_RL: return 0;
            case RIGHT: case WHEEL_FR: case WHEEL_RR: return 1;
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
