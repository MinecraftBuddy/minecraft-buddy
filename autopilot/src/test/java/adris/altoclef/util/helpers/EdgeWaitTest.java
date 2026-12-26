package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class EdgeWaitTest {
    private static int until(EdgeWait w, int id, int x, long from) {
        for (int i = 1; i <= 2000; i++) if (w.waits(id, x + i % 2, 0, from + i)) return i;
        return -1;
    }

    @Test
    public void aFoeThatNeverComesIsLetGoAtTheCap() {
        EdgeWait w = new EdgeWait();
        assertEquals(EdgeWait.CAP, until(w, 7, 0, 0));
        assertEquals(EdgeWait.CAP, until(w, 7, 0, 9000));
    }

    @Test
    public void aWalkAlongTheEdgeIsNoStand() {
        EdgeWait w = new EdgeWait();
        for (int i = 0; i < 3 * EdgeWait.CAP; i++) assertFalse(w.waits(7, i / 20, 0, i));
    }

    @Test
    public void inReachOnceOrAWhileAwayStartsItOver() {
        EdgeWait w = new EdgeWait();
        for (int i = 0; i < EdgeWait.CAP - 1; i++) assertFalse(w.waits(7, 0, 0, i));
        w.came(7);
        for (int i = 0; i < EdgeWait.CAP - 1; i++) assertFalse(w.waits(7, 0, 0, 600 + i));
        assertFalse(w.waits(7, 0, 0, 1200 + EdgeWait.GAP + 1));
    }

    @Test
    public void eachFoeHasItsOwnCount() {
        EdgeWait w = new EdgeWait();
        for (int i = 0; i < EdgeWait.CAP - 1; i++) {
            assertFalse(w.waits(1, 0, 0, i));
            assertFalse(w.waits(2, 0, 0, i));
        }
    }
}
