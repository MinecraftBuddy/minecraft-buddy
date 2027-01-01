package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

// (Tuning hunt_under_sea, a fix of 1 Jan 2027, on) a mob in a cave under the sea bed is no target of a hunt while the buddy is
// above that bed: no way goes down through the water. out at sea the nearest skeleton was always one of those, so the boat was
// rowed over one after another, up to 58 of them in ten minutes, and none was ever reached (five hunts, 27 minutes, in one day)
public final class UnderSea {
    // open sea: water on top this far off on every side too. nearer the shore there is a way down beside the water
    public static final int WIDE = 12;
    // less water than this over the bed is waded, not swum
    public static final int DEEP = 2;
    private static final int[][] AROUND = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private UnderSea() {
    }

    public static boolean on() {
        return Tuning.get("hunt_under_sea", 1) > 0;
    }

    // topY the water's highest block over the mob, bedY the highest block that is not water under it
    static boolean skips(int mobY, int buddyY, int topY, int bedY) {
        return topY - bedY >= DEEP && mobY < bedY && buddyY > bedY;
    }

    public static boolean skips(Entity mob, Player buddy) {
        if (!on() || mob == null || buddy == null) return false;
        Level level = mob.level();
        BlockPos at = mob.blockPosition();
        int top = top(level, at.getX(), at.getZ());
        if (at.getY() >= top || buddy.getBlockY() <= at.getY() || !water(level, at.getX(), top, at.getZ())) return false;
        int bed = top;
        while (bed > at.getY() && water(level, at.getX(), bed, at.getZ())) bed--;
        if (!skips(at.getY(), buddy.getBlockY(), top, bed)) return false;
        for (int[] d : AROUND) {
            int x = at.getX() + d[0] * WIDE, z = at.getZ() + d[1] * WIDE;
            // (out of view counts as sea)
            if (level.hasChunk(x >> 4, z >> 4) && !water(level, x, top(level, x, z), z)) return false;
        }
        return true;
    }

    private static int top(Level level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
    }

    private static boolean water(Level level, int x, int y, int z) {
        // (a frozen sea's ice as its water)
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(new BlockPos(x, y, z));
        return state.getFluidState().is(FluidTags.WATER) || state.is(net.minecraft.tags.BlockTags.ICE);
    }
}
