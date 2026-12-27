package adris.altoclef.util.helpers;

/**
 * (Tuning home_climb_shore, a fix of 22 Dec 2026, on) The way home up out of the deep when the sea is over the cave: the nearest
 * land to come up through. No path breaks a block under water or under sand, so below a base on a pad in the sea every search up
 * beside it ended two blocks off in the same cell: 48 minutes with the goods in the bag (realfort-dag31mobs-proef r15), and
 * another walk got out only when a wander went to the island by chance (realfort-herkans r45). From the land the walk home goes on
 * as before.
 */
public final class HomeShore {
    public static final String SWITCH = "home_climb_shore";
    // columns are looked at this far across, every STEP blocks
    public static final int RADIUS = 96;
    static final int STEP = 2;
    // land and not a pier, a floe or the base's own pad: no fluid this far down from the top
    static final int GROUND = 8;
    // (Tuning home_shore_solid, a fix of 25 Dec 2026, on) and none this far under the sea's level, nor air between the top and that level:
    // a base's pad 9 over the open sea passed for land, and three legs of four minutes each went there or to a cell beside it
    static final int UNDER_SEA = 12;
    // a leg takes this long at most, and a walk makes so many
    public static final int LEG_TICKS = 4 * 1200;
    public static final int MAX_LEGS = 3;
    // a place tried before is not near the next
    static final int APART = 24;

    private HomeShore() {
    }

    /** What the world says of a column. top: the y over its highest block or fluid, MIN_VALUE when not loaded. */
    public interface Columns {
        int top(int x, int z);

        boolean fluid(int x, int y, int z);

        default boolean air(int x, int y, int z) {
            return false;
        }

        // ice of any kind
        default boolean ice(int x, int y, int z) {
            return false;
        }

        // the block is one no way up from under it may break (home_shore_ground)
        default boolean shut(int x, int y, int z) {
            return false;
        }
    }

    // the columns looked at for water this far round the feet
    static final int BESIDE = 2;

    /**
     * Water lies over the feet or right beside the way up: a column within BESIDE whose top is SurfaceWant.DEEP or more over the
     * feet, with a fluid on top or at the sea's own level. Under a base on a pad in the sea the top is the base's floor, with the
     * water below it, and an air pocket beside the water is no way up either: no path breaks a block next to a fluid
     * (realfort-zeegrot-proef r4, 23 minutes there with this leg never begun).
     */
    public static boolean waterOver(int x, int feetY, int z, int seaLevel, Columns columns) {
        for (int cx = x - BESIDE; cx <= x + BESIDE; cx++) {
            for (int cz = z - BESIDE; cz <= z + BESIDE; cz++) {
                int top = columns.top(cx, cz);
                if (top == Integer.MIN_VALUE || !SurfaceWant.deep(feetY, top)) continue;
                if (columns.fluid(cx, top - 1, cz) || feetY < seaLevel - 1 && columns.fluid(cx, seaLevel - 1, cz)
                        || underIce(cx, feetY, cz, seaLevel, columns)) return true;
            }
        }
        return false;
    }

    /**
     * (Tuning home_shore_ice, a fix of 27 Dec 2026, on) A frozen sea: ice at the sea's own level with water under it, over the feet.
     * Under a base in a frozen ocean all columns round the feet held ice there, so no water was seen and neither the way back up
     * the way down nor a leg to land began: 18 minutes under the floor with the goods in the bag (realfort-mobs39 r77).
     */
    private static boolean underIce(int x, int feetY, int z, int seaLevel, Columns columns) {
        if (Tuning.get("home_shore_ice", 0) <= 0) return false;
        int y = seaLevel - 1;
        while (y > feetY && columns.ice(x, y, z)) y--;
        return y < seaLevel - 1 && y > feetY && columns.fluid(x, y, z);
    }

    /**
     * The nearest land {x, y over it, z} to come up through, null when none is loaded: at the sea's level or higher, dry for GROUND
     * down, outside the guard's box (r round the bed), and not near a place tried before.
     */
    public static int[] nearest(int x, int z, int bedX, int bedZ, int r, int seaLevel, Iterable<int[]> tried, Columns columns) {
        int[] best = null;
        long bestD = (long) RADIUS * RADIUS + 1;
        for (int cx = x - RADIUS; cx <= x + RADIUS; cx += STEP) {
            for (int cz = z - RADIUS; cz <= z + RADIUS; cz += STEP) {
                long d = (long) (cx - x) * (cx - x) + (long) (cz - z) * (cz - z);
                if (d >= bestD || Math.max(Math.abs(cx - bedX), Math.abs(cz - bedZ)) <= r + 1 || near(tried, cx, cz)) continue;
                int top = columns.top(cx, cz);
                if (top == Integer.MIN_VALUE || top < seaLevel || !dry(cx, top, cz, seaLevel, columns)) continue;
                best = new int[]{cx, top, cz};
                bestD = d;
            }
        }
        return best;
    }

    private static boolean dry(int x, int top, int z, int seaLevel, Columns columns) {
        // (Tuning home_shore_ground, a fix of 26 Dec 2026, on) nor the base's own floor lying on an iceberg: three legs of four
        // minutes each went under that floor (realfort-ijszee-proef r3)
        if (Tuning.get("home_shore_ground", 0) > 0 && columns.shut(x, top - 1, z)) return false;
        boolean solid = Tuning.get("home_shore_solid", 0) > 0;
        int down = solid ? Math.min(top - GROUND, seaLevel - UNDER_SEA) : top - GROUND;
        for (int y = top - 1; y >= down; y--) {
            if (columns.fluid(x, y, z) || solid && y >= seaLevel && columns.air(x, y, z)) return false;
        }
        return true;
    }

    private static boolean near(Iterable<int[]> tried, int x, int z) {
        for (int[] t : tried) {
            if (Math.hypot(t[0] - x, t[2] - z) < APART) return true;
        }
        return false;
    }
}
