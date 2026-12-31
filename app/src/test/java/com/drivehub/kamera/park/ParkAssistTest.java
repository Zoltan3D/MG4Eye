package com.drivehub.kamera.park;

import static org.junit.Assert.*;
import java.util.Random;
import org.junit.Test;

public class ParkAssistTest {
    private static final double LOCK = 1 / 4.1;

    /** A human who obeys, late and not quite exactly, in a car whose sensors are not perfect either. */
    private static final class Driver {
        final ParkAssist assist = new ParkAssist(LOCK);
        final Random random;
        double wheel, kmh, grip = 0.98;
        double trueX, trueY, trueHeading;
        /** Two real parked cars around the space, seen by the bumper sensors. */
        ParkSpot walls;
        boolean sensors = true;
        double closest = 9;
        int moves;
        ParkAssist.Phase last;
        Driver(long seed) { random = new Random(seed); }

        String straightenUp() {
            double side = walls.right ? 1 : -1;
            for (int i = 0; i < 400 && trueHeading * side < 0; i++) {
                double k = side * 0.75 * LOCK;
                trueX += 0.03 * Math.cos(trueHeading); trueY += 0.03 * Math.sin(trueHeading); trueHeading += 0.03 * k;
                around();
                if (closest <= 0) return "HIT";
            }
            return trueY * -side > 1.836 ? "OK" : "NOT OUT " + trueY;
        }

        int[] around() {
            double mirror = walls.right ? 1 : -1, c = Math.cos(trueHeading), s = Math.sin(trueHeading), front = 9, rear = 9;
            for (int i = 0; i <= 40; i++) for (int w = -1; w <= 1; w += 2) {
                double l = -0.741 + 4.287 * i / 40, x = trueX + l * c - w * 0.918 * s, y = (trueY + l * s + w * 0.918 * c) * mirror;
                double lateral = Math.abs(walls.side) - 0.918 - y, ahead = x - (walls.forward + walls.length / 2), behind = walls.forward - walls.length / 2 - x;
                // Distance from this point of the body to each neighbour's nearest corner or face.
                double df = ahead > -9 ? Math.hypot(Math.max(0, -ahead), Math.max(0, lateral)) : 9, dr = Math.hypot(Math.max(0, -behind), Math.max(0, lateral));
                if (ahead > 5) df = 9;
                closest = Math.min(closest, Math.min(df, dr));
                if (i >= 38 && lateral < 0) front = Math.min(front, -ahead);
                if (i <= 2 && lateral < 0) rear = Math.min(rear, -behind);
            }
            return new int[]{kmh <= 0 && rear < 1.5 ? (int) (rear * 100) : -1, front < 1.5 ? (int) (front * 100) : -1};
        }

        String run(double speedError, double wheelError, double reactionMetres) {
            double dt = 0.05;
            for (int i = 0; i < 20000; i++) {
                ParkAssist.Phase phase = assist.phase();
                if (phase != last) { moves++; last = phase; }
                if (phase == ParkAssist.Phase.DONE || phase == ParkAssist.Phase.LOST || phase == ParkAssist.Phase.FREE) return phase.name();
                double wanted = assist.wantedWheel() * grip, distance = assist.distance();
                boolean steering = !assist.wheelReady();
                double speed = 0;
                if (!steering && Math.abs(distance) > reactionMetres * 0.5) speed = Math.signum(distance) * Math.min(3, 0.6 + 3 * Math.abs(distance));
                kmh += Math.max(-0.4, Math.min(0.4, speed - kmh));
                wheel += Math.max(-0.05, Math.min(0.05, Math.abs(kmh) < 0.3 || !steering ? wanted - wheel : 0));
                double k = wheel * LOCK, run = kmh / 3.6 * dt;
                trueX += run * Math.cos(trueHeading + k * run / 2); trueY += run * Math.sin(trueHeading + k * run / 2); trueHeading += k * run;
                int[] cm = {-1, -1};
                if (walls != null) cm = around();
                if (closest <= 0) return "HIT in " + phase;
                assist.update(kmh * (1 + speedError), k * (1 + wheelError), sensors ? cm[0] : -1, sensors ? cm[1] : -1, dt);
            }
            return "STUCK in " + assist.phase() + " " + assist.distance();
        }
    }

    @Test public void shortSpacesAreEnteredInSeveralMovesWithoutTouching() {
        int used = 0;
        double worst = 0, near = 9, side = 0;
        for (boolean right : new boolean[]{true, false}) for (double length = 5.3; length < 5.85; length += 0.1)
            for (double error : new double[]{0, 0.03, -0.03}) for (double back = -4.6; back <= -3.4; back += 0.6) {
                Driver d = new Driver(2);
                d.assist.begin(true, right);
                d.walls = new ParkSpot(true, right, back, right ? 2.7 : -2.7, length);
                d.assist.place(d.walls);
                String where = right + " " + length + " " + error + " " + back;
                assertTrue(where + " " + d.assist.problem(), d.assist.confirm());
                assertTrue(where, d.assist.moves() >= 2 && d.assist.moves() <= 7);
                assertEquals(where, "DONE", d.run(error, -error, 0.05));
                worst = Math.max(worst, Math.abs(Math.toDegrees(d.trueHeading)));
                side = Math.max(side, Math.abs(d.trueY - d.walls.side));
                near = Math.min(near, d.closest);
                used++;
            }
        System.out.printf("short spaces: %d runs, angle %.1f deg, side %.0f cm, closest %.0f cm%n", used, worst, side * 100, near * 100);
        assertTrue(worst < 5 && side < 0.3);
    }

    /** The driver drew the frame longer than the real gap; the bumper sensors must sort it out. */
    @Test public void aFrameDrawnTooLongIsSavedByTheSensors() {
        for (boolean right : new boolean[]{true, false}) for (double real = 5.4; real < 6.3; real += 0.1) for (double extra = 0.2; extra < 0.75; extra += 0.1) for (double shift = -0.5; shift <= 0.51; shift += 0.5) {
            Driver d = new Driver(6);
            double side = right ? 2.8 : -2.8;
            d.walls = new ParkSpot(true, right, -4, side, real);
            d.assist.begin(true, right);
            // The front end is what the driver sees best next to the car; the error is mostly at the rear.
            d.assist.place(new ParkSpot(true, right, -4 - extra / 2 + shift * 0.1, side, real + extra));
            assertTrue(d.assist.confirm());
            assertEquals(right + " " + real + " +" + extra + " " + shift, "DONE", d.run(0, 0, 0.05));
            assertEquals(0, Math.toDegrees(d.trueHeading), 5);
        }
    }

    @Test public void theCarGetsOutOfAShortSpaceWithoutTouching() {
        double near = 9;
        int used = 0, most = 0;
        for (boolean right : new boolean[]{true, false}) for (double front = 0.3; front < 1.3; front += 0.2) for (double rear = 0.3; rear < 1.3; rear += 0.2)
            for (double error : new double[]{0, 0.03, -0.03}) for (boolean sensors : new boolean[]{true, false}) {
                if (front + rear < 0.85) continue;
                Driver d = new Driver(4);
                d.sensors = sensors;
                ParkSpot s = ParkSpot.around(right, front, rear);
                // The neighbours stand in line with the car, on the kerb side.
                d.walls = new ParkSpot(true, right, s.forward, right ? 1e-6 : -1e-6, s.length);
                d.assist.begin(true, right);
                d.assist.place(s);
                String where = right + " " + front + " " + rear + " " + error + " " + sensors;
                assertTrue(where + " " + d.assist.problem(), d.assist.confirm());
                most = Math.max(most, d.assist.moves());
                assertEquals(where, "FREE", d.run(error, -error, 0.05));
                // From here the driver straightens up beside the car in front.
                String end = d.straightenUp();
                assertEquals(where, "OK", end);
                near = Math.min(near, d.closest);
                used++;
            }
        System.out.printf("getting out: %d runs, up to %d moves, closest %.0f cm%n", used, most, near * 100);
    }

    @Test public void kerbParkingWorksOnBothSidesFromManyPositions() {
        int used = 0;
        for (boolean right : new boolean[]{true, false}) for (double back = -7; back <= -2; back += 0.5) for (double side = 2.3; side <= 3.4; side += 0.2) for (double length = 5.6; length <= 8; length += 0.4) {
            Driver d = new Driver(1);
            d.assist.begin(true, right);
            d.assist.place(new ParkSpot(true, right, back, right ? side : -side, length));
            if (!d.assist.confirm()) continue;
            used++;
            String where = right + " " + back + " " + side + " " + length;
            assertEquals(where, "DONE", d.run(0, 0, 0.05));
            assertEquals(where, 0, d.assist.error()[0], 0.15);
            assertEquals(where, 0, Math.toDegrees(d.assist.error()[1]), 3.5);
            assertEquals(where + " true side", right ? side : -side, d.trueY, 0.15);
        }
        assertTrue("usable places: " + used, used > 300);
    }

    @Test public void bayParkingWorksOnBothSides() {
        int used = 0;
        for (boolean right : new boolean[]{true, false}) for (double back = -6; back <= 0; back += 0.5) for (double side = 5.4; side <= 8; side += 0.3) {
            Driver d = new Driver(1);
            d.assist.begin(false, right);
            d.assist.place(new ParkSpot(false, right, back, right ? side : -side, 5));
            if (!d.assist.confirm()) continue;
            used++;
            String where = right + " " + back + " " + side;
            assertEquals(where, "DONE", d.run(0, 0, 0.05));
            assertEquals(where, 0, d.assist.error()[0], 0.22);
            assertEquals(where, 0, Math.toDegrees(d.assist.error()[1]), 3.5);
            assertEquals(where, back, d.trueX, 0.22);
        }
        assertTrue("usable bays: " + used, used > 80);
    }

    /** Three percent on both sensors and a slow foot must still end inside the space. */
    @Test public void ordinaryErrorsStayAcceptable() {
        double worst = 0, angle = 0;
        for (double speed : new double[]{-0.03, 0.03}) for (double wheel : new double[]{-0.03, 0.03}) for (double grip : new double[]{0.92, 1}) {
            Driver d = new Driver(3);
            d.grip = grip;
            d.assist.begin(true, true);
            d.assist.place(new ParkSpot(true, true, -4.2, 2.6, 6.8));
            assertTrue(d.assist.confirm());
            assertEquals("DONE", d.run(speed, wheel, 0.2));
            worst = Math.max(worst, Math.abs(d.trueY - 2.6));
            angle = Math.max(angle, Math.abs(Math.toDegrees(d.trueHeading)));
        }
        System.out.println("kerb parking with 3% sensor errors: side " + Math.round(worst * 100) + " cm, angle " + Math.round(angle * 10) / 10.0 + " deg");
        assertTrue("side error " + worst, worst < 0.30);
        assertTrue("angle error " + angle, angle < 6);
    }

    @Test public void impossibleSpacesAreRefusedWithAReason() {
        ParkAssist a = new ParkAssist(LOCK);
        a.begin(true, true);
        a.place(new ParkSpot(true, true, -4.2, 2.6, 5.0));
        assertEquals(ParkAssist.Problem.TOO_SHORT, a.problem());
        assertFalse(a.confirm());
        a.place(new ParkSpot(true, true, -1.2, 0.9, 7)); a.settle();
        assertEquals(ParkAssist.Problem.TOO_CLOSE, a.problem());
        a.place(new ParkSpot(true, true, -4.2, 6, 7));
        a.settle();
        assertTrue("" + a.problem(), a.problem() == ParkAssist.Problem.NONE || a.problem() == ParkAssist.Problem.TOO_FAR);
    }

    @Test public void missingDataOrSpeedStopsTheGuidance() {
        for (double kmh : new double[]{Double.NaN, 20}) {
            ParkAssist a = new ParkAssist(LOCK);
            a.begin(true, true);
            a.place(new ParkSpot(true, true, -4.2, 2.6, 7));
            assertTrue(a.confirm());
            a.update(kmh, 0, -1, -1, 0.05);
            // The car skips a reading now and then.
            if (kmh != kmh) { assertEquals(ParkAssist.Phase.ALIGN, a.phase()); for (int i = 0; i < 20; i++) a.update(kmh, 0, -1, -1, 0.05); }
            assertEquals(ParkAssist.Phase.LOST, a.phase());
        }
    }

    @Test public void theSensorsHaveTheLastWord() {
        Driver d = new Driver(5);
        d.assist.begin(true, true);
        d.assist.place(new ParkSpot(true, true, -4.2, 2.6, 7));
        d.assist.confirm();
        for (int i = 0; i < 5000 && d.assist.phase() != ParkAssist.Phase.ARC_IN; i++) {
            boolean ready = d.assist.wheelReady();
            if (!ready) d.wheel += 0.05 * Math.signum(d.assist.wantedWheel() - d.wheel);
            d.assist.update(ready && Math.abs(d.assist.distance()) > 0.06 ? 2 * Math.signum(d.assist.distance()) : 0, d.wheel * LOCK, -1, -1, 0.05);
        }
        assertEquals(ParkAssist.Phase.ARC_IN, d.assist.phase());
        assertFalse(d.assist.obstacle());
        d.assist.update(-1, d.wheel * LOCK, 25, -1, 0.05);
        assertTrue(d.assist.obstacle());
    }

    /** The kerb over there is kept to while the car gets in all the same, and forgotten when it was only a shadow. */
    @Test public void theKerbOnTheOtherSideIsRespectedButNeverSpoilsTheHelp() {
        for (boolean right : new boolean[]{true, false}) {
            ParkSpot spot = new ParkSpot(true, right, -4.2, right ? 2.5 : -2.5, 6.4);
            ParkAssist free = new ParkAssist(LOCK);
            free.begin(true, right); free.place(spot); free.settle();
            assertEquals(ParkAssist.Problem.NONE, free.problem());
            double needed = free.edgeNeeded();
            int kept = 0;
            for (double less = -0.5; less < 2; less += 0.1) {
                ParkAssist a = new ParkAssist(LOCK);
                a.begin(true, right); a.place(spot); a.settle();
                a.seeEdge(needed - less);
                for (int i = 0; i < 400; i++) a.update(0, 0, -1, -1, 0.05);
                assertEquals("less by " + less, ParkAssist.Problem.NONE, a.problem());
                if (a.edgeSeen()) { kept++; assertTrue("stays inside " + less, a.edgeNeeded() <= Math.max(needed - less, 0) + 0.3); assertTrue(a.moves() <= free.moves() + 2); }
                assertTrue(a.confirm());
            }
            assertTrue("kept " + kept, kept > 1);
            // What the driver has set stays, whatever the camera sees.
            ParkAssist a = new ParkAssist(LOCK);
            a.begin(true, right); a.place(spot); a.settle(); a.setEdge(needed + 1); a.settle();
            a.seeEdge(needed - 0.2);
            assertEquals(needed + 1, a.edge(), 1e-9);
        }
    }

    /** A wall or a bin where nobody drew one: the help must find another way or end, never leave the driver standing with "obstacle". */
    @Test public void somethingUnexpectedBehindIsNoDeadEnd() {
        for (boolean parallel : new boolean[]{true, false}) for (int cm : new int[]{25, 12}) for (double after : new double[]{0.4, 1.2, 2, 2.6}) {
            Driver d = new Driver(7);
            d.assist.begin(parallel, true);
            d.assist.place(parallel ? new ParkSpot(true, true, -4.2, 2.6, 7) : new ParkSpot(false, true, -3, 6.4, 5));
            assertTrue(d.assist.confirm());
            double driven = 0;
            ParkAssist.Phase stuck = null;
            double still = 0, most = 0;
            for (int i = 0; i < 6000 && d.assist.guiding(); i++) {
                ParkAssist a = d.assist;
                boolean go = a.wheelReady() && a.moving() && Math.abs(a.distance()) > 0.03 && !a.obstacle();
                if (!a.wheelReady()) d.wheel += Math.max(-0.05, Math.min(0.05, a.wantedWheel() - d.wheel));
                double kmh = go ? 1.8 * Math.signum(a.distance()) : 0;
                if (a.phase() == ParkAssist.Phase.ARC_IN && kmh < 0) driven += 0.025;
                // It stands behind the car as long as the car has not moved away from it again.
                boolean there = a.phase() == ParkAssist.Phase.ARC_IN && driven > after;
                still = kmh == 0 && a.phase() == stuck ? still + 0.05 : 0; stuck = a.phase(); most = Math.max(most, still);
                a.update(kmh, d.wheel * LOCK, there ? cm : -1, -1, 0.05);
            }
            String where = parallel + " " + cm + " cm after " + after + ": " + d.assist.phase();
            assertFalse(where, d.assist.guiding());
            assertTrue(where + " stood " + most, most < 6);
        }
    }

    /** In the space and about straight is parked, wherever the plan would still have gone. */
    @Test public void nearlyStraightInTheSpaceIsParked() {
        for (boolean parallel : new boolean[]{true, false}) for (int i = 0; i < 4; i++) {
            ParkAssist a = new ParkAssist(LOCK);
            a.begin(parallel, true);
            // The space as seen from a car that stands in it: a little off, a little crooked; the last ones are not good enough.
            double off = i == 0 ? 0.12 : i == 1 ? 0.15 : i == 2 ? 0.75 : 0.1, turn = Math.toRadians(i == 1 ? 5 : i == 3 ? 14 : 3);
            ParkSpot far = parallel ? new ParkSpot(true, true, -4.2, 2.8, 6.6) : new ParkSpot(false, true, -3.8, 6.4, 5);
            a.place(far);
            assertTrue(a.confirm());
            // Carry the car there on paper: sideways moves do not matter to the estimate, only where it ends.
            a.put(parallel ? 0.2 : 0.1, off, turn);
            for (double t = 0; t < 4 && a.phase() != ParkAssist.Phase.DONE; t += 0.05) a.update(0, 0, -1, -1, 0.05);
            assertEquals(parallel + " " + i, i < 2, a.phase() == ParkAssist.Phase.DONE);
        }
    }

    private static void roll(ParkAssist a, double kmh, double curvature, double seconds) { for (double t = 0; t < seconds - 1e-9; t += 0.05) a.update(kmh, curvature, -1, -1, 0.05); }

    @Test public void theFrameTravelsUntilTheCarStopsAndComesAlongAgain() {
        ParkAssist a = new ParkAssist(LOCK);
        a.begin(true, true);
        double before = a.spotOutline()[0];
        roll(a, 8, 0, 6);
        assertTrue(a.following());
        assertEquals("beside the car", before, a.spotOutline()[0], 1e-6);
        roll(a, 0, 0, 0.6);
        assertFalse("standing chooses the space", a.following());
        roll(a, 3.6, 0, 1);
        assertEquals("a little creeping leaves it on the ground", before - 1, a.spotOutline()[0], 1e-6);
        assertFalse(a.following());
        roll(a, 3.6, 0, 0.5);
        assertTrue("driving on takes it along", a.following());
        assertEquals(before, a.spotOutline()[0], 1e-6);
    }

    @Test public void reversingDoesNotTakeTheFrameAlong() {
        ParkAssist a = new ParkAssist(LOCK);
        a.begin(false, true);
        roll(a, 0, 0, 0.6);
        double before = a.spotOutline()[0];
        roll(a, -3, 0, 2);
        assertFalse(a.following());
        assertTrue(a.spotOutline()[0] > before + 1);
    }

    /** Bays of 2.5 m along the road; each picture is worked out 0.2 s after it was taken. */
    @Test public void theFrameJumpsFromBayToBayAndStaysOnTheLastOne() {
        ParkAssist a = new ParkAssist(LOCK);
        a.begin(false, true);
        double road = 0;
        double[] pose = null; ParkSpot seen = null;
        java.util.Set<Long> bays = new java.util.HashSet<>();
        for (int i = 0; i < 160; i++) {
            double kmh = i < 120 ? 7 : 0;
            a.update(kmh, 0, -1, -1, 0.05); road += kmh / 3.6 * 0.05;
            if (i % 8 == 0 && (a.following() || a.caught())) {
                ParkSpot guess = a.caught() ? a.spot() : a.home();
                pose = a.whereabouts();
                double bay = Math.round((road + guess.forward) / 2.5) * 2.5 - road;
                seen = new ParkSpot(false, true, bay, guess.side, ParkSpot.BAY_LENGTH);
            }
            if (i % 8 == 4 && pose != null) { a.catchOn(a.since(pose, seen)); pose = null; }
            if (a.caught()) {
                double k = (road + a.spot().forward) / 2.5;
                assertEquals("on the lines at " + road, Math.round(k), k, 0.01);
                bays.add(Math.round(k));
            }
            assertTrue("never left behind", Math.abs(a.spot().forward - a.home().forward) < 1.5);
        }
        assertTrue(bays.toString(), bays.size() >= 4);
        assertFalse(a.following());
        assertEquals(0, Math.IEEEremainder(road + a.spot().forward, 2.5), 0.03);
    }

    @Test public void theIndicatorPutsTheFrameOnTheOtherSide() {
        ParkAssist a = new ParkAssist(LOCK);
        a.begin(true, true);
        roll(a, 8, 0, 1);
        a.side(false);
        assertFalse(a.spot().right);
        assertTrue(a.spot().side < 0);
        assertTrue(a.following());
    }

    @Test public void flapComesNextToTheCharger() {
        ParkAssist a = new ParkAssist(1 / 5.3);
        a.begin(false, true);
        double before = a.goalOutline()[1];
        a.setPost(new double[]{-1.2, -1.4});
        assertTrue("stops further out", Math.abs(a.goalOutline()[1] - before) > 0.4);
        assertTrue("cable " + a.cable(), a.cable() < 0.6);
        double[] line = a.chargeLine();
        a.postAt(line[2], line[3]);
        assertEquals(-1.2, a.post()[0], 0.01); assertEquals(-1.4, a.post()[1], 0.01);
        a.setPost(null); assertEquals(before, a.goalOutline()[1], 1e-9);
    }

    /** Body against a full row on both sides of the space and against the other side of the road; metres left. */
    private static double free(Driver d, ParkSpot s, double edge) {
        double least = 9, c = Math.cos(d.trueHeading), n = Math.sin(d.trueHeading), h = s.heading(), hc = Math.cos(h), hn = Math.sin(h);
        for (int i = 0; i <= 40; i++) for (int w = -1; w <= 1; w += 2) {
            double l = -0.741 + 4.287 * i / 40, x = d.trueX + l * c - w * 0.918 * n - s.forward, y = d.trueY + l * n + w * 0.918 * c - s.side;
            double along = x * hc + y * hn, across = -x * hn + y * hc, road = s.parallel ? s.right ? -across : across : along;
            double line = s.parallel ? 0.918 : 2.15, beside = s.parallel ? Math.abs(along) - s.length / 2 : Math.abs(across) - 1.25;
            // Outside the space (beside > 0) the row begins at the line; inside it the ends of the neighbours count.
            least = Math.min(least, Math.hypot(Math.max(0, road - line), Math.max(0, -beside)) == 0 ? -Math.min(line - road, beside) : Math.hypot(Math.max(0, road - line), Math.max(0, -beside)));
            least = Math.min(least, edge - road);
        }
        return least;
    }

    /** Nobody stops exactly parallel at the right distance: any reasonable place must do, in a narrow street too. */
    @Test public void anyPlaceBesideTheSpaceWillDo() {
        for (int kind = 0; kind < 2; kind++) for (double street : new double[]{3.6, 4.4, 5.2, 6.5}) {
            Random random = new Random(11);
            int tried = 0, fits = 0, bad = 0, most = 0, moves = 0, again = 0;
            double near = 9, slow = 0, sum = 0;
            String first = "";
            for (int i = 0; i < 60; i++) {
                boolean parallel = kind == 0, right = i % 2 == 0;
                double turn = Math.toRadians(random.nextDouble() * 40 - 20), gap = 0.4 + random.nextDouble() * Math.max(0.1, street - 2.9), back = -5 + random.nextDouble() * 5, length = 5.5 + random.nextDouble();
                double row = parallel ? 0.918 : 2.5, side = (right ? 1 : -1) * (gap + 0.918 + row);
                ParkSpot spot = new ParkSpot(parallel, right, back, side, length).turned(turn);
                double edge = row + street;
                Driver d = new Driver(i);
                if (free(d, spot, edge) < 0.12) continue;
                tried++;
                d.assist.begin(parallel, right);
                d.assist.place(spot); d.assist.setEdge(edge);
                long t = System.nanoTime(); d.assist.settle(); double ms = (System.nanoTime() - t) / 1e6; slow = Math.max(slow, ms); sum += ms;
                if (!d.assist.confirm()) continue;
                fits++; most = Math.max(most, d.assist.moves()); moves += d.assist.moves();
                double dt = 0.05, close = 9; String end = "STUCK";
                ParkAssist.Phase last = null; StringBuilder log = new StringBuilder();
                for (int k = 0; k < 20000; k++) {
                    ParkAssist.Phase p = d.assist.phase();
                    if (p != last) { log.append(p).append(' '); last = p; if (p == ParkAssist.Phase.THINK) again++; }
                    if (p == ParkAssist.Phase.DONE || p == ParkAssist.Phase.LOST) { end = p.name(); break; }
                    double wanted = d.assist.wantedWheel() * 0.98, distance = d.assist.distance(), speed = 0;
                    boolean steering = !d.assist.wheelReady();
                    if (!steering && Math.abs(distance) > 0.03) speed = Math.signum(distance) * Math.min(3, 0.6 + 3 * Math.abs(distance));
                    d.kmh += Math.max(-0.4, Math.min(0.4, speed - d.kmh));
                    d.wheel += Math.max(-0.05, Math.min(0.05, Math.abs(d.kmh) < 0.3 || !steering ? wanted - d.wheel : 0));
                    double c = d.wheel * LOCK, run = d.kmh / 3.6 * dt;
                    d.trueX += run * Math.cos(d.trueHeading + c * run / 2); d.trueY += run * Math.sin(d.trueHeading + c * run / 2); d.trueHeading += c * run;
                    close = Math.min(close, free(d, spot, edge));
                    d.assist.update(d.kmh * 1.01, c * 0.99, -1, -1, dt);
                }
                near = Math.min(near, close);
                if (!end.equals("DONE") || close < 0) { bad++; if (first.isEmpty()) first = i + " " + end + " " + close + " " + log.substring(0, Math.min(300, log.length())); }
            }
            System.out.printf("%s, street %.1f m: %d of %d fit, %d bad, closest %.0f cm, %.1f moves (most %d), search %.0f ms (longest %.0f), thought again %d %s%n", kind == 0 ? "kerb" : "bay", street, fits, tried, bad, near * 100, moves / (double) Math.max(1, fits), most, sum / Math.max(1, tried), slow, again, first);
            assertTrue(first, bad <= (kind == 1 && street < 5 ? 1 : 0));
            if (kind == 0 || street > 4) assertTrue(fits + " of " + tried, fits >= tried - 1);
        }
    }
}
