package adris.altoclef.tasks.container;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (the costly things) the leave at home's take-off of a worn piece: when a click is due, and that the clicks end it
public class LeaveAtBaseTaskTest {

    @Test
    public void theFirstClickComesAtOnce() {
        // before any click (last -1), at any game time, also at the world's first tick
        assertTrue(LeaveAtBaseTask.clickDue(0, -1));
        assertTrue(LeaveAtBaseTask.clickDue(123_456_789L, -1));
        // Long.MIN_VALUE as the last click overflowed now - last to a negative number: never due. -1 is none
        assertTrue(LeaveAtBaseTask.clickDue(5_000_000L, -1));
    }

    @Test
    public void thenOneASecond() {
        assertFalse(LeaveAtBaseTask.clickDue(1000, 1000));
        assertFalse(LeaveAtBaseTask.clickDue(1019, 1000));
        assertTrue(LeaveAtBaseTask.clickDue(1020, 1000));
        assertTrue(LeaveAtBaseTask.clickDue(1500, 1000));
    }

    @Test
    public void aClockThatRanBackClicksAtOnce() {
        assertTrue(LeaveAtBaseTask.clickDue(10, 1000));
    }

    // a piece that never comes off (every click turned down, or the server puts it back): the take-off is over after its
    // clicks, within a few seconds, and the leave goes on to the chests with the piece along
    @Test
    public void thePiecesThatStayWornEndTheTakeOff() {
        long last = -1;
        int clicks = 0;
        long over = -1;
        for (long now = 50_000; now < 50_000 + 20 * 60; now++) {
            if (!LeaveAtBaseTask.clicksLeft(clicks)) {
                over = now;
                break;
            }
            if (LeaveAtBaseTask.clickDue(now, last)) {
                last = now;
                clicks++;
            }
        }
        assertEquals(8, clicks);
        assertTrue("over within ten seconds, at " + (over - 50_000) + " ticks", over >= 0 && over - 50_000 <= 200);
    }
}
