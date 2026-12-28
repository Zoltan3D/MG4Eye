package com.drivehub.kamera.mosaic;

/** What the interface shows. UI thread only. */
public final class MosaicState {
    public enum Rec { OFF, STARTING, RECORDING, PAUSED, ERROR }
    public MosaicScene scene = MosaicScene.MANUAL;
    public MosaicLayout layout = MosaicLayout.defaultFor(MosaicScene.MANUAL);
    /** Temporarily enlarged cell, or -1. */
    public int zoomed = -1;
    /** Side panels of the tight car park mode. */
    public boolean panels;
    public boolean editing, canEdit, french = true, reversing;
    /** Cell whose view is being chosen, or -1. */
    public int choosing = -1;
    /** Cell being dragged and the current finger position, or -1. */
    public int dragging = -1;
    public float dragX, dragY;
    public Rec rec = Rec.OFF;
    public int rearCm = -1, frontCm = -1, level = -1;
    /** Cameras with a usable picture, one bit each (left, right, front, rear). */
    public int cameras = 15;
    public String message = "", toast = "";
}
