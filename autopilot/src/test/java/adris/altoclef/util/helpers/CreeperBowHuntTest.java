package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CreeperBowHunt.Act;
import adris.altoclef.util.helpers.CreeperBowHunt.Band;
import adris.altoclef.util.helpers.CreeperBowHunt.Cell;
import adris.altoclef.util.helpers.CreeperBowHunt.End;
import adris.altoclef.util.helpers.CreeperBowHunt.Kind;
import adris.altoclef.util.helpers.CreeperBowHunt.Plan;
import adris.altoclef.util.helpers.CreeperBowHunt.SeekClock;
import adris.altoclef.util.helpers.CreeperBowHunt.Seen;
import adris.altoclef.util.helpers.CreeperBowHunt.Tally;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import org.junit.Test;

// the creeper bow hunt: the bow from 6 to 16 with a line, a step back inside 6, never a shot at a lit or charged one and out
// of its 7, no walk within 5 of a creeper, and the order's give-up after two blasts that hurt or ten minutes without gunpowder
public class CreeperBowHuntTest {

    // an unlit creeper, in view or not, that the walk may go to
    private static Seen calm(int id, double distance, boolean line) {
        return new Seen(id, distance, false, false, line, true);
    }

    private static Plan plan(List<Seen> seen) {
        return CreeperBowHunt.plan(seen, -1, false, false, -1, -1);
    }

    private static void is(Act act, int id, Plan plan) {
        assertEquals(act, plan.act());
        assertEquals(id, plan.id());
    }

    @Test
    public void theBowFromSixToSixteenWithALine() {
        assertTrue(CreeperBowHunt.shootable(calm(1, 6, true)));
        assertTrue(CreeperBowHunt.shootable(calm(1, 11, true)));
        assertTrue(CreeperBowHunt.shootable(calm(1, 16, true)));
        assertFalse(CreeperBowHunt.shootable(calm(1, 5.9, true)));
        assertFalse(CreeperBowHunt.shootable(calm(1, 16.1, true)));
        // never through a block
        assertFalse(CreeperBowHunt.shootable(calm(1, 10, false)));
        is(Act.SHOOT, 1, plan(List.of(calm(1, 12, true))));
    }

    @Test
    public void aLitOrChargedCreeperIsNotShot() {
        Seen lit = new Seen(1, 10, true, true, true, true);
        Seen draining = new Seen(2, 10, false, true, true, true);
        assertTrue(CreeperBowHunt.skip(lit));
        assertTrue(CreeperBowHunt.skip(draining));
        assertFalse(CreeperBowHunt.shootable(lit));
        assertFalse(CreeperBowHunt.shootable(draining));
        assertFalse(CreeperBowHunt.finishable(lit));
        // past 7 it is left to drain: no shot, no walk to it
        assertEquals(Act.NONE, plan(List.of(lit, draining)).act());
    }

    @Test
    public void outOfALitCreepersSeven() {
        is(Act.LEAVE, 1, plan(List.of(new Seen(1, 6.5, true, true, false, true))));
        // one with charge left, deflating: only while its line is on us
        is(Act.LEAVE, 2, plan(List.of(new Seen(2, 5, false, true, true, true))));
        assertEquals(Act.WAIT, plan(List.of(new Seen(2, 5, false, true, false, true), calm(3, 10, false))).act());
        // the leave beats a draw under way at another
        is(Act.LEAVE, 1, CreeperBowHunt.plan(List.of(new Seen(1, 6, true, true, true, true), calm(4, 12, true)), 4, true, true, -1, -1));
    }

    @Test
    public void insideSixAStepBackBeforeTheNextDraw() {
        is(Act.BACK_OFF, 1, plan(List.of(calm(1, 5, true), calm(2, 12, true))));
        // the draw under way at it is loosed first, down to the step's trigger
        is(Act.SHOOT, 1, CreeperBowHunt.plan(List.of(calm(1, 5, true)), 1, true, true, -1, -1));
        is(Act.BACK_OFF, 1, CreeperBowHunt.plan(List.of(calm(1, CreeperStep.TRIGGER, true)), 1, true, true, -1, -1));
        // the step back goes on to 8, then the bow
        is(Act.BACK_OFF, 1, CreeperBowHunt.plan(List.of(calm(1, 7.5, true)), -1, false, false, 1, -1));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(List.of(calm(1, 8.1, true)), -1, false, false, 1, -1));
        // one whose step back ran out of time is shot from where the buddy is
        is(Act.SHOOT, 1, CreeperBowHunt.plan(List.of(calm(1, 5, true)), -1, false, false, -1, 1));
        // one out of view inside 6 is no step back
        assertEquals(Act.WAIT, plan(List.of(calm(1, 5, false))).act());
    }

    @Test
    public void theBowStaysOnItsCreeper() {
        List<Seen> two = List.of(calm(1, 14, true), calm(2, 9, true));
        is(Act.SHOOT, 2, plan(two));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(two, 1, false, true, -1, -1));
        // a short loss of the line keeps it, with or without a draw under way
        List<Seen> hidden = List.of(calm(1, 13, false));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(hidden, 1, false, true, -1, -1));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(hidden, 1, true, true, -1, -1));
        is(Act.APPROACH, 1, CreeperBowHunt.plan(hidden, 1, false, false, -1, -1));
    }

    @Test
    public void walkedUpToFromAfarWaitedForNear() {
        is(Act.APPROACH, 1, plan(List.of(calm(1, 30, true))));
        is(Act.APPROACH, 1, plan(List.of(calm(1, 14, false))));
        is(Act.WAIT, 1, plan(List.of(calm(1, 10, false))));
        // one the walk may not go to (set aside, too far below, no way) is no walk
        assertEquals(Act.NONE, plan(List.of(new Seen(1, 30, false, false, true, false))).act());
    }

    @Test
    public void noWalkWithinFiveOfACreeper() {
        List<int[]> nodes = List.of(new int[]{0, 64, 0}, new int[]{1, 64, 0}, new int[]{2, 64, 0});
        assertEquals(-1, CreeperBowHunt.pathNear(nodes, List.of(new double[]{8, 64, 0.5})));
        assertEquals(1, CreeperBowHunt.pathNear(nodes, List.of(new double[]{20, 64, 0}, new double[]{7, 64, 0.5})));
        // one deep below the path is no creeper by the way
        assertEquals(-1, CreeperBowHunt.pathNear(nodes, List.of(new double[]{1.5, 58, 0.5})));
    }

    @Test
    public void aWalkAwayFromANearCreeperIsNoWalkPastIt() {
        assertEquals(1.0, Tuning.DEFAULTS.get("creeper_way_out"), 0);
        List<double[]> creeper = List.of(new double[]{4.5, 64, 0.5});
        double[] me = {0.5, 64, 0.5};
        List<int[]> away = List.of(new int[]{0, 64, 0}, new int[]{-1, 64, 0}, new int[]{-2, 64, 0});
        List<int[]> past = List.of(new int[]{0, 64, 0}, new int[]{0, 64, 1}, new int[]{1, 64, 1}, new int[]{2, 64, 1});
        assertEquals(0, CreeperBowHunt.pathNear(away, creeper));
        assertEquals(-1, CreeperBowHunt.pathNear(away, creeper, me));
        assertEquals(0, CreeperBowHunt.pathNear(past, creeper, me));
        // from further off a walk that comes within five is stopped as before
        assertEquals(0, CreeperBowHunt.pathNear(past, creeper, new double[]{-8.5, 64, 0.5}));
    }

    @Test
    public void giveUpAfterTwoBlastsOrTenMinutesDry() {
        assertNull(CreeperBowHunt.giveUpWhy(1, 11_999));
        assertNotNull(CreeperBowHunt.giveUpWhy(2, 0));
        assertNotNull(CreeperBowHunt.giveUpWhy(0, CreeperBowHunt.DRY_TICKS));
    }

    @Test
    public void howAnEngagedCreeperEnded() {
        assertEquals(End.SHOT, CreeperBowHunt.dead(true, false));
        assertEquals(End.STRUCK, CreeperBowHunt.dead(false, true));
        assertEquals(End.DIED, CreeperBowHunt.dead(false, false));
        assertEquals(End.BLOWN, CreeperBowHunt.gone(true, 3));
        assertEquals(End.LOST, CreeperBowHunt.gone(false, 3));
        assertEquals(End.LOST, CreeperBowHunt.gone(true, 30));
        assertTrue(CreeperBowHunt.lost(CreeperBowHunt.LOST_TICKS, 10));
        assertTrue(CreeperBowHunt.lost(0, 40));
        assertFalse(CreeperBowHunt.lost(50, 10));
    }

    @Test
    public void theClockRunsWhileHuntingAndStopsAtAGunpowder() {
        Tally t = new Tally();
        t.watched(0);
        assertEquals(0, t.dry());
        assertTrue(t.hunted(0));
        assertFalse(t.hunted(1));
        for (long now = 1; now <= 100; now++) t.watched(now);
        assertEquals(100, t.dry());
        // the hunt's task not ticked for longer than HUNT_GAP: the clock stands
        for (long now = 101; now <= 100 + 2 * CreeperBowHunt.HUNT_GAP; now++) t.watched(now);
        assertEquals(1 + CreeperBowHunt.HUNT_GAP, t.dry());
        assertEquals(0, t.gunpowder(2));
        assertEquals(0, t.gunpowder(2));
        assertEquals(1, t.gunpowder(3));
        assertEquals(0, t.dry());
        // a gunpowder used up (tnt crafted) is no gain
        assertEquals(0, t.gunpowder(0));
    }

    // (Tuning creeper_dry_kill, on by default) a kill with no drop starts the clock again; a creeper lost does not
    @Test
    public void aKillStartsTheClockAgain() {
        Tally t = new Tally();
        for (long now = 0; now <= 100; now++) {
            t.hunted(now);
            t.watched(now);
        }
        assertEquals(100, t.dry());
        assertTrue(t.target(7, 100, 14));
        assertNotNull(t.end(7, End.SHOT));
        assertEquals(0, t.dry());
        for (long now = 101; now <= 150; now++) {
            t.hunted(now);
            t.watched(now);
        }
        assertTrue(t.target(8, 150, 14));
        assertNotNull(t.end(8, End.LOST));
        assertEquals(50, t.dry());
    }

    @Test
    public void tenMinutesWithoutGunpowderGiveUpOnce() {
        Tally t = new Tally();
        for (long now = 0; now <= CreeperBowHunt.DRY_TICKS; now++) {
            t.hunted(now);
            t.watched(now);
        }
        String why = t.check(CreeperBowHunt.DRY_TICKS);
        assertNotNull(why);
        assertNull(t.check(CreeperBowHunt.DRY_TICKS + 1));
        assertTrue(t.gaveUp());
        assertFalse(t.untaken(CreeperBowHunt.DRY_TICKS + 1));
        assertTrue(t.untaken(CreeperBowHunt.DRY_TICKS + CreeperBowHunt.GIVE_UP_UNTAKEN_TICKS));
        assertEquals(why, t.take());
        assertNull(t.take());
        t.reset();
        assertFalse(t.gaveUp());
        assertFalse(t.begun());
    }

    // a give-up nobody took for two seconds (the buddy's chain held by a run from a creeper) stops the order's task once, and its
    // reason still waits for the buddy: the autopilot taking it left the buddy setting the task again, idle for 28 minutes
    @Test
    public void anUntakenGiveUpStopsTheTaskOnceAndKeepsItsReason() {
        Tally t = new Tally();
        for (long now = 0; now <= CreeperBowHunt.DRY_TICKS; now++) {
            t.hunted(now);
            t.watched(now);
        }
        String why = t.check(CreeperBowHunt.DRY_TICKS);
        assertNotNull(why);
        long late = CreeperBowHunt.DRY_TICKS + CreeperBowHunt.GIVE_UP_UNTAKEN_TICKS;
        assertTrue(t.untaken(late));
        assertFalse(t.untaken(late + 1));
        assertFalse(t.untaken(late + 200));
        assertTrue(t.gaveUp());
        assertEquals(why, t.take());
        assertNull(t.take());
        assertFalse(t.untaken(late + 400));
        // the next order: its own give-up stops its task again
        t.reset();
        for (long now = 0; now <= CreeperBowHunt.DRY_TICKS; now++) {
            t.hunted(now);
            t.watched(now);
        }
        assertNotNull(t.check(CreeperBowHunt.DRY_TICKS));
        assertTrue(t.untaken(late));
    }

    @Test
    public void aBlastThatHurtCountsOneThatTookNothingDoesNot() {
        Tally t = new Tally();
        t.hunted(0);
        Object arrow = new Object(), blast1 = new Object(), blast2 = new Object(), blast3 = new Object();
        assertEquals(-1, t.hit(0, null, false, 20), 0);
        assertEquals(-1, t.hit(1, arrow, false, 18), 0);
        // the hit comes a tick before its health
        assertEquals(-1, t.hit(2, blast1, true, 18), 0);
        assertEquals(-1, t.hit(3, blast1, true, 10.5), 0);
        for (long now = 4; now < 2 + CreeperBowHunt.BLAST_READ_TICKS; now++) assertEquals(-1, t.hit(now, blast1, true, 10.5), 0);
        assertEquals(7.5, t.hit(2 + CreeperBowHunt.BLAST_READ_TICKS, blast1, true, 10.5), 1e-9);
        assertEquals(1, t.blasts());
        assertNull(t.check(20));
        // the shield took it all
        t.hit(30, blast2, true, 10.5);
        double none = -1;
        for (long now = 31; now <= 30 + CreeperBowHunt.BLAST_READ_TICKS; now++) none = Math.max(none, t.hit(now, blast2, true, 10.5));
        assertEquals(0, none, 0);
        assertEquals(1, t.blasts());
        // the second that hurt gives the order up
        t.hit(60, blast3, true, 4);
        for (long now = 61; now <= 60 + CreeperBowHunt.BLAST_READ_TICKS; now++) t.hit(now, blast3, true, 4);
        assertEquals(2, t.blasts());
        assertEquals(14, t.hpLost(), 1e-9);
        assertNotNull(t.check(80));
    }

    @Test
    public void arrowsGoOnTheCreeperTheBowIsOn() {
        Tally t = new Tally();
        assertEquals(0, t.arrows(64));
        assertTrue(t.target(7, 0, 14));
        assertFalse(t.target(7, 5, 12));
        assertEquals(1, t.arrows(63));
        assertEquals(1, t.arrows(62));
        // arrows picked up, a stack stored: no shots
        assertEquals(0, t.arrows(63));
        assertEquals(0, t.arrows(31));
        assertEquals(2, t.engaged().get(0).arrows);
        assertNotNull(t.end(7, End.SHOT));
        assertEquals(1, t.ends(End.SHOT));
        assertEquals(-1, t.target());
        assertTrue(t.engaged().isEmpty());
        assertEquals(2, t.arrowsUsed());
    }

    // (creeper_hunt_giveup, a fix of 29 Nov 2026) on by its code default, so the sword's chase keeps the tally when the bow
    // hunt does not run (no bow or no arrows: KillAndLootTask.bowHuntWanted); the bow hunt is on by default since the A/B
    // block kruit (29 Nov 2026)
    @Test
    public void theSwordChaseGivesUpByDefault() {
        assertTrue(CreeperBowHunt.giveUpOn());
        assertTrue(CreeperBowHunt.on());
        assertTrue(CreeperBowHunt.tallied());
    }

    // (creeper_dry_engaged) the dry clock waits while a creeper is engaged, up to DRY_GRACE_TICKS more; blasts never wait
    @Test
    public void theDryGiveUpWaitsForAnEngagedCreeper() {
        assertNull(CreeperBowHunt.giveUpWhy(0, CreeperBowHunt.DRY_TICKS, true));
        assertNull(CreeperBowHunt.giveUpWhy(0, CreeperBowHunt.DRY_TICKS + CreeperBowHunt.DRY_GRACE_TICKS - 1, true));
        assertNotNull(CreeperBowHunt.giveUpWhy(0, CreeperBowHunt.DRY_TICKS + CreeperBowHunt.DRY_GRACE_TICKS, true));
        assertNotNull(CreeperBowHunt.giveUpWhy(0, CreeperBowHunt.DRY_TICKS, false));
        assertNotNull("blasts never wait", CreeperBowHunt.giveUpWhy(2, 0, true));
    }

    // (creeper_approach_watch) a walk that gains no block on its best in 15 s has stalled
    @Test
    public void aWalkThatGainsNoBlockStalls() {
        long t = CreeperBowHunt.APPROACH_STALL_TICKS;
        assertTrue(CreeperBowHunt.approachStalled(46, 46, 100, 100 + t));
        assertTrue(CreeperBowHunt.approachStalled(46, 45.5, 100, 100 + t));
        assertFalse("not yet", CreeperBowHunt.approachStalled(46, 46, 100, 100 + t - 1));
        assertFalse("a block gained", CreeperBowHunt.approachStalled(46, 45, 100, 100 + t));
    }

    // (creeper_drop_fetch) a drop within 64 by across plus 4 a block of height is fetched: one 13 across and 5 below (33) is,
    // which the pickup's own 32 left lying
    @Test
    public void aDropWithin64IsFetched() {
        assertTrue(CreeperBowHunt.dropWorthFetch(13, -5, 0));
        assertTrue(CreeperBowHunt.dropWorthFetch(0, 0, 64));
        assertFalse(CreeperBowHunt.dropWorthFetch(40, 7, 0));
    }

    // (creeper_day_below, test kruitdag) by day with the switch any height; else 6, or 8 for the creeper walked to
    @Test
    public void byDayTheWalkTakesAnyHeightWithTheSwitch() {
        assertEquals(Double.MAX_VALUE, CreeperBowHunt.approachDy(true, true, false), 0);
        assertEquals(CreeperBowHunt.APPROACH_DY, CreeperBowHunt.approachDy(true, false, false), 0);
        assertEquals(CreeperBowHunt.APPROACH_DY, CreeperBowHunt.approachDy(false, true, false), 0);
        assertEquals(CreeperBowHunt.APPROACH_DY_KEEP, CreeperBowHunt.approachDy(false, true, true), 0);
        assertTrue(CreeperBowHunt.day(1000));
        assertTrue(CreeperBowHunt.day(24000 * 3 + 6000));
        assertFalse(CreeperBowHunt.day(18000));
    }

    // (creeper_approach_anchor) the creeper walked to keeps its band from the walk's start: a step up does not take a creeper
    // 8 below out of it; any other creeper, or one before its walk began, is measured from the feet
    @Test
    public void theWalkedToCreepersHeightCountsFromTheWalksStart() {
        assertTrue(CreeperBowHunt.approachAnchorOn());
        double from = 118, creeper = 110;
        double keep = CreeperBowHunt.approachDy(false, true, true);
        assertTrue(Math.abs(creeper - CreeperBowHunt.approachRefY(true, true, from, 119)) <= keep);
        assertFalse(Math.abs(creeper - CreeperBowHunt.approachRefY(false, true, from, 119)) <= keep);
        assertEquals(119, CreeperBowHunt.approachRefY(true, false, from, 119), 0);
        assertEquals(119, CreeperBowHunt.approachRefY(true, true, Double.NaN, 119), 0);
    }

    // (creeper_bow_line, creeper_aside_grow) both on by default; a creeper set aside again stays aside 1, 2, 4, then 8 game
    // minutes at most; without grow always 1
    @Test
    public void aCreeperSetAsideAgainStaysAsideLonger() {
        assertTrue(CreeperBowHunt.bowLineOn());
        assertTrue(CreeperBowHunt.asideGrowOn());
        assertEquals(1200, CreeperBowHunt.asideTicks(true, 1));
        assertEquals(2400, CreeperBowHunt.asideTicks(true, 2));
        assertEquals(4800, CreeperBowHunt.asideTicks(true, 3));
        assertEquals(9600, CreeperBowHunt.asideTicks(true, 4));
        assertEquals(9600, CreeperBowHunt.asideTicks(true, 40));
        assertEquals(1200, CreeperBowHunt.asideTicks(false, 5));
    }

    // (creeper_line_seek) a made-up world: ground (FLOOR) up to top(x, z), open above it, and blocks put apart
    private static final class World implements CreeperBowHunt.Grid {
        private final Map<String, Kind> _put = new HashMap<>();
        private final IntBinaryOperator _top;

        World(IntBinaryOperator top) {
            _top = top;
        }

        World put(int x, int y, int z, Kind k) {
            _put.put(x + "," + y + "," + z, k);
            return this;
        }

        @Override
        public Kind at(int x, int y, int z) {
            Kind k = _put.get(x + "," + y + "," + z);
            if (k != null) return k;
            return y <= _top.applyAsInt(x, z) ? Kind.FLOOR : Kind.OPEN;
        }
    }

    // flat ground with its top at 63: the feet stand at 64
    private static World flat() {
        return new World((x, z) -> 63);
    }

    private static final CreeperBowHunt.LineFrom ALL_CLEAR = (x, y, z) -> true;

    // a creeper at 0.5 64 0.5, the buddy at 11.5 64 0.5, the band at 64
    private static List<Cell> cells(CreeperBowHunt.Grid g, CreeperBowHunt.LineFrom line, List<double[]> others) {
        return CreeperBowHunt.lineCells(g, line, 0.5, 64, 0.5, others, 64, 11.5, 64, 0.5);
    }

    private static boolean has(List<Cell> cells, int x, int y, int z) {
        for (Cell c : cells) if (c.is(x, y, z)) return true;
        return false;
    }

    // (creeper_line_seek) on by its code default since its block was confirmed (realfort-zicht, 8 Dec 2026)
    @Test
    public void theLineSeekIsOnByDefault() {
        assertTrue(CreeperBowHunt.lineSeekOn());
    }

    // a stand cell: a floor below, room for feet and head, 9 to 14 off the creeper, at the band's height, with the bow's line
    @Test
    public void aLineCellStandsInTheRingWithTheLine() {
        List<Cell> cells = cells(flat(), ALL_CLEAR, List.of());
        assertFalse(cells.isEmpty());
        for (Cell c : cells) {
            assertTrue(c.fromCreeper() >= CreeperBowHunt.CELL_MIN && c.fromCreeper() <= CreeperBowHunt.CELL_MAX);
            assertEquals("only the feet on the ground stand", 64, c.y());
        }
        assertTrue(has(cells, 10, 64, 0));
        assertFalse("too near", has(cells, 5, 64, 0));
        assertFalse("too far", has(cells, 15, 64, 0));
        // no line from a cell, no cell
        List<Cell> east = cells(flat(), (x, y, z) -> x >= 0, List.of());
        assertTrue(has(east, 10, 64, 0));
        assertFalse(has(east, -10, 64, 0));
        // 9 off every other creeper
        List<Cell> two = cells(flat(), ALL_CLEAR, List.<double[]>of(new double[]{0.5, 64, 12.5}));
        assertFalse(has(two, 0, 64, 11));
        assertTrue(has(two, 11, 64, 0));
    }

    @Test
    public void noCellInWaterOnMagmaOrUnderARoof() {
        assertTrue(CreeperBowHunt.standable(flat(), 10, 64, 0));
        assertFalse(CreeperBowHunt.standable(flat().put(10, 64, 0, Kind.HAZARD), 10, 64, 0));
        assertFalse(CreeperBowHunt.standable(flat().put(10, 63, 0, Kind.HAZARD), 10, 64, 0));
        assertFalse(CreeperBowHunt.standable(flat().put(10, 65, 0, Kind.WALL), 10, 64, 0));
        assertFalse("no floor", CreeperBowHunt.standable(flat(), 10, 65, 0));
        assertFalse(has(cells(flat().put(10, 64, 0, Kind.HAZARD), ALL_CLEAR, List.of()), 10, 64, 0));
    }

    // a cell beside a drop of 4 or more is an edge (a blast's push, a step back off it); a drop of 3 is not
    @Test
    public void noCellOnTheEdgeOfADrop() {
        World cliff = new World((x, z) -> x >= 12 ? 59 : 63);
        assertTrue(CreeperBowHunt.edge(cliff, 11, 64, 0));
        assertFalse(CreeperBowHunt.edge(cliff, 10, 64, 0));
        List<Cell> cells = cells(cliff, ALL_CLEAR, List.of());
        assertFalse(has(cells, 11, 64, 0));
        assertTrue(has(cells, 10, 64, 0));
        World step = new World((x, z) -> x >= 12 ? 60 : 63);
        assertEquals(3, CreeperBowHunt.drop(step, 12, 64, 0));
        assertFalse(CreeperBowHunt.edge(step, 11, 64, 0));
        // water is no floor: a deep pond beside is a drop
        World pond = flat();
        for (int y = 60; y <= 63; y++) pond.put(12, y, 0, Kind.HAZARD);
        assertTrue(CreeperBowHunt.edge(pond, 11, 64, 0));
        // a wall beside is no drop
        assertFalse(CreeperBowHunt.edge(flat().put(12, 64, 0, Kind.WALL), 11, 64, 0));
    }

    // a cell whose two cells across (east and west, or north and south) are both blocked at foot or head height is in a 1-wide
    // passage
    @Test
    public void noCellInAOneWidePassage() {
        World corridor = flat().put(10, 64, 1, Kind.WALL).put(10, 64, -1, Kind.WALL);
        assertTrue(CreeperBowHunt.narrow(corridor, 10, 64, 0));
        assertFalse(has(cells(corridor, ALL_CLEAR, List.of()), 10, 64, 0));
        assertTrue(CreeperBowHunt.narrow(flat().put(10, 65, 1, Kind.WALL).put(10, 64, -1, Kind.WALL), 10, 64, 0));
        assertTrue(CreeperBowHunt.narrow(flat().put(11, 64, 0, Kind.WALL).put(9, 65, 0, Kind.FLOOR), 10, 64, 0));
        assertFalse("one wall beside", CreeperBowHunt.narrow(flat().put(10, 64, 1, Kind.WALL), 10, 64, 0));
        assertFalse("a corner", CreeperBowHunt.narrow(flat().put(10, 64, 1, Kind.WALL).put(11, 64, 0, Kind.WALL), 10, 64, 0));
    }

    // the cells lie in five layers about the band's height: 2 up is in, 3 up is not
    @Test
    public void theCellsLieAtOurHeight() {
        World hills = new World((x, z) -> x <= -9 ? 65 : z >= 9 ? 66 : 63);
        List<Cell> cells = cells(hills, ALL_CLEAR, List.of());
        boolean up2 = false;
        for (Cell c : cells) {
            assertTrue(c.y() >= 64 - CreeperBowHunt.CELL_BAND && c.y() <= 64 + CreeperBowHunt.CELL_BAND);
            up2 |= c.y() == 66;
        }
        assertTrue(up2);
        // a creeper 10 below (the foot of a cliff): the cells stay at the buddy's height, right over it
        List<Cell> over = CreeperBowHunt.lineCells(flat(), ALL_CLEAR, 0.5, 54, 0.5, List.of(), 64, 11.5, 64, 0.5);
        assertFalse(over.isEmpty());
        for (Cell c : over) {
            assertEquals(64, c.y());
            assertTrue(Math.hypot(c.x(), c.z()) <= Math.sqrt(14 * 14 - 10 * 10) + 1e-9);
        }
    }

    // within the walk's band as before; below it down to 16 under the buddy (sought from above with the switch); else out
    @Test
    public void aCreeperBelowTheBandDownToSixteen() {
        double dy = CreeperBowHunt.APPROACH_DY;
        assertEquals(Band.IN, CreeperBowHunt.band(61, 64, dy, 64));
        assertEquals(Band.IN, CreeperBowHunt.band(70, 64, dy, 64));
        assertEquals(Band.BELOW, CreeperBowHunt.band(54, 64, dy, 64));
        assertEquals(Band.BELOW, CreeperBowHunt.band(48, 64, dy, 64));
        assertEquals(Band.OUT, CreeperBowHunt.band(47, 64, dy, 64));
        assertEquals("above is never sought", Band.OUT, CreeperBowHunt.band(74, 64, dy, 64));
        // by day with creeper_day_below every height is the band's
        assertEquals(Band.IN, CreeperBowHunt.band(30, 64, Double.MAX_VALUE, 64));
    }

    // the one cell to pick: the farthest from the creeper by whole blocks, then the nearest to the buddy; the walk's goal leaves
    // out a cell whose way passes the creeper, unless every one does
    @Test
    public void theFarthestCellIsPickedAndTheWayKeepsOffTheCreeper() {
        Cell near10 = new Cell(10, 64, 0, 10.2, 1);
        Cell far14 = new Cell(14, 64, 0, 14, 5);
        Cell far13a = new Cell(12, 64, 6, 13.2, 4);
        Cell far13b = new Cell(13, 64, 3, 13.8, 2);
        assertEquals(far14, CreeperBowHunt.farthest(List.of(near10, far13a, far14, far13b)));
        assertEquals(far13b, CreeperBowHunt.farthest(List.of(near10, far13a, far13b)));
        assertNull(CreeperBowHunt.farthest(List.of()));
        assertEquals(near10, CreeperBowHunt.nearest(List.of(far14, near10), 11.5, 64, 0.5));
        List<Cell> flatCells = cells(flat(), ALL_CLEAR, List.of());
        assertEquals(CreeperBowHunt.farthest(flatCells), flatCells.get(0));
        // the buddy east of the creeper: a cell west of it lies past the creeper
        Cell behind = new Cell(-12, 64, 0, 12.5, 23.5);
        List<Cell> goal = CreeperBowHunt.goalCells(List.of(far14, behind), 11.5, 0.5, 0.5, 0.5);
        assertEquals(List.of(far14), goal);
        assertEquals(List.of(behind), CreeperBowHunt.goalCells(List.of(behind), 11.5, 0.5, 0.5, 0.5));
        assertTrue(CreeperBowHunt.goalCells(flatCells, 11.5, 0.5, 0.5, 0.5).size() <= CreeperBowHunt.GOAL_CELLS);
    }

    // the seek's clock runs on through a short plan of another kind that looses no arrow (a line that flickers on the walk), and
    // begins anew after an arrow, a long gap or for another creeper
    // (creeper_seek_anchor: mobs40 run 61) the buddy at 72, a step up on the way to the cell to 73, the creeper 6 under where the walk began
    @Test
    public void aStepUpOnTheWayToACellKeepsTheCreeperSought() {
        SeekClock k = new SeekClock();
        assertTrue(k.tick(7, 100, 0));
        double creeper = 66, began = 72, now = 73;
        double alone = CreeperBowHunt.approachDy(false, false, false), sought = CreeperBowHunt.approachDy(false, false, true);
        assertTrue(Math.abs(creeper - now) > alone);
        assertTrue(k.live(7, 114) && Math.abs(creeper - began) <= sought);
        // the clock goes on, and lets go once the walk has been left
        assertFalse(k.tick(7, 114, 0));
        assertFalse(k.live(7, 114 + CreeperBowHunt.SEEK_GAP + 1));
        assertFalse(k.live(8, 114));
    }

    @Test
    public void theSeekClockSurvivesAShortShoot() {
        SeekClock k = new SeekClock();
        assertTrue(k.tick(1, 0, 5));
        for (long now = 1; now <= 50; now++) assertFalse(k.tick(1, now, 5));
        // 30 ticks of the bow held at a flicker of the line, no arrow
        assertFalse(k.tick(1, 81, 5));
        assertTrue(k.live(1, 81 + CreeperBowHunt.SEEK_GAP));
        assertFalse(k.live(2, 81));
        // an arrow loosed: the line was there
        assertTrue(k.tick(1, 82, 6));
        assertTrue(k.tick(1, 83 + CreeperBowHunt.SEEK_GAP, 6));
        assertTrue(k.tick(2, 84 + CreeperBowHunt.SEEK_GAP, 6));
        k.reset();
        assertFalse(k.live(2, 84 + CreeperBowHunt.SEEK_GAP));
    }

    // a seek ends 10 s after the buddy first stood in a cell with no shot, 45 s after it began, or when the way to the nearest cell
    // gained no block in 15 s
    @Test
    public void aSeekEndsAtTheCellAfterTenSeconds() {
        SeekClock k = new SeekClock();
        k.tick(1, 0, 0);
        assertNull(k.over(100));
        k.atCell(100);
        k.atCell(150);
        assertNull(k.over(100 + CreeperBowHunt.LINE_WAIT_TICKS - 1));
        assertNotNull(k.over(100 + CreeperBowHunt.LINE_WAIT_TICKS));
        SeekClock walk = new SeekClock();
        walk.tick(1, 0, 0);
        assertNotNull(walk.over(CreeperBowHunt.SEEK_MAX_TICKS));
        SeekClock stall = new SeekClock();
        stall.tick(1, 0, 0);
        long t = CreeperBowHunt.APPROACH_STALL_TICKS;
        assertFalse(stall.stalled(20, 0));
        assertFalse(stall.stalled(19.5, t - 1));
        assertTrue(stall.stalled(19.5, t));
        assertFalse("a block gained", stall.stalled(18.9, t + 1));
        assertFalse(stall.stalled(18.9, 2 * t));
        assertTrue(stall.stalled(18.9, 2 * t + 1));
        // a walk to other cells measures its way anew; the seek's own time runs on
        stall.newWay(2 * t + 2);
        assertFalse(stall.stalled(25, 2 * t + 2));
        assertFalse(stall.stalled(25, 3 * t + 1));
        assertNotNull(stall.over(CreeperBowHunt.SEEK_MAX_TICKS));
    }

    // (creeper_bow_keep) the bow's own creeper about 16 off stays the bow's to 18, drawing or not; without the switch it flips to
    // the walk; a new creeper there is still walked up to, and past 18 the bow lets go
    @Test
    public void bowKeepsItsCreeperPastShootMax() {
        List<Seen> at17 = List.of(calm(1, 17, true));
        is(Act.APPROACH, 1, CreeperBowHunt.plan(at17, 1, true, false, -1, -1, false));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(at17, 1, true, false, -1, -1, true));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(at17, 1, false, false, -1, -1, true));
        is(Act.APPROACH, 1, CreeperBowHunt.plan(at17, -1, false, false, -1, -1, true));
        is(Act.APPROACH, 1, CreeperBowHunt.plan(List.of(calm(1, 19, true)), 1, true, false, -1, -1, true));
        is(Act.SHOOT, 1, CreeperBowHunt.plan(List.of(calm(1, 17, false)), 1, true, true, -1, -1, true));
        is(Act.LEAVE, 2, CreeperBowHunt.plan(List.of(calm(1, 17, true), new Seen(2, 5, true, true, true, true)), 1, true, false, -1, -1, true));
    }

    // (creeper_dry_dusk) ten dry minutes near nightfall or just past it go on into the dark; in the morning, or with five dark
    // minutes among them, they end the hunt as before, and twenty end it at any hour
    @Test
    public void theDryGiveUpWaitsForTheDark() {
        long ten = CreeperBowHunt.DRY_TICKS;
        assertTrue(CreeperBowHunt.waitsForDark(ten, 0, 7_000));
        assertTrue(CreeperBowHunt.waitsForDark(ten, 0, 12_900));
        assertTrue(CreeperBowHunt.waitsForDark(ten, 1_400, 14_400));
        assertFalse(CreeperBowHunt.waitsForDark(ten, 0, 6_999));
        assertFalse(CreeperBowHunt.waitsForDark(ten, 0, 23_500));
        assertFalse(CreeperBowHunt.waitsForDark(ten, CreeperBowHunt.DARK_ENOUGH, 19_000));
        assertFalse(CreeperBowHunt.waitsForDark(CreeperBowHunt.DRY_MOST, 0, 12_900));
    }

    // a hunt begun at noon with nothing: past nightfall at 13,000 and five dark minutes on it gives up, once, with the minutes
    @Test
    public void aDryDayEndsAfterFiveDarkMinutes() {
        Tally t = new Tally();
        long noon = 2_000, end = -1;
        String why = null;
        for (long now = 0; now <= CreeperBowHunt.DRY_MOST && why == null; now++) {
            long clock = noon + now;
            t.hunted(now);
            t.watched(now, CreeperBowHunt.dark(clock));
            why = t.check(now, clock);
            if (now == CreeperBowHunt.DRY_TICKS) assertTrue(t.waits());
            end = clock;
        }
        assertEquals(CreeperBowHunt.NIGHTFALL + CreeperBowHunt.DARK_ENOUGH, end, 1);
        assertEquals("14 game minutes of the creeper hunt without a gunpowder", why);
        assertNull(t.check(CreeperBowHunt.DRY_MOST, 1_000));
    }

    // a gunpowder in the dark starts both clocks again; two blasts that hurt never wait
    @Test
    public void aGunpowderStartsTheDarkClockAgain() {
        Tally t = new Tally();
        t.gunpowder(0);
        for (long now = 0; now <= CreeperBowHunt.DRY_TICKS; now++) {
            t.hunted(now);
            t.watched(now, true);
        }
        t.gunpowder(1);
        assertEquals(0, t.dry());
        assertFalse(t.waits());
        assertNull(t.check(CreeperBowHunt.DRY_TICKS + 1, 13_500));
        assertFalse(t.waits());
    }
}
