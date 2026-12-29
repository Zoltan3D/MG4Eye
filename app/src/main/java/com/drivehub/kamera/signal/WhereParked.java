package com.drivehub.kamera.signal;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import com.drivehub.kamera.birdseye.Album;
import com.drivehub.kamera.birdseye.CameraSnapshotCapture;
import com.drivehub.kamera.dashcam.ParkingSnapshot;
import com.drivehub.kamera.guard.PhoneAlert;
import com.drivehub.kamera.helper.vehiclesensors.CarApiFactory;
import com.drivehub.kamera.helper.vehiclesensors.CarServiceConnection;
import com.drivehub.kamera.settings.UiPrefs;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Sends the four views of the car park to the driver's phone. The picture is taken shortly after P was selected, while
 * the cameras still run, and leaves when the car is switched off. Fed a few times a second by the service.
 */
final class WhereParked {
    private static final int IGNITION = 289412477;
    /** Without a word from the ignition, standing in P this long means parked. */
    private static final long TAKE_MS = 2500, UNKNOWN_MS = 25_000, STALE_MS = 6 * 3600_000L;
    private final Context context;
    private final CarServiceConnection car;
    private long since, askedMs;
    private boolean taken, gone;
    private int ignition;
    private volatile File ready;
    private volatile long readyAt;

    WhereParked(Context context) {
        this.context = context.getApplicationContext();
        car = new CarServiceConnection(() -> CarApiFactory.create(this.context), SystemClock::elapsedRealtime);
        // A picture that found no network yesterday evening may still help this morning.
        File kept = new File(this.context.getCacheDir(), "parked.jpg");
        if (kept.isFile() && System.currentTimeMillis() - kept.lastModified() < STALE_MS) send(kept, kept.lastModified()); else kept.delete();
    }

    void sample(boolean on, int gear, float kmh) {
        long now = SystemClock.elapsedRealtime();
        if (!on || gear != 1) { if (gear != 0) { since = 0; taken = gone = false; ready = null; } return; }
        if (since == 0) { since = now; return; }
        if (!taken && now - since > TAKE_MS && !(kmh > 0.5f)) { taken = true; new Thread(this::take, "WhereParked").start(); }
        if (gone || ready == null) return;
        if (now - askedMs > 900) { askedMs = now; ignition = ignition(); }
        boolean off = ignition == 1 || ignition == 2;
        if (off || ignition == 0 && now - since > UNKNOWN_MS) leave();
    }
    /** The head unit is about to go: now or never. */
    void leaving() { if (!gone && ready != null) leave(); }
    private void leave() { gone = true; send(ready, readyAt); }
    void close() { car.close(); }

    private void take() {
        try {
            byte[] jpeg = ParkingSnapshot.four(CameraSnapshotCapture.capture());
            File file = new File(context.getCacheDir(), "parked.jpg");
            Files.write(file.toPath(), jpeg);
            readyAt = System.currentTimeMillis();
            ready = file;
            if (Album.add(context, "parking", jpeg) != null) Album.trim(context, "parking", 30);
        } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
        catch (IOException | RuntimeException | LinkageError | OutOfMemoryError absent) { Log.w("WhereParked", "No picture", absent); com.drivehub.kamera.dev.DevRuntimeLog.add("Parking", "pas de photo : " + absent); }
    }
    private void send(File file, long at) {
        boolean fr = "fr".equals(context.getResources().getConfiguration().locale.getLanguage());
        String time = new SimpleDateFormat(fr ? "HH'h'mm" : "HH:mm", Locale.ROOT).format(new Date(at));
        PhoneAlert.picture(context, (fr ? "Voiture garee a " : "Car parked at ") + time, file, file::delete);
    }
    /** 1 locked, 2 off, 3 accessories, 4 on, 5 starting; 0 when the car does not say. */
    private int ignition() {
        try {
            if (!car.ready()) return 0;
            Object sensors = car.manager("sensor");
            Object event = sensors == null ? null : sensors.getClass().getMethod("getLatestSensorEvent", int.class).invoke(sensors, IGNITION);
            int[] values = event == null ? null : (int[]) event.getClass().getField("intValues").get(event);
            return values != null && values.length > 0 ? values[0] : 0;
        } catch (Exception | LinkageError unknown) { car.failed(unknown); return 0; }
    }
}
