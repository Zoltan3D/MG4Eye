package com.drivehub.kamera.birdseye;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.util.Log;
import com.drivehub.kamera.mosaic.TileKind;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One view as a picture, sharper than on the screen. Runs on the picture thread and leaves everything as it was. */
final class PictureTaker {
    interface Done { void picture(Bitmap picture); }
    /** Drawn larger, then made smaller: that smooths the edges. */
    private static final int WIDTH = 1440, HEIGHT = 1080;
    private static final float LARGER = 1.5f;
    private PictureTaker() {}

    static void take(MosaicRenderer renderer, TileKind kind, Done done) {
        renderer.after(r -> {
            int[] t = new int[1], f = new int[1], d = new int[1];
            int w = Math.round(WIDTH * LARGER), h = Math.round(HEIGHT * LARGER);
            ByteBuffer pixels = null;
            try {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE6);
                GLES20.glGenTextures(1, t, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glGenRenderbuffers(1, d, 0); GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, d[0]);
                GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, w, h);
                GLES20.glGenFramebuffers(1, f, 0); GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[0], 0);
                GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, d[0]);
                if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) {
                    GLES20.glDepthMask(true); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
                    r.alone(kind, w, h);
                    pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
                    GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
                }
            } catch (RuntimeException | OutOfMemoryError failed) { pixels = null; Log.w("Mosaic", "No picture", failed); }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glDeleteFramebuffers(1, f, 0); GLES20.glDeleteRenderbuffers(1, d, 0); GLES20.glDeleteTextures(1, t, 0);
            for (int i = 0; i < 16 && GLES20.glGetError() != GLES20.GL_NO_ERROR; i++) { }
            ByteBuffer got = pixels;
            new Thread(() -> done.picture(bitmap(got, w, h)), "Picture").start();
        });
    }
    private static Bitmap bitmap(ByteBuffer rgba, int w, int h) {
        if (rgba == null) return null;
        try {
            Bitmap raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            rgba.position(0);
            raw.copyPixelsFromBuffer(rgba);
            raw.setHasAlpha(false);
            // OpenGL counts from the bottom.
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(1 / LARGER, -1 / LARGER);
            Bitmap out = Bitmap.createBitmap(raw, 0, 0, w, h, m, true);
            if (out != raw) raw.recycle();
            return out;
        } catch (OutOfMemoryError full) { return null; }
    }
}
