package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;

import adris.altoclef.util.helpers.ShoreDash.Do;
import org.junit.Test;

public class ShoreDashTest {
    private static Do afloat(ShoreDash d, long now, double off) {
        return d.tick(now, true, true, false, off, 20, 300, () -> true);
    }

    @Test
    public void swimsThenComesUpAndOut() {
        ShoreDash d = new ShoreDash();
        assertEquals(Do.SWIM, afloat(d, 100, 14));
        assertEquals(Do.SWIM, afloat(d, 120, 8));
        assertEquals(Do.OUT, afloat(d, 130, 2.9));
        assertEquals(Do.OUT, afloat(d, 140, 1));
        assertEquals(Do.NONE, d.tick(145, true, false, true, 0.4, 20, 300, () -> true));
    }

    @Test
    public void notNearNorHungryNorWithNoLane() {
        assertEquals(Do.NONE, afloat(new ShoreDash(), 0, 5));
        assertEquals(Do.NONE, new ShoreDash().tick(0, true, true, false, 14, 6, 300, () -> true));
        assertEquals(Do.NONE, new ShoreDash().tick(0, true, true, false, 14, 20, 300, () -> false));
        assertEquals(Do.NONE, new ShoreDash().tick(0, false, true, false, 14, 20, 300, () -> true));
        assertEquals(Do.NONE, new ShoreDash().tick(0, true, true, true, 14, 20, 300, () -> true));
    }

    // no nearer for two seconds: up, and the rest of the run is the walk's
    @Test
    public void stuckEndsItForThisRun() {
        ShoreDash d = new ShoreDash();
        assertEquals(Do.SWIM, afloat(d, 0, 14));
        assertEquals(Do.SWIM, afloat(d, 40, 13.5));
        assertEquals(Do.OUT, afloat(d, 41, 13.5));
        assertEquals(Do.OUT, afloat(d, 81, 13.5));
        assertEquals(Do.NONE, afloat(d, 82, 13.5));
        assertEquals(Do.NONE, afloat(d, 83, 13.5));
        // (the fish hunt's next shore)
        d.fresh();
        assertEquals(Do.SWIM, afloat(d, 84, 13.5));
    }

    // (fish_leave_land) a longer one for the fish hunt
    @Test
    public void theReachIsTheCallers() {
        assertEquals(Do.NONE, afloat(new ShoreDash(), 0, 50));
        assertEquals(Do.SWIM, afloat(new ShoreDash(56), 0, 50));
        assertEquals(Do.NONE, afloat(new ShoreDash(56), 0, 57));
    }
}
