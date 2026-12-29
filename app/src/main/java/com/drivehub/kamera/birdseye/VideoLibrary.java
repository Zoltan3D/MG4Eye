package com.drivehub.kamera.birdseye;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import com.drivehub.kamera.dashcam.ClipKeeper;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.mosaic.VideosPanel;
import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Finds recordings on the stick. Reads only; everything here is for a background thread. */
final class VideoLibrary {
    /** Files that belong together, in order. */
    static final class Film {
        final String id, photo;
        final long at;
        final boolean saved, locked;
        final File[] files;
        /** 0 recording, 1 film, 2 picture. */
        int sort;
        /** Of a saved clip; null for the loop. */
        File folder() { return saved ? new File(id) : null; }
        Film(String id, long at, boolean saved, String photo, List<File> files) { this.id = id; this.at = at; this.saved = saved; this.photo = photo; this.files = files.toArray(new File[0]); locked = ClipKeeper.locked(folder(), this.files); }
    }
    private static final long GAP_MS = 45_000;
    private static final int MOST = 40;
    private VideoLibrary() {}

    /** @param single every clip of the loop by itself instead of whole drives */
    static List<Film> scan(Context context, boolean single) {
        List<Film> out = new ArrayList<>();
        File root = DashcamStorageManager.readableRecordsDirectory(context);
        if (root == null) return out;
        File[] saved = new File(root, "events").listFiles(File::isDirectory);
        if (saved != null) {
            Arrays.sort(saved, (a, b) -> b.getName().compareTo(a.getName()));
            for (File dir : saved) {
                if (out.size() >= MOST) break;
                List<File> v = videos(dir);
                if (!v.isEmpty()) out.add(new Film(dir.getAbsolutePath(), start(v.get(0)), true, picture(dir, v.get(0)), v));
            }
        }
        List<File> rolling = videos(root);
        rolling.addAll(videos(new File(root, "buffer")));
        rolling.sort((a, b) -> Long.compare(start(a), start(b)));
        List<File> drive = new ArrayList<>();
        List<Film> drives = new ArrayList<>();
        for (int i = 0; i < rolling.size(); i++) {
            if (!drive.isEmpty() && (single || start(rolling.get(i)) - rolling.get(i - 1).lastModified() > GAP_MS)) { drives.add(drive(drive)); drive = new ArrayList<>(); }
            drive.add(rolling.get(i));
        }
        if (!drive.isEmpty()) drives.add(drive(drive));
        for (int i = drives.size() - 1; i >= 0 && out.size() < (single ? 600 : 2 * MOST); i--) out.add(drives.get(i));
        out.sort((a, b) -> Long.compare(b.at, a.at));
        return out;
    }
    private static Film drive(List<File> files) { return new Film(files.get(0).getAbsolutePath(), start(files.get(0)), false, "video:" + files.get(0).getAbsolutePath(), files); }
    private static String picture(File dir, File video) { File p = new File(dir, "photo_avant.jpg"); return p.isFile() ? p.getAbsolutePath() : "video:" + video.getAbsolutePath(); }

    /** Films and pictures, newest first. */
    static List<Film> album(Context context) {
        List<Film> out = new ArrayList<>();
        File dir = Album.folder(context);
        File[] all = dir == null ? null : dir.listFiles((d, n) -> n.endsWith(".mp4") || n.endsWith(".jpg"));
        if (all == null) return out;
        Arrays.sort(all, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : all) {
            if (out.size() >= 200) break;
            boolean film = f.getName().endsWith(".mp4");
            Film entry = new Film(f.getAbsolutePath(), f.lastModified(), false, (film ? "film:" : "") + f.getAbsolutePath(), java.util.Collections.singletonList(f));
            entry.sort = film ? 1 : 2;
            out.add(entry);
        }
        return out;
    }
    /** Speed and steering while this clip was filmed, or null. */
    static com.drivehub.kamera.fun.DriveTrace trace(Context context, File clip) {
        File root = DashcamStorageManager.readableRecordsDirectory(context);
        if (root == null) return null;
        File text = new File(new File(root, com.drivehub.kamera.log.DriveLogger.TRACES), clip.getName().replaceFirst("(_[FRXY])?\\.mp4$", ".txt"));
        try { return text.isFile() ? com.drivehub.kamera.fun.DriveTrace.parse(new String(java.nio.file.Files.readAllBytes(text.toPath()), java.nio.charset.StandardCharsets.US_ASCII)) : null; }
        catch (java.io.IOException | RuntimeException damaged) { return null; }
    }

    /** Surveillance clips from the beginning of this report. */
    static Film absence(File folder, long from, long to) {
        if (folder == null) return null;
        List<File> v = new ArrayList<>();
        for (File f : videos(folder)) if (f.getName().startsWith("surv_") && start(f) >= from - 60_000 && start(f) <= to + 60_000) v.add(f);
        return v.isEmpty() ? null : new Film("absence", start(v.get(0)), false, "", v);
    }
    private static List<File> videos(File dir) {
        File[] all = dir.listFiles((d, name) -> name.endsWith(".mp4"));
        List<File> out = new ArrayList<>();
        if (all != null) for (File f : all) if (f.isFile() && f.length() > 100_000) out.add(f);
        out.sort((a, b) -> a.getName().compareTo(b.getName()));
        return out;
    }
    /** The name carries the time the recording began; the file date is when it ended. */
    static long start(File f) {
        String digits = f.getName().replaceFirst("^surv_", "").replaceAll("[^0-9].*$", "");
        String pattern = digits.length() == 17 ? "yyyyMMddHHmmssSSS" : digits.length() == 15 ? "yyMMddHHmmssSSS" : digits.length() == 12 ? "yyMMddHHmmss" : null;
        if (pattern != null) try { return new SimpleDateFormat(pattern, Locale.ROOT).parse(digits).getTime(); } catch (ParseException other) { }
        return f.lastModified();
    }
    static double seconds(File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try { r.setDataSource(f.getAbsolutePath()); String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION); return ms == null ? 0 : Long.parseLong(ms) / 1000.0; }
        catch (RuntimeException broken) { return 0; }
        finally { try { r.release(); } catch (Exception ignored) { } }
    }
    static VideosPanel.Clip card(Film f) {
        if (f.sort > 0) return new VideosPanel.Clip(f.id, f.at, f.sort == 1 ? (int) Math.max(1, Math.round(seconds(f.files[0]))) : 0, false, false, f.photo, f.sort);
        int seconds = (int) Math.max(1, (f.files[f.files.length - 1].lastModified() - start(f.files[0])) / 1000);
        return new VideosPanel.Clip(f.id, f.at, seconds, f.saved, f.locked, f.photo);
    }
    /** A stored picture, or the front camera out of a recording. */
    static Bitmap picture(String name, File folder) {
        boolean film = name.startsWith("film:");
        if (!film && !name.startsWith("video:")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            return BitmapFactory.decodeFile(name.startsWith("/") ? name : new File(folder, name).getAbsolutePath(), o);
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(name.substring(film ? 5 : 6));
            Bitmap whole = r.getFrameAtTime(1_000_000);
            if (whole != null && film) return Bitmap.createScaledBitmap(whole, 480, 270, true);
            if (whole == null || whole.getWidth() < 1440) return whole;
            return Bitmap.createScaledBitmap(Bitmap.createBitmap(whole, 0, 0, 720, 480), 360, 240, true);
        } catch (RuntimeException broken) { return null; }
        finally { try { r.release(); } catch (Exception ignored) { } }
    }
}
