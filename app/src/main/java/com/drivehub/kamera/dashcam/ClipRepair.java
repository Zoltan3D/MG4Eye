package com.drivehub.kamera.dashcam;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * A recording cut short (stick pulled out, power gone) has all its pictures but not the table saying where they are,
 * and no player opens it. The table is worked out again from the pictures themselves; how they were coded comes from
 * a finished recording of the same camera. Nothing is copied: the table is added at the end of the same file.
 */
public final class ClipRepair {
    /** How the pictures are coded, and how long one stays, from a finished recording. */
    static final class Model {
        byte[] stsd; int width, height; double seconds;
    }
    private static final int CLOCK = 90000, FEW = 5, BIGGEST = 4 << 20;

    private ClipRepair() { }

    /** True for an MP4 with pictures and no table. Reads a few bytes only. */
    public static boolean broken(File clip) {
        try (RandomAccessFile in = new RandomAccessFile(clip, "r")) { return find(in, "moov") == null && data(in) != null; }
        catch (IOException gone) { return false; }
    }

    /** @param like finished recordings, the likeliest first @param kept what {@link #learn} wrote earlier, or null */
    public static boolean repair(File clip, File[] like, File kept) {
        Model model = null;
        for (File f : like) { try { model = read(f); } catch (IOException other) { continue; } if (model != null) break; }
        if (model == null && kept != null) try { model = load(kept); } catch (IOException none) { return false; }
        if (model == null) return false;
        long changed = clip.lastModified();
        try (RandomAccessFile file = new RandomAccessFile(clip, "rw")) {
            long[] data = data(file);
            if (data == null || find(file, "moov") != null) return false;
            Pictures p = pictures(file, data[1]);
            if (p.count < FEW) return false;
            byte[] table = table(model, p);
            file.setLength(p.end);
            file.seek(p.end);
            file.write(table);
            file.getFD().sync();
            // Last of all, the length in front of the pictures: until then the file still counts as cut short.
            file.seek(data[0]);
            if (data[1] - data[0] == 16) { file.seek(data[0] + 8); file.writeLong(p.end - data[0]); }
            else file.writeInt((int) (p.end - data[0]));
            file.getFD().sync();
        } catch (IOException | RuntimeException failure) { return false; }
        clip.setLastModified(changed);
        return true;
    }

    /** Keeps what is needed to repair the next one, for the day no finished recording is left. */
    public static void learn(File clip, File kept) {
        try {
            Model m = read(clip);
            if (m == null) return;
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(all);
            out.writeInt(m.width); out.writeInt(m.height); out.writeDouble(m.seconds); out.writeInt(m.stsd.length); out.write(m.stsd);
            if (kept.length() == all.size() && Arrays.equals(Files.readAllBytes(kept.toPath()), all.toByteArray())) return;
            try (FileOutputStream to = new FileOutputStream(kept)) { to.write(all.toByteArray()); }
        } catch (IOException notNow) { /* only a spare */ }
    }
    private static Model load(File kept) throws IOException {
        try (java.io.DataInputStream in = new java.io.DataInputStream(Files.newInputStream(kept.toPath()))) {
            Model m = new Model();
            m.width = in.readInt(); m.height = in.readInt(); m.seconds = in.readDouble();
            int n = in.readInt();
            if (n < 16 || n > 4096) return null;
            m.stsd = new byte[n]; in.readFully(m.stsd);
            return m;
        }
    }

    // ---- reading ----
    /** Start and end of a top-level part, or null. */
    private static long[] find(RandomAccessFile in, String type) throws IOException {
        long at = 0, end = in.length();
        byte[] h = new byte[16];
        while (at + 8 <= end) {
            in.seek(at); in.readFully(h, 0, (int) Math.min(16, end - at));
            long n = size(h), head = n == 1 ? 16 : 8;
            if (n == 1) n = at + 16 <= end ? wide(h) : 0;
            boolean it = is(h, 4, type);
            if (n < head || at + n > end) return null;
            if (it) return new long[]{at + head, at + n};
            at += n;
        }
        return null;
    }
    /** Where the pictures' part starts, and where the first picture does. */
    private static long[] data(RandomAccessFile in) throws IOException {
        long at = 0, end = in.length();
        byte[] h = new byte[16];
        for (int i = 0; i < 8 && at + 16 <= end; i++) {
            in.seek(at); in.readFully(h);
            long n = size(h);
            if (is(h, 4, "mdat")) return new long[]{at, at + (n == 1 ? 16 : 8)};
            if (n == 1) n = wide(h);
            if (n < 8 || !is(h, 4, "ftyp") && !is(h, 4, "free") && !is(h, 4, "skip") && !is(h, 4, "wide")) return null;
            at += n;
        }
        return null;
    }
    static Model read(File clip) throws IOException {
        byte[] moov;
        try (RandomAccessFile in = new RandomAccessFile(clip, "r")) {
            long[] at = find(in, "moov");
            if (at == null || at[1] - at[0] > BIGGEST) return null;
            moov = new byte[(int) (at[1] - at[0])];
            in.seek(at[0]); in.readFully(moov);
        }
        for (int[] trak = inside(moov, 0, moov.length, "trak"); trak != null; trak = inside(moov, trak[1], moov.length, "trak")) {
            int[] mdia = inside(moov, trak[0], trak[1], "mdia");
            if (mdia == null) continue;
            int[] mdhd = inside(moov, mdia[0], mdia[1], "mdhd"), minf = inside(moov, mdia[0], mdia[1], "minf");
            int[] stbl = minf == null ? null : inside(moov, minf[0], minf[1], "stbl");
            int[] stsd = stbl == null ? null : inside(moov, stbl[0], stbl[1], "stsd"), stsz = stbl == null ? null : inside(moov, stbl[0], stbl[1], "stsz");
            if (mdhd == null || stsd == null || stsz == null || stsd[1] - stsd[0] < 60 || !is(moov, stsd[0] + 12, "avc1")) continue;
            boolean wide = moov[mdhd[0]] == 1;
            double clock = u32(moov, mdhd[0] + (wide ? 20 : 12)), length = wide ? u32(moov, mdhd[0] + 24) * 4294967296.0 + u32(moov, mdhd[0] + 28) : u32(moov, mdhd[0] + 16);
            long pictures = u32(moov, stsz[0] + 8);
            if (clock < 1 || pictures < 2) continue;
            Model m = new Model();
            m.stsd = Arrays.copyOfRange(moov, stsd[0] - 8, stsd[1]);
            m.width = u16(moov, stsd[0] + 8 + 32); m.height = u16(moov, stsd[0] + 8 + 34);
            m.seconds = Math.max(1 / 60.0, Math.min(0.5, length / clock / pictures));
            return m;
        }
        return null;
    }
    private static int[] inside(byte[] b, int from, int to, String type) {
        while (from + 8 <= to) {
            long n = u32(b, from);
            if (n < 8 || from + n > to) return null;
            if (is(b, from + 4, type)) return new int[]{from + 8, (int) (from + n)};
            from += (int) n;
        }
        return null;
    }

    static final class Pictures {
        long[] at = new long[1024]; int[] size = new int[1024]; boolean[] whole = new boolean[1024];
        int count; long end;
        void add(long from, long to, boolean key) {
            if (count == at.length) { at = Arrays.copyOf(at, count * 2); size = Arrays.copyOf(size, count * 2); whole = Arrays.copyOf(whole, count * 2); }
            at[count] = from; size[count] = (int) (to - from); whole[count++] = key; end = to;
        }
    }
    /** One picture is one or more pieces, each with its length in front. A damaged stretch is left out up to the next whole picture. */
    private static Pictures pictures(RandomAccessFile in, long from) throws IOException {
        Pictures p = new Pictures();
        long end = in.length(), at = from, start = -1;
        boolean open = false, key = false, waiting = true;
        byte[] h = new byte[6];
        while (at + 6 <= end) {
            in.seek(at); in.readFully(h);
            int kind = piece(h, end - at);
            if (kind == 0) {
                // Cut off here, never written or overwritten.
                if (open) p.add(start, at, key);
                open = false;
                waiting = true; start = -1;
                at = next(in, at + 1, end);
                if (at < 0) break;
                continue;
            }
            long n = u32(h, 0) + 4;
            boolean picture = kind == 1 || kind == 5, first = picture && (h[5] & 0x80) != 0;
            // Anything that is not part of a picture belongs to the one after it.
            if (open && (first || !picture)) { p.add(start, at, key); open = false; start = -1; }
            if (start < 0) { start = at; key = false; }
            if (picture) {
                if (kind == 5) key = true;
                if (waiting && kind != 5) { start = -1; at += n; continue; }
                waiting = false; open = true;
            }
            at += n;
        }
        if (open && at <= end) p.add(start, at, key);
        return p;
    }
    /** Kind of the piece starting here, or 0 when this is none. */
    private static int piece(byte[] h, long room) {
        long n = u32(h, 0);
        int kind = h[4] & 31;
        if (n < 2 || n > BIGGEST || n + 4 > room || (h[4] & 0x80) != 0) return 0;
        return kind == 1 || kind == 5 || kind >= 6 && kind <= 9 ? kind : 0;
    }
    private static long next(RandomAccessFile in, long at, long end) throws IOException {
        byte[] b = new byte[1 << 16], h = new byte[6];
        for (; at + 6 <= end; at += b.length - 5) {
            in.seek(at);
            int n = (int) Math.min(b.length, end - at);
            in.readFully(b, 0, n);
            for (int i = 0; i + 6 <= n; i++) {
                if ((b[i + 4] & 0x9f) != 5 || (b[i + 5] & 0x80) == 0 || b[i] != 0) continue;
                System.arraycopy(b, i, h, 0, 6);
                long here = at + i;
                if (piece(h, end - here) != 5) continue;
                // One could be chance, three in a row are not.
                int good = 1;
                for (long then = here + u32(h, 0) + 4; good < 4 && then + 6 <= end; good++) { in.seek(then); in.readFully(h); if (piece(h, end - then) == 0) break; then += u32(h, 0) + 4; }
                if (good >= 4) return here;
            }
        }
        return -1;
    }

    // ---- writing ----
    private static byte[] table(Model m, Pictures p) throws IOException {
        int each = (int) Math.round(m.seconds * CLOCK), keys = 0;
        long length = (long) each * p.count;
        for (int i = 0; i < p.count; i++) if (p.whole[i]) keys++;
        boolean far = p.end > 0xffffffffL;
        Box stts = new Box("stts", 0); stts.o.writeInt(1); stts.o.writeInt(p.count); stts.o.writeInt(each);
        Box stss = new Box("stss", 0); stss.o.writeInt(keys); for (int i = 0; i < p.count; i++) if (p.whole[i]) stss.o.writeInt(i + 1);
        Box stsz = new Box("stsz", 0); stsz.o.writeInt(0); stsz.o.writeInt(p.count); for (int i = 0; i < p.count; i++) stsz.o.writeInt(p.size[i]);
        Box stsc = new Box("stsc", 0); stsc.o.writeInt(1); stsc.o.writeInt(1); stsc.o.writeInt(1); stsc.o.writeInt(1);
        Box stco = new Box(far ? "co64" : "stco", 0); stco.o.writeInt(p.count); for (int i = 0; i < p.count; i++) if (far) stco.o.writeLong(p.at[i]); else stco.o.writeInt((int) p.at[i]);
        Box stbl = new Box("stbl"); stbl.o.write(m.stsd); stbl.add(stts, stss, stsz, stsc, stco);
        Box url = new Box("url ", 1), dref = new Box("dref", 0), dinf = new Box("dinf"); dref.o.writeInt(1); dref.add(url); dinf.add(dref);
        Box vmhd = new Box("vmhd", 1); vmhd.o.writeLong(0);
        Box minf = new Box("minf"); minf.add(vmhd, dinf, stbl);
        Box hdlr = new Box("hdlr", 0); hdlr.o.writeInt(0); hdlr.o.writeBytes("vide"); hdlr.o.write(new byte[12]); hdlr.o.writeBytes("VideoHandle\0");
        Box mdhd = new Box("mdhd", 0); mdhd.o.writeLong(0); mdhd.o.writeInt(CLOCK); mdhd.o.writeInt((int) length); mdhd.o.writeInt(0x55c40000);
        Box mdia = new Box("mdia"); mdia.add(mdhd, hdlr, minf);
        long ms = Math.round(length * 1000.0 / CLOCK);
        Box tkhd = new Box("tkhd", 7); tkhd.o.writeLong(0); tkhd.o.writeInt(1); tkhd.o.writeInt(0); tkhd.o.writeInt((int) ms); tkhd.o.write(new byte[16]); matrix(tkhd.o); tkhd.o.writeInt(m.width << 16); tkhd.o.writeInt(m.height << 16);
        Box trak = new Box("trak"); trak.add(tkhd, mdia);
        Box mvhd = new Box("mvhd", 0); mvhd.o.writeLong(0); mvhd.o.writeInt(1000); mvhd.o.writeInt((int) ms); mvhd.o.writeInt(0x10000); mvhd.o.writeShort(0x100); mvhd.o.write(new byte[10]); matrix(mvhd.o); mvhd.o.write(new byte[24]); mvhd.o.writeInt(2);
        Box moov = new Box("moov"); moov.add(mvhd, trak);
        return moov.bytes();
    }
    private static void matrix(DataOutputStream o) throws IOException { int[] m = {0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000}; for (int v : m) o.writeInt(v); }
    private static final class Box {
        final ByteArrayOutputStream all = new ByteArrayOutputStream();
        final DataOutputStream o = new DataOutputStream(all);
        Box(String type) throws IOException { o.writeInt(0); o.writeBytes(type); }
        Box(String type, int flags) throws IOException { this(type); o.writeInt(flags); }
        void add(Box... inner) throws IOException { for (Box b : inner) o.write(b.bytes()); }
        byte[] bytes() { byte[] b = all.toByteArray(); int n = b.length; b[0] = (byte) (n >>> 24); b[1] = (byte) (n >>> 16); b[2] = (byte) (n >>> 8); b[3] = (byte) n; return b; }
    }

    private static boolean is(byte[] b, int at, String type) { for (int i = 0; i < 4; i++) if (at + i >= b.length || b[at + i] != type.charAt(i)) return false; return true; }
    private static long size(byte[] h) { return u32(h, 0); }
    private static long wide(byte[] h) { return u32(h, 8) << 32 | u32(h, 12); }
    private static int u16(byte[] b, int i) { return (b[i] & 255) << 8 | b[i + 1] & 255; }
    private static long u32(byte[] b, int i) { return (b[i] & 255L) << 24 | (b[i + 1] & 255) << 16 | (b[i + 2] & 255) << 8 | b[i + 3] & 255; }
}
