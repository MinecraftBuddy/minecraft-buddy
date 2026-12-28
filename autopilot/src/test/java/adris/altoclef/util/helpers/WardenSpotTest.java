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

    // (warden_trail) the trail back down to a warden is no way home; one that leads off it is walked, however near it begins
    @Test
    public void aWayToTheWardenIsNoWay() {
        java.util.List<double[]> at = java.util.List.of(new double[]{0, 0, 0, 1});
        java.util.List<int[]> way = new java.util.ArrayList<>();
        for (int x = 60; x >= -60; x -= 2) way.add(new int[]{x, 0, 0, 0});
        // from 60 off the first cell within 20 is 20 cells on
        assertEquals(18, WardenSpot.leadsThere(way, 0, way.size(), 60, 0, 0, at)[0]);
        assertEquals(null, WardenSpot.leadsThere(way, 0, 10, 60, 0, 0, at));
        // past the warden already, 6 off it
        assertEquals(null, WardenSpot.leadsThere(way, 33, way.size(), -6, 0, 0, at));
        // no warden, and one far under the way
        assertEquals(null, WardenSpot.leadsThere(way, 0, way.size(), 60, 0, 0, java.util.List.of()));
        assertEquals(null, WardenSpot.leadsThere(way, 0, way.size(), 60, 0, 0, java.util.List.of(new double[]{0, -30, 0, 1})));
    }

    @Test
    public void aPlaceIsRecentForFiveMinutes() {
        assertTrue(WardenSpot.note(1, "o", 5, -30, 6, 1000, 0));
        assertEquals(1, WardenSpot.recent("o", 1000 + WardenSpot.RECENT).size());
        assertEquals(-30, WardenSpot.recent("o", 1000).get(0)[1], 0);
        assertEquals(0, WardenSpot.recent("o", 1001 + WardenSpot.RECENT).size());
        assertEquals(0, WardenSpot.recent("n", 1000).size());
        // the hunt's rule keeps it for the order
        assertTrue(WardenSpot.near("o", 5, 6));
    }

    @Test
    public void angerHasThreeSteps() {
        assertEquals(0, WardenSpot.mood(39));
        assertEquals(1, WardenSpot.mood(40));
        assertEquals(2, WardenSpot.mood(80));
    }

    // (warden_boom_goal) under 15 across and under 20 in height, two to spare
    @Test
    public void theBoomReachesAcrossAndUp() {
        double[][] one = {{0, 0, 0}};
        assertEquals(17, WardenSpot.boomShort(one, 0, 0, 0), 0);
        assertEquals(7, WardenSpot.boomShort(one, 0, -15, 0), 0);
        assertEquals(1, WardenSpot.boomShort(one, 16, 3, 0), 0);
        assertEquals(0, WardenSpot.boomShort(one, 17, 0, 0), 0);
        assertEquals(0, WardenSpot.boomShort(one, 0, 22, 0), 0);
        // out of the one, in reach of the other
        assertEquals(17, WardenSpot.boomShort(new double[][]{{0, 0, 0}, {30, 0, 0}}, 30, 0, 0), 0);
    }

    // (warden_wide) one that was after the buddy stays wide for five minutes, calm again or not
    @Test
    public void aRousedWardenIsPricedWiderForAWhile() {
        WardenSpot.clear();
        WardenSpot.note(1, "o", 0, -30, 0, 1000, 0);
        assertEquals(WardenSpot.PATH_RADIUS, WardenSpot.pathRadius(WardenSpot.recent("o", 1000).get(0)));
        WardenSpot.note(1, "o", 0, -30, 0, 1100, 1);
        WardenSpot.note(1, "o", 0, -30, 0, 1200, 0);
        assertEquals(WardenSpot.WIDE_RADIUS, WardenSpot.pathRadius(WardenSpot.recent("o", 1200).get(0)));
        // seen calm all the while, five minutes on
        WardenSpot.note(1, "o", 0, -30, 0, 1101 + WardenSpot.RECENT, 0);
        assertEquals(WardenSpot.PATH_RADIUS, WardenSpot.pathRadius(WardenSpot.recent("o", 1101 + WardenSpot.RECENT).get(0)));
        WardenSpot.clear();
    }

    // (warden_inner) only round one that was after the buddy
    @Test
    public void theInnerPriceIsForARousedWarden() {
        WardenSpot.clear();
        WardenSpot.note(1, "o", 0, -30, 0, 1000, 0);
        assertEquals(false, WardenSpot.inner(WardenSpot.recent("o", 1000).get(0)));
        WardenSpot.note(1, "o", 0, -30, 0, 1001, 2);
        assertEquals(true, WardenSpot.inner(WardenSpot.recent("o", 1001).get(0)));
        WardenSpot.clear();
    }
}
