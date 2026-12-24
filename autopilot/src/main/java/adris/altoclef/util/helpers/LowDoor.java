package adris.altoclef.util.helpers;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;

// (Tuning drown_low_door, a fault fix of 24 Dec 2026, on) the swim to air held the jump all the way, which pinned the head to a
// cave's ceiling, while the way out was a doorway two high beside it whose lintel hung a block under that ceiling: the head
// against the lintel until the buddy drowned, air a block and a half off (realfort-dag06mobs-proef r6). under a roof like that
// the body goes to the doorway's own height first
public final class LowDoor {

    public static final String SWITCH = "drown_low_door";
    static final double BODY = 1.8;
    // a doorway this far under the feet at most
    static final int DOWN = 2;
    // a roof further over the feet than this pins nobody
    static final int UP = 4;

    public enum Move {
        // the jump held carries the body past
        OPEN,
        // no way that side at any height in reach
        SHUT,
        SINK,
        // at the doorway's height: neither up nor down
        LEVEL,
        RISE
    }

    interface Column {
        boolean solid(int y);
    }

    /** The doorway's cell and what the body does to get to its height. */
    public record Door(BlockPos cell, Move move) {}

    private LowDoor() {}

    /** The low doorway on the way to the cell, or null when the jump is right. */
    public static Door toward(LocalPlayer player, BlockPos cell) {
        if (Tuning.get(SWITCH, 0) <= 0 || !player.isInWater()) {
            return null;
        }
        BlockPos feet = player.blockPosition();
        double dx = cell.getX() + 0.5 - player.getX();
        double dz = cell.getZ() + 0.5 - player.getZ();
        Direction x = dx > 0 ? Direction.EAST : Direction.WEST;
        Direction z = dz > 0 ? Direction.SOUTH : Direction.NORTH;
        boolean xFirst = Math.abs(dx) >= Math.abs(dz);
        for (int i = 0; i < 2; i++) {
            boolean alongX = xFirst == (i == 0);
            // (less than this is the cell's own column: no side to leave by)
            if (Math.abs(alongX ? dx : dz) < 0.5) {
                continue;
            }
            BlockPos next = feet.relative(alongX ? x : z);
            Move move = move(player.getY(), y -> solid(player, feet.atY(y)), y -> solid(player, next.atY(y)));
            if (move == Move.OPEN) {
                return null;
            }
            if (move != Move.SHUT) {
                return new Door(next, move);
            }
        }
        return null;
    }

    // own is the body's column, next the one beside it on the way
    static Move move(double feetY, Column own, Column next) {
        int f = (int) Math.floor(feetY + 1e-3);
        int roof = f + 1;
        while (roof <= f + UP && !own.solid(roof)) {
            roof++;
        }
        if (roof > f + UP) {
            return Move.OPEN;
        }
        // the highest the feet get here
        double most = roof - BODY;
        int lowest = f;
        while (lowest > f - DOWN && !own.solid(lowest - 1)) {
            lowest--;
        }
        // the highest opening first
        for (int top = roof; top >= lowest + 2; top--) {
            if (next.solid(top - 1) || next.solid(top - 2) || (top < roof && !next.solid(top))) {
                continue;
            }
            double hi = top - BODY;
            if (hi >= most - 1e-3) {
                return Move.OPEN;
            }
            int lo = top - 2;
            while (lo > lowest && !next.solid(lo - 1)) {
                lo--;
            }
            return feetY > hi - 0.02 ? Move.SINK : feetY < lo ? Move.RISE : Move.LEVEL;
        }
        return Move.SHUT;
    }

    private static boolean solid(LocalPlayer player, BlockPos pos) {
        var state = player.level().getBlockState(pos);
        return !state.getCollisionShape(player.level(), pos).isEmpty() || state.getFluidState().is(FluidTags.LAVA);
    }
}
