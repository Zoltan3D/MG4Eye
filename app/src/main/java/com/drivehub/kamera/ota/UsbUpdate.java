package com.drivehub.kamera.ota;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import com.drivehub.kamera.BuildConfig;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.dashcam.StorageIoGate;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;

/** A newer MG4Eye package copied onto the stick, for a car without network. It is read only, and signed like this one. */
final class UsbUpdate {
    static final String SOURCE = "usb";
    private static String knownFile = "", knownSha;
    private UsbUpdate() { }

    /** MG4Eye-0.3.8.apk, also as a browser renames it: "MG4Eye-0.3.8 (1).apk". */
    static boolean named(String file) {
        String n = file.toLowerCase(Locale.ROOT);
        return n.startsWith("mg4eye") && n.endsWith(".apk");
    }
    static boolean from(OtaUpdateManager.UpdateInfo info) { return info != null && SOURCE.equals(info.resolvedSource); }
    static Uri file(OtaUpdateManager.UpdateInfo info) { return Uri.fromFile(new File(info.downloadUrl)); }

    /** Newest one on the stick, or null. Worker thread only. */
    static OtaUpdateManager.UpdateInfo find(Context context) {
        if (!StorageIoGate.begin()) return null;
        try {
            File best = null;
            String version = "";
            long code = BuildConfig.VERSION_CODE;
            PackageManager packages = context.getPackageManager();
            for (File root : DashcamStorageManager.stickFolders(context)) for (File folder : new File[]{root, new File(root, "MG4Eye"), new File(root, "Download")}) {
                File[] all = folder.listFiles((dir, name) -> named(name));
                if (all != null) for (File f : all) {
                    // The version alone is read quickly; checking who signed it takes the whole file.
                    PackageInfo p = packages.getPackageArchiveInfo(f.getPath(), 0);
                    if (p == null || !context.getPackageName().equals(p.packageName) || p.versionCode <= code || p.versionName == null) continue;
                    p = packages.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
                    if (p == null || !genuine(packages, context, p)) { com.drivehub.kamera.dev.DevRuntimeLog.add("Ota", f.getName() + " : autre signature"); continue; }
                    best = f; code = p.versionCode; version = p.versionName;
                }
            }
            if (best == null) return null;
            String key = best.getPath() + best.length() + best.lastModified(), sha = key.equals(knownFile) ? knownSha : null;
            if (sha == null) { try (InputStream in = new FileInputStream(best)) { sha = OtaApkVerifier.computeSha256(in, null); } knownSha = sha; knownFile = key; }
            OtaUpdateManager.SourceStatus none = new OtaUpdateManager.SourceStatus(SOURCE, true, best.getName());
            return new OtaUpdateManager.UpdateInfo(true, true, BuildConfig.VERSION_NAME, version, version, "", best.getPath(), best.getName(), sha, "", false, false, none, none, SOURCE);
        } catch (Exception unreadable) {
            com.drivehub.kamera.dev.DevRuntimeLog.add("Ota", "stick: " + unreadable);
            return null;
        } finally { StorageIoGate.end(); }
    }
    private static boolean genuine(PackageManager packages, Context context, PackageInfo other) throws PackageManager.NameNotFoundException {
        Signature[] mine = packages.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
        return mine != null && mine.length > 0 && other.signatures != null && new HashSet<>(Arrays.asList(mine)).equals(new HashSet<>(Arrays.asList(other.signatures)));
    }
}
