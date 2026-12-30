package com.drivehub.kamera.park;

/**
 * Looks for the few moves that bring the car to where the usual way into the space begins: away from the row, back, a
 * little forward again. Works from any position and angle. Tries moves at full lock or straight, cheapest first, where
 * changing direction is what costs. Own search, done in slices so that nothing has to wait for it.
 */
final class SetupSearch {
    private static final double STEP = 0.4, CELL = 0.25, GEAR = 3, STEER = 1.1;
    private static final int SIDE = 84, TURNS = 60, MOST = 60000;
    private static final double TURN = 2 * Math.PI / TURNS;

    private float[] best;
    private final float[] nu = new float[MOST], nv = new float[MOST], na = new float[MOST], cost = new float[MOST], key = new float[MOST];
    private final int[] from = new int[MOST], heap = new int[MOST];
    /** Direction and bend of the move that led here: 3 * (direction + 1) + bend + 1. */
    private final int[] move = new int[MOST];
    private int nodes, size, end;
    private double midU, midV, radius, limit, cheapest;
    private ParkAssist car;
    private boolean busy;

    /** The answer: moves in order; none when the usual way can begin right here. */
    int count;
    final int[] direction = new int[64], bend = new int[64];
    final double[] length = new double[64];
    /** Pieces driven in one direction, without a first one forwards. */
    int runs;

    boolean busy() { return busy; }
    void stop() { busy = false; }
    boolean found() { return end >= 0; }
    /** Where the usual way begins. */
    double lastU() { return nu[end]; }
    double lastV() { return nv[end]; }
    double lastA() { return na[end]; }

    /** @param blocked direction in which nothing can be driven at first, or 0 @param most highest price worth looking at */
    void start(ParkAssist car, double[] q, double radius, int blocked, double most) {
        this.car = car; this.radius = radius; limit = most;
        if (best == null) best = new float[SIDE * SIDE * TURNS * 2];
        java.util.Arrays.fill(best, Float.MAX_VALUE);
        midU = 4.5; midV = car.spot().parallel ? 4 : 0;
        nodes = size = count = 0; end = -1; cheapest = most;
        busy = true;
        nu[0] = (float) q[0]; nv[0] = (float) q[1]; na[0] = (float) q[2]; cost[0] = 0; from[0] = -1; move[0] = 4;
        nodes = 1;
        arrive(0);
        for (int d = -1; d <= 1; d += 2) if (d != blocked) spread(0, d);
    }
    /** @param budget steps to look at now @return true when there is nothing left to do */
    boolean work(int budget) {
        car.effort = 0;
        while (busy && car.effort < budget) {
            if (size == 0) { done(); break; }
            int n = pop();
            if (key[n] >= cheapest) { done(); break; }
            int cell = cell(nu[n], nv[n], na[n], move[n] / 3 - 1);
            car.effort++;
            if (cell < 0 || cost[n] > best[cell] + 1e-4) continue;
            arrive(n);
            for (int d = -1; d <= 1; d += 2) spread(n, d);
        }
        return !busy;
    }

    private void spread(int n, int d) {
        int last = move[n] / 3 - 1, held = move[n] % 3 - 1;
        for (int k = -1; k <= 1; k++) {
            double price = cost[n] + STEP + (last == 0 ? 0 : last != d ? GEAR : held != k ? STEER : 0);
            if (price + (d > 0 ? GEAR : 0) >= cheapest) continue;
            double u = nu[n], v = nv[n], a = na[n], half = STEP / 2 * d, t = k * half / radius;
            boolean free = true;
            for (int i = 0; i < 2 && free; i++) { u += half * Math.cos(a + t / 2); v += half * Math.sin(a + t / 2); a += t; free = !car.touches(u, v, a); }
            if (!free) continue;
            int cell = cell(u, v, a, d);
            if (cell < 0 || price >= best[cell] - 1e-4) continue;
            if (nodes == MOST) return;
            best[cell] = (float) price;
            int m = nodes++;
            nu[m] = (float) u; nv[m] = (float) v; na[m] = (float) a; cost[m] = (float) price; from[m] = n; move[m] = 3 * (d + 1) + k + 1;
            key[m] = (float) (price + (d > 0 ? GEAR : 0));
            push(m);
        }
    }
    /** From here the usual way may already lead into the space. */
    private void arrive(int n) {
        double run = car.finish(nu[n], nv[n], na[n]);
        if (Double.isNaN(run)) return;
        int last = move[n] / 3 - 1;
        double price = cost[n] + Math.abs(run) + (run > 0.05 ? last < 0 ? 2 * GEAR : last > 0 ? GEAR : 1 : last > 0 ? GEAR : last < 0 ? STEER : 0);
        if (price < cheapest) { cheapest = price; end = n; }
    }
    private void done() {
        busy = false;
        if (end < 0) return;
        int[] back = new int[128];
        int n = 0;
        for (int i = end; from[i] >= 0 && n < back.length; i = from[i]) back[n++] = i;
        count = 0; runs = 1;
        int before = 0, held = 9;
        for (int i = n - 1; i >= 0; i--) {
            int d = move[back[i]] / 3 - 1, k = move[back[i]] % 3 - 1;
            if (d == before && k == held) { length[count - 1] += STEP; continue; }
            if (count == length.length) { end = -1; return; }
            // The last piece backwards goes on into the space: that is one move, counted at the end.
            if (d != before && before != 0) runs++;
            else if (before == 0 && d < 0) runs++;
            direction[count] = d; bend[count] = k; length[count++] = STEP;
            before = d; held = k;
        }
        if (before < 0) runs--;
    }

    private int cell(double u, double v, double a, int d) {
        int i = (int) Math.floor((u - midU) / CELL) + SIDE / 2, j = (int) Math.floor((v - midV) / CELL) + SIDE / 2;
        if (i < 0 || j < 0 || i >= SIDE || j >= SIDE) return -1;
        int t = (int) Math.floor(a / TURN + 0.5) % TURNS;
        if (t < 0) t += TURNS;
        return ((i * SIDE + j) * TURNS + t) * 2 + (d > 0 ? 1 : 0);
    }
    private void push(int n) {
        int i = size++;
        while (i > 0) { int up = (i - 1) / 2; if (key[heap[up]] <= key[n]) break; heap[i] = heap[up]; i = up; }
        heap[i] = n;
    }
    private int pop() {
        int top = heap[0], n = heap[--size], i = 0;
        while (true) {
            int c = 2 * i + 1;
            if (c >= size) break;
            if (c + 1 < size && key[heap[c + 1]] < key[heap[c]]) c++;
            if (key[heap[c]] >= key[n]) break;
            heap[i] = heap[c]; i = c;
        }
        heap[i] = n;
        return top;
    }
}
