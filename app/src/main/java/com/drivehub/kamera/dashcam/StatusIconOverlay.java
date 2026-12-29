package com.drivehub.kamera.dashcam;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.Nullable;

import com.drivehub.kamera.dev.DevRuntimeLog;
import com.drivehub.kamera.camera.FloatingWindowGeometry;
import com.drivehub.kamera.camera.FloatingWindowPlacement;
import com.drivehub.kamera.settings.UiPrefs;

/** Small dot above every app: green records, blue another app has the cameras, red nothing is recorded. The finger moves it. */
public final class StatusIconOverlay {
    private static final String TAG = "StatusIcon";
    // The old system overlay types never receive a touch, so the dot could not be moved.
    private static final int[] WINDOW_TYPES = {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    };
    public static final String KEY = "dashcamStatusIcon";
    /** The dot itself is small; around it there is room for a finger. */
    private static final int DOT_DP = 7, TOUCH_DP = 44;
    public static boolean enabled(android.content.SharedPreferences prefs) { return prefs.getBoolean(KEY, true); }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private WindowManager.LayoutParams params;
    private DotView view;
    private String shownStatus;
    private FloatingWindowGeometry geometry;

    public StatusIconOverlay(Context context) {
        this.context = context.getApplicationContext();
    }

    public void update(@Nullable String status) {
        main.post(() -> {
            if (status == null) {
                removeNow();
                return;
            }
            show(status);
        });
    }

    public void hide() {
        main.post(this::removeNow);
    }

    public void reposition() {
        main.post(this::repositionNow);
    }

    private void repositionNow() {
        if (view == null || windowManager == null || params == null) return;
        Point size = FloatingWindowGeometry.screenSize(context);
        Rect bounds = geometry != null && geometry.isMeasured()
                ? geometry.screenBounds() : new Rect(0, 0, size.x, size.y);
        FloatingWindowPlacement place = FloatingWindowPlacement.calculate(
                getPositionX(context), getPositionY(context), params.width, params.height,
                geometry == null ? 0 : geometry.originX(), geometry == null ? 0 : geometry.originY(),
                bounds.left, bounds.top, bounds.right, bounds.bottom);
        if (params.x != place.windowX || params.y != place.windowY) {
            params.x = place.windowX;
            params.y = place.windowY;
            if (geometry != null) geometry.updateLayout();
        }
        if (geometry != null && geometry.isMeasured()) view.setAlpha(1f);
    }

    private void removeNow() {
        if (geometry != null) { geometry.close(); geometry = null; }
        if (windowManager != null && view != null) {
            try {
                windowManager.removeView(view);
            } catch (RuntimeException e) {
                Log.w(TAG, "Could not remove status dot", e);
            }
        }
        view = null;
        windowManager = null;
        params = null;
        shownStatus = null;
    }

    private int colourFor(String status) {
        if (RecordingService.STATUS_RECORDING.equals(status)) {
            return DashcamEventOverlayService.BannerType.RECORDING_RECOVERED.dotColor;
        }
        if (RecordingService.STATUS_STARTING.equals(status)
                || RecordingService.STATUS_PAUSED_OEM.equals(status)) {
            return DashcamEventOverlayService.BannerType.OEM_PAUSE.dotColor;
        }
        return 0xFFFF4B4B;
    }

    private void show(String status) {
        int colour = colourFor(status);
        if (view != null) {
            if (!status.equals(shownStatus)) {
                shownStatus = status;
                DevRuntimeLog.add(TAG, "status dot=" + status);
            }
            view.setColour(colour);
            return;
        }
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        DotView dot = new DotView(context);
        dot.setColour(colour);
        dot.setAlpha(0f);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                iconWidthPx(context),
                iconWidthPx(context), WINDOW_TYPES[0],
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        dot.setOnTouchListener(new Mover());
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = getPositionX(context);
        lp.y = getPositionY(context);
        for (int type : WINDOW_TYPES) {
            lp.type = type;
            try {
                wm.addView(dot, lp);
                windowManager = wm;
                view = dot;
                params = lp;
                shownStatus = status;
                geometry = new FloatingWindowGeometry(wm, dot, lp, this::repositionNow);
                DevRuntimeLog.add(TAG, "status dot=" + status + " windowType=" + type
                        + " size=" + lp.width + "x" + lp.height);
                return;
            } catch (RuntimeException e) {
                DevRuntimeLog.add(TAG, "status dot windowType=" + type + " refused: " + e);
            }
        }
    }

    static int iconWidthPx(Context context) { return Math.round(TOUCH_DP * context.getResources().getDisplayMetrics().density); }

    static int maxPositionX(Context context) {
        return Math.max(0, FloatingWindowGeometry.screenSize(context).x - iconWidthPx(context));
    }

    static int maxPositionY(Context context) {
        return Math.max(0, FloatingWindowGeometry.screenSize(context).y - iconWidthPx(context));
    }

    static int getPositionX(Context context) {
        return Math.max(0, Math.min(maxPositionX(context), UiPrefs.getPrefs(context).getInt(
                UiPrefs.KEY_DASHCAM_STATUS_ICON_X, 1820)));
    }

    static int getPositionY(Context context) {
        return Math.max(0, Math.min(maxPositionY(context), UiPrefs.getPrefs(context).getInt(
                UiPrefs.KEY_DASHCAM_STATUS_ICON_Y, 90)));
    }

    /** Follows the finger; the place is kept when it lets go. */
    private final class Mover implements View.OnTouchListener {
        private float downX, downY;
        private int fromX, fromY;
        @Override public boolean onTouch(View v, android.view.MotionEvent e) {
            if (params == null || windowManager == null) return false;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY(); fromX = params.x; fromY = params.y;
                    if (geometry != null) geometry.setPaused(true);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    params.x = fromX + Math.round(e.getRawX() - downX); params.y = fromY + Math.round(e.getRawY() - downY);
                    try { windowManager.updateViewLayout(v, params); } catch (RuntimeException gone) { return false; }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    int ox = geometry == null ? 0 : geometry.originX(), oy = geometry == null ? 0 : geometry.originY();
                    if (Math.hypot(e.getRawX() - downX, e.getRawY() - downY) > 6)
                        UiPrefs.getPrefs(context).edit().putInt(UiPrefs.KEY_DASHCAM_STATUS_ICON_X, Math.max(0, Math.min(maxPositionX(context), params.x + ox)))
                                .putInt(UiPrefs.KEY_DASHCAM_STATUS_ICON_Y, Math.max(0, Math.min(maxPositionY(context), params.y + oy))).apply();
                    if (geometry != null) geometry.setPaused(false);
                    repositionNow();
                    return true;
                default: return false;
            }
        }
    }

    private static final class DotView extends View {
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);

        DotView(Context context) {
            super(context);
            dot.setStyle(Paint.Style.FILL);
            rim.setColor(0xB0000000);
        }

        void setColour(int colour) {
            dot.setColor(colour);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, DOT_DP * getResources().getDisplayMetrics().density + 2, rim);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, DOT_DP * getResources().getDisplayMetrics().density, dot);
        }
    }
}
