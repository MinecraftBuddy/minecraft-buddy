package adris.altoclef.tasks.resources;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (fortress_sweep) the walk to a remembered fortress: given up after 60 s of its own ticks without a gain of 8 blocks
public class ObtainSweepWalkTest {
    private static final String FORT = "fortress";

    @Test
    public void aWalkThatGainsNothingForSixtySecondsHasStalled() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock();
        assertFalse(w.stalled(FORT, 300, 0));
        for (long t = 1; t < ObtainSweep.WALK_STALL_TICKS; t++) {
            assertFalse(w.stalled(FORT, 300, t));
        }
        assertTrue(w.stalled(FORT, 300, ObtainSweep.WALK_STALL_TICKS));
        assertEquals(300, w.best(), 0);
    }

    @Test
    public void aGainOfEightBlocksStartsTheClockAgainAndLessDoesNot() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock();
        w.stalled(FORT, 300, 0);
        // seven blocks closer after 59 s: no gain
        for (long t = 1; t <= 1180; t++) {
            assertFalse(w.stalled(FORT, 293, t));
        }
        // eight: the clock starts again from here
        assertFalse(w.stalled(FORT, 292, 1190));
        for (long t = 1191; t < 1190 + ObtainSweep.WALK_STALL_TICKS; t++) {
            assertFalse(w.stalled(FORT, 292, t));
        }
        assertTrue(w.stalled(FORT, 292, 1190 + ObtainSweep.WALK_STALL_TICKS));
    }

    @Test
    public void aGapIsNoWalkingTimeAndTheBestStartsAgainAfterIt() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock();
        w.stalled(FORT, 300, 0);
        for (long t = 1; t <= 1000; t++) {
            w.stalled(FORT, 300, t);
        }
        // a fight of a minute took the wheel and dragged the buddy off to 340
        assertFalse(w.stalled(FORT, 340, 2200));
        assertEquals(340, w.best(), 0);
        // the 1000 ticks before the gap still count: 200 more without a gain end it
        for (long t = 2201; t < 2400; t++) {
            assertFalse(w.stalled(FORT, 340, t));
        }
        assertTrue(w.stalled(FORT, 340, 2400));
    }

    // (sweep_walk_gaps) the b6 loop: walk out to the bridge tip (118 off), the sea-stuck retreat back to 167, again
    @Test
    public void aWalkTakenBackOverAndOverStallsAtTheThirdBreakWithNoNewBest() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        long t = 0;
        w.stalled(FORT, 162, t);
        // out to the tip: a gain, the best 118
        for (double d : new double[]{150, 135, 118}) assertFalse(w.stalled(FORT, d, ++t));
        assertEquals(118, w.best(), 0);
        for (int round = 1; round <= ObtainSweep.WALK_MAX_GAPS; round++) {
            // the retreat had the wheel for 12 s: a break; the best stays 118
            t += 240;
            boolean end = w.stalled(FORT, 167, t);
            assertEquals(round == ObtainSweep.WALK_MAX_GAPS, end);
            if (end) break;
            assertEquals(118, w.best(), 0);
            // walked out again to the same tip in 18 s: 49 blocks back, no new closest
            for (int i = 1; i <= 360; i++) assertFalse(w.stalled(FORT, Math.max(118, 167 - i * 49.0 / 360), ++t));
        }
        assertEquals(ObtainSweep.WALK_MAX_GAPS, w.gaps());
    }

    // (sweep_shelter_gaps) a ghast over the lava sea: 30 s in the shelter, 10 s of walking, over and over
    @Test
    public void breaksOfTheGhastShelterHaveTheirOwnCount() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        long t = 0, held = 5000;
        w.sheltered(held);
        w.stalled(FORT, 150, 0, 0, t);
        for (int round = 1; round <= ObtainSweep.WALK_MAX_SHELTERS; round++) {
            t += 600;
            held += 580;
            w.sheltered(held);
            assertEquals(round == ObtainSweep.WALK_MAX_SHELTERS, w.stalled(FORT, 155, 0, 0, t));
            assertEquals(0, w.gaps());
            if (round == ObtainSweep.WALK_MAX_SHELTERS) break;
            // the walk goes round the sea: it moves, and comes no closer
            for (int i = 1; i <= 200; i++) assertFalse(w.stalled(FORT, 155, i * 0.2, 0, ++t));
        }
        // another one's break still counts as before
        ObtainSweep.WalkClock v = new ObtainSweep.WalkClock(true);
        v.sheltered(held);
        v.stalled(FORT, 150, 0, 0, 0);
        v.sheltered(held + 20);
        assertFalse(v.stalled(FORT, 155, 0, 0, 600));
        assertEquals(1, v.gaps());
        assertEquals(0, v.shelters());
    }

    @Test
    public void aBreakAfterWhichTheWalkGetsCloserCountsNoMore() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        long t = 0;
        w.stalled(FORT, 300, t);
        for (int round = 0; round < 10; round++) {
            // a fight drags the buddy back 30 blocks, then the walk gets 20 past its old best
            double best = w.best();
            t += 400;
            assertFalse(w.stalled(FORT, best + 30, t));
            for (int i = 1; i <= 50; i++) assertFalse(w.stalled(FORT, best + 30 - i, ++t));
            assertEquals(0, w.gaps());
        }
    }

    @Test
    public void aBreakStartsTheStallClockAgainWithTheBestKept() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        w.stalled(FORT, 300, 0);
        for (long t = 1; t <= 1000; t++) w.stalled(FORT, 300, t);
        // dragged off to 340 by a fight of a minute: the best stays 300, the clock starts again
        assertFalse(w.stalled(FORT, 340, 2200));
        assertEquals(300, w.best(), 0);
        for (long t = 2201; t < 2200 + ObtainSweep.WALK_STALL_TICKS; t++) assertFalse(w.stalled(FORT, 340 - (t - 2200) * 0.03, t));
        assertTrue(w.stalled(FORT, 304, 2200 + ObtainSweep.WALK_STALL_TICKS));
    }

    @Test
    public void anotherFortressStartsItsOwnClock() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock();
        w.stalled(FORT, 300, 0);
        for (long t = 1; t < ObtainSweep.WALK_STALL_TICKS; t++) {
            w.stalled(FORT, 300, t);
        }
        assertFalse(w.stalled("another", 500, ObtainSweep.WALK_STALL_TICKS));
        assertFalse(w.stalled("another", 500, ObtainSweep.WALK_STALL_TICKS + 1));
        w.reset();
        assertFalse(w.stalled("another", 500, ObtainSweep.WALK_STALL_TICKS * 3));
    }

    // (sweep_hand_keep) the a3 loop: the old search's walk along the shore crossed the 64 line at every step
    @Test
    public void aHandedFortressStaysTheOldSearchsAcrossTheLine() {
        ObtainSweep.HandOver h = new ObtainSweep.HandOver();
        assertEquals(ObtainSweep.HandOver.Verdict.WALK, h.decide(FORT, 200, true));
        assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide(FORT, 63.8, true));
        // the shore walk: 64.7, 70, back to 63 and out to 120: the old search's all the time
        for (double d : new double[]{64.7, 70, 63, 120, ObtainSweep.HandOver.KEEP}) {
            assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide(FORT, d, true));
        }
        // past KEEP: taken back once
        assertEquals(ObtainSweep.HandOver.Verdict.TAKE_BACK, h.decide(FORT, ObtainSweep.HandOver.KEEP + 1, true));
        assertEquals(ObtainSweep.HandOver.Verdict.WALK, h.decide(FORT, 100, true));
    }

    @Test
    public void theThirdTakeBackOfOneFortressGivesItUp() {
        ObtainSweep.HandOver h = new ObtainSweep.HandOver();
        for (int i = 1; i < ObtainSweep.HandOver.MAX_TAKE_BACKS; i++) {
            assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide(FORT, 60, true));
            assertEquals(ObtainSweep.HandOver.Verdict.TAKE_BACK, h.decide(FORT, 140, true));
            assertEquals(i, h.takeBacks());
        }
        assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide(FORT, 60, true));
        assertEquals(ObtainSweep.HandOver.Verdict.GIVE_UP, h.decide(FORT, 140, true));
        // another fortress starts its own count
        assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide("another", 50, true));
        assertEquals(ObtainSweep.HandOver.Verdict.TAKE_BACK, h.decide("another", 140, true));
        assertEquals(1, h.takeBacks());
    }

    @Test
    public void switchedOffTheOneLineHoldsBothWays() {
        ObtainSweep.HandOver h = new ObtainSweep.HandOver();
        assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide(FORT, 63.8, false));
        assertEquals(ObtainSweep.HandOver.Verdict.WALK, h.decide(FORT, 64.7, false));
        for (int i = 0; i < 10; i++) {
            assertEquals(ObtainSweep.HandOver.Verdict.HAND, h.decide(FORT, 60, false));
            assertEquals(ObtainSweep.HandOver.Verdict.WALK, h.decide(FORT, 140, false));
        }
    }

    // (sweep_walk_detour) pacing back and forth on a rim, 7 blocks each way, is still a stall at 60 s
    @Test
    public void pacingOnARimStillStalls() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        w.stalled(FORT, 150, 0, 0, 0);
        long t = 1;
        for (; t < ObtainSweep.WALK_STALL_TICKS; t++) {
            double x = (t / 20) % 2 == 0 ? 0 : 7;
            assertFalse("tick " + t, w.stalled(FORT, 150, x, x, t));
        }
        boolean end = false;
        for (; t < ObtainSweep.WALK_STALL_TICKS + ObtainSweep.DETOUR_WINDOW && !end; t++) {
            double x = (t / 20) % 2 == 0 ? 0 : 7;
            end = w.stalled(FORT, 150, x, x, t);
        }
        assertTrue("stalled within a window of the 60 s", end);
        assertFalse(w.capped());
    }

    // a detour round a lava sea, 4 blocks a second, the fortress first further off and then nearer: never a stall
    @Test
    public void aDetourRoundTheSeaDoesNotCount() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        w.stalled(FORT, 142, 0, 0, 0);
        for (long t = 1; t <= 2400; t++) {
            double d = 142 + 20 * Math.sin(Math.PI * t / 2400.0);
            assertFalse("tick " + t, w.stalled(FORT, d, 0, t * 0.2, t));
        }
        assertFalse("nearer at last", w.stalled(FORT, 120, 0, 480.2, 2401));
    }

    // round and round at the same distance, a circle of 60 blocks: the cap ends it at 4 minutes of walking
    @Test
    public void theCapEndsAWalkThatNeverGetsCloser() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        w.stalled(FORT, 150, 60, 0, 0);
        long t = 1;
        boolean end = false;
        for (; t <= ObtainSweep.WALK_CAP_TICKS && !end; t++) {
            double a = t * 0.2 / 60;
            end = w.stalled(FORT, 150, 60 * Math.cos(a), 60 * Math.sin(a), t);
        }
        assertTrue(end);
        assertEquals(ObtainSweep.WALK_CAP_TICKS + 1, t);
        assertTrue(w.capped());
    }

    // a break in the walk (a fight) starts a fresh window where the walk goes on, so the move of the break is no detour
    @Test
    public void aBreakStartsAFreshWindow() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        w.stalled(FORT, 150, 0, 0, 0);
        for (long t = 1; t <= 300; t++) assertFalse(w.stalled(FORT, 150, 0, 0, t));
        // a fight carried the buddy 30 blocks off in 10 s
        assertFalse(w.stalled(FORT, 150, 30, 0, 500));
        long t = 501;
        boolean end = false;
        for (; t < 500 + ObtainSweep.WALK_STALL_TICKS + ObtainSweep.DETOUR_WINDOW && !end; t++) {
            end = w.stalled(FORT, 150, 30, 0, t);
        }
        assertTrue("standing still after the break stalls", end);
    }

    // (sweep_hand_reseed) the old search heading for a chunk past KEEP from the fortress handed to it starts afresh: b4's kept
    // searcher went for chunk [788, -68] while the fortress handed over stood at 12684 -1469 (cascade t2d r6)
    @Test
    public void anOldSearchHeadingFarFromTheHandedFortressStartsAfresh() {
        assertTrue(ObtainSweep.reseedOldSearch(true, 12684, -1469, 788, -68));
        assertFalse(ObtainSweep.reseedOldSearch(false, 12684, -1469, 788, -68));
    }

    @Test
    public void anOldSearchHeadingForTheHandedFortressKeepsItsSearcher() {
        // the chunk holding the fortress, and one 100 blocks off: within KEEP (128)
        assertFalse(ObtainSweep.reseedOldSearch(true, 12684, -1469, 12684 >> 4, -1469 >> 4));
        assertFalse(ObtainSweep.reseedOldSearch(true, 12684, -1469, (12684 + 100) >> 4, -1469 >> 4));
        assertTrue(ObtainSweep.reseedOldSearch(true, 12684, -1469, (12684 + 150) >> 4, -1469 >> 4));
    }

    // (sweep_stuck_park) the sea-stuck walk back asks what the walk goes to: only one that ticked within a gap is under way
    @Test
    public void theWalkTellsWhatItGoesToWhileItIsUnderWay() {
        ObtainSweep.WalkClock w = new ObtainSweep.WalkClock(true);
        assertNull(w.walkingTo(1000));
        w.stalled("b6", 120, 1000);
        assertEquals("b6", w.walkingTo(1000));
        assertEquals("b6", w.walkingTo(1000 + ObtainSweep.WALK_GAP_TICKS));
        assertNull(w.walkingTo(1001 + ObtainSweep.WALK_GAP_TICKS));
        // a clock gone back is another world
        assertNull(w.walkingTo(999));
        w.reset();
        assertNull(w.walkingTo(1000));
    }
}
