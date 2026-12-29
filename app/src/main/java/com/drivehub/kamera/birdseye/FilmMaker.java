package com.drivehub.kamera.birdseye;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.util.Log;
import android.view.Surface;
import com.drivehub.kamera.fun.DriveTrace;
import com.drivehub.kamera.helper.vehiclesensors.VehicleSpeedReader;
import com.drivehub.kamera.mosaic.AndroidPainter;
import com.drivehub.kamera.mosaic.MosaicChrome;
import com.drivehub.kamera.mosaic.TileKind;
import com.drivehub.kamera.mosaic.Tune;
import com.drivehub.kamera.steering.GuidelineWidth;
import com.drivehub.kamera.steering.SteeringModel;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Turns a drive into a short film in fast motion, drawn in the look that was on the screen. One at a time, on a thread
 * of its own, and only while the car stands: driving, recording and the live picture always come first.
 */
final class FilmMaker implements MosaicRenderer.Frames {
    private static final int WIDTH = 1280, HEIGHT = 720, FPS = 24, SECONDS = 30, BITS = 5_000_000, SLOWEST = 4;
    private static final int EGL_RECORDABLE = 0x3142;
    private static volatile FilmMaker running;
    /** What to tell the driver, once: 1 finished, 2 failed, 3 no stick. */
    private static volatile int news;

    private final Context context;
    private final File[] files;
    private final double[] seconds, begins;
    private final double length;
    private final TileKind kind;
    private final MosaicRenderer renderer;
    private final byte[][] picture = new byte[4][720 * 480 * 2];
    private final byte[] y = new byte[720], u = new byte[1440], v = new byte[1440];
    private volatile long stamp;
    private volatile float share;
    private volatile boolean waits;

    /** @return false while another film is being made */
    static synchronized boolean start(Context context, File[] files, double[] seconds, TileKind kind, float[] orbit, Tune tune, BirdseyeCarColor color, MosaicRenderer.Surroundings around) {
        if (running != null || around == null) return false;
        FilmMaker f = new FilmMaker(context.getApplicationContext(), files, seconds, kind);
        f.renderer.setTune(tune); f.renderer.setCarColor(color); f.renderer.setSurroundings(around);
        f.renderer.orbit.set(orbit[0], orbit[1], orbit[2]);
        news = 0; running = f;
        Thread t = new Thread(f::run, "FilmMaker");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
        return true;
    }
    /** 0 to 1, or -1 when nothing is being made. */
    static float share() { FilmMaker f = running; return f == null ? -1 : f.share; }
    static boolean waiting() { FilmMaker f = running; return f != null && f.waits; }
    static int news() { int n = news; news = 0; return n; }

    private FilmMaker(Context context, File[] files, double[] seconds, TileKind kind) {
        this.context = context; this.files = files; this.seconds = seconds; this.kind = kind;
        begins = new double[files.length];
        double sum = 0;
        for (int i = 0; i < files.length; i++) { begins[i] = sum; sum += seconds[i]; }
        length = sum;
        renderer = new MosaicRenderer(this);
        renderer.setGuides(false, GuidelineWidth.DEFAULT_MM);
        renderer.setPlan(new MosaicRenderer.Plan(new TileKind[]{kind}, new int[][]{{0, 0, WIDTH, HEIGHT}}, false));
    }

    @Override public long copy(int camera, ByteBuffer destination, long afterUs) { if (stamp <= afterUs) return 0; destination.put(picture[camera]); return stamp; }
    @Override public long clockUs() { return System.nanoTime() / 1000; }
    @Override public boolean allowed() { return true; }

    private void run() {
        File work = new File(context.getCacheDir(), "film.mp4");
        try {
            work.delete();
            renderer.setModel(RivelaAssets.model(context.getAssets()));
            make(work);
            news = Album.add(context, work) != null ? 1 : 3;
        } catch (InterruptedException stop) { news = 2; }
        catch (Exception | OutOfMemoryError | LinkageError failed) { Log.w("FilmMaker", "No film", failed); com.drivehub.kamera.dev.DevRuntimeLog.add("Film", String.valueOf(failed)); news = 2; }
        finally { work.delete(); running = null; }
    }

    private void make(File to) throws IOException, InterruptedException {
        double speed = Math.max(SLOWEST, length / SECONDS);
        int count = (int) Math.max(FPS, Math.floor(length / speed * FPS));
        MediaCodec encoder = null;
        MediaMuxer muxer = null;
        Surface surface = null;
        Screen screen = null;
        Clip clip = new Clip();
        try {
            MediaFormat f = MediaFormat.createVideoFormat("video/avc", WIDTH, HEIGHT);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_BIT_RATE, BITS); f.setInteger(MediaFormat.KEY_FRAME_RATE, FPS); f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            encoder = MediaCodec.createEncoderByType("video/avc");
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = encoder.createInputSurface();
            screen = new Screen(surface);
            encoder.start();
            muxer = new MediaMuxer(to.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            renderer.onSurfaceCreated(null, null);
            renderer.onSurfaceChanged(null, WIDTH, HEIGHT);
            Dials dials = kind == TileKind.GAME ? new Dials() : null;
            SteeringModel wheel = new SteeringModel();
            int[] track = {-1};
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int shown = 0;
            for (int n = 0; n < count; n++) {
                while (VehicleSpeedReader.readSpeedKmhOrNaN() > 1) { waits = true; Thread.sleep(1000); }
                waits = false;
                double at = Math.min(length - 0.05, n * speed / FPS);
                int file = 0;
                while (file + 1 < files.length && begins[file + 1] <= at) file++;
                share = n / (float) count;
                if (!clip.show(file, at - begins[file], speed / FPS)) continue;
                stamp = clockUs();
                float[] now = clip.trace == null ? null : clip.trace.at(clip.began + Math.round((at - begins[file]) * 1000));
                renderer.setSpeedKmh(now == null ? 0 : Math.max(-60, Math.min(60, now[0])));
                if (now != null) renderer.steering.setSolution(wheel.solve(now[1]), false);
                // The ball turns once, the 3D view a little; the rest keeps still.
                if (kind == TileKind.PLANET) renderer.orbit.turn(360f / count); else if (kind == TileKind.ORBIT) renderer.orbit.turn(70f / count);
                renderer.onDrawFrame(null);
                if (renderer.error != null) throw new IOException(renderer.error);
                if (dials != null) dials.draw(now == null ? Float.NaN : now[0], now == null ? 0 : Math.round(now[2]));
                screen.show(shown++ * 1_000_000_000L / FPS);
                drain(encoder, muxer, track, info, false);
            }
            if (shown < FPS / 2) throw new IOException("No pictures in these clips");
            encoder.signalEndOfInputStream();
            drain(encoder, muxer, track, info, true);
            muxer.stop();
        } finally {
            clip.close();
            if (screen != null) screen.close();
            if (surface != null) surface.release();
            if (encoder != null) { try { encoder.stop(); } catch (RuntimeException dead) { } encoder.release(); }
            if (muxer != null) try { muxer.release(); } catch (RuntimeException empty) { }
        }
    }

    private static void drain(MediaCodec encoder, MediaMuxer muxer, int[] track, MediaCodec.BufferInfo info, boolean end) throws IOException {
        long limit = System.nanoTime() + 5_000_000_000L;
        while (true) {
            int at = encoder.dequeueOutputBuffer(info, end ? 10_000 : 0);
            if (at == MediaCodec.INFO_TRY_AGAIN_LATER) { if (!end) return; if (System.nanoTime() > limit) throw new IOException("Encoder stuck"); continue; }
            if (at == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track[0] = muxer.addTrack(encoder.getOutputFormat()); muxer.start(); continue; }
            if (at < 0) continue;
            ByteBuffer data = encoder.getOutputBuffer(at);
            if (data != null && info.size > 0 && track[0] >= 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) { data.position(info.offset); data.limit(info.offset + info.size); muxer.writeSampleData(track[0], data, info); }
            encoder.releaseOutputBuffer(at, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
        }
    }

    /** One recording at a time, read picture by picture. */
    private final class Clip {
        private MediaExtractor in;
        private MediaCodec codec;
        private int file = -1;
        private double position;
        private boolean fed, done, broken;
        DriveTrace trace;
        long began;

        /** @param step seconds between two pictures of the film */
        boolean show(int wanted, double at, double step) throws InterruptedException {
            try {
                if (wanted != file) open(wanted);
                if (broken) return false;
                boolean jump = position < 0 || at - position > 1.5;
                if (jump) { in.seekTo((long) (at * 1e6), MediaExtractor.SEEK_TO_PREVIOUS_SYNC); codec.flush(); fed = done = false; }
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                long limit = System.nanoTime() + 4_000_000_000L;
                while (!done && System.nanoTime() < limit) {
                    if (!fed) {
                        int slot = codec.dequeueInputBuffer(5000);
                        if (slot >= 0) {
                            int size = in.readSampleData(codec.getInputBuffer(slot), 0);
                            if (size < 0) { codec.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                            else { codec.queueInputBuffer(slot, 0, size, in.getSampleTime(), 0); in.advance(); }
                        }
                    }
                    int slot = codec.dequeueOutputBuffer(info, 5000);
                    if (slot < 0) continue;
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true;
                    double second = info.presentationTimeUs / 1e6;
                    // Far apart, the nearest whole picture is good enough and much quicker.
                    boolean good = info.size > 0 && (second >= at - 0.03 || jump && step > 1);
                    if (good) { Image image = codec.getOutputImage(slot); if (image != null) ReplaySource.split(image, picture, y, u, v); else good = false; }
                    codec.releaseOutputBuffer(slot, false);
                    if (good) { position = Math.max(second, at - 0.03); return true; }
                }
                return false;
            } catch (IOException | RuntimeException damaged) { Log.w("FilmMaker", files[wanted].getName(), damaged); release(); broken = true; return false; }
        }
        private void open(int next) throws IOException {
            release();
            file = next; broken = false; position = -1; fed = done = false;
            began = VideoLibrary.start(files[next]); trace = VideoLibrary.trace(context, files[next]);
            in = new MediaExtractor();
            in.setDataSource(files[next].getAbsolutePath());
            MediaFormat format = null;
            for (int i = 0; i < in.getTrackCount() && format == null; i++) { MediaFormat f = in.getTrackFormat(i); if (f.getString(MediaFormat.KEY_MIME).startsWith("video/")) { format = f; in.selectTrack(i); } }
            if (format == null || format.getInteger(MediaFormat.KEY_WIDTH) < 1440 || format.getInteger(MediaFormat.KEY_HEIGHT) < 960) throw new IOException("Not a four camera recording");
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
        }
        private void release() {
            if (codec != null) { try { codec.stop(); } catch (RuntimeException dead) { } codec.release(); codec = null; }
            if (in != null) { in.release(); in = null; }
        }
        void close() { release(); }
    }

    /** Off-screen drawing straight into the encoder. */
    private static final class Screen {
        private final EGLDisplay display;
        private final EGLContext context;
        private final EGLSurface surface;
        Screen(Surface to) throws IOException {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) throw new IOException("No EGL");
            EGLConfig config = null;
            for (int samples : new int[]{4, 0}) {
                int[] want = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL_RECORDABLE, 1,
                        EGL14.EGL_SAMPLE_BUFFERS, samples > 0 ? 1 : 0, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE};
                EGLConfig[] found = new EGLConfig[1];
                int[] n = new int[1];
                if (config == null && EGL14.eglChooseConfig(display, want, 0, found, 0, 1, n, 0) && n[0] > 0) config = found[0];
            }
            if (config == null) throw new IOException("No EGL configuration");
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            surface = EGL14.eglCreateWindowSurface(display, config, to, new int[]{EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) throw new IOException("EGL " + EGL14.eglGetError());
        }
        void show(long nanos) throws IOException {
            EGLExt.eglPresentationTimeANDROID(display, surface, nanos);
            if (!EGL14.eglSwapBuffers(display, surface)) throw new IOException("EGL " + EGL14.eglGetError());
        }
        void close() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, surface); EGL14.eglDestroyContext(display, context);
            // The display itself is shared with the live picture: only this thread lets go of it.
            EGL14.eglReleaseThread();
        }
    }

    /** The dials of the game, painted like on the screen and laid over the film. */
    private static final class Dials {
        private static final int W = MosaicChrome.DIALS_WIDTH, H = MosaicChrome.DIALS_HEIGHT;
        private final Bitmap bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        private final Canvas canvas = new Canvas(bitmap);
        private final AndroidPainter painter = new AndroidPainter();
        private final int[] texture = new int[1];
        private final int program = GlPrograms.link("attribute vec4 aAll;varying vec2 uv;void main(){uv=aAll.zw;gl_Position=vec4(aAll.xy,0.0,1.0);}",
                "precision mediump float;uniform sampler2D tex;varying vec2 uv;void main(){gl_FragColor=texture2D(tex,uv);}");
        private final FloatBuffer corners;
        Dials() {
            float x0 = -1, x1 = -1 + 2f * W / WIDTH, y0 = -1, y1 = -1 + 2f * H / HEIGHT;
            corners = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
            corners.put(new float[]{x0, y0, 0, 1, x1, y0, 1, 1, x0, y1, 0, 0, x1, y1, 1, 0}).flip();
            GLES20.glActiveTexture(GLES20.GL_TEXTURE6);
            GLES20.glGenTextures(1, texture, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]);
            for (int p : new int[]{GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER}) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, p, GLES20.GL_LINEAR);
            for (int p : new int[]{GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T}) GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, p, GLES20.GL_CLAMP_TO_EDGE);
        }
        void draw(float kmh, int gear) {
            bitmap.eraseColor(0);
            painter.begin(canvas);
            MosaicChrome.dials(painter, kmh, gear, new int[]{0, 0, W, H}, 1);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE6);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
            GLES20.glUseProgram(program);
            GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "tex"), 6);
            GLES20.glViewport(0, 0, WIDTH, HEIGHT);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
            int a = GLES20.glGetAttribLocation(program, "aAll");
            GLES20.glEnableVertexAttribArray(a);
            GLES20.glVertexAttribPointer(a, 4, GLES20.GL_FLOAT, false, 16, corners);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(a); GLES20.glDisable(GLES20.GL_BLEND);
        }
    }
}
