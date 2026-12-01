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
