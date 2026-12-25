package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TridentAshoreTest {
    private static final double INF = Double.POSITIVE_INFINITY;

    @Test
    public void onlyAfloatHitInItsLineAndWithNobodyBiting() {
        assertTrue(TridentAshore.asks(true, 0, 12, true, INF));
        assertFalse(TridentAshore.asks(false, 0, 12, true, INF));
        assertFalse(TridentAshore.asks(true, 101, 12, true, INF));
        assertFalse(TridentAshore.asks(true, Provocations.NEVER, 12, true, INF));
        assertFalse(TridentAshore.asks(true, 0, 16, true, INF));
        assertFalse(TridentAshore.asks(true, 0, 12, false, INF));
        assertFalse(TridentAshore.asks(true, 0, 12, true, 3));
    }

    @Test
    public void aShoreNearBeginsItAndTheGroundEndsIt() {
        TridentAshore t = new TridentAshore();
        assertTrue(t.tick(1000, true, 7, () -> 8));
        assertEquals(7, t.from());
        assertNotNull(t.said());
        assertTrue(t.tick(1001, true, 7, () -> { throw new AssertionError("looked again"); }));
        assertNull(t.said());
        assertFalse(t.tick(1100, false, null, () -> 8));
        assertFalse(t.from() == 7);
    }

    @Test
    public void noShoreNearIsLookedForOnceASecond() {
        TridentAshore t = new TridentAshore();
        int[] looks = {0};
        for (int i = 0; i < 40; i++) assertFalse(t.tick(1000 + i, true, 7, () -> { looks[0]++; return 17; }));
        assertEquals(2, looks[0]);
    }

    @Test
    public void twoRunsADrownedThenTheOldRules() {
        TridentAshore t = new TridentAshore();
        for (int run = 0; run < 2; run++) {
            assertTrue(t.tick(1000 + 200 * run, true, 7, () -> 8));
            assertFalse(t.tick(1100 + 200 * run, false, null, () -> 8));
        }
        assertFalse(t.tick(1400, true, 7, () -> 8));
        // another one, and the same one later
        assertTrue(t.tick(1440, true, 8, () -> 8));
        assertFalse(t.tick(1500, false, null, () -> 8));
        assertTrue(t.tick(1001 + TridentAshore.WINDOW, true, 7, () -> 8));
    }

    // the feet on the bottom for a tick in the shallows: the same run, not the second
    @Test
    public void aTouchOfTheBottomIsNoSecondRun() {
        TridentAshore t = new TridentAshore();
        assertTrue(t.tick(1000, true, 7, () -> 8));
        for (int i = 1; i <= 3; i++) {
            assertFalse(t.tick(1000 + 30 * i, false, null, () -> 8));
            assertTrue(t.tick(1001 + 30 * i, true, 7, () -> 2));
            assertNull(t.said());
        }
        assertFalse(t.tick(1100, false, null, () -> 8));
        assertTrue(t.tick(1300, true, 7, () -> 8));
        assertNotNull(t.said());
    }

    @Test
    public void aRunThroughWaterHoldsForThreeTicks() {
        RunWet.mark(500);
        assertTrue(RunWet.under(500));
        assertTrue(RunWet.under(503));
        assertFalse(RunWet.under(504));
        assertFalse(RunWet.under(499));
    }

    // (run_no_swap) a run on land waits for no swap; the boat asks under() alone, and that stays the water's
    @Test
    public void aRunOnLandPausesForNoSwap() {
        RunWet.markRun(9000);
        assertTrue(RunWet.noPause(9000));
        assertTrue(RunWet.noPause(9003));
        assertFalse(RunWet.noPause(9004));
        assertFalse(RunWet.under(9000));
    }
}
