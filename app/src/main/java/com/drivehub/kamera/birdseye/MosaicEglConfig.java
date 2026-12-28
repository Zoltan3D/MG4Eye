package com.drivehub.kamera.birdseye;

import android.opengl.GLSurfaceView;
import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;

/** Smooth edges when the GPU offers them, plain rendering otherwise. A 16-bit depth buffer is required for the car. */
final class MosaicEglConfig implements GLSurfaceView.EGLConfigChooser {
    @Override public EGLConfig chooseConfig(EGL10 egl, EGLDisplay display) {
        EGLConfig[] found = new EGLConfig[1];
        int[] count = new int[1];
        for (int samples : new int[]{4, 2, 0}) {
            int[] want = {EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, 16,
                    EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT,
                    EGL10.EGL_SAMPLE_BUFFERS, samples > 0 ? 1 : 0, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE};
            if (egl.eglChooseConfig(display, want, found, 1, count) && count[0] > 0) return found[0];
        }
        throw new IllegalStateException("No usable EGL configuration");
    }
}
