package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.CombatCommit.Why;
import adris.altoclef.util.helpers.PackRunEarly.Pack;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (pack_run_early) two or more wither skeletons on our floor with a line within 8, the nearest closing by its own feet: the
// run starts at 8, from nothing committed or from a fight on something else. a lone one keeps its fight at 4, a pack that is
// not closing starts nothing
public class PackRunEarlyTest {

    private static final long NEVER = CombatCommit.NEVER;

    // a wither skeleton dy over us; sight as the brain sets it (only within 4)
    private static Foe wither(int id, double distance, double dy, long sinceHit) {
        return new Foe(id, distance, false, false, sinceHit, Kind.NORMAL, distance - 0.4, distance <= 4, NEVER, false, null, false, 0, dy,
                0, false, false, false, true);
    }

    private static Foe wither(int id, double distance) {
        return wither(id, distance, 0, NEVER);
    }

    // a magma cube that hit us, the gap to its box measured
    private static Foe cube(int id, double distance, long sinceHit, double gap) {
        return new Foe(id, distance, false, false, sinceHit, Kind.NORMAL, gap);
    }

    private static Tick tick(long now, Foe target, Foe... foes) {
        return new Tick(now, 20, 0, 0, List.of(foes), target, Way.NONE, true);
    }

    // ---- the pure rules

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get(PackRunEarly.SWITCH), 0);
    }

    @Test
    public void aWitherSkeletonCountsWithinEightOnOurFloorWithALine() {
        assertTrue(PackRunEarly.counts(7.9, 0, true));
        assertTrue(PackRunEarly.counts(PackRunEarly.RANGE, -4, true));
        assertFalse(PackRunEarly.counts(8.1, 0, true));
        assertFalse(PackRunEarly.counts(6, 5, true));
        assertFalse(PackRunEarly.counts(6, 0, false));
    }

    @Test
    public void twoClosingIsTheRunAtEightOneIsNot() {
        assertTrue(PackRunEarly.early(true, 2, 7.5, 2.0));
        assertTrue(PackRunEarly.early(true, 3, PackRunEarly.RANGE, PackRunEarly.CLOSING));
        // a lone one: its fight at 4 as before
        assertFalse(PackRunEarly.early(true, 1, 7.5, 2.0));
        // not closing: across a fence, or on a parallel bridge
        assertFalse(PackRunEarly.early(true, 2, 7.5, 1.4));
        assertFalse(PackRunEarly.early(true, 2, 7.5, -1));
        // past 8, or the key off
        assertFalse(PackRunEarly.early(true, 2, 8.5, 3));
        assertFalse(PackRunEarly.early(false, 2, 7.5, 2.0));
    }

    @Test
    public void closingIsItsOwnFeetNotOurWalk() {
        // it came from 10 to 7.5 along x toward us
        assertEquals(2.5, PackRunEarly.closing(new double[]{10, 64, 0}, 7.5, 64, 0, 0, 64, 0), 1e-9);
        // it stood still on a parallel bridge 6 over while the buddy walked past it: measured from where the buddy is now,
        // nothing changed
        assertEquals(0, PackRunEarly.closing(new double[]{0, 64, 6}, 0, 64, 6, 4, 64, 0), 1e-9);
        // walking away along its bridge
        assertTrue(PackRunEarly.closing(new double[]{0, 64, 6}, -2, 64, 6, 0, 64, 0) < 0);
        // never seen before this tick
        assertEquals(0, PackRunEarly.closing(null, 7.5, 64, 0, 0, 64, 0), 0);
    }

    @Test
    public void theTrackKeepsOneSecond() {
        PackRunEarly.Track track = new PackRunEarly.Track();
        for (int t = 0; t <= 30; t++) track.note(1, t, 0.2 * t, 64, 0);
        double[] then = track.then(1, 30);
        assertNotNull(then);
        // the earliest of the last 20 ticks: tick 10
        assertEquals(2.0, then[0], 1e-9);
        assertNull(track.then(2, 30));
        // not seen for more than the window: gone
        track.prune(60);
        assertNull(track.then(1, 60));
        // the clock went back: the old sightings go
        track.note(3, 100, 5, 64, 0);
        track.note(3, 50, 1, 64, 0);
        assertEquals(1, track.then(3, 50)[0], 0);
    }

    // ---- the machine

    private static CombatCommit machine(Pack pack) {
        CombatCommit c = new CombatCommit();
        c.packFacts(pack);
        return c;
    }

    @Test
    public void aPackClosingFromEightIsARunNow() {
        CombatCommit c = machine(new Pack(2, 1, 7.5, 2.0));
        assertEquals(Event.RUN_START, c.step(tick(0, null, wither(1, 7.5), wither(2, 9))));
        assertEquals(Mode.RUN, c.mode());
        assertEquals(Why.HEAVY, c.why());
        assertEquals("pack run early: 2 wither skeletons, nearest 7.5, closing 2.0", c.takePackNote());
    }

    @Test
    public void withTheKeyOffNothingStartsAtEight() {
        // (the brain hands in no pack with the key off)
        assertEquals(Event.NONE, machine(null).step(tick(0, null, wither(1, 7.5), wither(2, 9))));
    }

    @Test
    public void aLoneOneOrAPackNotClosingStartsNothing() {
        assertEquals(Event.NONE, machine(new Pack(1, 1, 7.5, 3.0)).step(tick(0, null, wither(1, 7.5))));
        assertEquals(Event.NONE, machine(new Pack(2, 1, 7.5, 0.3)).step(tick(0, null, wither(1, 7.5), wither(2, 7.9))));
    }

    @Test
    public void aFightOnACubeItCannotReachTurnsIntoTheRun() {
        CombatCommit c = machine(null);
        assertEquals(Event.FIGHT_START, c.step(tick(0, null, cube(5, 1.5, 1, 1.4))));
        Foe away = cube(5, 4, 40, 3.8);
        assertEquals(Event.NONE, c.step(tick(1, away, away, wither(1, 7.5), wither(2, 9))));
        c.packFacts(new Pack(2, 1, 7.5, 2.0));
        assertEquals(Event.FIGHT_TO_RUN, c.step(tick(2, away, away, wither(1, 7.5), wither(2, 9))));
        assertEquals(Mode.RUN, c.mode());
    }

    @Test
    public void aFightOnAWitherSkeletonKeepsItsOwnRules() {
        CombatCommit c = machine(null);
        assertEquals(Event.FIGHT_START, c.step(tick(0, null, wither(1, 3.5))));
        c.packFacts(new Pack(2, 1, 3.5, 2.0));
        Foe target = wither(1, 3.5);
        assertNotEquals(Event.FIGHT_TO_RUN, c.step(tick(1, target, target, wither(2, 7.5))));
        assertEquals(Mode.FIGHT, c.mode());
    }

    // (pack_run_again) the same pack coming on after the run is run from again, twice in the zone's three minutes, then left to the
    // fight rules; after the three minutes it counts from the start
    @Test
    public void aPackThatComesOnAgainIsRunFromAgain() {
        assertEquals(1.0, Tuning.DEFAULTS.get("pack_run_again"), 0);
        CombatCommit c = machine(null);
        long now = 0;
        for (int run = 0; run < 3; run++) {
            c.packFacts(new Pack(2, 1, 7.5, 2.0));
            assertEquals("run " + run, Event.RUN_START, c.step(tick(now++, null, wither(1, 7.5), wither(2, 7.9))));
            c.packFacts(null);
            long from = now;
            while (c.mode() != Mode.NONE && now < from + CombatCommit.RUN_CAP + 5) c.step(tick(now++, null));
            assertEquals(Mode.NONE, c.mode());
            now += CombatCommit.RERUN_TICKS;
        }
        assertTrue("inside the expiry", now < RunZones.EXPIRY_TICKS);
        c.packFacts(new Pack(2, 1, 7.5, 2.0));
        assertEquals(Event.NONE, c.step(tick(now, null, wither(1, 7.5), wither(2, 7.9))));
        now += RunZones.EXPIRY_TICKS + 1;
        assertEquals(Event.RUN_START, c.step(tick(now, null, wither(1, 7.5), wither(2, 7.9))));
    }

    // ---- the gap line

    @Test
    public void theGapLineCountsBlowsOnceAndSaysWhenTheGapWasSixAgain() {
        PackRunEarly.GapWatch watch = new PackRunEarly.GapWatch();
        watch.start(100, 7.5);
        watch.tick(100, List.of(wither(1, 7.5), wither(2, 9)));
        // it closed to 1.2 and hit at tick 104, the same hit seen again the next tick
        watch.tick(104, List.of(wither(1, 1.2, 0, 0)));
        watch.tick(105, List.of(wither(1, 1.5, 0, 1)));
        watch.tick(111, List.of(wither(1, 5.9, 0, 7)));
        watch.tick(112, List.of(wither(1, 6.5, 0, 8)));
        watch.tick(140, List.of(wither(1, 11, 0, 36)));
        assertEquals("pack run gap: start 7.5, closest 1.2, blows 1, gap 6 after 0.6 s, run 2.0 s", watch.end(140));
        assertFalse(watch.on());
    }

    @Test
    public void aRunThatEndsWithThePackCloseIsCaught() {
        PackRunEarly.GapWatch watch = new PackRunEarly.GapWatch();
        watch.start(0, 4);
        watch.tick(10, List.of(wither(1, 1.0, 0, 2), wither(2, 2, 0, 4)));
        assertEquals("pack run gap: start 4.0, closest 1.0, blows 2, caught, run 0.5 s", watch.end(10));
    }

    @Test
    public void aRunThatKeptThemOffSaysSo() {
        PackRunEarly.GapWatch watch = new PackRunEarly.GapWatch();
        watch.start(0, 7.8);
        watch.tick(1, List.of(wither(1, 7.0)));
        watch.tick(20, List.of(wither(1, 12.0)));
        assertEquals("pack run gap: start 7.8, closest 7.0, blows 0, never under 6, run 1.0 s", watch.end(20));
        assertNull(watch.end(21));
    }

    @Test
    public void theRunAtFourIsMeasuredToo() {
        CombatCommit c = machine(null);
        Foe near = new Foe(1, 3.5, false, false, NEVER, Kind.NORMAL, 3.1, true, NEVER, false, null, false, 0, 0, 0, false, false, false, true);
        assertEquals(Event.RUN_START, c.step(tick(0, null, near, wither(2, 7))));
        assertNull(c.takePackNote());
        // it turned on the pack (a fight): the run is over, its line goes out
        c.reset();
        String line = c.takePackNote();
        assertNotNull(line);
        assertTrue(line, line.startsWith("pack run gap: start 3.5"));
    }
}
