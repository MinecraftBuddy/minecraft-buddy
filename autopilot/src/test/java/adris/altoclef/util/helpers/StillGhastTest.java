package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (ghast_still_bow) the third shelter from a ghast that has not moved is the bow's turn, once
public class StillGhastTest {

    @Test
    public void theThirdTakeFromTheSameSpotIsTheBows() {
        StillGhast s = new StillGhast();
        assertFalse(s.take(100, 60, 100, 0));
        assertFalse(s.take(100.5, 60, 100, 400));
        assertTrue(s.take(100, 61, 100, 1000));
    }

    @Test
    public void oneThatDriftsIsNever() {
        StillGhast s = new StillGhast();
        for (int i = 0; i < 10; i++) assertFalse(s.take(100 + 2.5 * i, 60, 100, 400L * i));
    }

    @Test
    public void aSlowDriftIsMeasuredFromTheFirst() {
        StillGhast s = new StillGhast();
        assertFalse(s.take(100, 60, 100, 0));
        assertFalse(s.take(101.5, 60, 100, 400));
        assertFalse(s.take(103, 60, 100, 800));
        assertEquals(1, s.takes());
    }

    @Test
    public void onceItHadItsBoutTheShelterIsAsBefore() {
        StillGhast s = new StillGhast();
        for (int i = 0; i < 3; i++) s.take(100, 60, 100, 400L * i);
        s.tried(100, 60, 100);
        assertFalse(s.take(100, 60, 100, 1600));
        assertFalse("another ghast begins its own row", s.take(200, 60, 100, 2000));
    }

    @Test
    public void aTakeLongAfterBeginsANewRow() {
        StillGhast s = new StillGhast();
        s.take(100, 60, 100, 0);
        s.take(100, 60, 100, 400);
        assertFalse(s.take(100, 60, 100, 400 + StillGhast.ROW + 1));
    }

    @Test
    public void theBoutEnds() {
        assertNull(StillGhast.over(false, 0, 0, -1, 100, 20));
        assertNotNull("never there", StillGhast.over(false, 0, 0, -1, StillGhast.WALK_TICKS + 1, 20));
        assertNull("the clock of the bow begins at the stand", StillGhast.over(false, 3, 0, 150, 340, 20));
        assertNotNull(StillGhast.over(false, StillGhast.ARROWS, 0, 150, 200, 20));
        assertNotNull(StillGhast.over(false, 1, 0, 150, 151 + StillGhast.BOUT_TICKS, 20));
        assertEquals("the ghast dead", StillGhast.over(true, 2, 0, 150, 200, 20));
        assertNotNull(StillGhast.over(false, 1, 0, 150, 200, 11));
    }
}
