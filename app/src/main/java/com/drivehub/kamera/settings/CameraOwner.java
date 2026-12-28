package com.drivehub.kamera.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import com.drivehub.kamera.R;
import com.drivehub.kamera.signal.OemTakeoverController;
import com.drivehub.kamera.signal.SignalService;

/** Who shows the cameras in reverse and when indicating: this app or the one from the factory. */
public final class CameraOwner {
    private static final String KEY_ASKED = "cameraOwnerAsked";
    private static boolean open;
    private CameraOwner() {}

    /** Asked once: until then the factory camera wins, and without a word that looks like a fault. */
    public static void ask(Activity activity) {
        SharedPreferences prefs = UiPrefs.getPrefs(activity);
        if (open || prefs.getBoolean(KEY_ASKED, false)) return;
        if (!UiPrefs.isOemAvmCoexistEnabled(prefs)) { prefs.edit().putBoolean(KEY_ASKED, true).apply(); return; }
        if (activity.isFinishing() || activity.isDestroyed() || SignalService.isReverseActive()) return;
        boolean fr = french(activity);
        open = true;
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(fr ? "Marche arrière et clignotant : qui s’affiche ?" : "Reverse and indicators: who is shown?")
                .setMessage((fr ? "Pour l’instant, la caméra MG d’origine passe devant MG4Eye.\n\n" : "For now the factory camera covers MG4Eye.\n\n")
                        + activity.getString(R.string.settings_oem_disable_warning_message, activity.getString(R.string.parking_oem_restore)))
                .setPositiveButton("MG4Eye", (d, w) -> {
                    UiPrefs.setOemAvmCoexistEnabled(prefs, false);
                    prefs.edit().putBoolean(KEY_ASKED, true).apply();
                })
                .setNegativeButton(fr ? "Caméra d’origine" : "Factory camera", (d, w) -> prefs.edit().putBoolean(KEY_ASKED, true).apply())
                .setCancelable(false).create();
        dialog.setOnDismissListener(d -> open = false);
        dialog.show();
    }

    /** What really happens now, in one line under the switch. */
    static String status(Context context) {
        boolean fr = french(context);
        OemTakeoverController.Snapshot s = SignalService.takeoverSnapshot();
        if (s == null) return fr ? "Service en cours de démarrage…" : "Service is starting…";
        switch (s.state) {
            case EXCLUSIVE: return fr ? "✓ MG4Eye a la main sur les caméras" : "✓ MG4Eye controls the cameras";
            case PREPARING: return fr ? "MG4Eye prend la main…" : "MG4Eye is taking over…";
            case OEM: return fr ? "La caméra d’origine passe devant MG4Eye" : "The factory camera covers MG4Eye";
            default: return (fr ? "✗ MG4Eye n’a pas pu prendre la main : " : "✗ MG4Eye could not take over: ") + s.detail;
        }
    }
    private static boolean french(Context c) { return "fr".equals(c.getResources().getConfiguration().locale.getLanguage()); }
}
