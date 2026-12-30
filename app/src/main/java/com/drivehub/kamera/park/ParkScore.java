package com.drivehub.kamera.park;

/**
 * Watches the driver park and gives marks out of ten, for fun. Only what the car knows is used: speed, steering angle
 * and, at a kerb, the distance the side camera measured. No Android; one thread.
 */
public final class ParkScore {
    public static final class Result {
        public final boolean kerb;
        /** Marks times ten. */
        public final int tenths;
        /** Changes of direction plus one. */
        public final int moves;
        /** Distance to the kerb, 0 when it was not seen. */
        public final int cm;
        public final double degrees;
        public final int seconds;
        Result(boolean kerb, int tenths, int moves, int cm, double degrees, int seconds) { this.kerb = kerb; this.tenths = tenths; this.moves = moves; this.cm = cm; this.degrees = degrees; this.seconds = seconds; }
    }
    /** Shorter rolls do not count as a move. */
    private static final double MOVE = 0.25, STEP = 0.5, LONG_AGO = 16;
    private final double[] ring = new double[(int) (LONG_AGO / STEP) + 1];
    private int filled;
    private double sinceStep, heading;
    private boolean running;
    private double from, before, side, back, along, rolled, farthest;
    private int moves, direction;
    private double time;

    /** @param kmh negative in reverse, NaN when unknown @param curvature 1/m, positive to the right */
    public void update(double kmh, double curvature, double seconds) {
        if (!(Math.abs(kmh) < 400) || seconds <= 0) return;
        if (Math.abs(kmh) > 14) { running = false; }
        if (running) time += seconds;
        double bend = Double.isFinite(curvature) ? curvature : 0, run = kmh / 3.6 * Math.min(0.5, seconds);
        if (run == 0) return;
        double middle = heading + bend * run / 2;
        heading += bend * run;
        sinceStep += Math.abs(run);
        if (!running && run < 0) begin();
        if (running) {
            side += run * Math.sin(middle - from); along += run * Math.cos(middle - from);
            if (run < 0) back -= run;
            int now = run > 0 ? 1 : -1;
            if (now != direction) { rolled = 0; direction = now; counted = false; }
            rolled += Math.abs(run);
            if (rolled > MOVE && !counted) { counted = true; moves++; }
            farthest = now > 0 ? farthest + run : 0;
            // Driving on is not parking.
            if (farthest > 7) running = false;
        } else if (sinceStep > STEP) {
            sinceStep = 0;
            System.arraycopy(ring, 0, ring, 1, ring.length - 1);
            ring[0] = heading; filled = Math.min(ring.length, filled + 1);
        }
    }
    private boolean counted;
    private void begin() {
        running = true; from = heading; side = along = back = rolled = farthest = time = 0; moves = 0; direction = 0; counted = false;
        // How the road ran: the usual direction before the nose was swung out.
        before = heading;
        if (filled > 0) before = ring[Math.min(filled - 1, (int) (8 / STEP))];
        filled = 0;
    }

    /** Something that may still become a parking manoeuvre. */
    public boolean running() { return running && back > 0.5; }
    /** Side on which a kerb is worth measuring: 1 right, -1 left, 0 none. */
    public int kerbSide() { return running() && Math.abs(turned(from)) < Math.toRadians(35) && Math.abs(side) > 0.7 ? side > 0 ? 1 : -1 : 0; }
    private double turned(double since) { return Math.atan2(Math.sin(heading - since), Math.cos(heading - since)); }

    /**
     * P was selected.
     * @param front distance to the kerb next to the front wheel in cm, 0 when unknown
     * @return null when this was no parking manoeuvre
     */
    public Result finish(int front, int rear) {
        boolean parked = running && back > 2;
        running = false;
        if (!parked) return null;
        double a = Math.abs(turned(from)), b = Math.abs(turned(before));
        boolean kerb = a < Math.toRadians(20) && Math.abs(side) > 1.2 && Math.abs(side) < 5;
        // The nose was swung out first, so a quarter turn against the road counts as well as one against the start.
        boolean bay = !kerb && (Math.abs(a - Math.PI / 2) < Math.toRadians(20) || a > Math.toRadians(35) && Math.abs(b - Math.PI / 2) < Math.toRadians(20));
        if (!kerb && !bay) return null;
        boolean seen = kerb && front > 0 && rear > 0;
        int cm = seen ? Math.round((front + rear) / 2f) : 0;
        double crooked = seen ? Math.toDegrees(Math.atan2(Math.abs(front - rear) / 100.0, 2.705)) : 0, marks = 10;
        marks -= Math.max(0, moves - (kerb ? 2 : 1));
        if (kerb) {
            if (!seen) marks -= 0.5;
            else marks -= cm < 5 ? 1 : cm <= 25 ? 0 : cm <= 35 ? 0.5 : cm <= 45 ? 2 : 3.5;
            marks -= crooked < 3 ? 0 : crooked < 6 ? 0.5 : crooked < 8 ? 1.5 : 3;
        }
        marks -= time > 150 ? 1 : time > 75 ? 0.5 : 0;
        return new Result(kerb, (int) Math.round(Math.max(1, marks) * 10), Math.max(1, moves), cm, crooked, (int) Math.round(time));
    }

    private static final String[][] FR = {
            {"Même le trottoir applaudit", "Du grand art. Quelqu’un a filmé ?", "La voiture ne bouge plus, elle pose", "Les auto-écoles vont t’appeler"},
            {"Propre, net, et sans transpirer", "Le voisin fait semblant de ne pas être jaloux", "On sent l’habitude", "Presque parfait, on ne dira rien"},
            {"Ça rentre, c’est l’essentiel", "Honorable. La voiture te pardonne", "Le trottoir a eu un petit doute", "Pas mal, le café est mérité"},
            {"On dira que la place était petite", "Beaucoup d’amour, un peu moins de précision", "Le volant demande une pause", "C’était long, mais c’était beau"},
            {"On dira que c’était la faute du voisin", "Le trottoir demande une explication", "Personne n’a rien vu, promis", "L’important, c’est de participer"}};
    private static final String[][] EN = {
            {"Even the kerb is clapping", "Pure art. Did anyone film that?", "The car is not parked, it is posing", "Driving schools will be calling"},
            {"Clean and without a sweat", "The neighbour pretends not to be jealous", "That looked like routine", "Nearly perfect, we say nothing"},
            {"It fits, that is what counts", "Decent. The car forgives you", "The kerb had a brief doubt", "Not bad, coffee is earned"},
            {"Let us say the space was small", "Much love, a little less precision", "The wheel asks for a break", "It took a while, but it was pretty"},
            {"Let us blame the neighbour", "The kerb demands an explanation", "Nobody saw anything, promise", "Taking part is what matters"}};
    /** @param turn grows by one each time, so that the same words do not come back at once */
    public static String words(int tenths, int turn, boolean french) {
        String[] row = (french ? FR : EN)[tenths >= 95 ? 0 : tenths >= 80 ? 1 : tenths >= 60 ? 2 : tenths >= 40 ? 3 : 4];
        return row[Math.abs(turn) % row.length];
    }
}
