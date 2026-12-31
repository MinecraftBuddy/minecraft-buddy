package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// what a search that came back empty says about the block we were walking to. a search that ran out of nodes proved the
// block can't be reached, so its vein (same ore, touching) goes with it for a little while. one that ran out of time proved
// nothing about anything but that spot, so only that spot is dropped. pure, the callers hand in what they know
public final class NoPathScope {
    // a vein is a dozen blocks, a hundred of the same block is a hillside of stone
    public static final int VEIN_CAP = 24;

    public enum Verdict {
        NONE,
        TIMED_OUT,
        EXHAUSTED
    }

    // a block this far off that the search timed out on is not coming back in two minutes
    public static final double FAR_SQ = 64.0 * 64.0;

    // (Tuning nopath_cluster) a timed-out search for a block this close to the block the last timed-out search was for, this
    // soon after it, speaks for the whole patch: the next pick is always the neighbour, so one cell at a time a cluster of 21
    // obsidian 117 below a lake kept the buddy afloat over it for two minutes, and a soul sand patch got 405 bans on 55 cells
    public static final int CLUSTER_GAP = 6;
    public static final int CLUSTER_TICKS = 2400;

    private NoPathScope() {
    }

    // strikes a no path block may have before the long ban. a timed out search to something far off gets it at once: walking
    // toward it resets the strike count (the ban book counts a closer approach as a new try), so the same far block came back
    // every couple of minutes
    public static int strikesAllowed(Verdict verdict, double distSq) {
        return verdict == Verdict.TIMED_OUT && distSq > FAR_SQ ? 0 : 2;
    }

    // the second timed-out search in one patch: `last` and `lastAt` the block and tick of the one before (null for none)
    public static boolean clusterRepeat(BlockPos last, int lastAt, BlockPos now, int nowAt) {
        if (last == null || nowAt < lastAt || nowAt - lastAt > CLUSTER_TICKS) {
            return false;
        }
        return Math.abs(last.getX() - now.getX()) <= CLUSTER_GAP && Math.abs(last.getY() - now.getY()) <= CLUSTER_GAP
                && Math.abs(last.getZ() - now.getZ()) <= CLUSTER_GAP;
    }

    // (Tuning water_top_scope, a fix of 31 Dec 2026, on) a search from the water's top for a block under that water times out (no path
    // breaks a block under water). the ocean rule leaves such blocks alone in an ocean's biomes only, so on a wide river the buddy
    // floated from iron to iron for four minutes, 43 bans, one ore at a time. the third such time-out in a row, no two more than
    // CLUSTER_TICKS apart, speaks for everything known under water: that is out for five minutes, and the ore under land is next
    public static final int WATER_TOP_ROW = 3;
    public static final int WATER_TOP_CAP = 512;

    public static boolean waterTopOn() {
        return Tuning.get("water_top_scope", 0) > 0;
    }

    public static final class WaterTopRow {
        private int row;
        private int at;

        // a timed-out search at tick `now`; afloat: the feet at the water's top and the block under water. true: the row is full
        // (and begins anew)
        public boolean timedOut(boolean afloat, int now) {
            if (!afloat) {
                row = 0;
                return false;
            }
            row = row > 0 && now >= at && now - at <= CLUSTER_TICKS ? row + 1 : 1;
            at = now;
            if (row < WATER_TOP_ROW) return false;
            row = 0;
            return true;
        }
    }

    // the block first, then what of `known` lies under water, up to the cap
    public static List<BlockPos> underWater(BlockPos target, Collection<BlockPos> known, java.util.function.Predicate<BlockPos> under) {
        List<BlockPos> out = new ArrayList<>();
        out.add(target.immutable());
        for (BlockPos pos : known) {
            if (out.size() >= WATER_TOP_CAP) break;
            if (!pos.equals(target) && under.test(pos)) out.add(pos.immutable());
        }
        return out;
    }

    // baritone only counts empty searches (and, separately, the ones that ran out of nodes). this turns the two counters into
    // "did one come back since I handed over my goal", once per failure
    public static final class Watch {
        private int failures = -1;
        private int exhausted;

        // call when we hand baritone a goal, or when we have been away from it (another chain had the wheel)
        public void arm(int failuresNow, int exhaustedNow) {
            failures = failuresNow;
            exhausted = exhaustedNow;
        }

        public void disarm() {
            failures = -1;
        }

        public boolean armed() {
            return failures >= 0;
        }

        // `pathing` = baritone has a path it is walking right now: whatever failed before that was an earlier ask, the one we
        // have now found its way
        public Verdict poll(int failuresNow, int exhaustedNow, boolean pathing) {
            if (failures < 0 || failuresNow <= failures) {
                return Verdict.NONE;
            }
            boolean ran = exhaustedNow > exhausted;
            failures = failuresNow;
            exhausted = exhaustedNow;
            if (pathing) {
                return Verdict.NONE;
            }
            return ran ? Verdict.EXHAUSTED : Verdict.TIMED_OUT;
        }
    }

    // the cells to ban for a block we can't get to: the block itself first, then (only when the search was exhausted and the
    // caller says veins are a thing for this block) everything of `known` that touches it, edges and corners, walking out
    // from the block until the cap
    public static List<BlockPos> cells(BlockPos target, Collection<BlockPos> known, Verdict verdict, boolean veins) {
        if (verdict != Verdict.EXHAUSTED || !veins) {
            List<BlockPos> out = new ArrayList<>();
            out.add(target.immutable());
            return out;
        }
        return flood(target, known, 1, VEIN_CAP);
    }

    // (nopath_cluster) the patch a repeat bans: every known cell reached from the block in steps of up to CLUSTER_STEP on each
    // axis, up to CLUSTER_CAP. a natural obsidian patch under a lake lies in pieces a block apart, so the touching flood stopped
    // at 10 of its 21 cells and the next pick was the next piece of the same patch (3.5 minutes afloat over it, drowned)
    public static final int CLUSTER_STEP = 2;
    public static final int CLUSTER_CAP = 64;

    public static List<BlockPos> clusterCells(BlockPos target, Collection<BlockPos> known) {
        return flood(target, known, CLUSTER_STEP, CLUSTER_CAP);
    }

    // the block itself first, then the cells of `known` within `step` on each axis of a cell already taken, until `cap`
    private static List<BlockPos> flood(BlockPos target, Collection<BlockPos> known, int step, int cap) {
        List<BlockPos> out = new ArrayList<>();
        out.add(target.immutable());
        Set<BlockPos> pool = new HashSet<>();
        for (BlockPos pos : known) {
            pool.add(pos.immutable());
        }
        pool.remove(target);
        Set<BlockPos> seen = new HashSet<>();
        seen.add(target.immutable());
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(target.immutable());
        while (!queue.isEmpty() && out.size() < cap) {
            BlockPos at = queue.poll();
            for (int dx = -step; dx <= step && out.size() < cap; dx++) {
                for (int dy = -step; dy <= step && out.size() < cap; dy++) {
                    for (int dz = -step; dz <= step && out.size() < cap; dz++) {
                        BlockPos next = at.offset(dx, dy, dz);
                        if (pool.contains(next) && seen.add(next)) {
                            out.add(next);
                            queue.add(next);
                        }
                    }
                }
            }
        }
        return out;
    }
}
