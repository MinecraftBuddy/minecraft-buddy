package adris.altoclef.tasks.resources;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
}
