package adris.altoclef.util.helpers;

// (Tuning ice_hole_out, a fault fix of 28 Dec 2026, on) the way out of a hole in sea ice. a creeper's blast opens the ice and the water
// stays one block under the rim: no path climbs two from the water, the path finder never breaks ice, and nothing gave up on
// the spot (realfort-vijfjanbmobs r2: every search failed on 24 cells, minutes on end). one block of the rim broken over
// water turns into water, so the water stands level with the rim and the next ice is an ordinary climb out. pure: the caller
// hands in the cells
public final class IceHole {
    public static final String SWITCH = "ice_hole_out";
    // how far across the block to break may lie from the feet
    static final int REACH = 2;

    public enum Cell {
        ICE, WATER, OPEN, SOLID
    }

    public interface Cells {
        Cell at(int x, int y, int z);
    }

    // the ice to break, and the block beside it to climb onto, both at height y
    public record Way(int iceX, int iceZ, int exitX, int exitZ, int y) {
    }

    private IceHole() {}

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // the nearest way out for feet in the water at (x, y, z), null for none
    public static Way find(Cells cells, int x, int y, int z) {
        // the feet bob between the top water cell and the open one over it
        int top = cells.at(x, y, z) == Cell.WATER ? y : y - 1;
        if (cells.at(x, top, z) != Cell.WATER) return null;
        while (cells.at(x, top + 1, z) == Cell.WATER) {
            if (++top > y + 2) return null;
        }
        int rim = top + 1;
        if (cells.at(x, rim, z) != Cell.OPEN) return null;
        Way best = null;
        int bestAway = Integer.MAX_VALUE;
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int away = dx * dx + dz * dz;
                if (away >= bestAway || !breaksToWater(cells, x + dx, rim, z + dz)) continue;
                int[] exit = exit(cells, x + dx, rim, z + dz);
                if (exit == null) continue;
                bestAway = away;
                best = new Way(x + dx, z + dz, exit[0], exit[1], rim);
            }
        }
        return best;
    }

    // ice over water, open above, and on the hole's edge: an open cell over water beside it, where the buddy swims in from
    private static boolean breaksToWater(Cells cells, int x, int y, int z) {
        if (cells.at(x, y, z) != Cell.ICE || cells.at(x, y - 1, z) != Cell.WATER || cells.at(x, y + 1, z) != Cell.OPEN) return false;
        for (int[] s : sides()) {
            if (cells.at(x + s[0], y, z + s[1]) == Cell.OPEN && cells.at(x + s[0], y - 1, z + s[1]) == Cell.WATER) return true;
        }
        return false;
    }

    private static int[][] sides() {
        return new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    }

    private static int[] exit(Cells cells, int x, int y, int z) {
        for (int[] s : sides()) {
            int ex = x + s[0], ez = z + s[1];
            Cell floor = cells.at(ex, y, ez);
            if ((floor == Cell.ICE || floor == Cell.SOLID) && cells.at(ex, y + 1, ez) == Cell.OPEN && cells.at(ex, y + 2, ez) == Cell.OPEN) {
                return new int[]{ex, ez};
            }
        }
        return null;
    }
}
