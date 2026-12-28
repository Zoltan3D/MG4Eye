package com.drivehub.kamera.guard;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import com.drivehub.kamera.settings.UiPrefs;
import java.io.File;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Sends a picture to the driver's phone through the free ntfy service. Off until switched on. Whoever knows the channel
 * name can read it, so the name is long and random. Needs internet in the car.
 */
public final class PhoneAlert {
    private static final String KEY_ON = "mosaicPhoneAlert", KEY_CHANNEL = "mosaicPhoneChannel", LETTERS = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final long PAUSE_MS = 60_000;
    private static final ExecutorService SENDER = Executors.newSingleThreadExecutor(task -> new Thread(task, "PhoneAlert"));
    private static long lastMs;
    private PhoneAlert() {}

    /** Channel to enter in the phone app, or empty when switched off. */
    public static String channel(Context context) { SharedPreferences p = UiPrefs.getPrefs(context); return p.getBoolean(KEY_ON, false) ? p.getString(KEY_CHANNEL, "") : ""; }
    public static String toggle(Context context) {
        SharedPreferences p = UiPrefs.getPrefs(context);
        boolean on = !p.getBoolean(KEY_ON, false);
        String name = p.getString(KEY_CHANNEL, "");
        if (name.isEmpty()) {
            SecureRandom random = new SecureRandom();
            StringBuilder s = new StringBuilder("mg4eye-");
            for (int i = 0; i < 14; i++) s.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
            name = s.toString();
        }
        p.edit().putBoolean(KEY_ON, on).putString(KEY_CHANNEL, name).apply();
        return on ? name : "";
    }

    /** Knocks always; somebody close at most once a minute; passers-by never. */
    public static void send(Context context, AbsenceReport.Event e, File photo) {
        String channel = channel(context);
        if (channel.isEmpty() || e.level() == AbsenceReport.PASSED) return;
        long now = System.currentTimeMillis();
        if (!e.shock && now - lastMs < PAUSE_MS) return;
        lastMs = now;
        boolean fr = "fr".equals(context.getResources().getConfiguration().locale.getLanguage());
        String title = (e.shock ? fr ? "Choc sur ta voiture" : "Your car was knocked" : fr ? "Quelqu'un reste tout pres de ta voiture" : "Somebody stays close to your car") + " - " + plain(AbsenceReport.side(e.side, fr));
        SENDER.execute(() -> {
            HttpURLConnection c = null;
            try {
                byte[] body = photo.isFile() ? Files.readAllBytes(photo.toPath()) : title.getBytes("UTF-8");
                c = (HttpURLConnection) new URL("https://ntfy.sh/" + channel).openConnection();
                c.setRequestMethod("PUT"); c.setDoOutput(true); c.setConnectTimeout(8000); c.setReadTimeout(15000);
                c.setRequestProperty("Title", title);
                c.setRequestProperty("Priority", e.shock ? "urgent" : "default");
                if (photo.isFile()) c.setRequestProperty("Filename", "photo.jpg");
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = c.getOutputStream()) { out.write(body); }
                if (c.getResponseCode() / 100 != 2) Log.w("PhoneAlert", "Answer " + c.getResponseCode());
            } catch (java.io.IOException | RuntimeException offline) { Log.w("PhoneAlert", "Not sent: " + offline.getMessage()); }
            finally { if (c != null) c.disconnect(); }
        });
    }
    /** HTTP headers are plain ASCII. */
    private static String plain(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("[^\\x20-\\x7e]", ""); }
}
