package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (mob_search_giveup) the animal search's dry clock: time with none of the kind in sight, counted only while the search ticks,
// and the reason the buddy gives the order up with
public class MobSearchTest {

    private static final long LIMIT = MobSearch.limitTicks(15);

    // the search ticking every tick from `from` for `ticks` ticks with nothing in sight; true when it said its limit on one
    private static boolean run(MobSearch.Order o, long from, long ticks) {
        boolean said = false;
        for (long t = from; t < from + ticks; t++) said |= o.tick(t, false, "cow", LIMIT) == -2;
        return said;
    }

    @Test
    public void fifteenMinutesAreEighteenThousandTicks() {
        assertEquals(18000, LIMIT);
        assertEquals(12000, MobSearch.limitTicks(10));
    }

    @Test
    public void countsTheSearchsTicksWithNothing() {
        MobSearch.Order o = new MobSearch.Order();
        assertFalse(run(o, 1000, 1201));
        assertEquals(1200, o.dry());
        assertEquals("cow", o.kind());
        assertNull(MobSearch.giveUpWhy(o.dry(), LIMIT, o.kind()));
    }

    @Test
    public void saysItsLimitOnceWithTheKind() {
        MobSearch.Order o = new MobSearch.Order();
        assertTrue(run(o, 0, LIMIT + 1));
        assertEquals(LIMIT, o.dry());
        assertFalse(run(o, LIMIT + 1, 100));
        assertEquals("15 game minutes of the search with no cow in sight", MobSearch.giveUpWhy(o.dry(), LIMIT, o.kind()));
    }

    @Test
    public void oneInSightStartsItAgainAndSaysHowLongItSearched() {
        MobSearch.Order o = new MobSearch.Order();
        run(o, 0, 5000);
        assertEquals(4999, o.tick(5000, true, "cow", LIMIT));
        assertEquals(0, o.dry());
        run(o, 5001, 10);
        assertEquals(10, o.dry());
        // a short search is not said
        assertEquals(-1, o.tick(5011, true, "cow", LIMIT));
    }

    @Test
    public void aGapCountsAsAtMostOneSecond() {
        MobSearch.Order o = new MobSearch.Order();
        o.tick(0, false, "sheep", LIMIT);
        o.tick(10_000, false, "sheep", LIMIT);
        assertEquals(MobSearch.GAP_TICKS, o.dry());
    }

    @Test
    public void anOrderStartsFromNothing() {
        MobSearch.Order o = new MobSearch.Order();
        run(o, 0, LIMIT + 1);
        o.reset();
        assertEquals(0, o.dry());
        assertNull(o.kind());
        assertFalse(run(o, 0, 10));
    }

    @Test
    public void eachKindHasItsOwnClock() {
        MobSearch.Order o = new MobSearch.Order();
        for (long t = 0; t <= 100; t++) o.tick(t, false, "rabbit", LIMIT);
        assertEquals(100, o.dry());
        o.tick(101, true, "sheep", LIMIT);
        assertEquals(0, o.dry());
        o.tick(102, false, "rabbit", LIMIT);
        assertEquals(101, o.dry());
        assertEquals("rabbit", o.kind());
    }

    @Test
    public void theKindInWords() {
        assertEquals("cow", MobSearch.kindName("Cow"));
        assertEquals("glow squid", MobSearch.kindName("GlowSquid"));
        assertEquals("animal", MobSearch.kindName(""));
        assertEquals("15 game minutes of the search with no animal in sight", MobSearch.giveUpWhy(LIMIT, LIMIT, null));
    }

    private interface Monster extends net.minecraft.world.entity.monster.Enemy {
    }

    @Test
    public void onlyAnySearchOfNoMonsterInTheOverworld() {
        assertTrue(MobSearch.counts(Object.class, -1, true));
        assertFalse(MobSearch.counts(Object.class, 42, true));
        assertFalse(MobSearch.counts(Object.class, -1, false));
        assertFalse(MobSearch.counts(Monster.class, -1, true));
        assertFalse(MobSearch.counts(null, -1, true));
    }
}
