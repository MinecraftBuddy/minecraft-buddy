package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

// (fish_swim) the numbers of the swim after fish
public class FishSwimTest {

    @Test
    public void aBreathIsAWholeOne() {
        assertFalse(FishSwim.rising(false, 150));
        assertTrue(FishSwim.rising(false, 149));
        assertTrue(FishSwim.rising(true, 279));
        assertFalse(FishSwim.rising(true, 280));
    }

    @Test
    public void aFishIsLetGoWithoutGain() {
        FishSwim.Chase c = new FishSwim.Chase(7, 10, 1000);
        assertFalse(c.lost(9.5, 1059));
        assertTrue(c.lost(9.5, 1060));
        // a block nearer each 2 s keeps it, for 10 s
        FishSwim.Chase near = new FishSwim.Chase(7, 10, 1000);
        for (int t = 40; t < 200; t += 40) assertFalse("at " + t, near.lost(10 - t / 40.0, 1000 + t));
        assertTrue(near.lost(5, 1200));
    }

    /** A squid bolts from the first blow: the chase of a hurt one lasts longer, and goes deeper with the air for it. */
    @Test
    public void aHurtSquidGetsLonger() {
        FishSwim.Chase chase = new FishSwim.Chase(1, 2.5, 0, true);
        assertFalse(chase.lost(12, FishSwim.STALL_TICKS));
        assertTrue(chase.lost(12, FishSwim.HURT_STALL_TICKS));
        assertEquals(FishSwim.HURT_DEPTH, FishSwim.depth(true, 300));
        assertEquals(FishSwim.DEPTH, FishSwim.depth(true, FishSwim.HURT_AIR));
        assertEquals(FishSwim.DEPTH, FishSwim.depth(false, 300));
    }

    @Test
    public void onAfterThreeMissesOrAnEmptyWater() {
        FishSwim.Tally t = new FishSwim.Tally();
        t.saw(0);
        assertFalse(t.moveOn(99));
        assertTrue(t.moveOn(100));
        for (int i = 1; i <= 3; i++) {
            assertFalse(t.moveOn(50));
            t.missed(i, 50);
            t.saw(50);
        }
        assertTrue(t.moveOn(51));
        assertTrue(t.skips(1, 449));
        assertFalse(t.skips(1, 450));
        t.arrived(60);
        assertFalse(t.moveOn(61));
        // a catch between the misses starts the count again
        t.missed(4, 70);
        t.missed(5, 71);
        t.caught();
        t.missed(6, 72);
        t.saw(72);
        assertFalse(t.moveOn(73));
    }

    @Test
    public void aPlainDrownedIsNoReasonToStop() {
        assertFalse(FishSwim.unsafe(2, 0));
        assertTrue(FishSwim.unsafe(1, 1));
        assertTrue(FishSwim.unsafe(3, 0));
    }

    @Test
    public void aFarSeaGetsItsTime() {
        assertTrue(FishSwim.walkTicks(48) >= 1100);
        assertTrue(FishSwim.walkTicks(190) >= 2800);
    }

    @Test
    public void alongTheRiver() {
        List<int[]> waters = List.of(new int[]{50, 0}, new int[]{-50, 0}, new int[]{0, 30});
        assertArrayEquals(new int[]{50, 0}, FishSwim.next(waters, List.of(new int[]{0, 0}, new int[]{-40, 0})));
        assertNull(FishSwim.next(List.of(new int[]{0, 30}), List.of(new int[]{0, 0})));
        assertNull(FishSwim.next(List.of(), List.of(new int[]{0, 0})));
    }

    // the way out of the water: the near shore away from the drowned, not the one past it, and a far one before one beside it
    @Test
    public void theWayOutLeadsAwayFromTheDrowned() {
        List<double[]> east = List.of(new double[]{12, 0});
        double west = FishSwim.leaveCost(0, 0, -16, 0, east);
        assertTrue(west < FishSwim.leaveCost(0, 0, 8, 0, east));
        assertTrue(west < FishSwim.leaveCost(0, 0, 40, 0, east));
        assertTrue(west < FishSwim.leaveCost(0, 0, 0, 8, east));
        assertTrue(FishSwim.leaveCost(0, 0, -16, 0, east) < FishSwim.leaveCost(0, 0, -40, 0, east));
        assertEquals(16, west, 0.01);
    }

    // a water left counts as hunted out at once, till the next one is reached
    @Test
    public void aWaterLeftIsMovedOnFrom() {
        FishSwim.Tally tally = new FishSwim.Tally();
        tally.saw(1000);
        assertFalse(tally.moveOn(1001));
        tally.left();
        assertTrue(tally.moveOn(1001));
        tally.arrived(1100);
        assertFalse(tally.moveOn(1101));
    }

    // the way out of the water ends past the range that counts ashore, so the buddy goes on to other water from there
    @Test
    public void ashoreADrownedCountsFromNearer() {
        assertEquals(FishSwim.DROWNED, FishSwim.drownedRange(true), 0);
        assertTrue(FishSwim.drownedRange(false) > 10);
        assertTrue(FishSwim.drownedRange(false) < 22);
    }

    // (fish_leave_far) drietand2.B run 4: gone from the drowned means DROWNED off, on land too
    @Test
    public void leavingEndsFartherThanItBegins() {
        assertEquals(FishSwim.LEFT, FishSwim.drownedRange(false, true), 0);
        assertEquals(FishSwim.LEFT, FishSwim.drownedRange(true, true), 0);
        assertTrue(FishSwim.LEFT > FishSwim.drownedRange(true, false) + 4);
        assertEquals(FishSwim.DROWNED_ASHORE, FishSwim.drownedRange(false, false), 0);
    }

    // (fish_leave_land) the way to the land goes past no trident drowned: not through it, not close by, and from one already near
    // only away from it
    @Test
    public void theWayToTheLandKeepsOffTheTridents() {
        List<double[]> north = List.of(new double[]{0, -14});
        assertFalse(FishSwim.wayClear(0, 0, 0, -37, north));
        assertFalse(FishSwim.wayClear(0, 0, 10, -36, north));
        assertTrue(FishSwim.wayClear(0, 0, 37, 0, north));
        assertTrue(FishSwim.wayClear(0, 0, 0, 37, north));
        assertTrue(FishSwim.wayClear(0, 0, 0, -5, north));
        List<double[]> near = List.of(new double[]{0, -4});
        assertTrue(FishSwim.wayClear(0, 0, 0, 20, near));
        assertFalse(FishSwim.wayClear(0, 0, 14, -14, near));
        assertFalse(FishSwim.wayClear(0, 0, 0, 37, List.of(new double[]{0, -14}, new double[]{3, 20})));
        assertTrue(FishSwim.wayClear(0, 0, 37, 0, List.of()));
    }

    // lichtgrijs3 run 1: "arrived" at y -17 under a river
    @Test
    public void aCaveUnderTheWaterIsNotTheWater() {
        org.junit.Assert.assertTrue(FishSwim.under(true, -17, 62));
        org.junit.Assert.assertTrue(FishSwim.under(true, 53, 62));
        org.junit.Assert.assertFalse(FishSwim.under(true, 54, 62));
        org.junit.Assert.assertFalse("a bank above it", FishSwim.under(true, 80, 62));
        org.junit.Assert.assertFalse("switched off", FishSwim.under(false, -17, 62));
        org.junit.Assert.assertEquals(1160, FishSwim.climbTicks(true, 33, 62));
        org.junit.Assert.assertEquals(0, FishSwim.climbTicks(true, 60, 62));
        org.junit.Assert.assertEquals(0, FishSwim.climbTicks(false, 33, 62));
    }
}
