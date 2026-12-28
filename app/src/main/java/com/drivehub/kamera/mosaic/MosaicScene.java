package com.drivehub.kamera.mosaic;

/** Driving situations. Each one remembers its own layout. */
public enum MosaicScene {
    MANUAL("manual", "Ouverture à la main", "Opened by hand"),
    REVERSE("reverse", "Marche arrière", "Reverse"),
    TURN_LEFT("turn_left", "Clignotant gauche", "Left indicator"),
    TURN_RIGHT("turn_right", "Clignotant droit", "Right indicator"),
    KERB("kerb", "Créneau", "Kerb parking");

    public final String id, fr, en;
    MosaicScene(String id, String fr, String en) { this.id = id; this.fr = fr; this.en = en; }
    public String label(boolean french) { return french ? fr : en; }

    /** Reverse always wins; a turn signal only changes the view while no reverse is engaged. */
    public static MosaicScene select(boolean reverse, boolean left, boolean right, boolean kerbChosen) {
        if (reverse) return kerbChosen ? KERB : REVERSE;
        if (kerbChosen) return KERB;
        if (left != right) return left ? TURN_LEFT : TURN_RIGHT;
        return MANUAL;
    }
}
