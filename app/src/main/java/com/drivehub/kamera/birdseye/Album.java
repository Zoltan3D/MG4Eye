package com.drivehub.kamera.birdseye;

import android.content.Context;
import android.graphics.Bitmap;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.dashcam.StorageIoGate;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Films and pictures the driver asked for, in one folder on the stick. Nothing here is ever deleted by itself. Background thread only. */
public final class Album {
    private static final String FOLDER = "album";
    private Album() {}

    static File folder(Context context) {
        File root = DashcamStorageManager.readableRecordsDirectory(context);
        return root == null ? null : new File(root, FOLDER);
    }
    private static String name(String kind, String end) { return kind + "_" + new SimpleDateFormat("yyMMdd_HHmmss", Locale.ROOT).format(new Date()) + end; }

    static byte[] jpeg(Bitmap picture, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(400_000);
        return picture.compress(Bitmap.CompressFormat.JPEG, quality, out) ? out.toByteArray() : null;
    }
    /** @return the file, or null when there is no stick */
    public static File add(Context context, String kind, byte[] jpeg) {
        File to = folder(context);
        if (to == null || jpeg == null || !StorageIoGate.begin()) return null;
        try {
            Files.createDirectories(to.toPath());
            File file = new File(to, name(kind, ".jpg"));
            return CameraPhotos.write(file, jpeg) ? file : null;
        } catch (IOException | RuntimeException full) { return null; }
        finally { StorageIoGate.end(); }
    }
    /** Takes over a finished film. */
    static File add(Context context, File film) {
        File to = folder(context);
        if (to == null || !StorageIoGate.begin()) return null;
        File file = new File(to, name("film", ".mp4")), part = new File(to, file.getName() + ".part");
        try {
            Files.createDirectories(to.toPath());
            Files.copy(film.toPath(), part.toPath());
            // On the stick for real before it is announced: the driver may pull it out right away.
            try (java.io.RandomAccessFile written = new java.io.RandomAccessFile(part, "rw")) { written.getFD().sync(); }
            if (!part.renameTo(file)) return null;
            DashcamStorageManager.syncDirectory(to);
            return file;
        } catch (IOException | RuntimeException full) { part.delete(); return null; }
        finally { StorageIoGate.end(); }
    }
    /** Pictures of car parks pile up: the newest stay. */
    public static void trim(Context context, String kind, int most) {
        File to = folder(context);
        String[] all = to == null ? null : to.list((d, n) -> n.startsWith(kind + "_"));
        if (all == null || all.length <= most || !StorageIoGate.begin()) return;
        try { java.util.Arrays.sort(all); for (int i = 0; i < all.length - most; i++) new File(to, all[i]).delete(); }
        finally { StorageIoGate.end(); }
    }
}
