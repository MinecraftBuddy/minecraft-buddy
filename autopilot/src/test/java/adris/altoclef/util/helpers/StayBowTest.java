package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (ghast_stay_bow) the bow at a ghast that keeps the buddy in its sight
public class StayBowTest {

    private static boolean seenTill(StayBow s, int id, long from, long till) {
        boolean may = false;
        for (long t = from; t <= till; t++) may = s.seen(id, t);
        return may;
    }

    @Test
    public void threeSecondsInItsSightAndNoSooner() {
        StayBow s = new StayBow();
        assertFalse(seenTill(s, 7, 0, 59));
        assertTrue(s.seen(7, 60));
    }

    @Test
    public void aBreakInTheSightOrAnotherGhastBeginsAgain() {
        StayBow s = new StayBow();
        seenTill(s, 7, 0, 50);
        assertFalse(s.seen(7, 70));
        assertFalse(seenTill(s, 7, 71, 129));
        assertTrue(s.seen(7, 130));
        assertFalse(s.seen(8, 131));
    }

    @Test
    public void aSecondBoutAfterARestAndNoThird() {
        StayBow s = new StayBow();
        seenTill(s, 7, 0, 60);
        s.begin(60, 10);
        assertFalse("under way", s.seen(7, 61));
        assertEquals(7, s.end(100, 4, 3), 0);
        assertFalse(seenTill(s, 7, 101, 699));
        assertTrue(s.seen(7, 700));
        s.begin(700, 3);
        s.end(800, 4, 1);
        assertFalse(seenTill(s, 7, 801, 2000));
    }

    @Test
    public void noSecondBoutWhenNoneHit() {
        StayBow s = new StayBow();
        seenTill(s, 7, 0, 60);
        s.begin(60, 10);
        s.end(160, 4, 10);
        assertFalse(seenTill(s, 7, 161, 2000));
    }

    @Test
    public void aBoutWithoutAnArrowIsNone() {
        StayBow s = new StayBow();
        seenTill(s, 7, 0, 60);
        for (int i = 0; i < 4; i++) {
            long at = 60 + 61 * i;
            s.begin(at, 10);
            s.end(at + 1, 0, 10);
            assertFalse(seenTill(s, 7, at + 2, at + 60));
            assertTrue(s.seen(7, at + 61));
        }
    }

    @Test
    public void theBoutEnds() {
        StayBow s = new StayBow();
        seenTill(s, 7, 0, 60);
        s.begin(60, 10);
        assertNull(s.over(false, 1, 70, 20, 30, true));
        assertNotNull("the ground breaks", s.over(false, 1, 70, 20, 30, false));
        assertNotNull(s.over(false, 4, 70, 20, 30, true));
        assertNotNull(s.over(false, 1, 70, 11, 30, true));
        assertNotNull(s.over(false, 1, 70, 20, 50, true));
        assertNull("a moment out of sight", s.over(false, 1, 75, 20, 30, true));
        assertEquals("out of its sight", s.over(false, 1, 81, 20, 30, true));
    }

    @Test
    public void theLeadIsItsDriftTimesTheFlight() {
        StayBow.Lead l = new StayBow.Lead();
        for (int t = 0; t < 5; t++) l.note(t, 0.25 * t, 60, 0);
        assertArrayEquals("too short a look", new double[3], l.ahead(10), 0);
        for (int t = 5; t < 20; t++) l.note(t, 0.25 * t, 60, 0);
        assertArrayEquals(new double[]{0.25 * 12, 0, 0}, l.ahead(10), 1e-9);
        l.note(40, 100, 60, 0);
        assertArrayEquals("a gap begins anew", new double[3], l.ahead(10), 0);
    }
}
