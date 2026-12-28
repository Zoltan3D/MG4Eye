package com.drivehub.kamera.log;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.util.Log;
import com.drivehub.kamera.birdseye.CameraPhotos;
import com.drivehub.kamera.helper.vehiclesensors.SystemPropertiesHelper;
import com.drivehub.kamera.helper.vehiclesensors.VehicleSpeedReader;
import com.drivehub.kamera.signal.SignalService;
import com.drivehub.kamera.steering.GearSnapshot;
import com.drivehub.kamera.steering.SteeringReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.DateFormat;
import java.util.Date;
import java.util.TimeZone;

/** Keeps the last minutes of driving data while the dashcam runs, and writes the file next to a saved clip. */
public final class DriveLogger {
    public static final String FILE = "dossier.html";
    private static final DriveLog LOG = new DriveLog();
    private static long placeMs;
    private static double latitude = Double.NaN, longitude = Double.NaN;
    private DriveLogger() {}

    /** A few times a second from the recorder. */
    public static void sample(Context context) {
        long now = System.currentTimeMillis();
        if (Math.abs(now - placeMs) > 2000) { placeMs = now; place(context); }
        GearSnapshot gear = SignalService.guidanceGear();
        int lamp = SystemPropertiesHelper.getInt("arcsoft.avm.mCurCarTurnLamp", 0);
        com.drivehub.kamera.signal.TurnSignal signal = com.drivehub.kamera.signal.TurnSignal.fromValue(lamp);
        boolean both = signal == com.drivehub.kamera.signal.TurnSignal.HAZARD;
        com.drivehub.kamera.steering.SteeringSnapshot wheel = SteeringReader.latest();
        synchronized (LOG) {
            LOG.add(new DriveLog.Sample(now, VehicleSpeedReader.readSpeedKmhOrNaN(), wheel.available ? wheel.rawDegrees : Float.NaN, gear.gear,
                    both || signal == com.drivehub.kamera.signal.TurnSignal.LEFT, both || signal == com.drivehub.kamera.signal.TurnSignal.RIGHT, latitude, longitude));
        }
    }
    private static void place(Context context) {
        try {
            LocationManager m = context.getSystemService(LocationManager.class);
            Location l = m == null ? null : m.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            // An old position would put the accident in the wrong street.
            boolean fresh = l != null && System.currentTimeMillis() - l.getTime() < 15_000;
            latitude = fresh ? l.getLatitude() : Double.NaN; longitude = fresh ? l.getLongitude() : Double.NaN;
        } catch (SecurityException | IllegalArgumentException denied) { latitude = longitude = Double.NaN; }
    }

    /** Called when a clip is being saved into this folder. */
    public static void save(Context context, File folder) {
        long event = System.currentTimeMillis();
        new Thread(() -> {
            String[] photos = CameraPhotos.take(folder);
            // The data after the moment matters as much as before.
            try { Thread.sleep(20_000); } catch (InterruptedException stop) { return; }
            DriveLog.Sample[] samples;
            synchronized (LOG) { samples = LOG.since(event - 60_000); }
            boolean fr = "fr".equals(context.getResources().getConfiguration().locale.getLanguage());
            String html = DriveLog.report(samples, event, DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.MEDIUM).format(new Date(event)), TimeZone.getDefault().getOffset(event), photos, new String[0], fr);
            try { Files.write(new File(folder, FILE).toPath(), html.getBytes(StandardCharsets.UTF_8)); }
            catch (IOException | RuntimeException full) { Log.w("DriveLogger", "No report", full); }
        }, "AccidentReport").start();
    }
}
