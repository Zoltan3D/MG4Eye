package com.drivehub.kamera.park;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Typeface;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.drivehub.kamera.camera.FloatingWindowGeometry;
import com.drivehub.kamera.settings.UiPrefs;

/** Small P above every app while the car is slow. A tap opens the parking help, a drag moves the button. Main thread only. */
public final class ParkButtonOverlay {
    private static final String KEY_X = "parkButtonX", KEY_Y = "parkButtonY";
    private static final int[] DIAMETER_DP = {44, 56, 68};
    private final Context context;
    private final Runnable tapped;
    private WindowManager windows;
    private WindowManager.LayoutParams at;
    private View view;
    private int size = -1;

    public ParkButtonOverlay(Context context, Runnable tapped) { this.context = context.getApplicationContext(); this.tapped = tapped; }

    public void show(boolean on, int wanted) {
        if (!on) { hide(); return; }
        if (view != null && wanted == size) return;
        hide();
        size = wanted;
        float d = context.getResources().getDisplayMetrics().density;
        int px = Math.round(DIAMETER_DP[Math.max(0, Math.min(2, wanted))] * d);
        Point screen = FloatingWindowGeometry.screenSize(context);
        SharedPreferences prefs = UiPrefs.getPrefs(context);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(px, px, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.max(0, Math.min(screen.x - px, prefs.getInt(KEY_X, screen.x - px - Math.round(24 * d))));
        lp.y = Math.max(0, Math.min(screen.y - px, prefs.getInt(KEY_Y, (screen.y - px) / 2)));
        Sign sign = new Sign(context);
        sign.setOnTouchListener(new Finger());
        try {
            windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            windows.addView(sign, lp);
            view = sign; at = lp;
        } catch (RuntimeException refused) { Log.w("ParkButton", "Not shown", refused); view = null; }
    }
    public void hide() {
        if (view != null) try { windows.removeView(view); } catch (RuntimeException gone) { Log.w("ParkButton", "Not removed", gone); }
        view = null; at = null;
    }

    private final class Finger implements View.OnTouchListener {
        private float downX, downY;
        private int fromX, fromY;
        private boolean moved;
        @Override public boolean onTouch(View v, MotionEvent e) {
            if (at == null) return false;
            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: downX = e.getRawX(); downY = e.getRawY(); fromX = at.x; fromY = at.y; moved = false; return true;
                case MotionEvent.ACTION_MOVE:
                    // A finger on a bumpy road trembles: only a real drag moves it.
                    if (!moved && Math.hypot(dx, dy) < 18 * context.getResources().getDisplayMetrics().density) return true;
                    moved = true;
                    Point screen = FloatingWindowGeometry.screenSize(context);
                    at.x = Math.max(0, Math.min(screen.x - at.width, fromX + Math.round(dx))); at.y = Math.max(0, Math.min(screen.y - at.height, fromY + Math.round(dy)));
                    try { windows.updateViewLayout(v, at); } catch (RuntimeException gone) { return false; }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (moved) UiPrefs.getPrefs(context).edit().putInt(KEY_X, at.x).putInt(KEY_Y, at.y).apply(); else tapped.run();
                    return true;
                default: return true;
            }
        }
    }

    private static final class Sign extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Sign(Context context) { super(context); paint.setTypeface(Typeface.DEFAULT_BOLD); paint.setTextAlign(Paint.Align.CENTER); setAlpha(0.85f); }
        @Override protected void onDraw(Canvas canvas) {
            float c = getWidth() / 2f;
            paint.setColor(0x66FFFFFF); canvas.drawCircle(c, c, c, paint);
            paint.setColor(0xE60C0F13); canvas.drawCircle(c, c, c - 3, paint);
            paint.setColor(0xFFF2F5F8); paint.setTextSize(getWidth() * 0.58f);
            canvas.drawText("P", c, c - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}
