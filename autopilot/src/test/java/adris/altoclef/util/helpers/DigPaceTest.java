package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (dig_wall_pace) a damage tick waits while it would run more than 75 ms ahead of the wall clock since the dig's start
public class DigPaceTest {

    private static long ms(long ms) {
        return ms * 1_000_000L;
    }

    @Test
    public void ticksInPairsNeverWait() {
        // ten frames a second, two ticks a frame: the start and tick 1 in one frame, ticks 2 and 3 at 100 ms, 4 and 5 at 200 ms
        assertFalse(DigPace.early(ms(0), 1));
        assertFalse(DigPace.early(ms(100), 2));
        assertFalse(DigPace.early(ms(100), 3));
        assertFalse(DigPace.early(ms(200), 4));
        assertFalse(DigPace.early(ms(200), 5));
        // the start as a frame's second tick: ticks 1 and 2 in the next frame
        assertFalse(DigPace.early(ms(100), 1));
        assertFalse(DigPace.early(ms(100), 2));
    }

    @Test
    public void aBurstAfterASlowFrameWaits() {
        // a start late in a 300 ms frame, then six ticks at once 20 ms later: the second would be 80 ms ahead, the fourth 180
        assertFalse(DigPace.early(ms(20), 1));
        assertTrue(DigPace.early(ms(20), 2));
        assertTrue(DigPace.early(ms(20), 3));
        assertTrue(DigPace.early(ms(20), 4));
    }

    @Test
    public void theSlackIsSeventyFive() {
        assertFalse(DigPace.early(ms(125), 4));
        assertTrue(DigPace.early(ms(124), 4));
    }

    // 27 Dec 2026: netherrack broken 27 to 32 ms after the start came back into the jump
    @Test
    public void aDigOfTwoTakesMoreThanAServerTick() {
        assertTrue(DigPace.early(ms(32), 2));
        assertTrue(DigPace.early(ms(59), 2));
        assertFalse(DigPace.early(ms(60), 2));
        assertFalse(DigPace.early(ms(32), 1));
    }
}
