package com.drivehub.kamera.mosaic;

/** Every setting with a visible effect. Names are stored in the preferences: never rename them. */
public enum Opt {
    NAMES(Page.SCREEN, Kind.CHOICE, "Noms sur les images", "Names on the pictures", 1, 0, 2, 1, "", "Toujours|5 secondes|Jamais", "Always|5 seconds|Never", null),
    BAR(Page.SCREEN, Kind.CHOICE, "Barre des boutons", "Button bar", 0, 0, 1, 1, "", "Toujours|S’efface", "Always|Fades", null),
    ACCENT(Page.SCREEN, Kind.COLOR, "Couleur des boutons activés", "Colour of active buttons", 0, 0, 5, 1, "", "", "", null),
    SPIN_X(Page.SCREEN, Kind.SWITCH, "Vue 3D : inverser gauche et droite", "3D view: swap left and right", 0, 0, 1, 1, "", "", "", null),
    SPIN_Y(Page.SCREEN, Kind.SWITCH, "Vue 3D : inverser haut et bas", "3D view: swap up and down", 0, 0, 1, 1, "", "", "", null),
    SAFETY(Page.SCREEN, Kind.SWITCH, "Rappel de prudence à l’ouverture", "Safety reminder when opening", 0, 0, 1, 1, "", "", "", null),

    PAINT(Page.PICTURE, Kind.COLOR, "Couleur de ta voiture", "Colour of your car", 5, 0, 7, 1, "", "", "", TileKind.ORBIT),
    SHAPE(Page.PICTURE, Kind.CHOICE, "Forme de la vue 3D", "Shape of the 3D view", 1, 0, 1, 1, "", "Ronde|Côtés droits", "Round|Straight sides", TileKind.ORBIT),
    GLASS(Page.PICTURE, Kind.CHOICE, "Voiture transparente", "See-through car", 0, 0, 2, 1, "", "Non|Un peu|Beaucoup", "No|A little|A lot", TileKind.ORBIT),
    CONTRAST(Page.PICTURE, Kind.CHOICE, "Contraste", "Contrast", 0, 0, 2, 1, "", "Normal|Un peu plus|Fort", "Normal|A little more|Strong", TileKind.REAR),
    NIGHT(Page.PICTURE, Kind.CHOICE, "Image éclaircie la nuit", "Brighter picture at night", 1, 0, 2, 1, "", "Non|Auto|Toujours", "No|Auto|Always", TileKind.REAR),
    NIGHT_POWER(Page.PICTURE, Kind.SLIDER, "Force de l’éclaircissement", "How much brighter", 3, 1, 5, 1, "", "", "", TileKind.REAR),

    GUIDES(Page.PATHS, Kind.SWITCH, "Afficher les trajectoires", "Show the path", 1, 0, 1, 1, "", "", "", TileKind.REAR),
    STYLE(Page.PATHS, Kind.CHOICE, "Style", "Style", 2, 0, 2, 1, "", "4 lignes|2 bords|Rempli", "4 lines|2 edges|Filled", TileKind.REAR),
    GEOMETRY(Page.PATHS, Kind.CHOICE, "Ce qui doit passer", "What has to fit", 1, 0, 1, 1, "", "Les roues|Toute la voiture", "The wheels|The whole car", TileKind.TOP),
    WIDTH(Page.PATHS, Kind.CHOICE, "Largeur", "Width", 0, 0, 1, 1, "", "Avec les rétros|Carrosserie", "With mirrors|Body only", TileKind.REAR),
    LENGTH(Page.PATHS, Kind.SLIDER, "Longueur", "Length", 30, 15, 50, 5, "dm", "", "", TileKind.REAR),
    WASH(Page.PATHS, Kind.SWITCH, "Rails de lavage auto (roues avant)", "Car wash rails (front wheels)", 0, 0, 1, 1, "", "", "", TileKind.FRONT),
    LIMITS(Page.PATHS, Kind.SWITCH, "Contour exact et trajet des coins", "Exact outline and way of the corners", 1, 0, 1, 1, "", "", "", TileKind.CORNER),
    GUIDE_KMH(Page.PATHS, Kind.SLIDER, "Cachées au-dessus de", "Hidden above", 20, 5, 40, 5, "km/h", "", "", TileKind.REAR),

    SENSORS(Page.MARKS, Kind.SWITCH, "Arcs des capteurs", "Sensor arcs", 1, 0, 1, 1, "", "", "", TileKind.TOP),
    LINES(Page.MARKS, Kind.SWITCH, "Lignes à 50 cm, 1 m et 2 m", "Lines at 50 cm, 1 m and 2 m", 1, 0, 1, 1, "", "", "", TileKind.REAR),
    BOOT(Page.MARKS, Kind.SLIDER, "Place pour le coffre", "Room to open the boot", 0, 0, 120, 10, "cm0", "", "", TileKind.REAR),
    DOORS(Page.MARKS, Kind.SLIDER, "Place pour les portières", "Room to open the doors", 0, 0, 120, 10, "cm0", "", "", TileKind.TOP),
    TOW(Page.MARKS, Kind.CHOICE, "Attelage", "Towing", 0, 0, 2, 1, "", "Non|Viser la boule|Remorque", "No|Aim the ball|Trailer", TileKind.TOP),
    TOW_LEN(Page.MARKS, Kind.SLIDER, "Remorque : de la boule à l’essieu", "Trailer: from ball to axle", 21, 5, 80, 1, "dm", "", "", TileKind.TOP),

    ZOOM_REAR(Page.ZOOM, Kind.SLIDER, "Zoomer en dessous de", "Zoom in below", 80, 10, 150, 10, "cm10", "", "", TileKind.TOP),
    ZOOM_POWER(Page.ZOOM, Kind.CHOICE, "Force du zoom", "How close", 1, 0, 2, 1, "", "Moyen|Fort|À fond", "Medium|Strong|Maximum", TileKind.TOP),
    ZOOM_SIDE(Page.ZOOM, Kind.SWITCH, "Viser le coin le plus proche", "Aim at the nearest corner", 1, 0, 1, 1, "", "", "", TileKind.TOP),
    ZOOM_FRONT(Page.ZOOM, Kind.SWITCH, "Aussi à l’avant", "In front too", 1, 0, 1, 1, "", "", "", TileKind.TOP),
    CORNER(Page.ZOOM, Kind.SWITCH, "Coin avant quand tu braques en marche arrière", "Front corner when steering in reverse", 1, 0, 1, 1, "", "", "", TileKind.CORNER),

    KERB_SIDE(Page.KERB, Kind.CHOICE, "Côté du trottoir", "Side of the kerb", 0, 0, 2, 1, "", "Clignotant|Droite|Gauche", "Indicator|Right|Left", TileKind.KERB),
    KERB_CM(Page.KERB, Kind.SWITCH, "Mesurer la distance", "Measure the distance", 1, 0, 1, 1, "", "", "", TileKind.KERB),
    KERB_KMH(Page.KERB, Kind.SLIDER, "Se ferme au-dessus de", "Closes above", 15, 5, 40, 5, "km/h", "", "", TileKind.KERB),

    P_BUTTON(Page.PARK, Kind.SWITCH, "Bouton P sur l’écran", "P button on the screen", 1, 0, 1, 1, "", "", "", TileKind.TOP),
    P_KMH(Page.PARK, Kind.SLIDER, "Il apparaît sous", "It appears below", 10, 0, 20, 5, "kmhstop", "", "", TileKind.TOP),
    P_SIZE(Page.PARK, Kind.CHOICE, "Taille du bouton", "Size of the button", 0, 0, 2, 1, "", "Petit|Moyen|Grand", "Small|Medium|Large", TileKind.TOP),
    P_AUTO(Page.PARK, Kind.SWITCH, "La marche arrière lance l’aide", "Reverse starts the help", 1, 0, 1, 1, "", "", "", TileKind.TOP),

    SCORE(Page.PARK, Kind.SWITCH, "Note du créneau, pour rire", "Marks for your parking, for fun", 1, 0, 1, 1, "", "", "", TileKind.TOP),
    WHERE(Page.PARK, Kind.SWITCH, "Photo du parking sur ton téléphone", "Picture of the car park on your phone", 0, 0, 1, 1, "", "", "", TileKind.TOP),

    DASH_LENGTH(Page.DASHCAM, Kind.CHOICE, "Durée d’une séquence", "Length of a clip", 1, 0, 4, 1, "", "30 s|1 min|2 min|3 min|5 min", "30 s|1 min|2 min|3 min|5 min", TileKind.FRONT),
    DASH_COUNT(Page.DASHCAM, Kind.SLIDER, "Séquences gardées", "Clips kept", 100, 10, 500, 10, "", "", "", TileKind.FRONT),
    DASH_FULL(Page.DASHCAM, Kind.CHOICE, "Quand c’est plein", "When full", 0, 0, 1, 1, "", "Effacer l’ancienne|Arrêter", "Drop the oldest|Stop", TileKind.FRONT),
    DASH_BRAKE(Page.DASHCAM, Kind.SWITCH, "Protéger la vidéo d’un freinage d’urgence", "Protect the video of an emergency stop", 1, 0, 1, 1, "", "", "", TileKind.FRONT),

    CLOSE(Page.OPENING, Kind.SWITCH, "Fermer en repartant", "Close when driving off", 1, 0, 1, 1, "", "", "", null),
    CLOSE_KMH(Page.OPENING, Kind.SLIDER, "Fermer au-dessus de", "Close above", 15, 5, 60, 5, "km/h", "", "", null),
    CLOSE_P(Page.OPENING, Kind.SWITCH, "Fermer en passant sur P", "Close when selecting P", 1, 0, 1, 1, "", "", "", null),
    OPEN_D(Page.OPENING, Kind.SWITCH, "Ouvrir en passant de P à D", "Open when going from P to D", 0, 0, 1, 1, "", "", "", null),
    OPEN_NEAR(Page.OPENING, Kind.SLIDER, "Ouvrir si obstacle devant à", "Open when something is ahead at", 0, 0, 120, 10, "cm0", "", "", TileKind.FRONT),
    STAY_R(Page.OPENING, Kind.SWITCH, "Rester devant les autres applis en R", "Stay on top of other apps in R", 1, 0, 1, 1, "", "", "", null),

    SIGNAL(Page.SIGNAL, Kind.CHOICE, "Au clignotant", "When indicating", 2, 0, 2, 1, "", "Rien|Petite fenêtre|360 + côté", "Nothing|Small window|360 + side", TileKind.LEFT),
    SIGNAL_KMH(Page.SIGNAL, Kind.SLIDER, "Seulement au-dessus de", "Only above", 0, 0, 130, 5, "kmh0", "", "", TileKind.LEFT),
    SIGNAL_LATE(Page.SIGNAL, Kind.SLIDER, "Reste affichée après", "Stays afterwards", 0, 0, 30, 5, "s", "", "", TileKind.LEFT),
    SIGNAL_ROUND(Page.SIGNAL, Kind.SLIDER, "Coins arrondis", "Rounded corners", 3, 0, 10, 1, "", "", "", TileKind.LEFT),
    SIGNAL_TURN(Page.SIGNAL, Kind.SWITCH, "Tourner l’image dans le sens de la route", "Turn the picture the way you drive", 1, 0, 1, 1, "", "", "", TileKind.LEFT);

    public enum Kind { CHOICE, SWITCH, SLIDER, COLOR }
    public enum Page {
        PROFILE("Profils", "Profiles"), SCREEN("Écran", "Screen"), PICTURE("Image", "Picture"), PATHS("Trajectoires", "Paths"), MARKS("Repères", "Marks"),
        ZOOM("Zoom auto", "Auto zoom"), KERB("Trottoir", "Kerb"), PARK("Se garer", "Parking"), OPENING("Ouverture", "Opening"), SIGNAL("Clignotants", "Indicators"), DASHCAM("Dashcam", "Dashcam"), ALIGN("Caméras", "Cameras"), OTHER("Réglages", "Settings");
        /** Pages of their own, opened on top of this screen. */
        public boolean apart() { return this == OTHER; }
        public final String fr, en;
        Page(String fr, String en) { this.fr = fr; this.en = en; }
        public String label(boolean french) { return french ? fr : en; }
        public Opt[] options() {
            int n = 0;
            for (Opt o : Opt.values()) if (o.page == this) n++;
            Opt[] out = new Opt[n];
            n = 0;
            for (Opt o : Opt.values()) if (o.page == this) out[n++] = o;
            return out;
        }
    }

    public final Page page;
    public final Kind kind;
    public final String fr, en, unit;
    public final int normal, min, max, step;
    /** View that shows the effect best, or null for the whole screen in small. */
    public final TileKind view;
    private final String[] choicesFr, choicesEn;
    Opt(Page page, Kind kind, String fr, String en, int normal, int min, int max, int step, String unit, String choicesFr, String choicesEn, TileKind view) {
        this.page = page; this.kind = kind; this.fr = fr; this.en = en; this.normal = normal; this.min = min; this.max = max; this.step = step; this.unit = unit;
        this.choicesFr = split(choicesFr); this.choicesEn = split(choicesEn); this.view = view;
    }
    private static String[] split(String all) {
        int n = 1;
        for (int i = 0; i < all.length(); i++) if (all.charAt(i) == '|') n++;
        String[] out = new String[n];
        int from = 0;
        for (int i = 0; i < n; i++) { int to = all.indexOf("|", from); if (to < 0) to = all.length(); out[i] = all.substring(from, to); from = to + 1; }
        return out;
    }
    public String label(boolean french) { return french ? fr : en; }
    public String[] choices(boolean french) { return french ? choicesFr : choicesEn; }
    public int fit(int value) { return Math.max(min, Math.min(max, min + Math.round((value - min) / (float) step) * step)); }
    public String text(int v, boolean french) {
        if ("cm0".equals(unit)) return v == 0 ? french ? "Non" : "Off" : v + " cm";
        if ("cm10".equals(unit)) return v == min ? french ? "Non" : "Off" : metres(v * 10, french);
        if ("kmh0".equals(unit)) return v == 0 ? french ? "Toujours" : "Always" : v + " km/h";
        if ("kmhstop".equals(unit)) return v == 0 ? french ? "À l’arrêt" : "Standing" : v + " km/h";
        if ("dm".equals(unit)) return tenth(v, french) + " m";
        if ("s".equals(unit)) return v == 0 ? "0 s" : tenth(v, french) + " s";
        return unit.isEmpty() ? String.valueOf(v) : v + " " + unit;
    }
    private static String tenth(int v, boolean french) { return v / 10 + (v % 10 == 0 ? "" : (french ? "," : ".") + v % 10); }
    private static String metres(int mm, boolean french) { return mm < 1000 ? mm / 10 + " cm" : mm / 1000 + (french ? "," : ".") + mm % 1000 / 100 + "0 m"; }
}
