package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

// FireOnTheWay.skipFires (Tuning fr_skip_fires): under fire resistance with ten seconds or more left, no fire is put out
public class FireOnTheWayTest {

    @Test
    public void theSwitchOffPutsOutEveryFire() {
        assertEquals(false, FireOnTheWay.skipFires(0, 0));
        assertEquals(false, FireOnTheWay.skipFires(0, 3600));
        assertEquals(false, FireOnTheWay.skipFires(0, Integer.MAX_VALUE));
        assertEquals(false, FireOnTheWay.skipFires(-1, 3600));
    }

    @Test
    public void theSwitchOnSkipsOnlyWithTenSecondsOfThePotionLeft() {
        // no potion
        assertEquals(false, FireOnTheWay.skipFires(1, 0));
        // nearly gone: the fire would still burn when it ends
        assertEquals(false, FireOnTheWay.skipFires(1, FireOnTheWay.SKIP_MIN_TICKS - 1));
        assertEquals(true, FireOnTheWay.skipFires(1, FireOnTheWay.SKIP_MIN_TICKS));
        assertEquals(true, FireOnTheWay.skipFires(1, 3600));
        // an endless effect
        assertEquals(true, FireOnTheWay.skipFires(1, Integer.MAX_VALUE));
    }

    @Test
    public void tenSecondsIs200Ticks() {
        assertEquals(200, FireOnTheWay.SKIP_MIN_TICKS);
    }

    // realfort-t2l run 62: two fires side by side, each the nearest in turn; each keeps its own clock and reaches the give up
    @Test
    public void twoFiresInTurnKeepTheirClocks() {
        java.util.Map<net.minecraft.core.BlockPos, Long> begun = new java.util.HashMap<>();
        net.minecraft.core.BlockPos a = new net.minecraft.core.BlockPos(11571, 66, -333), b = a.east();
        long stepped = Long.MIN_VALUE / 2;
        for (long now = 100; now <= 100 + FireOnTheWay.GIVE_UP_TICKS + 1; now++) {
            boolean first = now % 10 < 5;
            assertEquals(first ? 100 : 105, FireOnTheWay.begin(begun, first ? a : b, now, stepped));
            stepped = now;
        }
        // the way left for longer than the give up: afresh
        assertEquals(300, FireOnTheWay.begin(begun, a, 300, stepped));
    }
}
