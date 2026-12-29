package com.drivehub.kamera.dashcam;

import java.io.File;
import java.io.IOException;

/** Locking and deleting recordings by hand. Background thread only. */
public final class ClipKeeper {
    private ClipKeeper() { }

    /** @param folder of a saved clip, or null for clips of the loop */
    public static boolean locked(File folder, File[] files) {
        if (folder != null) return !new File(folder, RecordingFiles.UNLOCKED).exists();
        for (File f : files) if (!marker(f).exists()) return false;
        return files.length > 0;
    }

    public static boolean lock(File folder, File[] files, boolean on) {
        if (!StorageIoGate.begin()) return false;
        try {
            boolean ok = true;
            if (folder != null) ok = mark(new File(folder, RecordingFiles.UNLOCKED), !on);
            else for (File f : files) ok &= mark(marker(f), on);
            return ok;
        } finally { StorageIoGate.end(); }
    }

    /** Locked recordings stay, and so does the clip being written right now. */
    public static boolean delete(File folder, File[] files) {
        if (locked(folder, files) || !StorageIoGate.begin()) return false;
        try {
            boolean ok = true;
            File parent = folder != null ? folder.getParentFile() : files[0].getParentFile();
            if (folder != null) {
                File[] all = folder.listFiles();
                if (all != null) for (File f : all) ok &= remove(f);
                ok &= folder.delete();
            } else for (File f : files) {
                // The clip of this minute goes on; the rest of the drive can go.
                if (marker(f).exists() || files.length > 1 && ReviewFileAccess.isWriting(ReviewFileAccess.key(f))) continue;
                ok &= remove(f);
            }
            DashcamStorageManager.syncDirectory(parent);
            return ok;
        } finally { StorageIoGate.end(); }
    }

    private static boolean remove(File file) {
        if (ReviewFileAccess.isWriting(ReviewFileAccess.key(file))) return false;
        // The player lets go of its files a moment after it was closed.
        for (int i = 0; i < 20 && ReviewFileAccess.isProtected(file); i++) android.os.SystemClock.sleep(100);
        return DashcamStorageManager.deleteFreeingSpace(file);
    }
    private static File marker(File clip) { return new File(clip.getParentFile(), RecordingFiles.base(clip.getName()) + RecordingFiles.LOCK); }
    private static boolean mark(File marker, boolean there) {
        if (marker.exists() == there) return true;
        try { return there ? marker.createNewFile() : marker.delete(); } catch (IOException full) { return false; }
    }
}
