package com.drivehub.kamera.birdseye;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

/** Camera pictures as JPEG files. Never on the UI thread. */
public final class CameraPhotos {
    private static final String[] NAMES = {"gauche", "droite", "avant", "arriere"};
    private CameraPhotos() {}

    static byte[] jpeg(ByteBuffer uyvy, int quality) {
        byte[] in = new byte[720 * 480 * 2];
        ByteBuffer view = uyvy.duplicate();
        view.position(0);
        view.get(in);
        // The Android encoder knows YUYV: swap each pair.
        for (int i = 0; i < in.length; i += 2) { byte t = in[i]; in[i] = in[i + 1]; in[i + 1] = t; }
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        if (!new YuvImage(in, ImageFormat.YUY2, 720, 480, null).compressToJpeg(new Rect(0, 0, 720, 480), quality, out)) return null;
        return out.toByteArray();
    }
    static boolean write(File file, byte[] data) {
        if (data == null) return false;
        File part = new File(file.getParentFile(), file.getName() + ".part");
        try { Files.write(part.toPath(), data); } catch (IOException | RuntimeException error) { return false; }
        return part.renameTo(file);
    }

    /** One picture of every camera that answers within about a second and a half; returns the file names. */
    public static String[] take(File directory) {
        int owner = BirdseyeOwnerIds.next(), done = 0;
        String[] names = new String[4];
        ByteBuffer b = ByteBuffer.allocateDirect(720 * 480 * 2).order(ByteOrder.nativeOrder());
        try {
            for (int i = 0; i < 4; i++) try { BirdseyeNative.attach(owner, i); } catch (RuntimeException absent) { }
            long start = BirdseyeNative.clockUs();
            for (int round = 0; round < 30 && done != 15; round++) {
                for (int i = 0; i < 4; i++) {
                    if ((done >> i & 1) != 0) continue;
                    b.position(0);
                    if (BirdseyeNative.copy(owner, i, b, start - 100_000) <= 0) continue;
                    done |= 1 << i;
                    String name = "photo_" + NAMES[i] + ".jpg";
                    if (write(new File(directory, name), jpeg(b, 85))) names[i] = name;
                }
                if (done != 15) Thread.sleep(50);
            }
        } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        finally { BirdseyeNative.detach(owner); }
        java.util.List<String> out = new java.util.ArrayList<>();
        // Front and rear first: they show the most.
        for (int i : new int[]{2, 3, 0, 1}) if (names[i] != null) out.add(names[i]);
        return out.toArray(new String[0]);
    }
}
