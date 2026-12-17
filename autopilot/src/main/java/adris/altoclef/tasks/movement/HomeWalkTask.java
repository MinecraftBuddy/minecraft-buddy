package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.resources.GetBuildingMaterialsTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.BaseGuard;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.Tuning;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;

import java.util.Locale;

// (Tuning home_climb_blocks, a fix of 17 Dec 2026, on) the walk home to the base's bed (Alto.baseHome), with the blocks for a
// climb fetched when it stalls for want of them. a base on a height, 50 to 65 blocks above the ground round it, or an order's own
// shaft under it, is climbed by a pillar, a block a step. the kit holds 16, nothing on the way home counted them, and the
// pillar ended in the air with an empty bag: "couldn't get more than 0.0 blocks", the wander, which dug the pillar down again
// and climbed the same height on the same blocks, ten times in thirteen minutes. so a walk that gets nowhere below the bed, or
// that ran out of blocks there and comes no nearer, with fewer to spare than the climb left may take (HomeClimb) gets those
// first, then walks on. a way that can be walked never asks
public class HomeWalkTask extends Task {
    private final BlockPos _bed;
    private GetWithinRangeOfBlockTask _walk;
    private boolean _stalled;
    private Task _gather;
    private int _gathers;
    // the gathers the count of the one under way allows for (HomeClimb.MORE), and whether the walk goes up beside the base
    private int _more;
    private boolean _beside;
    private int _ticks;
    // the most blocks the gather under way had to spare, and the ticks since it got more
    private int _most;
    private int _noMore;
    // the walk's last block was placed: when, and how far from the bed. MIN_VALUE while it has some, or got nearer since
    private long _emptyAt = Long.MIN_VALUE;
    private double _emptyDist;
    private int _lastSpare;
    // (Tuning home_under_base) the time under the base that brought the walk no nearer
    private final HomeClimb.Under _under = new HomeClimb.Under();
    // the last game tick a walk home gathered in: the order's clock of a way that gets no nearer waits for it (gathering)
    private static volatile long gatheredAt = Long.MIN_VALUE;
    // the last game tick a walk home went up beside the base in (beside)
    private static volatile long besideAt = Long.MIN_VALUE;

    public HomeWalkTask(BlockPos bed) {
        _bed = bed;
        _walk = walk(null);
    }

    // the walk to the bed, with the guard's box of the base up beside it (HomeClimbGoal), without one as any walk
    private GetWithinRangeOfBlockTask walk(BaseGuard.Box box) {
        return new GetWithinRangeOfBlockTask(_bed, HomeClimb.NEAR) {
            @Override
            protected Goal newGoal(AltoClef mod) {
                return box == null ? super.newGoal(mod) : new HomeClimbGoal(_bed, HomeClimb.NEAR, box.r());
            }

            @Override
            protected void onNoProgress(AltoClef mod) {
                _stalled = true;
            }

            @Override
            protected boolean isEqual(Task other) {
                return other == this;
            }
        };
    }

    // a block or a chest the gather under way leaves alone: too high over the feet (its own old pillar, the base over it)
    public static boolean refusesTarget(int feetY, int y, long now) {
        return y > feetY + HomeClimb.TOO_HIGH && gathering(now);
    }

    // whether a walk home is getting blocks for its climb now
    public static boolean gathering(long now) {
        long at = gatheredAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 5;
    }

    // whether a walk home goes up beside the base now (a fight or a meal between counts with it): its end is on the bed's level,
    // not three blocks under it. on top of its pillar under the base's floor the buddy was that near, and the pack found no way
    // to any chest from there
    public static boolean beside(long now) {
        long at = besideAt;
        return at != Long.MIN_VALUE && now >= at && now - at <= 100;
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
        long now = mod.getWorld().getGameTime();
        if (_beside) besideAt = now;
        if (_gather != null) {
            boolean enough = spare >= need(mod, feet, _more);
            if (spare > _most) {
                _most = spare;
                _noMore = 0;
            }
            if (!enough && ++_ticks < HomeClimb.MAX_TICKS && ++_noMore < HomeClimb.NO_MORE_TICKS) {
                gatheredAt = now;
                // (dug down its own pillar the feet sink with each block, so the count asked grows until the ground)
                if (_gather.isFinished(mod)) _gather = gather(mod, feet, spare);
                setDebugState("Blocks for the climb home");
                return _gather;
            }
            Debug.logInternal(String.format(Locale.ROOT, "home climb: %s, %d blocks to place at y %d, the bed at y %d, walking on (home_climb_blocks)",
                    enough ? "blocks enough" : _noMore >= HomeClimb.NO_MORE_TICKS ? "no more blocks in a minute" : "the gather took too long", spare, feet, _bed.getY()));
            _gather = null;
            _stalled = false;
            _emptyAt = Long.MIN_VALUE;
            _lastSpare = spare;
        }
        double dist = Math.sqrt(_bed.distToCenterSqr(mod.getPlayer().position()));
        if (spare <= 0 && _lastSpare > 0) {
            _emptyAt = now;
            _emptyDist = dist;
        }
        _lastSpare = spare;
        boolean ranOut = _emptyAt != Long.MIN_VALUE && HomeClimb.ranOut(now - _emptyAt, _emptyDist, dist);
        if (_emptyAt != Long.MIN_VALUE && now - _emptyAt >= HomeClimb.EMPTY_TICKS) _emptyAt = Long.MIN_VALUE;
        BaseGuard.Box box = BaseGuard.box();
        if (!_stalled && !_beside && box != null && Tuning.get(HomeClimb.UNDER_SWITCH, 0) > 0
                && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            BlockPos at = mod.getPlayer().blockPosition();
            if (_under.tick(at.getX() - _bed.getX(), feet - _bed.getY(), at.getZ() - _bed.getZ(), box.r(), dist)) {
                _stalled = true;
                Debug.logInternal(String.format(Locale.ROOT, "home climb: %d s under the base and no nearer to the bed at %s than %.0f, from %s (home_under_base)",
                        HomeClimb.UNDER_TICKS / 20, _bed.toShortString(), dist, at.toShortString()));
            }
        }
        if (_stalled || ranOut) {
            boolean stalled = _stalled;
            _stalled = false;
            // the plain walk got nowhere: from here up beside the base, with the blocks in the bag where those may do
            boolean aside = !_beside && box != null && HomeClimb.need(feet, _bed.getY(), 0) > 0;
            if (aside) {
                _beside = true;
                _walk = walk(box);
            }
            int more = aside ? 0 : _gathers;
            if (_gathers < HomeClimb.MAX_GATHERS && spare < need(mod, feet, more)) {
                int need = need(mod, feet, more);
                _more = more;
                _gathers++;
                _ticks = 0;
                _most = spare;
                _noMore = 0;
                // (from its first tick: the gather looked up the base's own chest over its head, and climbed there for the blocks)
                gatheredAt = now;
                _gather = gather(mod, feet, spare);
                Debug.logInternal(String.format(Locale.ROOT, "home climb: %s %s to the bed at %s with %d blocks to place, %d needed: getting them first (gather %d, home_climb_blocks)",
                        stalled ? "no way on from" : "out of blocks and no nearer from", mod.getPlayer().blockPosition().toShortString(),
                        _bed.toShortString(), spare, need, _gathers));
                return _gather;
            }
            if (aside) {
                Debug.logInternal(String.format(Locale.ROOT, "home climb: no way on from %s to the bed at %s, %d blocks to place: up beside the base now (home_climb_blocks)",
                        mod.getPlayer().blockPosition().toShortString(), _bed.toShortString(), spare));
            }
        }
        return _walk;
    }

    // the blocks the way left may take, after this many gathers
    private int need(AltoClef mod, int feet, int gathers) {
        BaseGuard.Box box = BaseGuard.box();
        if (!_beside || box == null) return HomeClimb.need(feet, _bed.getY(), gathers);
        BlockPos at = mod.getPlayer().blockPosition();
        return HomeClimb.needBeside(feet, _bed.getY(), gathers, Math.max(Math.abs(at.getX() - _bed.getX()), Math.abs(at.getZ() - _bed.getZ())) - box.r());
    }

    // what the bag holds of building blocks (an order's goods and what is kept for a recipe among them) and what is short on top
    private Task gather(AltoClef mod, int feet, int spare) {
        return new GetBuildingMaterialsTask(StorageHelper.getBuildingMaterialCount(mod)
                + Math.max(1, need(mod, feet, _more) - spare));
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
