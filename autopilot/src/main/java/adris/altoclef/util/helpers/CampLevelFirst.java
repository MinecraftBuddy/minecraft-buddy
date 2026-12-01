package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// (Tuning camp_level_first, a fix of 1 Dec 2026, on, rule 55: never stand where a hit can throw the buddy into lava) the walk
// to a blaze camp far below a rim over the lava sea goes down to the spawner's level first. Baritone cannot build its way
// down: a descend with no floor falls, a dig straight down needs a floor under the dug block, so a part path that bridged
// out over the sea above its goal never goes on from its tip. At one fortress of the rig's set the camp walk's part path
// came down from a ridge onto a rim and bridged out one block wide, 19 above the spawner and 8 across from it, open air on
// all four sides; the sea-stuck walk back (SeaStuck) came ten times from that tip and the walk went straight back out,
// camp_stall dropped both spawners minutes later, and 7 runs of a day fell into the lava sea off that bridge. Now the first
// sea-stuck repeat of a camp walk (SeaStuckRepeat), with the camp DROP or more below the feet, gives the walk a sub-goal at
// the spawner's level (pick): the fortress floor where its bricks are known on the buddy's side, else firm ground at that
// level under the rim the buddy stands on, which the path digs down to through the rock, else the fortress floor across. The
// camp walk goes on from there, where a part path at the goal's level can be carried on. A sub-goal walk that comes no
// closer for CampStallRules.STALL_S (Clock) is given up for that spawner and camp_stall acts as before. pure: the caller
// hands in the world as cells, the bricks it knows and the clock
public final class CampLevelFirst {
    // the camp this far or more below the feet: a drop no part path comes down
    public static final int DROP = SeaStuck.DEEP;
    // the fortress floor: brick under a cell within this many blocks (flat) of the spawner and this many of its level
    public static final int DECK_RANGE = 24;
    public static final int DECK_LEVEL = 3;
    // the buddy's side: within this many blocks (flat) of where the sub-goal is picked; firm ground within RIM_LEVEL of the
    // spawner's level
    public static final int NEAR_SIDE = 16;
    public static final int RIM_LEVEL = 2;
    // at most this many cells of firm ground are judged for a knock (SafeStand), nearest the spawner first
    static final int RIM_CHECKS = 512;
    // the camp walk counts as under way when it ticked this recently (the sea-stuck watch's own window)
    public static final long WALK_RECENT = SeaStuck.STUCK_TICKS;

    private CampLevelFirst() {
    }

    public static boolean on() {
        return Tuning.get("camp_level_first", 0) > 0;
    }

    // whether a sea-stuck repeat sends the camp walk down to the spawner's level first: the switch on, the camp walk under way,
    // no sub-goal for this spawner yet (under way or had), the camp DROP or more below the feet
    public static boolean trigger(boolean on, boolean campWalking, boolean had, int feetY, int campY) {
        return on && campWalking && !had && feetY - campY >= DROP;
    }

    // whether a block is fortress brick (the deck's floor), as the client knows it
    @FunctionalInterface
    public interface Bricks {
        boolean at(int x, int y, int z);
    }

    // the sub-goal: the feet's cell, and whether it is on the fortress floor
    public record Goal(int x, int y, int z, boolean deck) {
    }

    // the sub-goal for a camp walk to the spawner at (sx, sy, sz), picked with the feet at (ax, ay, az):
    // 1. the fortress floor (deck) nearest the feet, when it lies within NEAR_SIDE of them: the path goes down to it;
    // 2. else firm ground at the spawner's level within NEAR_SIDE of the feet (rim): the path digs down to it in the rock;
    // 3. else the fortress floor nearest the feet, wherever it lies within DECK_RANGE of the spawner;
    // null when there is none of these
    public static Goal pick(Cells cells, Bricks bricks, int sx, int sy, int sz, int ax, int ay, int az) {
        int[] deck = deck(cells, bricks, sx, sy, sz, ax, az);
        if (deck != null && flat2(deck[0], deck[2], ax, az) <= (long) NEAR_SIDE * NEAR_SIDE) {
            return new Goal(deck[0], deck[1], deck[2], true);
        }
        int[] rim = rim(cells, sx, sy, sz, ax, az);
        if (rim != null) return new Goal(rim[0], rim[1], rim[2], false);
        return deck == null ? null : new Goal(deck[0], deck[1], deck[2], true);
    }

    // the cell on fortress brick nearest (flat) to (ax, az), within DECK_RANGE (flat) of the spawner and DECK_LEVEL of its
    // level, with two open cells for the body; the one nearer the spawner's level on a tie. null when none is known
    static int[] deck(Cells cells, Bricks bricks, int sx, int sy, int sz, int ax, int az) {
        int[] best = null;
        long bestFlat = Long.MAX_VALUE;
        int bestDy = Integer.MAX_VALUE;
        for (int x = sx - DECK_RANGE; x <= sx + DECK_RANGE; x++) {
            for (int z = sz - DECK_RANGE; z <= sz + DECK_RANGE; z++) {
                if (flat2(x, z, sx, sz) > (long) DECK_RANGE * DECK_RANGE) continue;
                long flat = flat2(x, z, ax, az);
                if (flat > bestFlat) continue;
                for (int y = sy - DECK_LEVEL; y <= sy + DECK_LEVEL; y++) {
                    int dy = Math.abs(y - sy);
                    if (flat == bestFlat && dy >= bestDy) continue;
                    if (!bricks.at(x, y - 1, z) || cells.at(x, y, z) != Cell.OPEN || cells.at(x, y + 1, z) != Cell.OPEN) continue;
                    best = new int[]{x, y, z};
                    bestFlat = flat;
                    bestDy = dy;
                }
            }
        }
        return best;
    }

    // firm ground at the spawner's level (within RIM_LEVEL) within NEAR_SIDE (flat) of (ax, az): a solid floor with no drop of
    // SeaStuck.DEEP under it, the body's two cells open or rock to dig (no fluid), no lava beside them or over the head (the
    // path breaks no block next to lava, and lava beside a stand is a burn), and no knock from it into lava or a fall that
    // hurts (SafeStand). the one nearest (flat) to the spawner; then nearer its level, then nearer the feet. null when none
    static int[] rim(Cells cells, int sx, int sy, int sz, int ax, int az) {
        List<int[]> found = new ArrayList<>();
        for (int x = ax - NEAR_SIDE; x <= ax + NEAR_SIDE; x++) {
            for (int z = az - NEAR_SIDE; z <= az + NEAR_SIDE; z++) {
                if (flat2(x, z, ax, az) > (long) NEAR_SIDE * NEAR_SIDE) continue;
                for (int y = sy - RIM_LEVEL; y <= sy + RIM_LEVEL; y++) {
                    if (body(cells, x, y, z)) found.add(new int[]{x, y, z});
                }
            }
        }
        found.sort(Comparator.<int[]>comparingLong(c -> flat2(c[0], c[2], sx, sz))
                .thenComparingInt(c -> Math.abs(c[1] - sy))
                .thenComparingLong(c -> flat2(c[0], c[2], ax, az)));
        int checks = 0;
        for (int[] c : found) {
            if (checks++ >= RIM_CHECKS) break;
            if (!CliffAvoidance.firmStand(cells, false, c[0], c[1], c[2], SeaStuck.DEEP)) continue;
            // (judged as dug out: a knock from inside rock goes nowhere, so a cell in the rock face would pass undug)
            if (SafeStand.unsafe(dugOut(cells, c[0], c[1], c[2]), c[0], c[1], c[2])) continue;
            return c;
        }
        return null;
    }

    // the cheap tests of a cell of firm ground: a solid floor, the body's cells free of fluid, no lava beside them or over the head
    private static boolean body(Cells cells, int x, int y, int z) {
        if (cells.at(x, y - 1, z) != Cell.SOLID) return false;
        if (fluid(cells.at(x, y, z)) || fluid(cells.at(x, y + 1, z))) return false;
        if (cells.at(x, y + 2, z) == Cell.LAVA) return false;
        for (int h = 0; h <= 1; h++) {
            if (cells.at(x + 1, y + h, z) == Cell.LAVA || cells.at(x - 1, y + h, z) == Cell.LAVA
                    || cells.at(x, y + h, z + 1) == Cell.LAVA || cells.at(x, y + h, z - 1) == Cell.LAVA) {
                return false;
            }
        }
        return true;
    }

    // the cells with the body's two at (x, y, z) open, as they stand once the path has dug them
    static Cells dugOut(Cells cells, int bx, int by, int bz) {
        return (x, y, z) -> x == bx && z == bz && (y == by || y == by + 1) ? Cell.OPEN : cells.at(x, y, z);
    }

    private static boolean fluid(Cell c) {
        return c == Cell.LAVA || c == Cell.WATER;
    }

    // the feet at (x, y, z) count as at the sub-goal: within a block of it each way
    public static boolean reached(int x, int y, int z, Goal goal) {
        return Math.abs(x - goal.x()) <= 1 && Math.abs(z - goal.z()) <= 1 && Math.abs(y - goal.y()) <= 1;
    }

    private static long flat2(int x, int z, int ox, int oz) {
        long dx = x - ox;
        long dz = z - oz;
        return dx * dx + dz * dz;
    }

    // the sub-goal walk's own cap, on camp_stall's clock: its best distance to the sub-goal, and the time with no gain of
    // RouteRules.CAMP_PROGRESS on it, counted as camp_stall counts (CampStallRules.clockTicks: with camp_stall_gaps on, the
    // time between two of the walk's ticks too, at most CampStallRules.GAP_MAX a gap)
    public static final class Clock {
        private Double _best;
        private long _stall;
        private long _at = -1;

        public void start() {
            _best = null;
            _stall = 0;
            _at = -1;
        }

        // a tick of the walk at now, d from the sub-goal: true once it came no closer for CampStallRules.STALL_S
        public boolean tick(boolean gaps, long now, double d) {
            long step = CampStallRules.clockTicks(gaps, _at, now);
            _at = now;
            if (RouteRules.campCloser(_best, d)) {
                _best = d;
                _stall = 0;
                return false;
            }
            _stall += step;
            return _stall >= Math.round(CampStallRules.STALL_S * 20);
        }

        public Double best() {
            return _best;
        }

        public long stallTicks() {
            return _stall;
        }
    }
}
