package com.drivehub.kamera.mosaic;

import static org.junit.Assert.*;
import com.drivehub.kamera.rivela.CarFrame;
import com.drivehub.kamera.rivela.FisheyeCamera;
import java.nio.ByteBuffer;
import org.junit.Test;

public class ExposureBalanceTest {
    private static FisheyeCamera down(double x, double y) {
        double[] r = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        return new FisheyeCamera(720, 480, 150, 150, 360, 240, new double[4], r, new double[]{-x, -y, 1000});
    }
    @Test public void oneDarkCameraIsLiftedTowardsTheOthers() {
        FisheyeCamera[] cameras = {down(-950, 0), down(950, 0), down(0, -2100), down(0, 2100)};
        ExposureBalance balance = new ExposureBalance(cameras, new CarFrame(0, 0, 4287, 1836));
        for (int corner = 0; corner < 4; corner++) assertTrue("corner " + corner, balance.sampleCount(corner) >= 6);
        int[] luma = {66, 116, 116, 116}; // 50 and 100 above black
        ByteBuffer picture = ByteBuffer.allocate(720 * 480 * 2);
        for (int camera = 0; camera < 4; camera++) {
            for (int i = 1; i < picture.capacity(); i += 2) picture.put(i, (byte) luma[camera]);
            balance.measure(camera, picture);
        }
        for (int i = 0; i < 200; i++) balance.update();
        float[] g = balance.gains();
        assertTrue(g[0] > 1.25f && g[1] < 1 && g[2] < 1 && g[3] < 1);
        assertTrue("difference must shrink", Math.abs(50 * g[0] - 100 * g[1]) < 25);
    }
}
