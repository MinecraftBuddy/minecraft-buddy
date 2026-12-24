package adris.altoclef.tasks.entity;

import adris.altoclef.util.helpers.Tuning;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (bow_draw_stall) a draw counts as stalled only after DRAW_STALL_TICKS with the key down and no draw begun
public class ForcedBowStallTest {

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("bow_draw_stall"), 0);
    }

    @Test
    public void aShieldInUseIsLetGoBeforeTheDraw() {
        assertEquals(1.0, Tuning.DEFAULTS.get("bow_draw_other_use"), 0);
        assertTrue(ForcedBowTask.otherInUse(true, false));
        assertFalse(ForcedBowTask.otherInUse(true, true));
        assertFalse(ForcedBowTask.otherInUse(false, false));
    }

    @Test
    public void aBowLeftOffIsNoStalledDraw() {
        assertEquals(1.0, Tuning.DEFAULTS.get("bow_stall_fresh"), 0);
        assertTrue(ForcedBowTask.leftOff(Long.MIN_VALUE, 1000));
        assertTrue(ForcedBowTask.leftOff(900, 1000));
        assertFalse(ForcedBowTask.leftOff(999, 1000));
        assertFalse(ForcedBowTask.leftOff(1000, 1000));
    }

    @Test
    public void notPressedIsNoStall() {
        assertFalse(ForcedBowTask.stalled(Long.MIN_VALUE, 1000));
    }

    @Test
    public void stalledAfterTwoSeconds() {
        assertFalse(ForcedBowTask.stalled(100, 100 + ForcedBowTask.DRAW_STALL_TICKS - 1));
        assertTrue(ForcedBowTask.stalled(100, 100 + ForcedBowTask.DRAW_STALL_TICKS));
    }

    @Test
    public void aClockThatWentBackIsNoStall() {
        assertFalse(ForcedBowTask.stalled(500, 100));
    }
}
