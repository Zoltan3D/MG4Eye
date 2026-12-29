package com.drivehub.kamera.birdseye;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Plays recordings back as if the four cameras were live, so the 3D view works on them. The recorder keeps every
 * camera whole, in one picture: front and rear above, left and right below.
 */
final class ReplaySource implements MosaicRenderer.Frames {
    /** Upper left corner of the left, right, front and rear camera. */
    private static final int[][] CELL = {{0, 480}, {720, 480}, {0, 0}, {720, 0}};
    private static final long SHOW_EVERY_US = 60_000;
    private final File[] files;
    private final double[] begins;
    private final double length;
    private final byte[][][] picture = new byte[2][4][720 * 480 * 2];
    private int front;
    private volatile long stampUs = 1;
    private volatile double position, seek = -1;
    private volatile boolean playing = true, closed;
    volatile String error;
    private final Thread thread;

    /** @param seconds length of every file */
    ReplaySource(File[] files, double[] seconds, double start) {
        this.files = files;
        begins = new double[files.length];
        double sum = 0;
        for (int i = 0; i < files.length; i++) { begins[i] = sum; sum += seconds[i]; }
        length = sum;
        seek = Math.max(0, Math.min(sum - 0.1, start));
        position = seek;
        thread = new Thread(this::run, "Replay");
        thread.start();
    }
    double length() { return length; }
    double position() { return position; }
    boolean playing() { return playing; }
    void play(boolean on) { if (on && position > length - 0.3) seek(0); playing = on; synchronized (this) { notifyAll(); } }
    void seek(double to) { seek = Math.max(0, Math.min(length - 0.1, to)); position = seek; synchronized (this) { notifyAll(); } }
    void close() { closed = true; thread.interrupt(); }

    // ---- renderer ----
    @Override public long copy(int camera, ByteBuffer destination, long afterUs) {
        long now = clockUs(), stamp = stampUs;
        // A paused picture is still the picture to show: keep it fresh.
        if (stamp <= afterUs && now - afterUs < 150_000 || stamp == 1) return 0;
        synchronized (picture) { destination.put(picture[front][camera]); }
        return Math.max(stamp, now);
    }
    @Override public long clockUs() { return System.nanoTime() / 1000; }
    @Override public boolean allowed() { return !closed; }

    // ---- decoder ----
    private void run() {
        int file = 0;
        while (!closed) {
            double from = seek >= 0 ? seek : begins[file];
            if (seek >= 0) { file = 0; while (file + 1 < files.length && begins[file + 1] <= from) file++; seek = -1; }
            try { if (!play(file, from - begins[file])) continue; }
            catch (InterruptedException stop) { if (closed) return; continue; }
            catch (IOException | RuntimeException broken) { Log.w("Replay", files[file].getName(), broken); if (files.length == 1) { error = String.valueOf(broken.getMessage()); return; } }
            if (seek >= 0) continue;
            if (file + 1 < files.length) file++;
            else { playing = false; try { synchronized (this) { while (seek < 0 && !closed) wait(); } } catch (InterruptedException stop) { } }
        }
    }
    /** @return false when interrupted by a seek */
    private boolean play(int index, double from) throws IOException, InterruptedException {
        MediaExtractor in = new MediaExtractor();
        MediaCodec codec = null;
        try {
            in.setDataSource(files[index].getAbsolutePath());
            MediaFormat format = null;
            for (int i = 0; i < in.getTrackCount() && format == null; i++) {
                MediaFormat f = in.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("video/")) { format = f; in.selectTrack(i); }
            }
            if (format == null) throw new IOException("No video in file");
            if (format.getInteger(MediaFormat.KEY_WIDTH) < 1440 || format.getInteger(MediaFormat.KEY_HEIGHT) < 960) throw new IOException("Not a four camera recording");
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            in.seekTo((long) (from * 1e6), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean fed = false, first = true;
            long clock = 0, base = 0, shown = Long.MIN_VALUE;
            while (!closed) {
                if (seek >= 0) return false;
                if (!playing && !first) { synchronized (this) { while (!playing && seek < 0 && !closed) wait(); } clock = 0; continue; }
                if (!fed) {
                    int at = codec.dequeueInputBuffer(5000);
                    if (at >= 0) {
                        int size = in.readSampleData(codec.getInputBuffer(at), 0);
                        if (size < 0) { codec.queueInputBuffer(at, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else { codec.queueInputBuffer(at, 0, size, in.getSampleTime(), 0); in.advance(); }
                    }
                }
                int at = codec.dequeueOutputBuffer(info, 5000);
                if (at < 0) continue;
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                double second = info.presentationTimeUs / 1e6;
                if (info.size > 0 && second >= from - 0.05) {
                    if (clock == 0) { clock = clockUs(); base = info.presentationTimeUs; }
                    long wait = clock + info.presentationTimeUs - base - clockUs();
                    if (wait > 2000) Thread.sleep(wait / 1000);
                    // The head unit cannot convert every picture in time; sixteen a second are enough to follow somebody.
                    if (first || info.presentationTimeUs - shown >= SHOW_EVERY_US) {
                        Image image = codec.getOutputImage(at);
                        if (image != null) { show(image); shown = info.presentationTimeUs; }
                    }
                    if (seek < 0) position = begins[index] + second;
                    first = false;
                }
                codec.releaseOutputBuffer(at, false);
                if (end) return true;
            }
            return false;
        } finally {
            if (codec != null) { try { codec.stop(); } catch (RuntimeException dead) { } codec.release(); }
            in.release();
        }
    }

    private final byte[] y = new byte[720], u = new byte[1440], v = new byte[1440];
    private void show(Image image) {
        int back = 1 - front;
        split(image, picture[back], y, u, v);
        synchronized (picture) { front = back; }
        stampUs = clockUs();
    }
    /** Takes the four cameras out of one recorded picture. */
    static void split(Image image, byte[][] into, byte[] y, byte[] u, byte[] v) {
        Image.Plane[] p = image.getPlanes();
        ByteBuffer by = p[0].getBuffer(), bu = p[1].getBuffer(), bv = p[2].getBuffer();
        int sy = p[0].getRowStride(), su = p[1].getRowStride(), step = p[1].getPixelStride();
        for (int k = 0; k < 4; k++) {
            byte[] out = into[k];
            for (int row = 0; row < 480; row++) {
                int line = CELL[k][1] + row, x = CELL[k][0], o = row * 1440;
                by.position(line * sy + x); by.get(y, 0, 720);
                if ((row & 1) == 0) {
                    int from = line / 2 * su + x / 2 * step, n = 359 * step + 1;
                    bu.position(from); bu.get(u, 0, n);
                    bv.position(from); bv.get(v, 0, n);
                }
                for (int i = 0, c = 0; i < 720; i += 2, c += step) { out[o++] = u[c]; out[o++] = y[i]; out[o++] = v[c]; out[o++] = y[i + 1]; }
            }
        }
    }
}
