package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (slime_hunt_giveup) the slime hunt's dry clock: time with no slime in reach and no ball gained, counted only while the hunt
// ticks, and the reason the buddy gives a slime ball order up with
public class SlimeHuntTest {

    // the hunt ticking every tick from `from` for `ticks` ticks with nothing; true when the clock said its limit on one of them
    private static boolean run(SlimeHunt.Order o, long from, long ticks, int balls) {
        boolean said = false;
        for (long t = from; t < from + ticks; t++) said |= o.tick(t, false, balls);
        return said;
    }

    @Test
    public void countsTheHuntsTicksWithNothing() {
        SlimeHunt.Order o = new SlimeHunt.Order();
        assertFalse(run(o, 1000, 1201, 0));
        assertEquals(1200, o.dry());
        assertNull(SlimeHunt.giveUpWhy(o.dry()));
    }

    @Test
    public void saysItsLimitOnce() {
        SlimeHunt.Order o = new SlimeHunt.Order();
        assertTrue(run(o, 0, SlimeHunt.DRY_TICKS + 1, 0));
        assertEquals(SlimeHunt.DRY_TICKS, o.dry());
        assertFalse(run(o, SlimeHunt.DRY_TICKS + 1, 100, 0));
        assertNotNull(SlimeHunt.giveUpWhy(o.dry()));
        assertEquals("20 game minutes of the slime hunt with no slime in reach", SlimeHunt.giveUpWhy(SlimeHunt.DRY_TICKS));
    }

    @Test
    public void aSlimeInReachStartsItAgain() {
        SlimeHunt.Order o = new SlimeHunt.Order();
        run(o, 0, 5000, 0);
        assertFalse(o.tick(5000, true, 0));
        assertEquals(0, o.dry());
        run(o, 5001, 10, 0);
        assertEquals(10, o.dry());
    }

    @Test
    public void aBallGainedStartsItAgainButOneLostDoesNot() {
        SlimeHunt.Order o = new SlimeHunt.Order();
        run(o, 0, 5000, 0);
        o.tick(5000, false, 2);
        assertEquals(0, o.dry());
        run(o, 5001, 100, 1);
        assertEquals(100, o.dry());
    }

    @Test
    public void aGapCountsAsAMomentOnly() {
        SlimeHunt.Order o = new SlimeHunt.Order();
        o.tick(0, false, 0);
        o.tick(1, false, 0);
        // a meal or the night's hole of ten minutes in between: the hunt's clock stands still
        o.tick(12_001, false, 0);
        assertEquals(1 + SlimeHunt.GAP_TICKS, o.dry());
    }

    @Test
    public void anOrderStartsFromNothing() {
        SlimeHunt.Order o = new SlimeHunt.Order();
        assertTrue(run(o, 0, SlimeHunt.DRY_TICKS + 1, 0));
        o.reset();
        assertEquals(0, o.dry());
        assertTrue(run(o, 50_000, SlimeHunt.DRY_TICKS + 1, 0));
    }

    @Test
    public void onByDefault() {
        assertTrue(SlimeHunt.on());
    }
}
