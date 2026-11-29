package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import org.junit.Test;

// the watch for a stand over the lava sea that the searches find no way on from (sea_stuck_retreat)
public class SeaStuckTest {

    // over the sea from tick 0 on, a failed search at each of the given ticks; whether the watch fired by tick `until`
    private static boolean firesBy(long until, long... failsAt) {
        SeaStuck w = new SeaStuck();
        int failures = 0;
        int next = 0;
        for (long t = 0; t <= until; t++) {
            while (next < failsAt.length && failsAt[next] == t) {
                failures++;
                next++;
            }
            if (w.tick(t, true, failures)) return true;
        }
        return false;
    }

    @Test
    public void threeFailedSearchesInTenSecondsOverTheSeaFire() {
        assertTrue(firesBy(SeaStuck.STUCK_TICKS, 40, 80, 120));
    }

    @Test
    public void notBeforeTenSecondsOverTheSea() {
        assertFalse(firesBy(SeaStuck.STUCK_TICKS - 1, 40, 80, 120));
    }

    @Test
    public void twoFailedSearchesAreNotStuck() {
        assertFalse(firesBy(600, 40, 80));
    }

    @Test
    public void failuresSpreadOverALongCrossingAreNotStuck() {
        // one empty search every eight seconds over a minute's crossing: never three in ten seconds
        assertFalse(firesBy(1200, 100, 260, 420, 580, 740, 900, 1060));
    }

    @Test
    public void failuresBeforeTheFeetCameOverTheSeaDoNotCount() {
        SeaStuck w = new SeaStuck();
        w.tick(0, false, 0);
        w.tick(1, false, 3);
        for (long t = 2; t < 400; t++) assertFalse(w.tick(t, true, 3));
    }

    @Test
    public void leavingTheSeaStartsOver() {
        SeaStuck w = new SeaStuck();
        w.tick(0, true, 0);
        w.tick(50, true, 2);
        w.tick(100, false, 2);
        // back over the sea: one more failure is one, not three
        for (long t = 101; t < 400; t++) assertFalse(w.tick(t, true, 3));
    }

    @Test
    public void afterFiringTheWatchStartsOver() {
        SeaStuck w = new SeaStuck();
        w.tick(0, true, 0);
        assertTrue(w.tick(SeaStuck.STUCK_TICKS, true, 3));
        assertFalse(w.tick(SeaStuck.STUCK_TICKS + 1, true, 3));
    }

    // (sea_stuck_deep) a one-wide bridge at y 63 along x from ground that stands solid from y 63 down (x 0 and less); under the
    // bridge open air down to an island's top at islandTop (no lava anywhere), or down to lava at y 30 with lava true
    private static Cells bridge(int islandTop, boolean lava) {
        return (x, y, z) -> {
            if (x <= 0) return y <= 63 ? Cell.SOLID : Cell.OPEN;
            if (y == 63 && z == 0) return Cell.SOLID;
            if (lava) return y <= 30 ? Cell.LAVA : Cell.OPEN;
            return y <= islandTop ? Cell.SOLID : Cell.OPEN;
        };
    }

    @Test
    public void theTipOverAnIslandFarDownIsOverTheSeaWithTheDeepRule() {
        // a3's tip: the island's top 29 blocks under the bridge, no lava under it
        Cells c = bridge(34, false);
        assertFalse(SeaStuck.overSea(c, false, 20, 64, 0, false));
        assertTrue(SeaStuck.overSea(c, false, 20, 64, 0, true));
    }

    @Test
    public void overLavaItIsOverTheSeaEitherWay() {
        Cells c = bridge(0, true);
        assertTrue(SeaStuck.overSea(c, false, 20, 64, 0, false));
        assertTrue(SeaStuck.overSea(c, false, 20, 64, 0, true));
    }

    @Test
    public void aDropOfTenUnderTheFloorCountsAndNineDoesNot() {
        // the floor at 63; open cells 62 down to the island's top + 1: ten of them over an island at 52, nine over one at 53
        assertTrue(SeaStuck.overSea(bridge(52, false), false, 20, 64, 0, true));
        assertFalse(SeaStuck.overSea(bridge(53, false), false, 20, 64, 0, true));
    }

    @Test
    public void groundIsNoSeaAndFortressBrickNeverIs() {
        Cells c = bridge(34, false);
        assertFalse(SeaStuck.overSea(c, false, -3, 64, 0, true));
        // a fortress bridge stands over the deep too and is what the sea is crossed on
        assertFalse(SeaStuck.overSea(c, true, 20, 64, 0, true));
        assertFalse(SeaStuck.overSea(bridge(0, true), true, 20, 64, 0, true));
    }

    @Test
    public void theDeepRuleIsOnByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("sea_stuck_deep"), 0);
    }
}
