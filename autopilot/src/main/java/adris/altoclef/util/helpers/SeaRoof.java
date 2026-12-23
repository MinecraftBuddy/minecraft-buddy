package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * (Tuning sea_roof_skip, a fault fix of 23 Dec 2026, on) An enderman in a cave under the sea floor is not hunted from up top. The
 * hunt takes the closest one in a straight line: from a shore that was one 32 to 105 blocks under the sea, the buddy swam to right
 * above it, found no path down through the water, and took the next one under the sea, 38 times in 40 minutes. A buddy that is
 * itself under the water's level, in a cave there, hunts it as before.
 */
public final class SeaRoof {
    /** Water at least this deep is a sea and no pond: under a shallow one the way down is dug beside it. */
    static final int DEEP = 5;

    private SeaRoof() {
    }

    public static boolean on() {
        return Tuning.get("sea_roof_skip", 0) > 0;
    }

    /** waterTop: the first cell over the water in the mob's column; floor: the first cell under it. */
    static boolean refuses(double ownY, int mobY, int waterTop, int floor) {
        return waterTop - 1 - floor >= DEEP && mobY <= floor && ownY >= waterTop - 2;
    }

    /** This mob is not hunted from here: the sea is over it and the buddy is at its surface or on land. */
    public static boolean refuses(Player player, Entity mob) {
        if (!on() || player == null) return false;
        Level level = mob.level();
        if (level.dimension() != Level.OVERWORLD) return false;
        BlockPos at = mob.blockPosition();
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
        if (at.getY() >= top - DEEP) return false;
        BlockPos.MutableBlockPos c = new BlockPos.MutableBlockPos(at.getX(), top - 1, at.getZ());
        while (c.getY() > at.getY() && level.getFluidState(c).is(FluidTags.WATER)) c.move(0, -1, 0);
        return refuses(player.getY(), at.getY(), top, c.getY());
    }
}
