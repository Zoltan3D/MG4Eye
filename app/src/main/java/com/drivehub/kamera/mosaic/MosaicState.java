package com.drivehub.kamera.mosaic;

import com.drivehub.kamera.park.ParkAssist;

/** What the interface shows. UI thread only. */
public final class MosaicState {
    public enum Rec { OFF, STARTING, RECORDING, PAUSED, ERROR }
    public MosaicScene scene = MosaicScene.MANUAL;
    public MosaicLayout layout = MosaicLayout.defaultFor(MosaicScene.MANUAL);
    /** Temporarily enlarged cell, or -1. */
    public int zoomed = -1;
    public boolean editing, canEdit, french = true, reversing;
    /** Cell whose view is being chosen, or -1. */
    public int choosing = -1;
    /** Cell being dragged and the current finger position, or -1. */
    public int dragging = -1;
    public float dragX, dragY;
    public Rec rec = Rec.OFF;
    /** View in a cell; the parking help has its own fixed screen, and the automatic zoom borrows one when the view from above is missing. */
    public TileKind kind(int cell) {
        if (screen == Screen.REPLAY) return VideosPanel.kind(this, cell);
        if (screen == Screen.TUNE) return TunePanel.kind(this, cell);
        if (park != null) return cell == 0 ? TileKind.TOP : TileKind.REAR;
        return cell == borrowed() ? TileKind.TOP : layout.tile(cell);
    }
    /** Cell lent to the automatic zoom, or -1. */
    public int borrowed() {
        if (zoomCm <= 0 || editing || zoomed >= 0 || layout.find(TileKind.TOP) >= 0) return -1;
        int orbit = layout.find(TileKind.ORBIT);
        if (orbit >= 0) return orbit;
        for (int i = 0; i < layout.size(); i++) { TileKind k = layout.tile(i); if (k != TileKind.REAR && k != TileKind.FRONT) return i; }
        return -1;
    }
    /** Obstacle the view from above is zooming in on, in cm; 0 while there is none. */
    public int zoomCm;
    public boolean zoomFront;
    /** Where it is across the car, -1 left to 1 right. */
    public float zoomSide;
    /** Seconds since the last touch or change of the view. */
    public float idle;
    public Tune tune;
    /** Newer version waiting to be installed, or empty. */
    public String update = "";
    public Opt.Page tunePage = Opt.Page.PROFILE;
    /** View shown next to the settings; null: the whole screen in small. */
    public TileKind tuneView;
    /** Try-out values, never stored: steering wheel -1 to 1, and an obstacle at this distance. */
    public int tryWheel = 1, tryCm = 60;
    public boolean tryNight;
    public boolean canUndo;
    /** A second tap on "original" really does it. */
    public boolean sure;
    public boolean kerbRight = true;
    /** Measured distance to the kerb in cm next to the front and rear wheel, 0 while unknown. */
    public int kerbFront, kerbRear;
    /** Front wheels, in radians, positive to the right. */
    public float wheelAngle;
    /** The trailer has to stand straight once before its path can be drawn. */
    public boolean trailerAsks;
    /** Names, buttons and all: 1 visible, 0 gone. */
    public float names() {
        int mode = tune == null ? 0 : tune.get(Opt.NAMES);
        return mode == 0 || editing ? 1 : mode == 2 ? 0 : Math.max(0, Math.min(1, 6 - idle));
    }
    public boolean barHidden() {
        return tune != null && tune.on(Opt.BAR) && idle > 6 && screen == Screen.CAMERAS && !editing && park == null && !reversing && message.isEmpty();
    }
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
    public enum Screen { CAMERAS, VIDEOS, REPLAY, TUNE }
    public Screen screen = Screen.CAMERAS;
    /** Last surveillance, or null. */
    public com.drivehub.kamera.guard.AbsenceReport absence;
    public VideosPanel.Clip[] clips = {};
    /** Clips with a mark while several are chosen; same order as {@link #clips}. */
    public boolean picking;
    public boolean[] picked = {};
    /** The clip in the player, or -1 for the pictures of the absence. */
    public int watched = -1;
    /** 0 absence, 1 drives, 2 every clip. */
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
