package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

// (Tuning rim_retreat_firm, a fix of 29 Nov 2026, on) the walk back from a rim (RimRetreat) never leaves the buddy standing on
// the rim when its goal has no path. a blaze-rod run (fork a2bf038c) stood still on a single cobblestone block three above the
// deltas' lava sea: the sea-stuck watch urged the walk back six times, its goal had no path each time, and a magma cube's hit
// put the buddy into the lava (CubeReach). the rule: never stand where a hit can throw the buddy into lava, at any depth. with
// it on, a walk back whose searches come back empty steps to the nearest firm cell within NEAR (a floor, room to stand, no
// knock from it ends in lava or a fall that hurts, SafeStand); with none, or no path to it either, blocks go in on the drop
// side until no knock from the stand ends badly (RimGuardTask). pure: the caller hands in the cells and the counts
public final class RimFirm {
    // the walk has no path: this many empty searches since a path last walked, or this long with none walking, and the feet
    // still within NOPATH_MOVED of where it stopped
    public static final int NOPATH_FAILS = 2;
    public static final long NOPATH_TICKS = 160;
    public static final double NOPATH_MOVED = 1.5;
    // "within a few blocks": the firm cell this far off on either flat axis, a step up or two down
    public static final int NEAR = 4;
    public static final int NEAR_UP = 1;
    public static final int NEAR_DOWN = 2;

    private RimFirm() {
    }

    public static boolean on() {
        return Tuning.get("rim_retreat_firm", 0) > 0;
    }

    public static boolean noPath(int failsSince, long stillTicks, double moved) {
        if (moved >= NOPATH_MOVED) return false;
        return failsSince >= NOPATH_FAILS || stillTicks >= NOPATH_TICKS;
    }

    // a cell the body stands in with a floor under it: the feet and head cells open, the one under them solid
    public static boolean standable(Cells cells, int x, int y, int z) {
        return cells.at(x, y - 1, z) == Cell.SOLID && cells.at(x, y, z) == Cell.OPEN && cells.at(x, y + 1, z) == Cell.OPEN;
    }

    // the nearest firm cell to the feet (x, y, z) within NEAR, the feet's own cell left out: standable, and no ordinary hit
    // from any side throws the body from it into lava or a fall that hurts (SafeStand.unsafe). {x, y, z} or null. skip: cells
    // tried already
    public static int[] nearest(Cells cells, int x, int y, int z, Predicate<int[]> skip) {
        List<int[]> found = new ArrayList<>();
        for (int dy = -NEAR_DOWN; dy <= NEAR_UP; dy++) {
            for (int dx = -NEAR; dx <= NEAR; dx++) {
                for (int dz = -NEAR; dz <= NEAR; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int[] c = {x + dx, y + dy, z + dz};
                    if (!standable(cells, c[0], c[1], c[2]) || (skip != null && skip.test(c))) continue;
                    found.add(c);
                }
            }
        }
        found.sort(Comparator.comparingDouble(c -> sq(c[0] - x) + sq(c[2] - z) + sq(c[1] - y)));
        for (int[] c : found) {
            if (!SafeStand.unsafe(cells, c[0], c[1], c[2])) return c;
        }
        return null;
    }

    private static double sq(double v) {
        return v * v;
    }

    // where blocks may go to stop the knock that ends worst from the feet (x, y, z), in order: the cell beside the feet on the
    // drop side (SafeStand.blockSide), then the cell under it (a floor to put that one on); with that cell diagonal, the two
    // beside the feet that share its corner after it, each the same way (a block in either stops the body's 0.6 wide box on
    // the diagonal). cells taken by a solid block are left out. empty when no knock from the feet ends badly
    public static List<int[]> guardCells(Cells cells, int x, int y, int z) {
        List<int[]> out = new ArrayList<>();
        int[] side = SafeStand.blockSide(cells, x, y, z);
        if (side == null) return out;
        List<int[]> sides = new ArrayList<>();
        sides.add(side);
        if (side[0] != x && side[2] != z) {
            sides.add(new int[]{side[0], y, z});
            sides.add(new int[]{x, y, side[2]});
        }
        for (int[] s : sides) {
            if (cells.at(s[0], y, s[2]) == Cell.SOLID) continue;
            out.add(new int[]{s[0], y, s[2]});
            if (cells.at(s[0], y - 1, s[2]) != Cell.SOLID) out.add(new int[]{s[0], y - 1, s[2]});
        }
        return out;
    }
}
