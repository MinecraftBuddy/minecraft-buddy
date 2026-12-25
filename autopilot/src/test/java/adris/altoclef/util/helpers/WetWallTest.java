package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WetWallTest {
    private static int until(WetWall w, int id, long from) {
        for (int i = 1; i <= 1000; i++) if (w.behind(id, from + i)) return i;
        return -1;
    }

    @Test
    public void letGoAtTheCapAndCountedAnewAfter() {
        WetWall w = new WetWall();
        assertEquals(WetWall.CAP, until(w, 7, 0));
        assertEquals(WetWall.CAP, until(w, 7, 5000));
    }

    @Test
    public void theCountOutlivesATurnAtAnotherFoe() {
        WetWall w = new WetWall();
        for (int i = 0; i < WetWall.CAP - 1; i++) assertFalse(w.behind(1, i));
        for (int i = 0; i < 100; i++) assertFalse(w.behind(2, 300 + i));
        assertTrue(w.behind(1, 500));
    }

    @Test
    public void aClearLineOrALongAbsenceStartsItOver() {
        WetWall w = new WetWall();
        for (int i = 0; i < WetWall.CAP - 1; i++) w.behind(1, i);
        w.open(1);
        assertFalse(w.behind(1, 300));
        for (int i = 0; i < WetWall.CAP - 2; i++) w.behind(1, 301 + i);
        assertFalse(w.behind(1, 301 + WetWall.CAP + WetWall.GAP + 10));
    }
}
