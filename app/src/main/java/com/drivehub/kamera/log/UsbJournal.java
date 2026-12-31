package com.drivehub.kamera.log;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;
import com.drivehub.kamera.BuildConfig;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.dashcam.StorageIoGate;
import com.drivehub.kamera.settings.UiPrefs;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * What the app and the car did, as text on the stick: MG4Eye/journal. Waits in memory until a stick is there and never
 * touches the built-in memory. No pictures, no position.
 */
public final class UsbJournal {
    private static final String TAG = "UsbJournal", START = "journal_", END = ".txt";
    private static final int WAITING = 512 * 1024, FILE = 3 * 1024 * 1024, KEEP = 10;
    private static final StringBuilder waiting = new StringBuilder();
    private static final ScheduledExecutorService FILES = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "UsbJournal"); t.setDaemon(true); return t;
    });
    private static Context app;
    private static File file; // Writer thread only, like the time of the next search.
    private static long searchAt;
    private UsbJournal() {}

    public static synchronized void start(Context context) {
        if (app != null) return;
        app = context.getApplicationContext();
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter trace = new StringWriter();
                error.printStackTrace(new PrintWriter(trace));
                add(time() + "  [PLANTAGE] " + thread.getName() + "\n" + trace);
                // The process ends right after this: wait for the stick, but not for long.
                FILES.submit(UsbJournal::flush).get(2, TimeUnit.SECONDS);
            } catch (Exception | LinkageError nothingMoreToDo) { Log.w(TAG, "Crash not written", nothingMoreToDo); }
            if (before != null) before.uncaughtException(thread, error);
        });
        FILES.scheduleWithFixedDelay(() -> { try { flush(); } catch (RuntimeException e) { Log.w(TAG, "Not written", e); } }, 5, 5, TimeUnit.SECONDS);
    }

    public static void add(String line) {
        synchronized (waiting) {
            waiting.append(line).append('\n');
            // Without a stick only the latest part is of interest.
            if (waiting.length() > WAITING) waiting.delete(0, waiting.indexOf("\n", WAITING / 4) + 1);
        }
    }

    private static void flush() {
        synchronized (waiting) {
            if (waiting.length() == 0) return;
            if (!UiPrefs.getPrefs(app).getBoolean(UiPrefs.KEY_JOURNAL, true)) { waiting.setLength(0); return; }
        }
        if (!StorageIoGate.begin()) return;
        try {
            if (file == null || !file.isFile() || file.length() > FILE) {
                long now = System.nanoTime() / 1_000_000;
                if (file == null && searchAt != 0 && now < searchAt) return;
                searchAt = now + 20_000;
                file = null;
                File folder = folder(app);
                if (folder == null) return;
                File fresh = new File(folder, START + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date()) + END);
                write(fresh, head());
                file = fresh;
                clean(folder);
            }
            String text;
            synchronized (waiting) { text = waiting.toString(); }
            write(file, text);
            // Lines that came in meanwhile stay; a trimmed buffer has already lost its beginning.
            synchronized (waiting) { if (waiting.length() >= text.length() && waiting.indexOf(text) == 0) waiting.delete(0, text.length()); else waiting.setLength(0); }
        } catch (IOException | RuntimeException gone) {
            Log.w(TAG, "Stick not writable", gone);
            file = null;
        } finally { StorageIoGate.end(); }
    }
    private static File folder(Context context) {
        DashcamStorageManager.Resolution place = DashcamStorageManager.resolve(context);
        if (place.baseDir == null || !place.usingUsb) return null;
        File folder = new File(place.baseDir, "MG4Eye/journal");
        return folder.isDirectory() || folder.mkdirs() ? folder : null;
    }
    private static void write(File to, String text) throws IOException {
        try (FileOutputStream out = new FileOutputStream(to, true)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }
    private static void clean(File folder) {
        File[] all = folder.listFiles((d, n) -> n.startsWith(START) && n.endsWith(END));
        if (all == null) return;
        Arrays.sort(all, (a, b) -> b.getName().compareTo(a.getName()));
        for (int i = KEEP; i < all.length; i++) if (!all[i].delete()) Log.w(TAG, "Old journal stays");
    }
    private static String time() { return new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()); }
    /** Which app, which car, and how it is set. Texts such as the phone alert address stay out. */
    private static String head() {
        StringBuilder s = new StringBuilder("MG4Eye ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append("), Android ")
                .append(Build.VERSION.RELEASE).append(", ").append(Build.DISPLAY).append(", ").append(new Date()).append("\nRéglages :");
        SharedPreferences prefs = UiPrefs.getPrefs(app);
        for (Map.Entry<String, ?> e : new TreeMap<String, Object>(prefs.getAll()).entrySet())
            if (e.getValue() instanceof Boolean || e.getValue() instanceof Integer) s.append(' ').append(e.getKey()).append('=').append(e.getValue());
        return s.append("\noemCoexist=").append(UiPrefs.isOemAvmCoexistEnabled(prefs)).append("\n\n").toString();
    }

    /** Everything at once for a report, including what Android itself noted. Result on the calling worker: a path, or null without a stick. */
    public static String full(Context context, String extra) {
        try {
            return FILES.submit(() -> {
                searchAt = 0;
                flush();
                if (!StorageIoGate.begin()) return null;
                try {
                    File folder = folder(context);
                    if (folder == null) return null;
                    File to = new File(folder, "complet_" + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date()) + END);
                    write(to, head() + extra + "\n\n--- Voiture ---\n" + com.drivehub.kamera.parking.ParkingSignalProbe.now(context)
                            + "\nCalibration des caméras : " + com.drivehub.kamera.birdseye.CalibrationStore.text(context) + "\n\n--- Android ---\n" + android());
                    return to.getAbsolutePath();
                } finally { StorageIoGate.end(); }
            }).get(30, TimeUnit.SECONDS);
        } catch (Exception failed) { Log.w(TAG, "No full journal", failed); return null; }
    }
    private static final java.util.regex.Pattern PLACE = java.util.regex.Pattern.compile("(?i)gps|gnss|latitude|longitude|\\b(lat|lon|lng)\\b|\\blocation\\[|nmea|\\$g[npl][a-z]{3},|geo:");
    /** Android notes where the car is; that is nobody's business. */
    static boolean place(String line) { return PLACE.matcher(line).find(); }

    private static String android() {
        StringBuilder s = new StringBuilder();
        Process p = null;
        try {
            p = new ProcessBuilder("logcat", "-d", "-v", "time", "-t", "4000").redirectErrorStream(true).start();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null && s.length() < 2_000_000; ) if (!place(line)) s.append(line).append('\n');
            }
        } catch (IOException | RuntimeException refused) { s.append("pas accessible : ").append(refused.getMessage()); }
        finally { if (p != null) p.destroy(); }
        return s.toString();
    }
}
