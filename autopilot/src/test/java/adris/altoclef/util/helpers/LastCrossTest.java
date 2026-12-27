package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.LastCross.End;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (last_sea_cross) the last way over the sea to the portal: when it begins, goes on and ends
public class LastCrossTest {
    private static final int[] PORTAL = {16, 70, 16};

    @Before
    @After
    public void clear() {
        LastCross.forget();
    }

    @Test
    public void onlyNearWithTheBlocksForIt() {
        assertFalse(LastCross.begin(PORTAL, 1000, 37, 0, 70, 0));
        assertFalse(LastCross.begin(new int[]{40, 70, 0}, 1000, 200, 0, 70, 0));
        assertFalse(LastCross.begin(null, 1000, 200, 0, 70, 0));
        assertFalse(LastCross.crossing());
        assertTrue(LastCross.begin(PORTAL, 1000, 38, 0, 70, 0));
        assertTrue(LastCross.crossing());
    }

    @Test
    public void itEndsAtThePortal() {
        LastCross.begin(PORTAL, 1000, 38, 0, 70, 0);
        assertEquals(End.ON, LastCross.tick(1300, 8, 70, 0));
        // nearer at 1300, so its clock runs from there
        assertEquals(End.ON, LastCross.tick(1700, 8, 70, 1));
        assertEquals(End.THERE, LastCross.tick(1701, 15, 70, 16));
        assertFalse(LastCross.crossing());
    }

    @Test
    public void stillOrTooLongItEndsAndThatTipIsNotTriedAgain() {
        LastCross.begin(PORTAL, 1000, 38, 0, 70, 0);
        assertEquals(End.STILL, LastCross.tick(1000 + LastCross.STILL + 1, 0, 70, 0));
        assertFalse(LastCross.begin(PORTAL, 2000, 60, 1, 71, 1));
        assertTrue(LastCross.begin(PORTAL, 2000, 60, 6, 70, 2));
        // a clock gone back, another world
        assertEquals(End.CAP, LastCross.tick(10, 6, 70, 2));
    }
}
