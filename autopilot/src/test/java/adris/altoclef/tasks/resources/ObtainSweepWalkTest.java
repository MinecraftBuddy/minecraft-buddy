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
}
