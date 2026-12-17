package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PacketsEachTickTest {

    // ten frames a second: the second tick runs 45 ms after the first, whatever of that the first took itself
    @Test
    public void theSecondTickOfAFrameWaitsForItsTime() {
        assertEquals(45, PacketsEachTick.waitMillis(10, 100, 0, 50));
        assertEquals(30, PacketsEachTick.waitMillis(10, 100, 15, 50));
        assertEquals(0, PacketsEachTick.waitMillis(10, 100, 45, 50));
        assertEquals(0, PacketsEachTick.waitMillis(10, 100, 80, 50));
        // a faster clock (/tick rate 100)
        assertEquals(9, PacketsEachTick.waitMillis(10, 20, 0, 10));
    }

    // with a frame a tick or more there is nothing to wait for, and after a hitch the ticks catch up
    @Test
    public void noWaitForAPlayerOrAfterAHitch() {
        assertEquals(0, PacketsEachTick.waitMillis(60, 100, 5, 50));
        assertEquals(0, PacketsEachTick.waitMillis(20, 100, 5, 50));
        assertEquals(0, PacketsEachTick.waitMillis(10, 400, 5, 50));
        assertEquals(0, PacketsEachTick.waitMillis(10, Double.MAX_VALUE, 5, 50));
        assertEquals(35, PacketsEachTick.waitMillis(10, 120, 10, 50));
    }
}
