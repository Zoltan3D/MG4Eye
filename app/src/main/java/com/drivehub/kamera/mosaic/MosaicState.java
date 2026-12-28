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
    public TileKind kind(int cell) { return screen == Screen.REPLAY ? VideosPanel.kind(this, cell) : park == null ? layout.tile(cell) : cell == 0 ? TileKind.TOP : TileKind.REAR; }
    public int rearCm = -1, frontCm = -1, level = -1;
    /** Cameras with a usable picture, one bit each (left, right, front, rear). */
    public int cameras = 15;
    /** Parking help while it is on screen, otherwise null. */
    public ParkAssist park;
    /** Learned manoeuvre on screen instead of the space, or null. */
    public com.drivehub.kamera.park.Maneuver way;
    /** Which of the three kept manoeuvres. */
    public int waySlot;
    /** Part of the space under the finger. */
    public ParkPanel.Grip grip = ParkPanel.Grip.NONE;
    /** The space was laid onto painted lines. */
    public boolean onLines;
    public enum Screen { CAMERAS, VIDEOS, REPLAY }
    public Screen screen = Screen.CAMERAS;
    /** Last surveillance, or null. */
    public com.drivehub.kamera.guard.AbsenceReport absence;
    public VideosPanel.Clip[] clips = {};
    /** 0 absence, 1 drives. */
    public int tab, page;
    /** Added to UTC to get the time on the wall. */
    public long zoneMs;
    public boolean playing, replayFlat;
    public double replayAt, replayLength;
    /** Seconds in the recording where something happened. */
    public float[] replayMarks = {};
    public String replayTitle = "";
    /** The other app asked for surveillance and it is running. */
    public boolean watching;
    /** Channel of the phone alerts, empty when switched off. */
    public String phone = "";
    /** Something notable happened and nobody has looked yet. */
    public boolean unseen;
    /** How see-through the car is: 0 solid to 2 nearly gone. */
    public int glass;
    public String message = "", toast = "";
}
