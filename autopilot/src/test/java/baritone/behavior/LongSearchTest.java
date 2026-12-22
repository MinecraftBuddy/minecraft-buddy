package baritone.behavior;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (home_climb_long) one long search after one cut off by the clock
public class LongSearchTest {
    @Test
    public void onlyAfterACutFromTheSameStart() {
        LongSearch s = new LongSearch();
        assertFalse(s.take("a", "bed", 0));
        s.cut("a", "bed", 100);
        assertFalse(s.take("b", "bed", 110));
        assertFalse(s.take("a", "chest", 110));
        assertFalse(s.take("a", "bed", 100 + LongSearch.FRESH + 1));
        assertTrue(s.take("a", "bed", 110));
    }

    @Test
    public void oneInAWhile() {
        LongSearch s = new LongSearch();
        s.cut("a", "bed", 100);
        assertTrue(s.take("a", "bed", 110));
        s.cut("a", "bed", 310);
        assertFalse(s.take("a", "bed", 320));
        // another start has its own
        s.cut("b", "bed", 400);
        assertTrue(s.take("b", "bed", 410));
        s.cut("a", "bed", 110 + LongSearch.AGAIN);
        assertTrue(s.take("a", "bed", 111 + LongSearch.AGAIN));
    }
}
