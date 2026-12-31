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
        if (park != null) return cell == 0 ? TileKind.TOP : cell == 1 ? TileKind.REAR : TileKind.CORNER;
        if (cell == zoomed && look > 1 && layout.tile(cell) == TileKind.ORBIT) return look == 2 ? TileKind.PLANET : TileKind.GAME;
        if (cell == cornerCell()) return TileKind.CORNER;
        return cell == borrowed() ? TileKind.TOP : layout.tile(cell);
    }
    /** The front corner that swings out while steering in reverse is on screen by itself; which one, 0 left or 1 right. */
    public boolean cornerOn;
    public int corner;
    /** Centimetres left between the way of this corner and the kerb, below 1 when it goes over it, {@link #UNKNOWN} without a kerb in sight. */
    public static final int UNKNOWN = 999;
    public int cornerGap = UNKNOWN;
    /** Cell lent to that corner, or -1. The last half metre behind the car goes first. */
    public int cornerCell() {
        if (!cornerOn || park != null || editing || zoomed >= 0 || screen != Screen.CAMERAS || zoomCm > 0 && zoomCm <= 50 || layout.find(TileKind.CORNER) >= 0 || layout.find(TileKind.CORNERS) >= 0) return -1;
        for (TileKind k : new TileKind[]{TileKind.ORBIT, TileKind.LEFT, TileKind.RIGHT, TileKind.FRONT, TileKind.TOP}) { int i = layout.find(k); if (i >= 0) return i; }
        return -1;
    }
    /** Cell lent to the automatic zoom, or -1. */
    public int borrowed() {
        if (cornerCell() >= 0 || zoomCm <= 0 || editing || zoomed >= 0 || layout.find(TileKind.TOP) >= 0) return -1;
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
    /** Something crosses behind the car: 1 from the left, 2 from the right, 3 both. */
    public int cross;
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
    /** How the 3D view is shown when it fills the screen, and a recording: 0 usual, 1 from above, 2 little planet, 3 video game. */
    public int look;
    /** The looks can be chosen: the 3D view fills the screen, or a recording plays in one picture. */
    public boolean looks() { return screen == Screen.REPLAY ? !replayFlat : screen == Screen.CAMERAS && !editing && park == null && !reversing && zoomed >= 0 && layout.tile(zoomed) == TileKind.ORBIT; }
    /** For the dials of the game view: NaN when unknown. */
    public float kmh = Float.NaN;
    public int gear;
    /** Marks for the last parking, or null, with the best so far and the seconds they stay. */
    public com.drivehub.kamera.park.ParkScore.Result score;
    public int scoreBest;
    public boolean scoreRecord;
    public String scoreWords = "";
    public float scoreFor;
    /** A film being made, 0 to 1; below 0 there is none. */
    public float film = -1;
    /** The film waits until the car stands. */
    public boolean filmWaits;
    /** Hand alignment of the cameras: which one is being turned, coarse steps, and the car's own calibration for comparison. */
    public Alignment align = Alignment.NONE;
    public int alignCamera = 2;
    public boolean alignCoarse, alignOff, alignUndo;
    /** Channel name for the phone, whether or not alerts are on. */
    public String channel = "";
    /** The space belongs to a charger. */
    public boolean charging;
    /** The code for the phone while it is on screen, or null. */
    public Share share;
    public static final class Share { public boolean[][] code; public String address = "", problem = ""; }
    public String message = "", toast = "";
}
