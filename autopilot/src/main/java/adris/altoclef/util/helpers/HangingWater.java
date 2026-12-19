package adris.altoclef.util.helpers;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

// (Tuning drown_hanging_water, a fault fix of 19 Dec 2026, on) water in a cave's ceiling that does not flow yet, with room to
// stand dry right under it: a head that comes into it is brought to air by sinking, not by rising. the jump held by the path's
// bob, by the drowning and by the swim to air kept the head in the one water cell until the buddy drowned, dry air under its
// chin (realfort-mobs16 r33, 18 Dec 2026). the jump is let go there, SINK ticks at most with the eyes under: a ledge that
// holds the feet up must not keep the buddy waiting
public final class HangingWater {

    public static final String SWITCH = "drown_hanging_water";
    // sinking goes at about a block in two seconds
    static final int SINK = 60;
    // a floor (or a pool) this far under the dry cells at most, so letting go is no fall
    static final int FLOOR = 3;
    // asked again after this many ticks it is another spell under water
    static final int SPELL = 20;

    enum Cell {
        DRY, WATER, SOLID, LAVA
    }

    interface Column {
        // up is 0 for the cell the feet are in
        Cell at(int up);
    }

    private static long _since;
    private static long _last = Long.MIN_VALUE;

    private HangingWater() {}

    /** The cell to sink to, the head dry in it, when the water over the body hangs over air; else null. */
    public static BlockPos stand(LocalPlayer player) {
        if (Tuning.get(SWITCH, 0) <= 0 || !player.isInWater()) {
            return null;
        }
        BlockPos feet = player.blockPosition();
        var level = player.level();
        int up = standUnder(u -> cell(level, feet.above(u)));
        if (up == NONE) {
            return null;
        }
        long now = level.getGameTime();
        if (!player.isEyeInFluid(FluidTags.WATER) || newSpell(_last, now)) {
            _since = now;
        }
        _last = now;
        return now - _since <= SINK ? feet.above(up) : null;
    }

    static boolean newSpell(long last, long now) {
        return last == Long.MIN_VALUE || now < last || now - last > SPELL;
    }

    static final int NONE = Integer.MIN_VALUE;

    // the feet's cell or the one under it: dry there and at the head, water right over the head, a floor near
    static int standUnder(Column c) {
        for (int base = 0; base >= -1; base--) {
            if (c.at(base) == Cell.DRY && c.at(base + 1) == Cell.DRY && c.at(base + 2) == Cell.WATER) {
                return floorNear(c, base) ? base : NONE;
            }
        }
        return NONE;
    }

    private static boolean floorNear(Column c, int base) {
        for (int down = 1; down <= FLOOR; down++) {
            switch (c.at(base - down)) {
                case SOLID, WATER:
                    return true;
                case LAVA:
                    return false;
                default:
                    break;
            }
        }
        return false;
    }

    private static Cell cell(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.getCollisionShape(level, pos).isEmpty()) {
            return Cell.SOLID;
        }
        if (state.getFluidState().isEmpty()) {
            return Cell.DRY;
        }
        return state.getFluidState().is(FluidTags.LAVA) ? Cell.LAVA : Cell.WATER;
    }
}
