package com.drivehub.kamera.ota;

import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.drivehub.kamera.BuildConfig;
import com.drivehub.kamera.R;
import com.drivehub.kamera.dashcam.RecordingService;
import com.drivehub.kamera.helper.vehiclesensors.VehicleSpeedReader;
import com.drivehub.kamera.settings.UiPrefs;
import com.drivehub.kamera.signal.SignalService;

/** The update page: one button that downloads, checks and installs, and says on the page what it is doing. */
public final class OtaController {
    private enum Step { CHECKING, CURRENT, AVAILABLE, OFFLINE, DOWNLOADING, VERIFYING, WAITING, INSTALLING, FAILED }

    private final AppCompatActivity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Step step = Step.CHECKING;
    private OtaUpdateManager.UpdateInfo info;
    private long downloadId;
    private int percent;
    private String failure = "";
    /** The package is here and genuine, only the installation refused. */
    private boolean byHand;
    // Null while the page is closed; the work goes on without it.
    private TextView title, status, button, manual, notes;
    private View notesCard;
    private ProgressBar bar;

    public OtaController(AppCompatActivity activity) { this.activity = activity; }

    public void setup(Dialog dialog) {
        title = dialog.findViewById(R.id.tvUpdateTitle);
        status = dialog.findViewById(R.id.tvUpdateStatus);
        bar = dialog.findViewById(R.id.pbUpdate);
        button = dialog.findViewById(R.id.btnUpdate);
        manual = dialog.findViewById(R.id.btnUpdateManual);
        notes = dialog.findViewById(R.id.tvUpdateChangelog);
        notesCard = dialog.findViewById(R.id.cardUpdateNotes);
        if (button == null) return;
        button.setOnClickListener(v -> press());
        manual.setOnClickListener(v -> openDownloads());
        if (!working()) check(); else render();
    }

    public void stop() { title = status = button = manual = notes = null; notesCard = null; bar = null; }

    private boolean working() { return step == Step.DOWNLOADING || step == Step.VERIFYING || step == Step.WAITING || step == Step.INSTALLING; }
    private void go(Step next) { step = next; render(); }
    private void fail(String reason) { failure = reason == null ? "" : reason; go(Step.FAILED); }

    private void press() {
        if (working() || step == Step.CHECKING) return;
        if (info != null && info.success && info.updateAvailable) download(); else check();
    }

    private void check() {
        go(Step.CHECKING);
        OtaUpdateManager.checkForUpdates(activity, false, found -> {
            info = found;
            OtaWatch.found(activity, found);
            go(found == null || !found.success ? Step.OFFLINE : found.updateAvailable ? Step.AVAILABLE : Step.CURRENT);
        });
    }

    private void download() {
        if (info.expectedSha256 == null || info.expectedSha256.trim().isEmpty()) { fail(activity.getString(R.string.ota_error_no_hash)); return; }
        byHand = false; percent = 0;
        if (UsbUpdate.from(info)) { downloadId = 0; verify(); return; }
        try {
            downloadId = OtaUpdateManager.enqueueDownload(activity, info);
            OtaWatch.remember(activity, downloadId);
        } catch (RuntimeException e) { fail(e.getMessage()); return; }
        go(Step.DOWNLOADING);
        main.postDelayed(this::watch, 300);
    }

    private void watch() {
        DownloadManager downloads = activity.getSystemService(DownloadManager.class);
        try (Cursor c = downloads.query(new DownloadManager.Query().setFilterById(downloadId))) {
            if (c == null || !c.moveToFirst()) { fail(activity.getString(R.string.ota_progress_missing)); return; }
            int state = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            long done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)), all = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            if (state == DownloadManager.STATUS_FAILED) {
                fail(activity.getString(R.string.update_download_failed, c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))));
                return;
            }
            if (state == DownloadManager.STATUS_SUCCESSFUL) { verify(); return; }
            percent = all > 0 ? (int) (done * 100 / all) : 0;
            render();
            main.postDelayed(this::watch, 400);
        } catch (RuntimeException e) { fail(e.getClass().getSimpleName()); }
    }

    private void verify() {
        go(Step.VERIFYING);
        Uri apk;
        try { apk = UsbUpdate.from(info) ? UsbUpdate.file(info) : downloaded(); } catch (RuntimeException e) { fail(e.getClass().getSimpleName()); return; }
        OtaUpdateManager.verifyDownloadedApk(activity, downloadId, apk, info, (genuine, sha, message) -> {
            if (!genuine) { fail(message); return; }
            byHand = !UsbUpdate.from(info);
            install(apk);
        });
    }

    /** The app is gone for some seconds, so never while the car moves. */
    private void install(Uri apk) {
        float kmh = VehicleSpeedReader.readSpeedKmhOrNaN();
        if (SignalService.isReverseActive() || kmh > 1) {
            if (step != Step.WAITING) go(Step.WAITING);
            main.postDelayed(() -> install(apk), 1500);
            return;
        }
        go(Step.INSTALLING);
        // The installation ends this process: a clip still being written would be unreadable.
        boolean recording = RecordingService.isRunning();
        if (recording) RecordingService.stopIfRunning(activity);
        OtaWatch.reopen(activity, title != null);
        main.postDelayed(() -> OtaUpdateManager.installVerifiedApk(activity, downloadId, apk, info, (fallback, error) -> {
            OtaWatch.reopen(activity, false);
            if (recording) RecordingService.startIfDashcamEnabled(activity);
            com.drivehub.kamera.dev.DevRuntimeLog.add("Ota", "Install refused: " + error);
            fail(activity.getString(R.string.ota_progress_install_failed, String.valueOf(error)));
        }), recording ? 2500 : 300);
    }

    private Uri downloaded() {
        DownloadManager downloads = activity.getSystemService(DownloadManager.class);
        Uri uri = downloads.getUriForDownloadedFile(downloadId);
        if (uri == null) throw new IllegalStateException("No file");
        return uri;
    }

    private void openDownloads() {
        try { activity.startActivity(new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException e) { fail(activity.getString(R.string.ota_dialog_open_downloads_failed_message, e.getClass().getSimpleName())); }
    }

    // ---- page ----
    private void render() {
        if (button == null) return;
        boolean newer = info != null && info.success && info.updateAvailable;
        title.setText(newer ? "MG4Eye " + BuildConfig.VERSION_NAME + "  →  " + info.latestVersion : "MG4Eye " + BuildConfig.VERSION_NAME);
        status.setText(say());
        bar.setVisibility(working() ? View.VISIBLE : View.GONE);
        bar.setIndeterminate(step != Step.DOWNLOADING || percent == 0);
        bar.setProgress(percent);
        int accent = UiPrefs.getAccentColorInt(UiPrefs.getPrefs(activity));
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setIndeterminateTintList(ColorStateList.valueOf(accent));
        boolean idle = !working() && step != Step.CHECKING;
        button.setVisibility(idle ? View.VISIBLE : View.GONE);
        button.setText(newer ? step == Step.FAILED ? activity.getString(R.string.update_again) : activity.getString(R.string.update_now, info.latestVersion) : activity.getString(R.string.update_check));
        android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable();
        back.setCornerRadius(18 * activity.getResources().getDisplayMetrics().density);
        back.setColor(newer ? accent : 0xFF2C3540);
        button.setBackground(back);
        button.setTextColor(newer && UiPrefs.isLightColor(accent) ? 0xFF111111 : 0xFFFFFFFF);
        manual.setVisibility(step == Step.FAILED && byHand ? View.VISIBLE : View.GONE);
        String text = info == null || !info.success ? "" : OtaReleaseAssets.normalizeReleaseNotes(info.releaseNotes);
        notesCard.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        notes.setText(text);
    }
    private String say() {
        switch (step) {
            case CHECKING: return activity.getString(R.string.ota_status_checking);
            case CURRENT: return activity.getString(R.string.update_current);
            case AVAILABLE: return activity.getString(UsbUpdate.from(info) ? R.string.update_on_stick : R.string.update_available);
            case OFFLINE: return activity.getString(R.string.update_offline);
            case DOWNLOADING: return activity.getString(R.string.update_downloading, percent);
            case VERIFYING: return activity.getString(R.string.ota_progress_verifying);
            case WAITING: return activity.getString(R.string.update_waiting);
            case INSTALLING: return activity.getString(R.string.update_installing);
            default: return failure;
        }
    }
}
