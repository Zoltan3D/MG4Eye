package com.drivehub.kamera.birdseye;

import android.content.SharedPreferences;
import com.drivehub.kamera.mosaic.MosaicController;
import com.drivehub.kamera.dashcam.DashcamSettingsController;
import com.drivehub.kamera.dashcam.DashcamStorageManager;
import com.drivehub.kamera.mosaic.Opt;
import com.drivehub.kamera.mosaic.TunePanel;
import com.drivehub.kamera.mosaic.Tune;
import com.drivehub.kamera.settings.UiPrefs;
import com.drivehub.kamera.steering.GuidelineWidth;
import com.drivehub.kamera.tow.TowMode;

/** Settings of the camera screen. Those that other parts of the app read keep their old place, so that both always agree. */
final class TuneStore implements MosaicController.Store {
    private final SharedPreferences p;
    TuneStore(SharedPreferences prefs) { p = prefs; }

    @Override public String get(String key) {
        if (key.startsWith("tune_")) { Integer shared = shared(key.substring(5)); if (shared != null) return String.valueOf(shared); }
        return p.getString(key, null);
    }
    @Override public void put(String key, String value) {
        SharedPreferences.Editor e = p.edit();
        if (!key.startsWith("tune_") || !share(e, key.substring(5), Integer.parseInt(value))) e.putString(key, value);
        e.apply();
    }

    /** The driver chose the internal memory; it has a limit of its own. */
    private boolean inside() { return DashcamStorageManager.getStorageTarget(p) == DashcamStorageManager.TARGET_INTERNAL_ONLY; }
    private static int bit(boolean on) { return on ? 1 : 0; }
    private Integer shared(String name) {
        switch (Opt.valueOf(name)) {
            case GUIDES: return bit(p.getBoolean(UiPrefs.KEY_PARKING_SURROUND_GUIDES, true));
            case WIDTH: return bit(UiPrefs.getParkingGuideWidthMode(p) == GuidelineWidth.Mode.BODY);
            case PAINT: return UiPrefs.getBirdseyeCarColor(p).ordinal();
            case SPIN_X: return bit(p.getBoolean(UiPrefs.KEY_ORBIT_INVERT_X, false));
            case SPIN_Y: return bit(p.getBoolean(UiPrefs.KEY_ORBIT_INVERT_Y, false));
            case CLOSE: return bit(UiPrefs.isParkingAutoCloseEnabled(p));
            case CLOSE_KMH: return UiPrefs.getParkingAutoCloseSpeedKmh(p);
            case CLOSE_P: return bit(UiPrefs.isParkingAutoCloseOnParkEnabled(p));
            case OPEN_D: return bit(UiPrefs.isParkingAutoOpenDriveEnabled(p));
            case STAY_R: return bit(p.getBoolean(UiPrefs.KEY_PARKING_REVERSE_FOREGROUND, true));
            case SIGNAL: return !UiPrefs.isOverlayOnSignalEnabled(p) ? 0 : UiPrefs.isSignalFullView(p) ? 2 : 1;
            case DASH_LENGTH: { int sec = DashcamSettingsController.getSegmentDurationSec(p), i = 0; while (i < 4 && TunePanel.clipSeconds(i) < sec) i++; return i; }
            case DASH_COUNT: return inside() ? DashcamSettingsController.getRetentionClipCount(p) : DashcamStorageManager.getUsbRetentionClipCount(p);
            case DASH_FULL: return bit(p.getBoolean(DashcamSettingsController.KEY_STOP_WHEN_FULL, false));
            case SIGNAL_KMH: return UiPrefs.isLaneChangesOnlyEnabled(p) ? UiPrefs.getLaneChangeMinSpeedKmh(p) : 0;
            case SIGNAL_LATE: return Math.round(UiPrefs.getOverlayHideDelayMs(p) / 100f);
            case SIGNAL_ROUND: return UiPrefs.getTileCornerRadiusSetting(p);
            case SIGNAL_TURN: return bit(p.getBoolean(UiPrefs.KEY_OVERLAY_ROTATE_TO_DRIVING_DIRECTION, true));
            // "Aim the ball" only lives here; the older switch knows on and off.
            case TOW: { boolean on = UiPrefs.getParkingTowMode(p) != TowMode.Mode.OFF; return on ? 2 : "1".equals(p.getString(Tune.key(Opt.TOW), null)) ? 1 : 0; }
            case TOW_LEN: return Math.round(UiPrefs.getTrailerDrawbarMm(p) / 100f);
            default: return null;
        }
    }
    private boolean share(SharedPreferences.Editor e, String name, int v) {
        boolean on = v > 0;
        switch (Opt.valueOf(name)) {
            case GUIDES: e.putBoolean(UiPrefs.KEY_PARKING_SURROUND_GUIDES, on); return true;
            case WIDTH: e.putString(UiPrefs.KEY_PARKING_GUIDE_WIDTH_MODE, (on ? GuidelineWidth.Mode.BODY : GuidelineWidth.Mode.MIRRORS).id); return true;
            case PAINT: e.putString(UiPrefs.KEY_PARKING_BIRDSEYE_CAR_COLOR, BirdseyeCarColor.values()[v].id); return true;
            case SPIN_X: e.putBoolean(UiPrefs.KEY_ORBIT_INVERT_X, on); return true;
            case SPIN_Y: e.putBoolean(UiPrefs.KEY_ORBIT_INVERT_Y, on); return true;
            case CLOSE: e.putBoolean(UiPrefs.KEY_PARKING_AUTO_CLOSE, on); return true;
            case CLOSE_KMH: e.putInt(UiPrefs.KEY_PARKING_AUTO_CLOSE_SPEED, v); return true;
            case CLOSE_P: e.putBoolean(UiPrefs.KEY_PARKING_AUTO_CLOSE_ON_PARK, on); return true;
            case OPEN_D: e.putBoolean(UiPrefs.KEY_PARKING_AUTO_OPEN_DRIVE, on); return true;
            case STAY_R: e.putBoolean(UiPrefs.KEY_PARKING_REVERSE_FOREGROUND, on); return true;
            case SIGNAL: e.putBoolean(UiPrefs.KEY_OVERLAY_ON_SIGNAL, on); if (on) e.putBoolean(UiPrefs.KEY_SIGNAL_FULL_VIEW, v == 2); return true;
            case DASH_LENGTH: e.putInt(DashcamSettingsController.KEY_SEGMENT_SEC, TunePanel.clipSeconds(v)); return true;
            case DASH_COUNT: if (inside()) DashcamSettingsController.setRetentionClipCount(p, v); else DashcamStorageManager.setUsbRetentionClipCount(p, v); return true;
            case DASH_FULL: e.putBoolean(DashcamSettingsController.KEY_STOP_WHEN_FULL, on); return true;
            case SIGNAL_KMH: e.putBoolean(UiPrefs.KEY_LANE_CHANGES_ONLY, on); if (on) e.putInt(UiPrefs.KEY_LANE_CHANGE_MIN_SPEED_KMH, v); return true;
            case SIGNAL_LATE: e.putInt(UiPrefs.KEY_OVERLAY_HIDE_DELAY_MS, v * 100); return true;
            case SIGNAL_ROUND: e.putInt(UiPrefs.KEY_TILE_CORNER_RADIUS, v); return true;
            case SIGNAL_TURN: e.putBoolean(UiPrefs.KEY_OVERLAY_ROTATE_TO_DRIVING_DIRECTION, on); return true;
            case TOW: e.putString(UiPrefs.KEY_PARKING_TOW_MODE, (v == 2 ? TowMode.Mode.ON : TowMode.Mode.OFF).id); return false;
            case TOW_LEN: e.putInt(UiPrefs.KEY_TRAILER_DRAWBAR_MM, v * 100); return true;
            // Kept as before, and handed on to the other windows of the app.
            case ACCENT: e.putString(UiPrefs.KEY_ACCENT_COLOR, String.format(java.util.Locale.ROOT, "#%06X", Tune.ACCENTS[v] & 0xFFFFFF)); return false;
            default: return false;
        }
    }
}
