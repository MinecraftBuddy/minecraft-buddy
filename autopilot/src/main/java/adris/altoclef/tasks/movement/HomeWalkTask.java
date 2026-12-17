package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.resources.GetBuildingMaterialsTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.StorageHelper;
import net.minecraft.core.BlockPos;

import java.util.Locale;

// (Tuning home_climb_blocks, a fix of 17 Dec 2026, on) the walk home to the base's bed (Alto.baseHome), with the blocks for a
// climb fetched when it stalls for want of them. a base on a height, 50 to 65 blocks above the ground round it, or an order's own
// shaft under it, is climbed by a pillar, a block a step. the kit holds 16, nothing on the way home counted them, and the
// pillar ended in the air with an empty bag: "couldn't get more than 0.0 blocks", the wander, which dug the pillar down again
// and climbed the same height on the same blocks, ten times in thirteen minutes. so a walk that gets nowhere below the bed with
// fewer blocks to spare than the height left (HomeClimb) gets those first, then walks on. a way that can be walked never asks
public class HomeWalkTask extends Task {
    private final BlockPos _bed;
    private final GetWithinRangeOfBlockTask _walk;
    private boolean _stalled;
    private Task _gather;
    private int _gathers;
    private int _ticks;
    // the last game tick a walk home gathered in: the order's clock of a way that gets no nearer waits for it (gathering)
    private static volatile long gatheredAt = Long.MIN_VALUE;

    public HomeWalkTask(BlockPos bed) {
        _bed = bed;
        _walk = new GetWithinRangeOfBlockTask(bed, HomeClimb.NEAR) {
            @Override
            protected void onNoProgress(AltoClef mod) {
                _stalled = true;
            }
        };
    }

    // whether a walk home is getting blocks for its climb now
    public static boolean gathering(long now) {
        long at = gatheredAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 5;
    }

    @Override
    protected void onStart(AltoClef mod) {
        // (a fight or a meal between stops and starts it again: the gather under way and its count stay)
        _stalled = false;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        int feet = mod.getPlayer().blockPosition().getY();
        int spare = mod.getClientBaritone().getInventoryBehavior().spareThrowawayCount();
        if (_gather != null) {
            boolean enough = !HomeClimb.isShort(feet, _bed.getY(), spare);
            if (!enough && ++_ticks < HomeClimb.MAX_TICKS) {
                gatheredAt = mod.getWorld().getGameTime();
                // (dug down its own pillar the feet sink with each block, so the count asked grows until the ground)
                if (_gather.isFinished(mod)) _gather = gather(mod, feet, spare);
                setDebugState("Blocks for the climb home");
                return _gather;
            }
            Debug.logInternal(String.format(Locale.ROOT, "home climb: %s, %d blocks to place at y %d, the bed at y %d, walking on (home_climb_blocks)",
                    enough ? "blocks enough" : "the gather took too long", spare, feet, _bed.getY()));
            _gather = null;
            _stalled = false;
        }
        if (_stalled) {
            _stalled = false;
            if (_gathers < HomeClimb.MAX_GATHERS && HomeClimb.isShort(feet, _bed.getY(), spare)) {
                _gathers++;
                _ticks = 0;
                _gather = gather(mod, feet, spare);
                Debug.logInternal(String.format(Locale.ROOT, "home climb: no way on from %s to the bed at %s with %d blocks to place, %d needed: getting them first (gather %d, home_climb_blocks)",
                        mod.getPlayer().blockPosition().toShortString(), _bed.toShortString(), spare, HomeClimb.need(feet, _bed.getY()), _gathers));
                return _gather;
            }
        }
        return _walk;
    }

    // what the bag holds of building blocks (an order's goods and what is kept for a recipe among them) and what is short on top
    private Task gather(AltoClef mod, int feet, int spare) {
        return new GetBuildingMaterialsTask(StorageHelper.getBuildingMaterialCount(mod)
                + Math.max(1, HomeClimb.need(feet, _bed.getY()) - spare));
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _walk.isFinished(mod);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HomeWalkTask h && h._bed.equals(_bed);
    }

    @Override
    protected String toDebugString() {
        return _walk.toString();
    }
}
