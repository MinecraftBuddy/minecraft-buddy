/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.pathing.movement;

import baritone.utils.BlockStateInterface;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// (the buddy's fork, Tuning flow_escape, a fix of 19 Nov 2026, on) out of a current the way a player wades out. the search
// refuses flowing water (MovementHelper.canWalkThroughPosition), so a buddy standing in a current with water on every side
// had no first move at all: look 135 stood 14 minutes beside lava on a natural obsidian floor while about 7900 searches
// came back with 0 nodes, and the run stalled. a search that starts with the feet in flowing water notes the spot; for
// HOLD_TICKS after, every context built lets the water within RANGE of it be walked through at the water price, and the
// executor wades through water in the way instead of clicking at it (water cannot be broken). lava is never in it.
public final class FlowEscape {
    public static final int RANGE = 5;
    static final int BELOW = 2;
    static final int ABOVE = 3;
    public static final long HOLD_TICKS = 600;

    // the spot a search started from with the feet in a current
    public record Box(int x, int y, int z) {
        public boolean passes(int px, int py, int pz, BlockState state) {
            if (!isWater(state)) {
                return false;
            }
            int dy = py - y;
            return Math.abs(px - x) <= RANGE && Math.abs(pz - z) <= RANGE && dy >= -BELOW && dy <= ABOVE;
        }
    }

    private static volatile Box box;
    private static volatile long noted = Long.MIN_VALUE;

    private FlowEscape() {
    }

    public static boolean on() {
        return adris.altoclef.util.helpers.Tuning.get("flow_escape", 0) > 0;
    }

    // the water block itself, source or flowing; not a waterlogged block, not a bubble column (a column drags)
    public static boolean isWater(BlockState state) {
        return state.getBlock() == Blocks.WATER;
    }

    // the feet in a current: water that flows or has a current beside it, as the search's own test reads it
    public static boolean inCurrent(BlockStateInterface bsi, int x, int y, int z) {
        BlockState feet = bsi.get0(x, y, z);
        if (!isWater(feet)) {
            return false;
        }
        return MovementHelper.isFlowing(x, y, z, feet, bsi) || fallsOn() && falling(bsi, x, y, z, feet);
    }

    public static boolean fallsOn() {
        return adris.altoclef.util.helpers.Tuning.get("flow_escape_falls", 0) > 0;
    }

    // (Tuning flow_escape_falls, a fix of 2 Jan 2027, on) water that falls is a current too. it has the full amount of a source,
    // so isFlowing takes it for still water, and at the foot of the buddy's own flooded shaft, with water falling on the feet or
    // the head and stone round it, no box was noted once the first had lapsed: every search failed for five minutes and the run
    // stalled (realfort-trekzo7 r3). flowing water at the head over a source at the feet counts as well
    static boolean falling(BlockStateInterface bsi, int x, int y, int z, BlockState feet) {
        if (!feet.getFluidState().isSource()) {
            return true;
        }
        BlockState head = bsi.get0(x, y + 1, z);
        return isWater(head) && !head.getFluidState().isSource();
    }

    // a search starts at (x, y, z) with the feet in a current: note it. true when the spot is new or the last note had lapsed
    public static synchronized boolean note(int x, int y, int z, long now) {
        Box was = box;
        boolean fresh = was == null || now < noted || now - noted > HOLD_TICKS || was.x != x || was.y != y || was.z != z;
        box = new Box(x, y, z);
        noted = now;
        return fresh;
    }

    // (Tuning flow_escape_dig, a fix of 14 Dec 2026, on) the search's other bar in a current: a block with water beside it is
    // never broken (MovementHelper.avoidAdjacentBreaking), and flowing water at the feet on a stone floor sits beside every
    // wall and on the floor. in a one-cell cave pocket after a creeper's run (realfort-mobs12 r47, 14 Dec: the feet in a
    // current, stone round them, the way out one block of stone away) every search came back with 0 nodes for 35 game
    // minutes and the run stalled. inside the box, water at the feet's or the head's height lets a dig beside it go: that
    // water is round the feet already, a hole only lets it spread into the hole. water higher up still stops a dig under it
    // (it would pour onto the head), and lava never passes (only Blocks.WATER is asked about)
    public static boolean digOn() {
        return adris.altoclef.util.helpers.Tuning.get("flow_escape_dig", 0) > 0;
    }

    // water at (wx, wy, wz) beside a block to break: within the box's reach, at the feet's height or the head's or below
    public static boolean digPasses(Box b, int wx, int wy, int wz) {
        if (b == null) {
            return false;
        }
        int dy = wy - b.y;
        return Math.abs(wx - b.x) <= RANGE && Math.abs(wz - b.z) <= RANGE && dy >= -BELOW && dy <= 1;
    }

    // the box every context built now carries, or null
    public static Box current(long now) {
        Box b = box;
        long at = noted;
        if (b == null || now < at || now - at > HOLD_TICKS) {
            return null;
        }
        return b;
    }

    // with the feet in water, a water block in the way is waded through, never clicked at
    public static boolean wades(BlockState feet, BlockState inTheWay) {
        return isWater(feet) && isWater(inTheWay);
    }

    // (Tuning flow_box_wade, a fix of 21 Nov 2026, on) the executor's side of the box: water the box lets the search walk
    // through is waded with dry feet too. a descend from a dry ledge into the box's water clicked at it until the movement's
    // timeout, twice (5.5 s each), while a skeleton shot the buddy from 10.7 to 0 (heel-120-mc1 r5)
    public static boolean boxPasses(int x, int y, int z, BlockState state, long now) {
        if (adris.altoclef.util.helpers.Tuning.get("flow_box_wade", 0) <= 0) return false;
        Box b = current(now);
        return b != null && b.passes(x, y, z, state);
    }

    // tests
    static synchronized void reset() {
        box = null;
        noted = Long.MIN_VALUE;
    }
}
