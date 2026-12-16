package adris.altoclef.tasks.misc;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.BaseGuard;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;

/**
 * (Tuning order_end_places, a fault fix of 16 Dec 2026, on) the walk home with an order's goods (KeepGoodsTask) takes back the
 * blocks the buddy put into air in the base's box during the order and that still stand as they were put
 * (BaseGuard.placedLeft), nearest first, before it ends. the pather's throwaways stayed in the base: cobblestone stepping off
 * the roof after the flight home, at the front wall, in the storage room while the guard gave way (realfort-grond2-proef r1
 * and r7, realfort-kist2-proef r7). a cell the break has not cleared in GIVE_UP_TICKS is left, with a line; game thread only
 */
public final class OwnPlacesBack {
    // a cell is taken back from this near the buddy at most: the base's box is 16 round the bed
    public static final double NEAR = 24;
    // the break of one cell may take this long before the cell is left as it is
    public static final long GIVE_UP_TICKS = 600;
    // at most this many cells an order: a take-back that needs blocks of its own (a pillar to a roof) puts new ones in the box
    public static final int MAX_TAKES = 16;

    private static BlockPos current;
    private static long since = Long.MIN_VALUE;
    private static Object forBox;
    private static int takes;

    private OwnPlacesBack() {
    }

    public static boolean on() {
        return BaseGuard.placesBackOn();
    }

    // the cell to take back now, nearest first: null with none, in another dimension, or with the guard off
    private static BlockPos next(AltoClef mod) {
        BaseGuard.Box box = BaseGuard.box();
        if (box != forBox) {
            forBox = box;
            takes = 0;
            current = null;
        }
        if (mod.getPlayer() == null || mod.getWorld() == null || box == null || !withinCap(takes)
                || adris.altoclef.util.helpers.WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return null;
        BlockPos best = null;
        double bestD = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BaseGuard.placedLeft(mod.getWorld())) {
            double d = Math.sqrt(pos.distToCenterSqr(mod.getPlayer().position()));
            if (d <= NEAR && d < bestD) {
                best = pos;
                bestD = d;
            }
        }
        return best;
    }

    // a take-back is due: the wrapper does not end before it
    public static boolean busy(AltoClef mod) {
        return next(mod) != null;
    }

    /** The break of the nearest own block left in the box, or null with none. */
    public static Task task(AltoClef mod) {
        BlockPos pos = next(mod);
        if (pos == null) {
            current = null;
            return null;
        }
        long now = mod.getWorld().getGameTime();
        if (!pos.equals(current)) {
            current = pos;
            since = now;
            takes++;
            Debug.logInternal("base: the buddy's own " + mod.getWorld().getBlockState(pos).getBlock().getName().getString()
                    + " at " + pos.toShortString() + ", taken back before the order ends (order_end_places)");
        } else if (gaveUp(now, since)) {
            Debug.logInternal("base: the buddy's own block at " + pos.toShortString() + " not broken in "
                    + GIVE_UP_TICKS / 20 + " s, left as it is (order_end_places)");
            BaseGuard.placedDone(pos);
            current = null;
            return null;
        }
        return new DestroyBlockTask(pos);
    }

    // fewer than MAX_TAKES cells begun this order. pure
    static boolean withinCap(int takes) {
        return takes < MAX_TAKES;
    }

    // the break of one cell has run GIVE_UP_TICKS or more (a clock that went back starts it again). pure
    static boolean gaveUp(long now, long since) {
        return since != Long.MIN_VALUE && now >= since && now - since >= GIVE_UP_TICKS;
    }
}
