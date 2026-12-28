package com.drivehub.kamera.mosaic;

/** The few drawing calls the interface needs; lets the same screen be drawn in the car and on a PC. */
public interface Painter {
    int LEFT = 0, CENTER = 1, RIGHT = 2;
    void fillRound(float x, float y, float w, float h, float radius, int argb);
    void strokeRound(float x, float y, float w, float h, float radius, float width, int argb);
    /** Paint only the four corners outside a rounded rectangle, to round a camera picture. */
    void cornerMask(float x, float y, float w, float h, float radius, int argb);
    void circle(float cx, float cy, float radius, int argb);
    void ring(float cx, float cy, float radius, float width, int argb);
    /** Open or closed line with round caps: x0, y0, x1, y1... */
    void polyline(float[] xy, boolean closed, float width, int argb);
    void fillPolygon(float[] xy, int argb);
    void gradientDown(float x, float y, float w, float h, int top, int bottom);
    /** y is the visual middle of the text. */
    void text(String text, float x, float y, float size, boolean strong, int align, int argb);
    /** A stored picture, cropped to fill the rectangle; false when it is not available (yet). */
    boolean image(String name, float x, float y, float w, float h);
    float measure(String text, float size, boolean strong);
}
