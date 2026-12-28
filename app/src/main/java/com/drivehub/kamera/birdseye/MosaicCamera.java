package com.drivehub.kamera.birdseye;

import android.opengl.Matrix;
import com.drivehub.kamera.mosaic.TileKind;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;

/**
 * Straightened view out of one fisheye camera: a virtual pinhole at the real camera position. Because it is a normal
 * perspective, guide lines and sensor bars use the same matrix as the picture and stay on the ground.
 */
final class MosaicCamera {
    static final int COLS = 40, ROWS = 24, FLOATS = 5;
    /** x, y (clip space), u, v (0..1), usable 0..1 */
    final float[] vertices = new float[(COLS + 1) * (ROWS + 1) * FLOATS];
    final float[] mvp = new float[16];

    MosaicCamera(TileKind kind, FisheyeCamera lens, CarFrame car, float aspect) {
        double[] eye = lens.C, target, up;
        double fov; // across the longer side
        boolean mirrored = false;
        double side = kind.camera() == 0 ? -1 : 1, body = car.centerX + side * car.width / 2;
        switch (kind) {
            case REAR:
                target = new double[]{eye[0], eye[1] + 1000, eye[2] + 560}; up = new double[]{0, 0, -1};
                fov = 122; mirrored = true; break;
            case FRONT:
                target = new double[]{eye[0], eye[1] - 1000, eye[2] + 520}; up = new double[]{0, 0, -1}; fov = 122; break;
            case LEFT: case RIGHT:
                target = new double[]{eye[0] + side * 1000, eye[1], eye[2] + 620}; up = new double[]{0, 0, -1}; fov = 120; break;
            default:
                boolean front = kind == TileKind.WHEEL_FL || kind == TileKind.WHEEL_FR;
                double wheelY = car.centerY + (front ? -1270 : 1458);
                target = new double[]{body + side * 330, wheelY + (front ? -120 : 60), 0};
                // Forward stays at the top, like the view from above.
                up = new double[]{0, -1, front ? -0.2 : 0.2}; fov = front ? 70 : 52;
        }
        double[] f = unit(target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]);
        double[] r = cross(f, up); r = unit(r[0], r[1], r[2]);
        double[] u = cross(r, f);
        double longSide = Math.tan(Math.toRadians(fov / 2)), tx = aspect >= 1 ? longSide : longSide * aspect, ty = tx / aspect;
        double flip = mirrored ? -1 : 1;
        double[] p = new double[3];
        int o = 0;
        for (int j = 0; j <= ROWS; j++) for (int i = 0; i <= COLS; i++) {
            double x = 2.0 * i / COLS - 1, y = 2.0 * j / ROWS - 1, a = x * flip * tx, b = y * ty;
            double wx = f[0] + a * r[0] + b * u[0], wy = f[1] + a * r[1] + b * u[1], wz = f[2] + a * r[2] + b * u[2];
            double[] m = lens.R;
            lens.projectRay(m[0] * wx + m[1] * wy + m[2] * wz, m[3] * wx + m[4] * wy + m[5] * wz, m[6] * wx + m[7] * wy + m[8] * wz, p);
            vertices[o++] = (float) x; vertices[o++] = (float) y;
            vertices[o++] = (float) (p[0] / 720); vertices[o++] = (float) (p[1] / 480);
            vertices[o++] = (float) lens.validity(p, 94);
        }
        float[] projection = new float[16], view = new float[16];
        float near = 60;
        Matrix.frustumM(projection, 0, (float) (-tx * near), (float) (tx * near), (float) (-ty * near), (float) (ty * near), near, 40000);
        if (mirrored) for (int i = 0; i < 16; i += 4) projection[i] = -projection[i];
        Matrix.setLookAtM(view, 0, (float) eye[0], (float) eye[1], (float) eye[2], (float) (eye[0] + f[0]), (float) (eye[1] + f[1]),
                (float) (eye[2] + f[2]), (float) u[0], (float) u[1], (float) u[2]);
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0);
    }

    static short[] indices() {
        short[] idx = new short[COLS * ROWS * 6];
        int o = 0, nx = COLS + 1;
        for (int j = 0; j < ROWS; j++) for (int i = 0; i < COLS; i++) {
            int a = j * nx + i, c = a + nx;
            idx[o++] = (short) a; idx[o++] = (short) (a + 1); idx[o++] = (short) c;
            idx[o++] = (short) (a + 1); idx[o++] = (short) (c + 1); idx[o++] = (short) c;
        }
        return idx;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
    private static double[] unit(double x, double y, double z) {
        double n = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / n, y / n, z / n};
    }
}
