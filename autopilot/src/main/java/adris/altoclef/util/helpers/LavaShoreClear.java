package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// (Tuning lava_exit_clear, a fix of 29 Nov 2026, on) the way out of the lava under fire resistance. knocked into the deltas'
// lava sea with the potion on, the escape took the nearest shore each time: a pocket of basalt six blocks across with lava
// all round and magma cubes on it. a cube's hit (a push of 0.4 sideways and up) put the buddy back into the lava from every
// cell of it, the run from the cubes went back through the lava, and the size-1 cubes, fire-proof and as fast in the lava,
// hit the swimming buddy 22 times for 0.9 while the escape held the wheel: dead with 6632 ticks of the potion left and two
// more in the bag (realfort-t1-kamp-proef run 3; realfort-t1b run 48 at the same spot). under the potion lava costs time,
// not health, so the way out may be longer: a shore cell within CUBE_NEAR of a magma cube, or in a dead-end pocket (no dry
// way on from it to POCKET_REACH blocks off), is no exit. pure: the caller hands in the terrain and the cubes' positions
public final class LavaShoreClear {
    // a magma cube's hit pushes 0.4 sideways: from this close it lands on the cell, and the cell is where the hit lands us
    public static final double CUBE_NEAR = 3;
    // a dry way on of this many blocks (on either axis) from the cell: not a pocket
    public static final int POCKET_REACH = 6;
    // a region this big is no pocket either; the search stops here
    static final int POCKET_NODES = 600;

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[] RISES = {0, 1, -1};

    private LavaShoreClear() {
    }

    public static boolean on() {
        return Tuning.get("lava_exit_clear", 0) > 0;
    }

    // the rule holds: switched on, fire resistance on, and not about to end (FireRes.endingSoon: then any shore will do)
    public static boolean applies(boolean on, boolean fireRes, boolean endingSoon) {
        return on && fireRes && !endingSoon;
    }

    // a cell no exit: within CUBE_NEAR of a cube, or a dead-end pocket
    public static boolean bad(int x, int y, int z, ItemPickupRules.Terrain t, List<double[]> cubes) {
        return nearCube(x, y, z, cubes) || deadEnd(x, y, z, t);
    }

    // a cube's position ({x, y, z}) within CUBE_NEAR of the middle of the cell's floor
    public static boolean nearCube(int x, int y, int z, List<double[]> cubes) {
        if (cubes == null) return false;
        for (double[] c : cubes) {
            double dx = c[0] - (x + 0.5);
            double dy = c[1] - y;
            double dz = c[2] - (z + 0.5);
            if (dx * dx + dy * dy + dz * dz <= CUBE_NEAR * CUBE_NEAR) return true;
        }
        return false;
    }

    // the dry cells a body walks to from the standable cell (x, y, z), a step up or down at a time, never reach POCKET_REACH
    // blocks off on either axis: a pocket with lava or a drop all round. a cell that is not standable is no pocket
    public static boolean deadEnd(int x, int y, int z, ItemPickupRules.Terrain t) {
        if (!standable(x, y, z, t)) return false;
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        queue.add(new int[]{x, y, z});
        seen.add(key(x, y, z));
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            for (int[] d : SIDES) {
                int nx = c[0] + d[0];
                int nz = c[2] + d[1];
                for (int dy : RISES) {
                    int ny = c[1] + dy;
                    if (!step(c[0], c[1], c[2], nx, ny, nz, t) || !seen.add(key(nx, ny, nz))) continue;
                    if (Math.max(Math.abs(nx - x), Math.abs(nz - z)) >= POCKET_REACH) return false;
                    if (seen.size() >= POCKET_NODES) return false;
                    queue.add(new int[]{nx, ny, nz});
                }
            }
        }
        return true;
    }

    // a walk from the cell (x, y, z) to (nx, ny, nz) beside it, one up, level or one down: the cell standable, a jump's room
    // over the head for the step up, and the body's room in the column beside for the step down
    private static boolean step(int x, int y, int z, int nx, int ny, int nz, ItemPickupRules.Terrain t) {
        if (!standable(nx, ny, nz, t)) return false;
        if (ny > y) return t.open(x, y + 2, z);
        if (ny < y) return t.open(nx, y + 1, nz);
        return true;
    }

    private static boolean standable(int x, int y, int z, ItemPickupRules.Terrain t) {
        return t.solid(x, y - 1, z) && t.open(x, y, z) && t.open(x, y + 1, z);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
