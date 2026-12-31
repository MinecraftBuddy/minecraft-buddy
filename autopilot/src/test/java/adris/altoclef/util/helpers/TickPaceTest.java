package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (boat_board_pace) no boat is boarded while the last fifty client ticks took less than a player's time together
public class TickPaceTest {
    private static final long MS = 1_000_000L;
    private long now = -40_000 * MS;
    private final TickPace pace = new TickPace();

    private void ticks(int n, long ms) {
        for (int i = 0; i < n; i++) pace.tick(now += ms * MS);
    }

    @Test
    public void onByDefault() {
        assertTrue(TickPace.on());
    }

    @Test
    public void steadyTicksAreFine() {
        assertFalse(pace.quick());
        ticks(200, 50);
        assertFalse(pace.quick());
    }

    @Test
    public void quickTicksAfterAFreezeWaitUntilTheyAreOut() {
        ticks(100, 50);
        // a freeze of 300 ms, five ticks caught up at 5 ms each
        ticks(1, 300);
        ticks(5, 5);
        // the freeze still among them makes up for the quick ones
        assertFalse(pace.quick());
        ticks(38, 50);
        assertFalse(pace.quick());
        // the freeze is out, the quick ones are not
        ticks(1, 50);
        assertTrue(pace.quick());
        ticks(1, 50);
        assertTrue(pace.quick());
        // with no tick to come two of them are still in the sample, then one
        ticks(8, 50);
        assertTrue(pace.quick());
        ticks(1, 50);
        assertFalse(pace.quick());
    }

    @Test
    public void aSmallHitchIsNoReason() {
        ticks(100, 50);
        ticks(1, 90);
        ticks(1, 10);
        for (int i = 0; i < 60; i++) {
            ticks(1, 50);
            assertFalse(pace.quick());
        }
    }
}
