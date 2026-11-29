package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
}
