package com.drivehub.kamera.birdseye;

import android.opengl.GLES20;
import com.drivehub.kamera.rivela.Bowl;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 3D surroundings that look like a street: beside the car the ground bends into a low screen parallel to the body, about
 * where a parked neighbour stands, so that neighbours keep their size and kerbs stay straight. The side the viewer
 * looks from lies flat. The lens projection runs in the vertex shader, so the shape can change from frame to frame
 * and every picture point stays where its camera saw it.
 */
final class StreetPass {
    static final int STRIDE = 7;
    /** Flat ground beside the car, radius of the bend, steepest angle, height at which the picture ends. */
    static final double SIDE_FLAT = 900, SIDE_BEND = 700, SIDE_ANGLE = 66, SIDE_TOP = 2300;
    static final double END_FLAT = 6000, END_BEND = 2600, END_ANGLE = 60, END_TOP = 3300;

    /** GLSL ES wants a decimal point in every number. */
    private static String number(double v) { int n = (int) Math.round(v * 10000); return n / 10000 + "." + String.valueOf(10000 + n % 10000).substring(1); }
    static final String VERTEX =
            "uniform mat4 uMvp;uniform vec4 uCar,uRise,uEnd,uX[4],uY[4],uZ[4],uF[4],uK[4];"
            + "attribute vec3 aFlat;attribute vec4 aOwn;varying vec2 t0,t1,t2,t3,g;varying vec4 w;"
            // outwards and upwards after "run" mm along the surface
            + "vec2 bend(float run,float r,float last){float a=max(run,0.0)/r,b=min(a,last),c=(a-b)*r;"
            + "return vec2(r*sin(b)+c*cos(last),r*(1.0-cos(b))+c*sin(last));}"
            + "float clamp1(float v){return clamp(v,0.0,1.0);}"
            + "vec3 lens(vec3 p,vec4 x,vec4 y,vec4 z,vec4 f,vec4 k){vec4 q=vec4(p,1.0);vec3 c=vec3(dot(x,q),dot(y,q),dot(z,q));"
            + "float r=length(c.xy),t=r<0.001&&c.z>0.0?0.0:atan(r,c.z),s=t*t,d=t*(1.0+s*(k.x+s*(k.y+s*(k.z+s*k.w))));"
            + "vec2 uv=f.xy*c.xy*(r>0.001?d/r:0.0)+f.zw;"
            // fades out before the edge of the lens and of the picture
            + "float ok=clamp1((1.6057-t)/0.12)*clamp1((uv.x-3.0)/20.0)*clamp1((717.0-uv.x)/20.0)*clamp1((uv.y-3.0)/20.0)*clamp1((477.0-uv.y)/20.0);"
            + "return vec3(uv/vec2(720.0,480.0),ok);}"
            + "void main(){vec2 o=aFlat.xy-uCar.xy,a=abs(o)-uCar.zw;"
            + "float ef=o.y<0.0?uEnd.x:uEnd.y,ec=o.y<0.0?uEnd.z:uEnd.w;"
            + "vec2 side=bend(a.x-" + number(SIDE_FLAT) + "," + number(SIDE_BEND) + "," + number(Math.toRadians(SIDE_ANGLE)) + "),"
            + "end=bend(a.y-ef,mix(" + number(END_BEND) + "," + number(SIDE_BEND) + ",ec),mix(" + number(Math.toRadians(END_ANGLE)) + "," + number(Math.toRadians(SIDE_ANGLE)) + ",ec));"
            + "float fs=o.x>0.0?uRise.x:uRise.y,fe=o.y<0.0?uRise.z:uRise.w;"
            + "vec2 bent=vec2(min(a.x," + number(SIDE_FLAT) + ")+side.x,min(a.y,ef)+end.x);"
            + "vec2 at=mix(a,bent,vec2(fs,fe));float hs=side.y*fs,he=end.y*fe;"
            + "vec3 p=vec3(uCar.xy+sign(o)*(at+uCar.zw),-length(vec2(hs,he)));"
            + "float seen=(1.0-smoothstep(" + number(SIDE_TOP * 0.72) + "," + number(SIDE_TOP) + ",hs))*(1.0-smoothstep(" + number(END_TOP * 0.72) + "," + number(END_TOP) + ",he))*(1.0-smoothstep(8200.0,10800.0,aFlat.z));"
            + "vec3 l=lens(p,uX[0],uY[0],uZ[0],uF[0],uK[0]),r=lens(p,uX[1],uY[1],uZ[1],uF[1],uK[1]),"
            + "f=lens(p,uX[2],uY[2],uZ[2],uF[2],uK[2]),b=lens(p,uX[3],uY[3],uZ[3],uF[3],uK[3]);"
            + "t0=l.xy;t1=r.xy;t2=f.xy;t3=b.xy;g=p.xy;"
            + "w=vec4(l.z,r.z,f.z,b.z)*(aOwn+0.002);float sum=dot(w,vec4(1.0));"
            // Where no lens reaches, the picture fades instead of breaking off.
            + "w=sum>0.0?w/sum*seen*smoothstep(0.0,0.0016,sum):vec4(0.0);"
            + "gl_Position=uMvp*vec4(p,1.0);}";

    private final int program = GlPrograms.link(VERTEX, MosaicShaders.GROUND_FRAGMENT);
    private final int[] buffers = new int[2];
    private final float[][] lens = new float[5][16];

    StreetPass(FisheyeCamera[] cameras, CarFrame car) {
        for (int i = 0; i < 4; i++) {
            FisheyeCamera c = cameras[i];
            for (int row = 0; row < 3; row++) {
                for (int k = 0; k < 3; k++) lens[row][4 * i + k] = (float) c.R[3 * row + k];
                lens[row][4 * i + 3] = (float) c.t[row];
            }
            lens[3][4 * i] = (float) c.fx; lens[3][4 * i + 1] = (float) c.fy; lens[3][4 * i + 2] = (float) c.cx; lens[3][4 * i + 3] = (float) c.cy;
            for (int k = 0; k < 4; k++) lens[4][4 * i + k] = (float) c.k[k];
        }
        float[] v = vertices(car);
        ByteBuffer data = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder());
        data.asFloatBuffer().put(v);
        short[] idx = MosaicGround.gridIndices();
        ByteBuffer order = ByteBuffer.allocateDirect(idx.length * 2).order(ByteOrder.nativeOrder());
        order.asShortBuffer().put(idx);
        GLES20.glGenBuffers(2, buffers, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, v.length * 4, data, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[1]);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, idx.length * 2, order, GLES20.GL_STATIC_DRAW);
    }

    /** x, y on the flat ground, distance from the body, owner share of the four cameras. */
    static float[] vertices(CarFrame car) {
        float[] v = new float[(MosaicGround.AROUND + 1) * MosaicGround.RINGS * STRIDE];
        double[] at = new double[2];
        int o = 0;
        for (int j = 0; j < MosaicGround.RINGS; j++) {
            double d = MosaicGround.distance(j);
            for (int i = 0; i <= MosaicGround.AROUND; i++) {
                MosaicGround.outline(car, d, i / (double) MosaicGround.AROUND, at);
                double[] own = MosaicGround.owners(car, at[0], at[1]);
                v[o] = (float) at[0]; v[o + 1] = (float) at[1]; v[o + 2] = (float) d;
                for (int k = 0; k < 4; k++) v[o + 3 + k] = (float) own[k];
                o += STRIDE;
            }
        }
        return v;
    }

    /**
     * Where the screen in front and behind stands: at what the sensors feel there, otherwise far away.
     * @param front rear nearest obstacle in cm, below 1 for none
     */
    static float[] ends(int front, int rear, float[] last, double step) {
        float[] to = {(float) flat(front), (float) flat(rear), (float) close(front), (float) close(rear)};
        if (last != null) for (int i = 0; i < 4; i++) to[i] = last[i] + (to[i] - last[i]) * (float) step;
        return to;
    }
    private static double flat(int cm) { return cm < 1 ? END_FLAT : Math.max(350, Math.min(END_FLAT, cm * 10 - 250)); }
    private static double close(int cm) { return cm < 1 ? 0 : Math.max(0, Math.min(1, (230 - cm) / 80.0)); }

    /** How far each side stands up, seen from this direction: right, left, front, rear. Never the near ones. */
    static float[] rise(double yawRadians) {
        double x = Math.sin(yawRadians), y = Math.cos(yawRadians);
        return new float[]{up(x), up(-x), up(-y), up(y)};
    }
    private static float up(double towards) { double t = Math.max(0, Math.min(1, (0.52 - towards) / 0.30)); return (float) (t * t * (3 - 2 * t)); }

    int program() { return program; }
    void draw(float[] rise, float[] ends) {
        GLES20.glUniform4fv(GLES20.glGetUniformLocation(program, "uEnd"), 1, ends, 0);
        GLES20.glUniform4fv(GLES20.glGetUniformLocation(program, "uRise"), 1, rise, 0);
        String[] names = {"uX", "uY", "uZ", "uF", "uK"};
        for (int i = 0; i < 5; i++) GLES20.glUniform4fv(GLES20.glGetUniformLocation(program, names[i]), 4, lens[i], 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[0]);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[1]);
        int flat = GLES20.glGetAttribLocation(program, "aFlat"), own = GLES20.glGetAttribLocation(program, "aOwn");
        GLES20.glEnableVertexAttribArray(flat);
        GLES20.glVertexAttribPointer(flat, 3, GLES20.GL_FLOAT, false, STRIDE * 4, 0);
        GLES20.glEnableVertexAttribArray(own);
        GLES20.glVertexAttribPointer(own, 4, GLES20.GL_FLOAT, false, STRIDE * 4, 12);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, MosaicGround.AROUND * (MosaicGround.RINGS - 1) * 6, GLES20.GL_UNSIGNED_SHORT, 0);
        GLES20.glDisableVertexAttribArray(flat);
        GLES20.glDisableVertexAttribArray(own);
    }
    void close() { GLES20.glDeleteProgram(program); GLES20.glDeleteBuffers(2, buffers, 0); }
}
