package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (perch_settle) the column of a perch is chosen once the run's speed is gone
public class PerchSettleTest {
    @Test
    public void aSprintIsLetGoOfInAFewTicks() {
        // a sprint's speed on plain ground, the keys up: 0.6 * 0.91 of it is left each tick
        double v = 0.153;
        double x = 0;
        int ticks = 0;
        while (!PerchRules.settled(v, 0, true, ticks)) {
            x += v;
            v *= 0.546;
            ticks++;
        }
        assertEquals(2, ticks);
        assertTrue("what is left is under a tenth of a block more", v / (1 - 0.546) < 0.11);
    }

    @Test
    public void standingItBeginsAtOnceAndAKnockHoldsItUpOnlySoLong() {
        assertTrue(PerchRules.settled(0, 0, true, 0));
        assertFalse("in the air", PerchRules.settled(0, 0, false, 0));
        assertFalse(PerchRules.settled(0.2, 0.2, true, PerchRules.SETTLE_TICKS - 1));
        assertTrue(PerchRules.settled(0.2, 0.2, false, PerchRules.SETTLE_TICKS));
    }
}
