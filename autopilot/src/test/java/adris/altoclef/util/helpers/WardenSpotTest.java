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

    private static boolean off(int id, double ax, double az, double bx, double bz) {
        return WardenSpot.refusesWay(id, "o", ax, az, bx, 1, bz, 60);
    }

    @Test
    public void preyWhoseWayLeadsByAWarden() {
        WardenSpot.clear();
        WardenSpot.note(1, "o", 0, 0);
        // the buddy 24 off, the spider 52 off on the other side (realfort-mobs42 r51), and 13 off to the side of the line
        assertTrue(off(10, -24, 0, 52, 0));
        assertTrue(off(11, -10, -8, 53, -11));
        // from the surface past the ring, the prey past it on the far side
        assertTrue(off(12, -50, 0, 52, 0));
        // both past it on one side; and prey on the surface
        assertFalse(off(13, 50, 0, 80, 0));
        assertFalse(WardenSpot.refusesWay(14, "o", -24, 0, 52, 60, 0, 60));
        // in the ring but not close, the prey away from the warden: hunted. from close by: not
        assertFalse(off(15, 40, 0, 80, 0));
        assertTrue(off(16, 20, 0, 80, 0));
        // its own place in the ring, as before
        assertTrue(off(17, 90, 0, 40, 0));
        // a drop outside the ring is judged by its own place alone
        assertFalse(WardenSpot.refuses("o", 52, 1, 0, 60));
        WardenSpot.clear();
        assertFalse(off(10, -24, 0, 52, 0));
        assertEquals(0, WardenSpot.size());
    }

    @Test
    public void aStepAcrossTheRingChangesNothing() {
        WardenSpot.clear();
        // (realfort-prooiparel-proef r2) the warden at 90079 -3171, the buddy at 90107 or 90108 -3132, 47.9 and 48.7 off
        WardenSpot.note(1, "o", 90079, -3171);
        for (int[] prey : new int[][]{{90200, -3100}, {90100, -3040}, {90040, -3110}, {90140, -3190}, {90128, -3172}, {90000, -3100}}) {
            int id = prey[0] * 31 + prey[1], changes = 0;
            boolean was = off(id, 90107, -3131.5, prey[0], prey[1]);
            for (int i = 1; i < 40; i++) {
                boolean now = off(id, 90107 + i % 2, -3131.5, prey[0], prey[1]);
                if (now != was) changes++;
                was = now;
            }
            assertTrue(changes <= 1);
        }
        // refused once, let go only well clear of it
        WardenSpot.clear();
        WardenSpot.note(1, "o", 0, 0);
        assertFalse(off(5, 0, 50, 60, 50));
        assertTrue(off(6, -60, 47, 60, 47));
        assertTrue(off(6, -60, 50, 60, 50));
        assertFalse(off(6, -60, 57, 60, 57));
        assertFalse(off(6, -60, 50, 60, 50));
        WardenSpot.clear();
    }

    // (warden_ore) gangweer2 r4 and r9: ore at 10 to 23 from a calm warden was mined till it was angry
    @Test
    public void oreByAWardenIsLeft() {
        WardenSpot.note(1, "o", 0, -30, 0, 100, 0);
        WardenSpot.note(2, "o", 30, -30, 0, 100, 0);
        java.util.List<double[]> seen = WardenSpot.recent("o", 200);
        assertEquals(0, WardenSpot.byOre(seen, 10, -20, 0)[0], 0);
        assertEquals(30, WardenSpot.byOre(seen, 20, -20, 0)[0], 0);
        assertTrue(WardenSpot.byOre(seen, -25, -30, 0) == null);
        assertTrue(WardenSpot.byOre(seen, 0, -5, 0) == null);
        // the way down to ore far under it leads past it
        assertEquals(0, WardenSpot.byOre(seen, 0, -60, 0)[0], 0);
        // five minutes on it may be gone
        assertTrue(WardenSpot.byOre(WardenSpot.recent("o", 100 + WardenSpot.RECENT + 1), 0, -30, 0) == null);
    }
}
