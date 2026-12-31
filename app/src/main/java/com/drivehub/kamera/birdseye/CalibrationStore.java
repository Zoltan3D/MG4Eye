package com.drivehub.kamera.birdseye;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Last known good vehicle calibration (issue #152). Only used while the real file has not been
 * readable yet in this process (e.g. /configure mounted late at boot). As soon as the real file
 * is read it wins; an invalid real file is never replaced by this copy.
 */
public final class CalibrationStore {
    static final String FILE="calibration-last-good.bin";
    /** Hand alignment, and the calibration of the car it was made for. */
    public static final String KEY_ALIGN="mosaicAlign",KEY_ALIGN_FOR="mosaicAlignFor";
    private static CalibrationStore instance;
    private android.content.SharedPreferences prefs;
    private final File file;
    private String storedSha;
    private boolean realSeen;
    private BirdseyeCalibration fallback;

    CalibrationStore(File directory) {file=new File(directory,FILE);}

    /** Shared directory for the persisted calibration and projection meshes. */
    public static File directory(Context context) {
        return new File(context.getApplicationContext().getNoBackupFilesDir(),"birdseye");
    }
    public static synchronized CalibrationStore get(Context context) {
        if(instance==null){instance=new CalibrationStore(directory(context));instance.prefs=com.drivehub.kamera.settings.UiPrefs.getPrefs(context.getApplicationContext());}
        return instance;
    }

    /** Record a calibration that was just read and validated from the vehicle file. */
    synchronized void remember(BirdseyeCalibration real) {
        realSeen=true;fallback=null;
        if(real.sha256.equals(storedSha))return;
        File temp=new File(file.getParentFile(),FILE+".tmp");
        try {
            File parent=file.getParentFile();
            if(parent!=null&&!parent.isDirectory()&&!parent.mkdirs())throw new IOException("No directory");
            Files.write(temp.toPath(),real.bytes());
            Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            storedSha=real.sha256;
        }catch(IOException|RuntimeException failure) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            ProjectionDiskCache.warn("Cannot persist calibration: "+failure.getMessage());
        }
    }

    /** The stored copy if the real file was never readable in this process; null otherwise. */
    synchronized BirdseyeCalibration fallback() {
        if(realSeen)return null;
        if(fallback!=null)return fallback;
        try {
            fallback=BirdseyeCalibration.load(file.toPath());storedSha=fallback.sha256;
            ProjectionDiskCache.info("Using last known good calibration until the vehicle file is readable");
            return fallback;
        }catch(IOException|RuntimeException failure) {
            return null; // Absent or corrupt: behave exactly as without a store.
        }
    }

    synchronized boolean isFallback(BirdseyeCalibration calibration) {return calibration!=null&&fallback!=null&&calibration.sha256.startsWith(fallback.sha256);}

    /** The car's own camera calibration as text, so that a problem can be looked into with the right geometry. */
    public static String text(Context context) {
        try {return java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(new File(directory(context),FILE).toPath()));}
        catch(IOException|RuntimeException none) {return "-";}
    }

    /** As the car has it, without any alignment by hand. */
    public BirdseyeCalibration loadUntouched() throws IOException {return load(java.nio.file.Paths.get(BirdseyeCalibration.VEHICLE_PATH));}
    public BirdseyeCalibration loadVehicle() throws IOException {
        return aligned(load(java.nio.file.Paths.get(BirdseyeCalibration.VEHICLE_PATH)));
    }
    /** A garage that calibrates the cameras again makes the hand alignment wrong: it is dropped then. */
    private BirdseyeCalibration aligned(BirdseyeCalibration car) {
        if(prefs==null)return car;
        com.drivehub.kamera.mosaic.Alignment by=com.drivehub.kamera.mosaic.Alignment.parse(prefs.getString(KEY_ALIGN,""));
        if(by.none())return car;
        String made=prefs.getString(KEY_ALIGN_FOR,"");
        if(made.isEmpty())prefs.edit().putString(KEY_ALIGN_FOR,car.sha256).apply();
        else if(!made.equals(car.sha256)) {
            if(!isFallback(car))prefs.edit().remove(KEY_ALIGN).remove(KEY_ALIGN_FOR).apply();
            return car;
        }
        try{return car.turned(by);}catch(RuntimeException odd){return car;}
    }

    /** Reads the vehicle file, falling back to the stored copy only under the rules above. */
    BirdseyeCalibration load(java.nio.file.Path real) throws IOException {
        try {
            BirdseyeCalibration loaded=BirdseyeCalibration.load(real);remember(loaded);return loaded;
        }catch(IOException unreadable) {
            BirdseyeCalibration cached=fallback();
            if(cached==null)throw unreadable;
            return cached;
        }
    }
}
