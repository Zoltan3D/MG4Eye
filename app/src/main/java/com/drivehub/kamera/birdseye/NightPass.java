package com.drivehub.kamera.birdseye;

import android.opengl.GLES20;
import com.drivehub.kamera.rivela.BowlShaders;

/**
 * Calms the grain of a night picture before it is brightened: every camera is averaged with what it saw just before,
 * only where nothing moves. Works on the packed camera picture, so all views gain from it. GL thread only.
 */
final class NightPass {
    static final String VERTEX = "attribute vec2 aPos;varying vec2 uv;void main(){uv=aPos*0.5+0.5;gl_Position=vec4(aPos,0.0,1.0);}";
    static final String FRAGMENT = BowlShaders.PRECISION
            + "uniform sampler2D now,past;uniform float uMix;varying vec2 uv;"
            + "vec4 change(vec2 d){return texture2D(now,uv+d)-texture2D(past,uv+d);}"
            + "void main(){vec2 s=vec2(1.0/360.0,1.0/480.0);vec4 n=texture2D(now,uv),p=texture2D(past,uv);"
            // One noisy dot is no movement: the neighbours decide with it.
            + "vec4 m=(n-p)*2.0+change(vec2(s.x,0.0))+change(vec2(-s.x,0.0))+change(vec2(0.0,2.0*s.y))+change(vec2(0.0,-2.0*s.y));"
            + "m=abs(m)/6.0;float moved=max((m.g+m.a)*0.5,max(m.r,m.b)*0.7);"
            + "gl_FragColor=mix(p,n,max(uMix,smoothstep(0.018,0.050,moved)));}";
    private final int program = GlPrograms.link(VERTEX, FRAGMENT);
    private final int[] textures = new int[8], frames = new int[8], quad = new int[1];
    private final boolean[] odd = new boolean[4], filled = new boolean[4];

    NightPass(int filter) {
        GLES20.glGenTextures(8, textures, 0);
        GLES20.glGenFramebuffers(8, frames, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5);
        for (int i = 0; i < 8; i++) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[i]);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 360, 480, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frames[i]);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, textures[i], 0);
        }
        boolean ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (!ok) throw new IllegalStateException("Night picture unavailable");
        GLES20.glGenBuffers(1, quad, 0);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocateDirect(32).order(java.nio.ByteOrder.nativeOrder());
        b.asFloatBuffer().put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quad[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 32, b, GLES20.GL_STATIC_DRAW);
    }

    /** Takes in one new camera picture. @param dark 0 to 1: the darker, the longer it averages */
    void add(int camera, int texture, float dark) {
        int from = 2 * camera + (odd[camera] ? 1 : 0), to = 2 * camera + (odd[camera] ? 0 : 1);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frames[to]);
        GLES20.glViewport(0, 0, 360, 480);
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST); GLES20.glDisable(GLES20.GL_BLEND); GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + camera);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "now"), camera);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE5);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[from]);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "past"), 5);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uMix"), filled[camera] ? 1 - 0.8f * dark : 1);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quad[0]);
        int at = GLES20.glGetAttribLocation(program, "aPos");
        GLES20.glEnableVertexAttribArray(at);
        GLES20.glVertexAttribPointer(at, 2, GLES20.GL_FLOAT, false, 8, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(at);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        odd[camera] = !odd[camera]; filled[camera] = true;
    }
    int picture(int camera, int otherwise) { return filled[camera] ? textures[2 * camera + (odd[camera] ? 1 : 0)] : otherwise; }
    void forget() { for (int i = 0; i < 4; i++) filled[i] = false; }
}
