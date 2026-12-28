package com.drivehub.kamera.birdseye;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import com.drivehub.kamera.guard.AbsenceReport;
import com.drivehub.kamera.guard.ApproachWatch;
import com.drivehub.kamera.guard.PhoneAlert;
import com.drivehub.kamera.settings.UiPrefs;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Runs beside the surveillance recording and notes who came close. It borrows the pictures the recorder already gets,
 * so it opens no camera by itself, and a failure here never touches the recording.
 */
public final class ParkedGuard implements SensorEventListener, ApproachWatch.Listener {
    public static final String KEY_REPORT = "mosaicAbsencePath", KEY_NEW = "mosaicAbsenceNew";
    private static final long EVERY_MS = 250, SAVE_MS = 20_000;
    private static final double KNOCK = 0.7;
    private static ParkedGuard running;

    private final Context context;
    private final File directory;
    private final HandlerThread thread = new HandlerThread("ParkedGuard");
    private final Handler handler;
    private final int owner = BirdseyeOwnerIds.next();
    private final ByteBuffer[] frame = new ByteBuffer[4];
    private final long[] lastUs = new long[4];
    private final AbsenceReport report = new AbsenceReport(System.currentTimeMillis());
    private final ApproachWatch.Knock knock = new ApproachWatch.Knock(KNOCK);
    private ApproachWatch watch;
    private long savedMs, attachedMs;
    private boolean stopped;

    /** Called by the recorder once the surveillance folder is known. */
    public static synchronized void start(Context context, File directory) {
        if (running != null) running.finish(false);
        running = new ParkedGuard(context.getApplicationContext(), directory);
        running.handler.post(running.round);
    }
    public static synchronized void stop() { if (running != null) running.finish(true); running = null; }

    private ParkedGuard(Context context, File directory) {
        this.context = context; this.directory = directory;
        thread.start();
        handler = new Handler(thread.getLooper());
        for (int i = 0; i < 4; i++) frame[i] = ByteBuffer.allocateDirect(720 * 480 * 2).order(ByteOrder.nativeOrder());
        handler.post(() -> {
            SensorManager sensors = context.getSystemService(SensorManager.class);
            Sensor s = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (s == null || !sensors.registerListener(this, s, 20_000, handler)) Log.w("ParkedGuard", "No accelerometer: knocks are not detected");
        });
    }

    private final Runnable round = new Runnable() {
        @Override public void run() {
            if (stopped) return;
            try { look(); } catch (IOException | RuntimeException error) { Log.w("ParkedGuard", "Round failed", error); }
            handler.postDelayed(this, EVERY_MS);
        }
    };
    private void look() throws IOException {
        if (watch == null) {
            RivelaScene scene = new RivelaScene(CalibrationStore.get(context).loadVehicle());
            watch = new ApproachWatch(new com.drivehub.kamera.rivela.FisheyeCamera[]{scene.camera(0), scene.camera(1), scene.camera(2), scene.camera(3)}, scene.car, this);
        }
        long now = SystemClock.elapsedRealtime();
        // Attaching again is cheap and brings back a camera that was lent to someone else.
        if (now - attachedMs > 2000) { attachedMs = now; for (int i = 0; i < 4; i++) try { BirdseyeNative.attach(owner, i); } catch (RuntimeException absent) { } }
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            frame[i].position(0);
            long at = BirdseyeNative.copy(owner, i, frame[i], lastUs[i]);
            if (at <= lastUs[i]) continue;
            lastUs[i] = at; any = true;
            watch.sample(i, frame[i]);
        }
        if (any) watch.step(now, System.currentTimeMillis());
        if (now - savedMs > SAVE_MS) { savedMs = now; save(); }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        if (!stopped && watch != null && knock.feel(e.values[0], e.values[1], e.values[2], SystemClock.elapsedRealtime())) watch.shock(SystemClock.elapsedRealtime(), System.currentTimeMillis());
    }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
    @Override public void photo(int camera, String name) { CameraPhotos.write(new File(directory, name), CameraPhotos.jpeg(frame[camera], 80)); }
    @Override public void finished(AbsenceReport.Event event) {
        report.add(event);
        save();
        PhoneAlert.send(context, event, new File(directory, event.photo));
    }

    private void save() {
        report.to = Math.max(report.to, System.currentTimeMillis());
        // The power may go at any moment: the report on the stick is always complete.
        CameraPhotos.write(new File(directory, "absence_" + report.from + ".txt"), report.format().getBytes(StandardCharsets.UTF_8));
        prefs().edit().putString(KEY_REPORT, new File(directory, "absence_" + report.from + ".txt").getAbsolutePath()).putBoolean(KEY_NEW, true).apply();
    }
    private SharedPreferences prefs() { return UiPrefs.getPrefs(context); }

    private void finish(boolean show) {
        handler.post(() -> {
            if (stopped) return;
            stopped = true;
            SensorManager sensors = context.getSystemService(SensorManager.class);
            if (sensors != null) sensors.unregisterListener(this);
            if (watch != null) watch.close();
            save();
            BirdseyeNative.detach(owner);
            // The driver is back: show the pictures at once when there is something to see.
            if (show && report.notable()) try {
                context.startActivity(com.drivehub.kamera.MainActivity.showCameraIntent(context, com.drivehub.kamera.camera.CameraIndex.FRONT.getVideoIndex()));
            } catch (RuntimeException notNow) { Log.w("ParkedGuard", "Report waits for the next opening", notNow); }
            thread.quitSafely();
        });
    }

    /** Last report, or null. */
    public static AbsenceReport load(Context context) {
        String path = UiPrefs.getPrefs(context).getString(KEY_REPORT, "");
        if (path.isEmpty()) return null;
        try { return AbsenceReport.parse(new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8)); }
        catch (IOException | RuntimeException unplugged) { return null; }
    }
    public static File folder(Context context) { String path = UiPrefs.getPrefs(context).getString(KEY_REPORT, ""); return path.isEmpty() ? null : new File(path).getParentFile(); }
}
