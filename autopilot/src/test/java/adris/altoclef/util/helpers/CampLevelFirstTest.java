package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CampLevelFirst.Goal;
import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

// the walk to a blaze camp far below a rim goes down to the spawner's level first (camp_level_first)
public class CampLevelFirstTest {

    // the lava sea up to y 31; west of x = 1 the rim's rock from y `rockFrom` up to 86 (its top, the feet at 87), open air
    // over the sea east of it; the fortress floor's bricks where given (solid), open above them
    private static class World implements Cells {
        final int rockFrom;
        final Set<Long> bricks = new HashSet<>();
        final Set<Long> lava = new HashSet<>();

        World(int rockFrom) {
            this.rockFrom = rockFrom;
        }

        static long key(int x, int y, int z) {
            return ((long) x & 0xFFFFF) << 40 | ((long) y & 0xFFF) << 28 | ((long) z & 0xFFFFFFF);
        }

        World deck(int x0, int x1, int z0, int z1, int floorY) {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) bricks.add(key(x, floorY, z));
            return this;
        }

        World lavaWall(int x, int y0, int y1) {
            for (int y = y0; y <= y1; y++) for (int z = -40; z <= 40; z++) lava.add(key(x, y, z));
            return this;
        }

        boolean brick(int x, int y, int z) {
            return bricks.contains(key(x, y, z));
        }

        @Override
        public Cell at(int x, int y, int z) {
            if (y <= 31 || lava.contains(key(x, y, z))) return Cell.LAVA;
            if (brick(x, y, z)) return Cell.SOLID;
            if (x <= 0 && y >= rockFrom && y <= 86) return Cell.SOLID;
            return Cell.OPEN;
        }
    }

    // the feet on the rim, 25 above the spawner and 26 across from it
    private static final int AX = -2, AY = 87, AZ = 0;
    private static final int SX = 24, SY = 62, SZ = 0;

    private static Goal pick(World w) {
        return CampLevelFirst.pick(w, w::brick, SX, SY, SZ, AX, AY, AZ);
    }

    // off since 1 Dec 2026 (fork 24ebc0ec): the smoke niveau brought 6 of 12 home with 4 dead
    @Test
    public void offByDefault() {
        assertEquals(0.0, Tuning.DEFAULTS.get("camp_level_first"), 0);
    }

    @Test
    public void firesOnTheCampWalkWithTheCampTenOrMoreBelow() {
        assertTrue(CampLevelFirst.trigger(true, true, false, 81, 63));
        assertTrue(CampLevelFirst.trigger(true, true, false, 73, 63));
        assertFalse(CampLevelFirst.trigger(true, true, false, 72, 63));
    }

    @Test
    public void notWhenOffNotOffTheCampWalkNotTwiceForASpawner() {
        assertFalse(CampLevelFirst.trigger(false, true, false, 81, 63));
        assertFalse(CampLevelFirst.trigger(true, false, false, 81, 63));
        assertFalse(CampLevelFirst.trigger(true, true, true, 81, 63));
        // the camp above the feet
        assertFalse(CampLevelFirst.trigger(true, true, false, 63, 81));
    }

    @Test
    public void noFortressFloorKnownDigsDownToFirmGroundUnderTheRim() {
        // the cell nearest the spawner with rock beside it on the sea's side: one in from the face (the face's own cells
        // would let a knock out over the sea), at the spawner's level
        assertEquals(new Goal(-1, 62, 0, false), pick(new World(32)));
    }

    @Test
    public void aFortressFloorOnTheBuddysSideIsTaken() {
        // a deck from 6 blocks off the feet to the spawner
        World w = new World(32).deck(4, 24, -2, 2, 61);
        assertEquals(new Goal(4, 62, 0, true), pick(w));
    }

    @Test
    public void aFortressFloorAcrossTheSeaWaitsForTheLevel() {
        // the deck's nearest cell 18 across from the feet: down in the rock first, the camp walk crosses at the level
        World w = new World(32).deck(16, 24, -2, 2, 61);
        assertEquals(new Goal(-1, 62, 0, false), pick(w));
    }

    @Test
    public void aFortressFloorAcrossIsTakenWhenNoFirmGroundIsAtTheLevel() {
        // the rim an overhang from y 80 up: nothing to stand on at the spawner's level on this side
        World w = new World(80).deck(16, 24, -2, 2, 61);
        assertEquals(new Goal(16, 62, 0, true), pick(w));
    }

    @Test
    public void noneWithoutFloorOrFirmGround() {
        assertNull(pick(new World(80)));
    }

    @Test
    public void bricksOffTheLevelOrFarFromTheSpawnerDoNotCount() {
        // the floor's cells 4 below the spawner's level, and a deck 25 or more from it: the rim
        assertEquals(new Goal(-1, 62, 0, false), pick(new World(32).deck(4, 24, -2, 2, 57)));
        assertEquals(new Goal(-1, 62, 0, false), pick(new World(32).deck(49, 60, -2, 2, 61)));
    }

    @Test
    public void noCellBesideLava() {
        // a fall of lava in the rock one in from the face: neither the face nor the two beside the lava, three in
        World w = new World(32).lavaWall(-1, 55, 70);
        assertEquals(new Goal(-3, 62, 0, false), pick(w));
    }

    @Test
    public void aCellWithADeepDropUnderItsFloorIsNoFirmGround() {
        // the rim's rock from y 62 up over a hollow down to the sea: the cell at 63 stands on a floor one thick over that
        // drop, the one at 64 on rock under rock
        World w = new World(32) {
            @Override
            public Cell at(int x, int y, int z) {
                if (x <= 0 && y >= 32 && y <= 61) return Cell.OPEN;
                return super.at(x, y, z);
            }
        };
        assertEquals(new Goal(-1, 64, 0, false), pick(w));
    }

    @Test
    public void reachedWithinABlockEachWay() {
        Goal g = new Goal(10, 62, 5, false);
        assertTrue(CampLevelFirst.reached(10, 62, 5, g));
        assertTrue(CampLevelFirst.reached(11, 63, 4, g));
        assertFalse(CampLevelFirst.reached(12, 62, 5, g));
        assertFalse(CampLevelFirst.reached(10, 64, 5, g));
    }

    private static final long CAP = Math.round(CampStallRules.STALL_S * 20);

    @Test
    public void capsAfterNinetySecondsWithNoStepNearer() {
        CampLevelFirst.Clock c = new CampLevelFirst.Clock();
        c.start();
        for (long t = 0; t < CAP; t++) assertFalse(c.tick(true, t, 40));
        assertTrue(c.tick(true, CAP, 40));
    }

    @Test
    public void aStepNearerStartsTheClockAgain() {
        CampLevelFirst.Clock c = new CampLevelFirst.Clock();
        c.start();
        double d = 40;
        for (long t = 0; t < 3 * CAP; t++) {
            // a block nearer every 80 s: a slow dig down, never capped
            if (t > 0 && t % 1600 == 0) d -= 1;
            assertFalse(c.tick(true, t, d));
        }
    }

    @Test
    public void lessThanABlockNearerIsNoStep() {
        CampLevelFirst.Clock c = new CampLevelFirst.Clock();
        c.start();
        boolean capped = false;
        double d = 40;
        for (long t = 0; t <= CAP && !capped; t++) {
            d -= 0.0004;
            capped = c.tick(true, t, d);
        }
        assertTrue(capped);
    }

    @Test
    public void gapsBetweenTicksCountWithCampStallGaps() {
        CampLevelFirst.Clock c = new CampLevelFirst.Clock();
        c.start();
        assertFalse(c.tick(true, 0, 40));
        // a fight held the wheel for a minute, then half a minute more
        assertFalse(c.tick(true, CampStallRules.GAP_MAX, 40));
        assertTrue(c.tick(true, CampStallRules.GAP_MAX + 600, 40));
        CampLevelFirst.Clock off = new CampLevelFirst.Clock();
        off.start();
        assertFalse(off.tick(false, 0, 40));
        assertFalse(off.tick(false, CampStallRules.GAP_MAX, 40));
        assertFalse(off.tick(false, CampStallRules.GAP_MAX + 600, 40));
    }

    @Test
    public void startForgetsTheBest() {
        CampLevelFirst.Clock c = new CampLevelFirst.Clock();
        c.start();
        c.tick(true, 0, 5);
        c.start();
        assertFalse(c.tick(true, 10, 40));
        assertEquals(40, c.best(), 0);
        assertEquals(0, c.stallTicks());
    }
}
