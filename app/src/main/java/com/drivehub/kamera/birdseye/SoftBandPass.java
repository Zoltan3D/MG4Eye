package com.drivehub.kamera.birdseye;

import android.opengl.GLES20;
import com.drivehub.kamera.rivela.BowlShaders;
import com.drivehub.kamera.rivela.PdcBars;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

/** Bands on the ground with soft edges and rounded ends: parking sensors and the body edge near the wheels. */
final class SoftBandPass {
    private static final int MAX_POINTS = 64;
    private final int program = GlPrograms.link(
            "uniform mat4 uMvp;attribute vec4 aBand;attribute vec2 aSize;varying vec2 p,size;"
            + "void main(){p=aBand.zw;size=aSize;gl_Position=uMvp*vec4(aBand.xy,-4.0,1.0);}",
            BowlShaders.PRECISION + "uniform vec4 uColor;uniform float uSoft,uGlow;varying vec2 p,size;"
            // Millimetres divided by 100 stay inside mediump range.
            + "void main(){vec2 q=vec2(abs(p.x),p.y);float along=min(p.y,size.x-p.y),half_=size.y;"
            + "vec2 e=vec2(q.x,max(0.0,half_-along));float d=length(e);"
            + "float a=1.0-smoothstep(half_-uSoft,half_,d);float glow=1.0-smoothstep(half_*0.2,half_,d);"
            + "gl_FragColor=vec4(uColor.rgb+vec3(uGlow)*glow,uColor.a*a);}");
    private final FloatBuffer data = ByteBuffer.allocateDirect(MAX_POINTS * 2 * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();

    static int soften(int argb) {
        if (argb == PdcBars.BAND_COLOR[0]) return 0xF5FF4B4B;
        if (argb == PdcBars.BAND_COLOR[1]) return 0xF0FFC23D;
        if (argb == PdcBars.BAND_COLOR[2]) return 0xE653D68A;
        return argb;
    }

    /** Marks on the ground instead of light. */
    void beginDark(float[] mvp) { begin(mvp); GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uGlow"), 0); }
    void begin(float[] mvp) {
        GLES20.glUseProgram(program);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uMvp"), 1, false, mvp, 0);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uGlow"), 0.16f);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    void bars(List<PdcBars.Bar> bars) { for (PdcBars.Bar bar : bars) band(bar.xy, bar.widthMm * 0.62f, soften(bar.color), 14); }

    void band(double[] xy, float widthMm, int argb, float softMm) {
        int n = xy.length / 2;
        if (n < 2 || n > MAX_POINTS) return;
        double total = 0;
        for (int i = 1; i < n; i++) total += Math.hypot(xy[2 * i] - xy[2 * i - 2], xy[2 * i + 1] - xy[2 * i - 1]);
        data.clear();
        double run = 0;
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            double dx = xy[2 * b] - xy[2 * a], dy = xy[2 * b + 1] - xy[2 * a + 1], len = Math.max(1e-6, Math.hypot(dx, dy));
            if (i > 0) run += Math.hypot(xy[2 * i] - xy[2 * i - 2], xy[2 * i + 1] - xy[2 * i - 1]);
            double nx = -dy / len * widthMm / 2, ny = dx / len * widthMm / 2;
            for (int side = -1; side <= 1; side += 2) {
                data.put((float) (xy[2 * i] + side * nx)).put((float) (xy[2 * i + 1] + side * ny)).put(side * widthMm / 200).put((float) (run / 100));
                data.put((float) (total / 100)).put(widthMm / 200);
            }
        }
        data.flip();
        int band = GLES20.glGetAttribLocation(program, "aBand"), size = GLES20.glGetAttribLocation(program, "aSize");
        GLES20.glEnableVertexAttribArray(band);
        GLES20.glEnableVertexAttribArray(size);
        GLES20.glVertexAttribPointer(band, 4, GLES20.GL_FLOAT, false, 24, data);
        data.position(4);
        GLES20.glVertexAttribPointer(size, 2, GLES20.GL_FLOAT, false, 24, data);
        data.position(0);
        GLES20.glUniform4f(GLES20.glGetUniformLocation(program, "uColor"), (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSoft"), softMm / 100);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, n * 2);
    }

    void end() { GLES20.glDisable(GLES20.GL_BLEND); }
}
