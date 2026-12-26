package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.FleeWay.Cell;
import adris.altoclef.util.helpers.FleeWay.Cells;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// (Tuning zp_pack_run) whether there is a walk away from a pack that the buddy wins. the run drops the shield and turns its back, so it
// has to be worth that: on a point of basalt over lava, every blow on the shield, the buddy left the fight at 20 hp, was hit before the first step and
// thrown into the lava (boosgroep-proef2 run 1, 26 Dec 2026).
//   - firm ground: no lava and no drop deeper than a step within EDGE of the feet, where the first knock lands
//   - from there, over walkable ground (FleeWay.next: a step up of one, down three) with no lava beside it, a cell FAR blocks off
//   - the buddy is at every cell of that walk before any of the pack: SPEED is theirs over a sprint's (3.45 to 5.6)
// a flood over the columns, not five straight lines: in the nether a straight line meets a wall within twelve blocks nearly always. pure
public final class PackWayOut {

    public static final int FAR = PiglinPack.WAY;
    static final int EDGE = 2;
    static final double SPEED = 3.45 / 5.6;
    // what they walk in the second it takes to turn, find the path and get up to speed. without it four at 1.3 blocks left the way open at
    // 7 hp: the buddy had held out against twelve for eight seconds, turned its back and was at 0.8 hp two seconds later (boosgroep-proef5
    // run 4, 26 Dec 2026)
    static final double TURN = 3.45;
    // the walk may be this long, and the flood looks at no more cells than this
    static final int LONGEST = 24;
    static final int CELLS = 1200;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public enum Answer {
        OPEN, EDGE, SHUT;

        public String word() {
            return this == OPEN ? "open" : this == EDGE ? "edge" : "none";
        }
    }

    private record At(int x, int y, int z, int steps) {
    }

    private PackWayOut() {
    }

    // from the feet's block (fx, fy, fz); pack: where each of them stands, {x, z}
    public static Answer find(Cells cells, int fx, int fy, int fz, List<double[]> pack) {
        if (!firm(cells, fx, fy, fz)) return Answer.EDGE;
        ArrayDeque<At> open = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        open.add(new At(fx, fy, fz, 0));
        seen.add(key(fx, fz));
        int looked = 0;
        while (!open.isEmpty() && looked++ < CELLS) {
            At at = open.poll();
            if (Math.hypot(at.x() - fx, at.z() - fz) >= FAR) return Answer.OPEN;
            if (at.steps() >= LONGEST) continue;
            for (int[] side : SIDES) {
                int x = at.x() + side[0], z = at.z() + side[1];
                if (seen.contains(key(x, z))) continue;
                Object next = FleeWay.next(cells, x, at.y(), z);
                if (!(next instanceof Integer y)) continue;
                if (lavaBeside(cells, x, y, z) || !first(x, z, at.steps() + 1, pack)) continue;
                seen.add(key(x, z));
                open.add(new At(x, y, z, at.steps() + 1));
            }
        }
        return Answer.SHUT;
    }

    private static boolean firm(Cells cells, int fx, int fy, int fz) {
        for (int dx = -EDGE; dx <= EDGE; dx++) {
            for (int dz = -EDGE; dz <= EDGE; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    if (cells.at(fx + dx, fy + dy, fz + dz) == Cell.LAVA) return false;
                }
                // (a column that is ground at the feet's height or a step down, or a wall)
                if (cells.at(fx + dx, fy, fz + dz) != Cell.SOLID && cells.at(fx + dx, fy - 1, fz + dz) == Cell.OPEN
                        && cells.at(fx + dx, fy - 2, fz + dz) == Cell.OPEN) return false;
            }
        }
        return true;
    }

    private static boolean lavaBeside(Cells cells, int x, int y, int z) {
        for (int[] side : SIDES) {
            if (cells.at(x + side[0], y, z + side[1]) == Cell.LAVA || cells.at(x + side[0], y - 1, z + side[1]) == Cell.LAVA) return true;
        }
        return false;
    }

    // the buddy is there first, steps blocks on
    private static boolean first(int x, int z, int steps, List<double[]> pack) {
        for (double[] p : pack) {
            if (Math.hypot(x + 0.5 - p[0], z + 0.5 - p[1]) < steps * SPEED + 0.8 + TURN) return false;
        }
        return true;
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
