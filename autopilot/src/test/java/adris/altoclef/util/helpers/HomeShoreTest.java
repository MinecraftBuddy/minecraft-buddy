package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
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
}
