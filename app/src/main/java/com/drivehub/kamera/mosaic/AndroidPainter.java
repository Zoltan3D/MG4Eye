package com.drivehub.kamera.mosaic;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/** Draws the interface in the car. */
public final class AndroidPainter implements Painter {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            gradient = new Paint(), letters = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Typeface plain = Typeface.create("sans-serif", Typeface.NORMAL), strong = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private Canvas canvas;
    /** Pictures come from files; whoever owns the screen loads them in the background. */
    public interface Pictures { android.graphics.Bitmap get(String name); }
    private Pictures pictures = name -> null;
    public void setPictures(Pictures pictures) { this.pictures = pictures; }

    public AndroidPainter() {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }
    public void begin(Canvas canvas) { this.canvas = canvas; }

    @Override public void fillRound(float x, float y, float w, float h, float radius, int argb) {
        fill.setColor(argb); rect.set(x, y, x + w, y + h); canvas.drawRoundRect(rect, radius, radius, fill);
    }
    @Override public void strokeRound(float x, float y, float w, float h, float radius, float width, int argb) {
        stroke.setColor(argb); stroke.setStrokeWidth(width); rect.set(x, y, x + w, y + h); canvas.drawRoundRect(rect, radius, radius, stroke);
    }
    @Override public void cornerMask(float x, float y, float w, float h, float radius, int argb) {
        path.reset(); path.setFillType(Path.FillType.EVEN_ODD);
        path.addRect(x - 0.5f, y - 0.5f, x + w + 0.5f, y + h + 0.5f, Path.Direction.CW);
        rect.set(x, y, x + w, y + h); path.addRoundRect(rect, radius, radius, Path.Direction.CW);
        fill.setColor(argb); canvas.drawPath(path, fill);
        path.setFillType(Path.FillType.WINDING);
    }
    @Override public void circle(float cx, float cy, float radius, int argb) { fill.setColor(argb); canvas.drawCircle(cx, cy, radius, fill); }
    @Override public void ring(float cx, float cy, float radius, float width, int argb) {
        stroke.setColor(argb); stroke.setStrokeWidth(width); canvas.drawCircle(cx, cy, radius, stroke);
    }
    private void line(float[] xy, boolean closed) {
        path.reset(); path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        if (closed) path.close();
    }
    @Override public void polyline(float[] xy, boolean closed, float width, int argb) {
        line(xy, closed); stroke.setColor(argb); stroke.setStrokeWidth(width); canvas.drawPath(path, stroke);
    }
    @Override public void fillPolygon(float[] xy, int argb) { line(xy, true); fill.setColor(argb); canvas.drawPath(path, fill); }
    @Override public void gradientDown(float x, float y, float w, float h, int top, int bottom) {
        gradient.setShader(new LinearGradient(0, y, 0, y + h, top, bottom, Shader.TileMode.CLAMP)); canvas.drawRect(x, y, x + w, y + h, gradient);
    }
    @Override public void text(String text, float x, float y, float size, boolean bold, int align, int argb) {
        letters.setTypeface(bold ? strong : plain); letters.setTextSize(size); letters.setColor(argb);
        letters.setTextAlign(align == LEFT ? Paint.Align.LEFT : align == CENTER ? Paint.Align.CENTER : Paint.Align.RIGHT);
        canvas.drawText(text, x, y + size * 0.355f, letters);
    }
    private final android.graphics.Rect crop = new android.graphics.Rect();
    @Override public boolean image(String name, float x, float y, float w, float h) {
        android.graphics.Bitmap b = pictures.get(name);
        if (b == null) return false;
        float k = Math.max(w / b.getWidth(), h / b.getHeight());
        int cw = Math.round(w / k), ch = Math.round(h / k), cx = (b.getWidth() - cw) / 2, cy = (b.getHeight() - ch) / 2;
        crop.set(cx, cy, cx + cw, cy + ch); rect.set(x, y, x + w, y + h);
        fill.setColor(0xFFFFFFFF); fill.setFilterBitmap(true);
        canvas.drawBitmap(b, crop, rect, fill);
        return true;
    }
    @Override public float measure(String text, float size, boolean bold) {
        letters.setTypeface(bold ? strong : plain); letters.setTextSize(size); return letters.measureText(text);
    }
}
