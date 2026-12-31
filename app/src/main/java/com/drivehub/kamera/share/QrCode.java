package com.drivehub.kamera.share;

/** A QR code for a short web address: byte mode, error correction M, sizes 1 to 6. Follows ISO/IEC 18004. */
public final class QrCode {
    /** For each size: data bytes in all, blocks, correction bytes per block. */
    private static final int[][] SIZES = {{16, 1, 10}, {28, 1, 16}, {44, 1, 26}, {64, 2, 18}, {86, 2, 24}, {108, 4, 16}};
    private static final int[] EXP = new int[512], LOG = new int[256];
    static {
        for (int i = 0, x = 1; i < 255; i++) { EXP[i] = EXP[i + 255] = x; LOG[x] = i; x <<= 1; if (x > 255) x ^= 0x11d; }
    }
    private QrCode() { }

    /** Dark modules, rows from the top. Null when the text is too long. */
    public static boolean[][] of(String text) {
        byte[] in = text.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        int size = 0;
        while (size < SIZES.length && SIZES[size][0] < in.length + 2) size++;
        if (size == SIZES.length) return null;
        byte[] words = words(in, SIZES[size]);
        boolean[][] best = null;
        int low = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] m = draw(size + 1, words, mask);
            int bad = penalty(m);
            if (bad < low) { low = bad; best = m; }
        }
        return best;
    }

    private static byte[] words(byte[] in, int[] size) {
        byte[] data = new byte[size[0]];
        int bit = 0;
        bit = put(data, bit, 4, 4); bit = put(data, bit, in.length, 8);
        for (byte b : in) bit = put(data, bit, b & 255, 8);
        int used = Math.min(data.length, (bit + 4 + 7) / 8);
        for (int i = used, k = 0; i < data.length; i++, k++) data[i] = (byte) (k % 2 == 0 ? 0xec : 0x11);
        int blocks = size[1], each = size[0] / blocks, more = size[2];
        byte[] out = new byte[size[0] + blocks * more];
        int[] g = generator(more);
        for (int b = 0; b < blocks; b++) {
            int[] rest = new int[more];
            for (int i = 0; i < each; i++) {
                int v = data[b * each + i] & 255, f = v ^ rest[0];
                out[i * blocks + b] = (byte) v;
                System.arraycopy(rest, 1, rest, 0, more - 1); rest[more - 1] = 0;
                if (f != 0) for (int k = 0; k < more; k++) rest[k] ^= EXP[(LOG[f] + LOG[g[k]]) % 255];
            }
            for (int k = 0; k < more; k++) out[size[0] + k * blocks + b] = (byte) rest[k];
        }
        return out;
    }
    private static int put(byte[] to, int at, int value, int bits) {
        for (int i = bits - 1; i >= 0; i--, at++) if ((value >> i & 1) != 0) to[at / 8] |= (byte) (0x80 >> at % 8);
        return at;
    }
    /** Without the leading one. */
    private static int[] generator(int degree) {
        int[] g = new int[degree];
        g[degree - 1] = 1;
        for (int i = 0, root = 1; i < degree; i++) {
            for (int k = 0; k < degree; k++) { g[k] = times(g[k], root); if (k + 1 < degree) g[k] ^= g[k + 1]; }
            root = times(root, 2);
        }
        return g;
    }
    private static int times(int a, int b) { return a == 0 || b == 0 ? 0 : EXP[LOG[a] + LOG[b]]; }

    private static boolean[][] draw(int version, byte[] words, int mask) {
        int n = 17 + 4 * version;
        boolean[][] dark = new boolean[n][n], fixed = new boolean[n][n];
        for (int i = 0; i < n; i++) { set(dark, fixed, 6, i, i % 2 == 0); set(dark, fixed, i, 6, i % 2 == 0); }
        finder(dark, fixed, 3, 3); finder(dark, fixed, 3, n - 4); finder(dark, fixed, n - 4, 3);
        if (version > 1) { int c = n - 7; for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) set(dark, fixed, c + y, c + x, Math.max(Math.abs(x), Math.abs(y)) != 1); }
        // Which correction and mask, protected by its own code.
        int format = mask, rest = format;
        for (int i = 0; i < 10; i++) rest = rest << 1 ^ (rest >> 9) * 0x537;
        int bits = (format << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (bits >> i & 1) != 0;
            if (i < 6) set(dark, fixed, i, 8, on); else if (i < 8) set(dark, fixed, i + 1, 8, on); else if (i == 8) set(dark, fixed, 8, 7, on); else set(dark, fixed, 8, 14 - i, on);
            if (i < 8) set(dark, fixed, 8, n - 1 - i, on); else set(dark, fixed, n - 15 + i, 8, on);
        }
        set(dark, fixed, n - 8, 8, true);
        int at = 0;
        for (int right = n - 1; right > 0; right -= 2) {
            if (right == 6) right = 5;
            boolean up = (right + 1 & 2) == 0;
            for (int i = 0; i < n; i++) for (int j = 0; j < 2; j++) {
                int x = right - j, y = up ? n - 1 - i : i;
                if (fixed[y][x]) continue;
                boolean on = at < words.length * 8 && (words[at / 8] >> 7 - at % 8 & 1) != 0;
                at++;
                dark[y][x] = on ^ masked(mask, x, y);
            }
        }
        return dark;
    }
    private static void set(boolean[][] dark, boolean[][] fixed, int y, int x, boolean on) { dark[y][x] = on; fixed[y][x] = true; }
    private static void finder(boolean[][] dark, boolean[][] fixed, int cy, int cx) {
        for (int y = -4; y <= 4; y++) for (int x = -4; x <= 4; x++) {
            int r = Math.max(Math.abs(x), Math.abs(y)), py = cy + y, px = cx + x;
            if (py >= 0 && px >= 0 && py < dark.length && px < dark.length) set(dark, fixed, py, px, r != 2 && r != 4);
        }
    }
    private static boolean masked(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            default: return ((x + y) % 2 + x * y % 3) % 2 == 0;
        }
    }
    /** Patterns that confuse a camera count against a mask. */
    private static int penalty(boolean[][] m) {
        int n = m.length, sum = 0, dark = 0;
        for (int way = 0; way < 2; way++) for (int a = 0; a < n; a++) {
            int run = 0, history = 0;
            boolean last = false;
            for (int b = 0; b < n; b++) {
                boolean on = way == 0 ? m[a][b] : m[b][a];
                run = b > 0 && on == last ? run + 1 : 1; last = on;
                if (run == 5) sum += 3; else if (run > 5) sum++;
                history = (history << 1 | (on ? 1 : 0)) & 0x7ff;
                if (b >= 10 && (history == 0x5d0 || history == 0x05d)) sum += 40;
            }
        }
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            if (m[y][x]) dark++;
            if (x + 1 < n && y + 1 < n && m[y][x] == m[y][x + 1] && m[y][x] == m[y + 1][x] && m[y][x] == m[y + 1][x + 1]) sum += 3;
        }
        return sum + Math.abs(dark * 20 - n * n * 10) / (n * n) * 10;
    }
}
