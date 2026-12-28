package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.park.ParkAssist;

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
    /** View in a cell; the parking help has its own fixed screen. */
    public TileKind kind(int cell) { return park == null ? layout.tile(cell) : cell == 0 ? TileKind.TOP : TileKind.REAR; }
    public int rearCm = -1, frontCm = -1, level = -1;
    /** Cameras with a usable picture, one bit each (left, right, front, rear). */
    public int cameras = 15;
    /** Parking help while it is on screen, otherwise null. */
    public ParkAssist park;
    /** Part of the space under the finger. */
    public ParkPanel.Grip grip = ParkPanel.Grip.NONE;
    /** The space was laid onto painted lines. */
    public boolean onLines;
    public String message = "", toast = "";
}
