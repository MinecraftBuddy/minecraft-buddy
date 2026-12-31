package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

// (home_climb_shore) the land to come up through when the sea is over the cave
public class HomeShoreTest {
    // a sea with its top at 63 over a floor of 50, an island (top 66) from x 40 on, a pier (top 64 over water) at x -20 to -10
    private static final HomeShore.Columns SEA = new HomeShore.Columns() {
        public int top(int x, int z) {
            if (x > 90) return Integer.MIN_VALUE;
            return x >= 40 ? 66 : x >= -20 && x <= -10 ? 64 : 63;
        }

        public boolean fluid(int x, int y, int z) {
            return x < 40 && y > 50 && y <= 62;
        }
    };

    @Test
    public void theSeaOverTheCave() {
        assertTrue(HomeShore.waterOver(0, 47, 0, 63, SEA));
        assertFalse(HomeShore.waterOver(50, 47, 0, 63, SEA));
        // swimming at the top, not under it
        assertFalse(HomeShore.waterOver(0, 62, 0, 63, SEA));
        assertFalse(HomeShore.waterOver(95, 47, 0, 63, SEA));
    }

    @Test
    public void underTheBasesFloorOverTheSea() {
        // a floor at 67 over the whole place, air under it; from x 2 on the sea, before it a dry pocket open to the floor
        HomeShore.Columns pad = new HomeShore.Columns() {
            public int top(int x, int z) {
                return 68;
            }

            public boolean fluid(int x, int y, int z) {
                return x >= 2 && y > 50 && y <= 62;
            }
        };
        assertTrue(HomeShore.waterOver(6, 53, 0, 63, pad));
        assertTrue(HomeShore.waterOver(0, 53, 0, 63, pad));
        // no water near, and the feet over the sea's level under the floor
        assertFalse(HomeShore.waterOver(-6, 53, 0, 63, pad));
        assertFalse(HomeShore.waterOver(6, 64, 0, 63, pad));
    }

    @Test
    public void underAFrozenSea() {
        // the base's floor at 65 over ice to iceDown and water to 52, rock under it, the feet in a cave cell at 47
        java.util.function.IntFunction<HomeShore.Columns> frozen = iceDown -> new HomeShore.Columns() {
            public int top(int x, int z) {
                return 66;
            }

            public boolean fluid(int x, int y, int z) {
                return y >= 52 && y < iceDown;
            }

            public boolean ice(int x, int y, int z) {
                return y >= iceDown && y <= 62;
            }
        };
        assertTrue(HomeShore.waterOver(0, 47, 0, 63, frozen.apply(62)));
        assertTrue(HomeShore.waterOver(0, 47, 0, 63, frozen.apply(56)));
        // an iceberg down to the rock has no water in it
        assertFalse(HomeShore.waterOver(0, 47, 0, 63, frozen.apply(52)));
        // the water under the feet, not over them
        assertFalse(HomeShore.waterOver(0, 58, 0, 63, frozen.apply(56)));
    }

    @Test
    public void theIslandAndNotThePier() {
        assertArrayEquals(new int[]{40, 66, 0}, HomeShore.nearest(0, 0, 0, -17, 16, 63, List.of(), SEA));
    }

    @Test
    public void notByAPlaceTriedNorTheBase() {
        int[] next = HomeShore.nearest(0, 0, 0, -17, 16, 63, List.of(new int[]{40, 66, 0}), SEA);
        assertTrue(next[0] >= 40 && Math.hypot(next[0] - 40, next[2]) >= HomeShore.APART);
        // the base on the island: past its box
        assertArrayEquals(new int[]{58, 66, 0}, HomeShore.nearest(30, 0, 40, 0, 16, 63, List.of(), new HomeShore.Columns() {
            public int top(int x, int z) {
                return z == 0 ? SEA.top(x, z) : 63;
            }

            public boolean fluid(int x, int y, int z) {
                return z != 0 && y == 62 || SEA.fluid(x, y, z);
            }
        }));
    }

    @Test
    public void noLandLoaded() {
        assertNull(HomeShore.nearest(-120, 0, -120, 0, 16, 63, List.of(), SEA));
    }

    // (home_shore_solid) a base's pad in the air over the sea (top 73, from x 20 on) is no land, nor a floe 8 thick and more over deep
    // water (x 30 on); the iceberg that stands on the sea's floor (x 44 on) is
    @Test
    public void notThePadInTheAirNorTheFloe() {
        HomeShore.Columns c = new HomeShore.Columns() {
            public int top(int x, int z) {
                return x >= 44 ? 69 : x >= 30 ? 69 : x >= 20 ? 73 : 63;
            }

            public boolean fluid(int x, int y, int z) {
                return x >= 44 ? false : x >= 30 ? y > 45 && y < 56 : y > 45 && y <= 62;
            }

            public boolean air(int x, int y, int z) {
                return x >= 20 && x < 30 && y >= 63 && y < 72;
            }
        };
        assertArrayEquals(new int[]{44, 69, 0}, HomeShore.nearest(0, 0, -60, 0, 16, 63, List.of(), c));
    }

    // (home_shore_ground) the base's floor on an iceberg (from x 20 on) is dry and solid all the way down, and still no land: nothing of
    // it may be broken from below. the hill behind it (x 44 on) is
    @Test
    public void notTheBasesFloorOnAnIceberg() {
        BaseGuard.Box box = new BaseGuard.Box(0, 72, 0, 16);
        HomeShore.Columns c = new HomeShore.Columns() {
            public int top(int x, int z) {
                return x >= 20 ? 66 : 63;
            }

            public boolean fluid(int x, int y, int z) {
                return x < 20 && y > 45 && y <= 62;
            }

            public boolean shut(int x, int y, int z) {
                return BaseGuard.shutsWayUp(box, x >= 44 ? "grass_block" : "stone_bricks", x, y, z);
            }
        };
        assertArrayEquals(new int[]{44, 66, 0}, HomeShore.nearest(0, 0, 0, 0, 16, 63, List.of(), c));
        assertTrue("an iceberg's outer ice", BaseGuard.shutsWayUp(box, "packed_ice", 30, 65, 0));
        assertFalse("past the grounds nothing is guarded", BaseGuard.shutsWayUp(box, "packed_ice", 70, 65, 0));
    }

    // (home_trail_first) the base's surroundings: the open sea, a frozen one, an island's shore, too little in view
    @Test
    public void aBaseInTheSea() {
        assertTrue(HomeShore.inSea(-60, 0, 24, 63, SEA));
        assertFalse(HomeShore.inSea(40, 0, 24, 63, SEA));
        assertNull(HomeShore.inSea(120, 0, 24, 63, SEA));
        HomeShore.Columns frozen = new HomeShore.Columns() {
            public int top(int x, int z) {
                return 63;
            }

            public boolean fluid(int x, int y, int z) {
                return y > 45 && y < 61;
            }

            public boolean ice(int x, int y, int z) {
                return y == 61 || y == 62;
            }
        };
        assertTrue(HomeShore.inSea(0, 0, 24, 63, frozen));
    }

    @Test
    public void theWayBackUpFirst() {
        int[] bed = {0, 65, 0};
        List<int[]> way = List.of(new int[]{96, 0, 0}, new int[]{96, 30, 0}, new int[]{96, 64, 0});
        assertTrue(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, way));
        // near the base, not deep, no trail, an open end under the sea or far off, too long a way
        assertFalse(HomeShore.trailFirst(new int[]{40, 0, 0}, bed, 63, 63, way));
        assertFalse(HomeShore.trailFirst(new int[]{96, 50, 0}, bed, 63, 63, way));
        assertFalse(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, null));
        assertFalse(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, way.subList(0, 2)));
        assertFalse(HomeShore.trailFirst(new int[]{0, 0, 60}, bed, 63, 63, way));
        // far off, but on the way to the bed
        assertTrue(HomeShore.trailFirst(new int[]{150, 0, 0}, bed, 63, 63, way));
        assertFalse(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, java.util.Collections.nCopies(181, new int[]{96, 64, 0})));
        assertTrue(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, java.util.Collections.nCopies(180, new int[]{96, 64, 0})));
        assertEquals("181 cells", HomeShore.firstRefused(new int[]{96, 0, 0}, bed, 63, 63, java.util.Collections.nCopies(181, new int[]{96, 64, 0})));
        // a dip in the land just under the sea's level, a ravine's floor
        assertTrue(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, List.of(new int[]{96, 0, 0}, new int[]{96, 58, 0})));
        assertFalse(HomeShore.trailFirst(new int[]{96, 0, 0}, bed, 63, 63, List.of(new int[]{96, 0, 0}, new int[]{96, 44, 0})));
        assertEquals("not deep", HomeShore.firstRefused(new int[]{96, 50, 0}, bed, 63, 63, null));
    }

    // honing7-kaars run 1: the climb ended under the trial chamber at 36018 -6 and 36016 -8, twelve times, the ground at y 116
    @Test
    public void aSecondDryStallAtOnePlaceAsksForTheWayDown() {
        int[] a = {36018, -6, -7980}, b = {36016, -8, -7980};
        assertEquals(1, HomeShore.dryTimes(null, a, 0));
        assertEquals(2, HomeShore.dryTimes(a, b, 1));
        // another place begins anew
        assertEquals(1, HomeShore.dryTimes(a, new int[]{36018, -6, -7960}, 2));
        assertFalse(HomeShore.dryAgain(1, -6, 116));
        assertTrue(HomeShore.dryAgain(2, -8, 116));
        // terugweg-mobs run 6: 3 under the ground at 101219 60 -9824, eight times; from the third stall on
        assertFalse(HomeShore.dryAgain(2, 60, 63));
        assertTrue(HomeShore.dryAgain(3, 60, 63));
        // on the ground, never
        assertFalse(HomeShore.dryAgain(9, 63, 63));
    }

    // trekzo5 run 2: refused for a warden, the way back up was never asked for again
    @Test
    public void aWardenDoesNotSpendTheWayBackUp() {
        assertTrue(HomeShore.askAgain(0));
        // but one met on it does
        assertFalse(HomeShore.askAgain(1));
    }

    @Test
    public void afloatBesideABaseHighOverTheSea() {
        assertTrue(HomeShore.afloat(true, 61, 73, 63));
        assertTrue(HomeShore.afloat(true, 62, 73, 63));
        // on dry ground, deep under the sea, or a bed one jump up: the other rules' cases
        assertFalse(HomeShore.afloat(false, 62, 73, 63));
        assertFalse(HomeShore.afloat(true, 47, 73, 63));
        assertFalse(HomeShore.afloat(true, 62, 64, 63));
    }

    @Test
    public void afloatToTheShoalNearestTheBed() {
        // a floor (top 68) over a deep sea round the bed at 0 0, a shoal of 60 north of it, one of 58 nearer, too deep to build up from
        HomeShore.Columns c = new HomeShore.Columns() {
            public int top(int x, int z) {
                return Math.abs(x) <= 12 && Math.abs(z) <= 12 ? 68 : 63;
            }

            public boolean fluid(int x, int y, int z) {
                int floor = x == 9 && z >= -20 && z <= -11 ? 60 : x == 14 ? 58 : 47;
                return y > floor && y <= 62;
            }
        };
        assertArrayEquals(new int[]{9, 62, -13}, HomeShore.shoal(0, 0, 63, List.of(), c));
        assertNull(HomeShore.shoal(0, 0, 63, List.of(new int[]{9, 62, -13}), c));
        assertNull(HomeShore.shoal(0, 80, 63, List.of(), c));
    }
}
