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
    }

    /** The feet are SurfaceWant.DEEP or more under the top and that top is a fluid. */
    public static boolean waterOver(int x, int feetY, int z, Columns columns) {
        int top = columns.top(x, z);
        return top != Integer.MIN_VALUE && SurfaceWant.deep(feetY, top) && columns.fluid(x, top - 1, z);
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
                if (top == Integer.MIN_VALUE || top < seaLevel || !dry(cx, top, cz, columns)) continue;
                best = new int[]{cx, top, cz};
                bestD = d;
            }
        }
        return best;
    }

    private static boolean dry(int x, int top, int z, Columns columns) {
        for (int y = top - 1; y >= top - GROUND; y--) {
            if (columns.fluid(x, y, z)) return false;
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
