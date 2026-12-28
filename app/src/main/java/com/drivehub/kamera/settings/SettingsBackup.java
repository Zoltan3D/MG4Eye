package com.drivehub.kamera.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.signal.SignalService;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the settings, screen layouts and learned manoeuvres on the stick next to the recordings, so that they survive
 * removing the app. Saved by itself, and only when something changed. The built-in memory is spared.
 */
public final class SettingsBackup {
    private static final String FOLDER = "MG4Eye", NAME = "reglages_", END = ".txt", KEY_ANSWERED = "settingsBackupAnswered";
    private static final String[] STORES = {UiPrefs.REC_PREFS_NAME, "overlay_prefs"};
    private static final int KEEP = 10;
    private static final ExecutorService FILES = Executors.newSingleThreadExecutor(r -> new Thread(r, "SettingsBackup"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean asking;
    private SettingsBackup() {}

    /**
     * Next to the recordings: on the stick, or in the built-in memory only if the driver chose that for the dashcam.
     * Null while there is no such place, for example before the stick is ready after starting the car.
     */
    private static File folder(Context context) {
        DashcamStorageManager.Resolution place = DashcamStorageManager.resolve(context);
        return place.baseDir == null ? null : new File(place.baseDir, FOLDER);
    }
    /** Newest first; the name carries the time, because the file date is wrong on some sticks. */
    private static List<File> saved(File folder) {
        List<File> out = new ArrayList<>();
        File[] all = folder.listFiles((d, n) -> n.startsWith(NAME) && n.endsWith(END));
        if (all != null) for (File f : all) out.add(f);
        out.sort((a, b) -> b.getName().compareTo(a.getName()));
        return out;
    }
    private static String text(File f) {
        try { return f.length() > 4_000_000 ? null : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
        catch (IOException | RuntimeException gone) { return null; }
    }
    private static File newest(File folder) {
        for (File f : saved(folder)) if (SettingsText.read(text(f)) != null) return f;
        return null;
    }

    private static String now(Context context) {
        Map<String, Map<String, ?>> stores = new HashMap<>();
        for (String name : STORES) stores.put(name, context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll());
        return SettingsText.write(stores);
    }
    private static final int SAVED = 0, SAME = 1, NO_PLACE = 2, FAILED = 3;
    private static int write(Context context) {
        File folder = folder(context);
        if (folder == null) return NO_PLACE;
        String text = now(context), name = NAME + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date()) + END;
        List<File> old = saved(folder);
        if (!old.isEmpty() && text.equals(text(old.get(0)))) return SAME;
        File part = new File(folder, "reglages.part");
        try {
            if (!folder.isDirectory() && !folder.mkdirs()) return FAILED;
            Files.write(part.toPath(), text.getBytes(StandardCharsets.UTF_8));
            if (!part.renameTo(new File(folder, name))) return FAILED;
            for (int i = KEEP - 1; i < old.size(); i++) if (!old.get(i).delete()) Log.w("SettingsBackup", "Old copy stays");
            return SAVED;
        } catch (IOException | RuntimeException full) { Log.w("SettingsBackup", "Not saved in " + folder, full); return FAILED; }
    }

    /** When the screen closes. Never before the question about an older backup was answered: defaults must not cover it. */
    public static void auto(Context context) {
        Context app = context.getApplicationContext();
        if (UiPrefs.getPrefs(app).getBoolean(KEY_ANSWERED, false)) FILES.execute(() -> write(app));
    }

    /** First start after installing: offers what was saved before. */
    public static void offer(Activity activity) {
        SharedPreferences prefs = UiPrefs.getPrefs(activity);
        if (asking) return;
        if (prefs.getBoolean(KEY_ANSWERED, false)) { CameraOwner.ask(activity); return; }
        asking = true;
        FILES.execute(() -> {
            File place = folder(activity.getApplicationContext()), found = place == null ? null : newest(place);
            MAIN.post(() -> {
                asking = false;
                // Without a stick nobody knows whether there is a backup: ask again next time.
                if (place == null) { CameraOwner.ask(activity); return; }
                if (found == null) { prefs.edit().putBoolean(KEY_ANSWERED, true).apply(); CameraOwner.ask(activity); return; }
                // Not in the way of a manoeuvre; the next start asks again.
                if (activity.isFinishing() || activity.isDestroyed() || SignalService.isReverseActive()) return;
                ask(activity, found);
            });
        });
    }
    private static void ask(Activity activity, File found) {
        boolean fr = french(activity);
        new AlertDialog.Builder(activity)
                .setTitle(fr ? "Reprendre tes réglages ?" : "Restore your settings?")
                .setMessage((fr ? "Sauvegarde du " : "Saved on ") + date(found) + (fr ? ".\nRéglages, écrans et manœuvres apprises." : ".\nSettings, screens and learned manoeuvres."))
                .setPositiveButton(fr ? "Reprendre" : "Restore", (d, w) -> restore(activity, found))
                .setNegativeButton(fr ? "Repartir de zéro" : "Start fresh", (d, w) -> {
                    UiPrefs.getPrefs(activity).edit().putBoolean(KEY_ANSWERED, true).apply();
                    CameraOwner.ask(activity);
                })
                .setCancelable(false).show();
    }

    // ---- buttons in the settings ----
    public static void saveNow(Activity activity) {
        Context app = activity.getApplicationContext();
        FILES.execute(() -> {
            int n = write(app);
            boolean fr = french(app);
            if (n == SAVED || n == SAME) UiPrefs.getPrefs(app).edit().putBoolean(KEY_ANSWERED, true).apply();
            say(app, n == SAVED ? fr ? "Réglages sauvegardés sur la clé" : "Settings saved on the stick" : n == SAME ? fr ? "Déjà sauvegardé, rien n’a changé" : "Already saved, nothing changed"
                    : n == NO_PLACE ? fr ? "Branche une clé USB pour sauvegarder" : "Plug in a USB stick to save" : fr ? "Sauvegarde impossible sur cette clé" : "Could not save on this stick");
        });
    }
    public static void choose(Activity activity) {
        FILES.execute(() -> {
            List<File> all = new ArrayList<>();
            File place = folder(activity.getApplicationContext());
            if (place != null) for (File f : saved(place)) if (SettingsText.read(text(f)) != null) all.add(f);
            MAIN.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                boolean fr = french(activity);
                if (all.isEmpty()) { say(activity.getApplicationContext(), place == null ? fr ? "Branche la clé USB qui contient la sauvegarde" : "Plug in the stick with the backup" : fr ? "Aucune sauvegarde sur cette clé" : "No backup on this stick"); return; }
                String[] names = new String[all.size()];
                for (int i = 0; i < names.length; i++) names[i] = date(all.get(i));
                new AlertDialog.Builder(activity).setTitle(fr ? "Quelle sauvegarde reprendre ?" : "Which backup?")
                        .setItems(names, (d, which) -> restore(activity, all.get(which)))
                        .setNegativeButton(fr ? "Annuler" : "Cancel", null).show();
            });
        });
    }
    private static void restore(Activity activity, File file) {
        Context app = activity.getApplicationContext();
        FILES.execute(() -> {
            Map<String, Map<String, Object>> stores = SettingsText.read(text(file));
            boolean fr = french(app);
            if (stores == null) { say(app, fr ? "Sauvegarde illisible, rien n’a été changé" : "Unreadable backup, nothing was changed"); return; }
            // What is set now is kept as well, so that a wrong choice can be undone.
            if (UiPrefs.getPrefs(app).getBoolean(KEY_ANSWERED, false)) write(app);
            for (String name : STORES) {
                SharedPreferences p = app.getSharedPreferences(name, Context.MODE_PRIVATE);
                Map<String, Object> saved = stores.get(name);
                if (saved == null) continue;
                SharedPreferences.Editor e = p.edit();
                for (String key : p.getAll().keySet()) if (SettingsText.kept(key) && !saved.containsKey(key)) e.remove(key);
                for (Map.Entry<String, Object> s : saved.entrySet()) {
                    Object v = s.getValue();
                    if (v instanceof Boolean) e.putBoolean(s.getKey(), (Boolean) v);
                    else if (v instanceof Integer) e.putInt(s.getKey(), (Integer) v);
                    else if (v instanceof Long) e.putLong(s.getKey(), (Long) v);
                    else if (v instanceof Float) e.putFloat(s.getKey(), (Float) v);
                    else e.putString(s.getKey(), (String) v);
                }
                if (name.equals(UiPrefs.REC_PREFS_NAME)) e.putBoolean(KEY_ANSWERED, true);
                e.commit();
            }
            say(app, fr ? "Réglages repris" : "Settings restored");
            MAIN.post(() -> { if (!activity.isDestroyed()) activity.recreate(); });
        });
    }

    private static String date(File f) {
        String raw = f.getName().substring(NAME.length(), f.getName().length() - END.length());
        try { return DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).parse(raw)); }
        catch (java.text.ParseException other) { return raw; }
    }
    private static boolean french(Context c) { return "fr".equals(c.getResources().getConfiguration().locale.getLanguage()); }
    private static void say(Context app, String text) { MAIN.post(() -> Toast.makeText(app, text, Toast.LENGTH_LONG).show()); }
}
