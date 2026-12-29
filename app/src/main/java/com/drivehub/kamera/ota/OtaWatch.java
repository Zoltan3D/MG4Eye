package com.drivehub.kamera.ota;

import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import com.drivehub.kamera.BuildConfig;
import com.drivehub.kamera.settings.UiPrefs;

/** Looks for a new version now and then while the car is parked. It only tells: installing always takes a tap. */
public final class OtaWatch {
    private static final String KEY_CHECKED = "otaCheckedMs", KEY_DOWNLOAD = "otaDownloadId", KEY_FROM = "otaDownloadFrom";
    static final long PAUSE_MS = 30 * 60_000L;
    private static volatile String available = "";
    private OtaWatch() { }

    public interface Found { void version(String name); }
    /** Newer version seen by the last check, or empty. */
    public static String available() { return available; }

    /** The clock of the car may jump back: then it is simply time again. */
    static boolean due(long now, long last) { return last <= 0 || now < last || now - last >= PAUSE_MS; }

    /** @param found called on the main thread, only when there is something new */
    public static void check(Context context, Found found) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = UiPrefs.getPrefs(app);
        tidy(app, prefs);
        long now = System.currentTimeMillis();
        if (!due(now, prefs.getLong(KEY_CHECKED, 0))) { if (!available.isEmpty()) found.version(available); return; }
        OtaUpdateManager.checkForUpdates(app, false, info -> {
            found(app, info);
            if (!available.isEmpty()) found.version(available);
        });
    }
    static void found(Context context, OtaUpdateManager.UpdateInfo info) {
        // Without network the next opening tries again.
        if (info == null || !info.success) return;
        available = info.updateAvailable ? info.latestVersion : "";
        UiPrefs.getPrefs(context).edit().putLong(KEY_CHECKED, System.currentTimeMillis()).apply();
    }

    static void remember(Context context, long downloadId) {
        UiPrefs.getPrefs(context).edit().putLong(KEY_DOWNLOAD, downloadId).putInt(KEY_FROM, BuildConfig.VERSION_CODE).apply();
    }
    /** Once the new version runs, its package has no business in the internal memory any more. */
    private static void tidy(Context app, SharedPreferences prefs) {
        long id = prefs.getLong(KEY_DOWNLOAD, 0);
        if (id <= 0 || prefs.getInt(KEY_FROM, 0) == BuildConfig.VERSION_CODE) return;
        try {
            DownloadManager downloads = app.getSystemService(DownloadManager.class);
            if (downloads != null) downloads.remove(id);
        } catch (RuntimeException gone) { android.util.Log.w("Ota", "Old package not removed", gone); }
        prefs.edit().remove(KEY_DOWNLOAD).remove(KEY_FROM).apply();
    }
}
