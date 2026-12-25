package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class ChunkFlipTest {

    private static final List<String> ALL = List.of("a", "b", "c", "d", "e", "f");

    // a, b, a, b ... every 120 ticks from the tick given; the tick the hold began
    private static long flipUntilHeld(ChunkFlip<String> flip, long from) {
        for (int i = 0; i < 20; i++) {
            long now = from + i * 120L;
            flip.pick(i % 2 == 0 ? "a" : "b", ALL, now);
            if (flip.began()) return now;
        }
        return -1;
    }

    @Test
    public void backAndForthIsHeld() {
        ChunkFlip<String> flip = new ChunkFlip<>();
        long at = flipUntilHeld(flip, 1000);
        assertEquals(1000 + 5 * 120, at);
        assertEquals("b", flip.pick("a", ALL, at + 1));
        assertFalse(flip.began());
        assertEquals("b", flip.pick("a", ALL, at + ChunkFlip.HOLD_TICKS - 1));
        assertEquals("a", flip.pick("a", ALL, at + ChunkFlip.HOLD_TICKS));
    }

    @Test
    public void theNextHoldTakesTheOther() {
        ChunkFlip<String> flip = new ChunkFlip<>();
        long at = flipUntilHeld(flip, 0);
        long again = flipUntilHeld(flip, at + ChunkFlip.HOLD_TICKS);
        assertTrue(again > at);
        assertEquals("a", flip.pick("b", ALL, again + 1));
    }

    @Test
    public void aChunkSearchedEndsTheHold() {
        ChunkFlip<String> flip = new ChunkFlip<>();
        long at = flipUntilHeld(flip, 0);
        assertEquals("a", flip.pick("a", List.of("a", "c"), at + 1));
    }

    @Test
    public void anOrdinarySearchIsLeftAlone() {
        ChunkFlip<String> flip = new ChunkFlip<>();
        long now = 0;
        for (int round = 0; round < 5; round++) {
            for (String c : ALL) assertEquals(c, flip.pick(c, ALL, now += 100));
        }
        assertNull(flip.pick(null, List.of(), now));
    }

    @Test
    public void slowReturnsAreNoFlip() {
        ChunkFlip<String> flip = new ChunkFlip<>();
        for (int i = 0; i < 20; i++) {
            String c = i % 2 == 0 ? "a" : "b";
            assertEquals(c, flip.pick(c, ALL, i * (ChunkFlip.WINDOW_TICKS / 2)));
        }
    }
}
