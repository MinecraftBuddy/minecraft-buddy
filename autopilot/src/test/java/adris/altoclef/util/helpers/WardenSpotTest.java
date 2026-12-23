package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// (warden_spot) no mob under the ground near a warden's place is hunted
public class WardenSpotTest {
    @Before
    @After
    public void clear() {
        WardenSpot.clear();
    }

    @Test
    public void underTheGroundNearItIsRefused() {
        assertFalse(WardenSpot.refuses("o", 0, -30, 0, 70));
        assertTrue(WardenSpot.note(1, "o", 0, 0));
        assertTrue(WardenSpot.refuses("o", 40, -30, 20, 70));
        // on the surface, and past 48 across
        assertFalse(WardenSpot.refuses("o", 10, 70, 0, 70));
        assertFalse(WardenSpot.refuses("o", 49, -30, 0, 70));
        // another dimension
        assertFalse(WardenSpot.refuses("n", 0, -30, 0, 70));
    }

    @Test
    public void theLastPlaceOfEachWardenIsKept() {
        assertTrue(WardenSpot.note(1, "o", 0, 0));
        assertFalse(WardenSpot.note(1, "o", 100, 0));
        assertEquals(1, WardenSpot.size());
        assertFalse(WardenSpot.near("o", 0, 0));
        assertTrue(WardenSpot.near("o", 100, 0));
        assertTrue(WardenSpot.note(2, "o", 0, 0));
        assertTrue(WardenSpot.near("o", 0, 0));
        WardenSpot.clear();
        assertFalse(WardenSpot.near("o", 0, 0));
    }

    @Test
    public void theListIsShort() {
        for (int i = 0; i < 20; i++) WardenSpot.note(i, "o", i * 1000, 0);
        assertEquals(WardenSpot.MAX, WardenSpot.size());
        assertTrue(WardenSpot.near("o", 19000, 0));
    }

    @Test
    public void aDropThereIsLeftUnlessAtTheFeet() {
        assertTrue(WardenSpot.leavesDrop(true, 22));
        assertFalse(WardenSpot.leavesDrop(true, 3));
        assertFalse(WardenSpot.leavesDrop(false, 22));
    }
}
