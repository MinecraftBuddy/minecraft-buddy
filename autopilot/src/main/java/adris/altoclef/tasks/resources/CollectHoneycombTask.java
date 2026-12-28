package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.PlaceBlockTask;
import adris.altoclef.tasks.movement.GetCloseToBlockTask;
import adris.altoclef.tasks.movement.SearchChunkForBlockTask;
import adris.altoclef.tasks.squashed.CataloguedResourceTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BeeNest;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public class CollectHoneycombTask extends ResourceTask {
    private final boolean _campfire;
    private final int _count;
    private BlockPos _nest;
    // a campfire stood under the nest when its chunk was last in view
    private boolean _fire;
    // the nest was full at the last look
    private boolean _full;
    // (nest_wait) the highest honey seen at the nest waited at, and the ticks of day (rain too) since it last rose
    private int _honey = -1;
    private long _still;

    public CollectHoneycombTask(int targetCount) {
        super(Items.HONEYCOMB, targetCount);
        _campfire = true;
        _count = targetCount;
    }

    public CollectHoneycombTask(int targetCount, boolean useCampfire) {
        super(Items.HONEYCOMB, targetCount);
        _campfire = useCampfire;
        _count = targetCount;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBehaviour().push();
        mod.getBlockTracker().trackBlock(Blocks.BEE_NEST);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (_nest == null) {
            BeeNest.Nest best = BeeNest.best(nests(mod));
            if (best != null) take(best);
        }
        // If we are STILL null
        if (_nest == null) {
            if (_campfire && !mod.getItemStorage().hasItemInventoryOnly(Items.CAMPFIRE)) {
                // May as well get a campfire
                setDebugState("Can't find nest, getting campfire first...");
                return new CataloguedResourceTask(new ItemTarget(Items.CAMPFIRE, 1));
            }
            // and the shears, at home where their iron is
            if (!mod.getItemStorage().hasItemInventoryOnly(Items.SHEARS)) {
                setDebugState("Can't find nest, getting shears first...");
                return new CataloguedResourceTask(new ItemTarget(Items.SHEARS, 1));
            }
            setDebugState("Alright, we're searching");
            return new SearchChunkForBlockTask(Blocks.BEE_NEST);
        }
        boolean loaded = mod.getChunkTracker().isChunkLoaded(_nest);
        BlockState state = mod.getWorld().getBlockState(_nest);
        boolean stands = loaded && state.is(Blocks.BEE_NEST);
        // out of view the campfire seen under it last still counts
        if (loaded) _fire = isCampfireUnderNest(mod, _nest);
        switch (BeeNest.step(loaded, stands, _campfire, _fire, mod.getItemStorage().hasItemInventoryOnly(Items.CAMPFIRE),
                mod.getItemStorage().hasItemInventoryOnly(Items.SHEARS),
                stands ? state.getValue(BlockStateProperties.LEVEL_HONEY) : 0,
                _nest.closerToCenterThan(mod.getPlayer().position(), 20))) {
            case FORGET -> {
                setDebugState("The nest is gone, looking for another");
                BeeNest.forget(_nest);
                _nest = null;
                return null;
            }
            case GET_FIRE -> {
                setDebugState("Getting a campfire");
                return new CataloguedResourceTask(new ItemTarget(Items.CAMPFIRE, 1));
            }
            case PLACE_FIRE -> {
                setDebugState("Placing campfire");
                return new PlaceBlockTask(fireSpot(mod, _nest), Blocks.CAMPFIRE);
            }
            case GET_SHEARS -> {
                setDebugState("Getting shears");
                return new CataloguedResourceTask(new ItemTarget(Items.SHEARS, 1));
            }
            case GO -> {
                setDebugState("Getting close to nest");
                return new GetCloseToBlockTask(_nest);
            }
            case WAIT -> {
                // shorn: the honey went from full to none under the shears
                if (_full) BeeNest.sheared(_nest, mod.getWorld().getGameTime());
                _full = false;
                BeeNest.notFull(_nest, mod.getWorld().getGameTime());
                int here = BeeNest.rank(state.getValue(BlockStateProperties.LEVEL_HONEY), BeeNest.since(_nest, mod.getWorld().getGameTime()));
                BeeNest.Nest other = BeeNest.best(nests(mod));
                if (BeeNest.rather(other, here) && !other.pos().equals(_nest)) {
                    take(other);
                    return null;
                }
                int honey = state.getValue(BlockStateProperties.LEVEL_HONEY);
                if (honey > _honey) {
                    _honey = honey;
                    _still = 0;
                } else if (BeeNest.waitCounts(mod.getWorld().isBrightOutside(), mod.getWorld().isRaining())) {
                    _still++;
                }
                if (BeeNest.waitOn() && BeeNest.letGo(_still, honey, BeeNest.since(_nest, mod.getWorld().getGameTime()) >= 0)) {
                    Debug.logInternal("honeycomb: the nest at " + _nest.toShortString() + " stayed at honey " + honey + " for " + _still
                            + " ticks of day, let go for another nest or a search (" + BeeNest.WAIT_SWITCH + ")");
                    BeeNest.letGo(_nest, mod.getWorld().getGameTime());
                    _nest = null;
                    return null;
                }
                setDebugState("Waiting for nest to get honey... (honey " + honey + ")");
                return null;
            }
            default -> {
                _full = true;
                // the wait after the shears counts from empty
                _honey = -1;
                _still = 0;
                setDebugState("Shearing the nest");
                return new InteractWithBlockTask(Items.SHEARS, _nest);
            }
        }
    }

    // every nest to choose from: those the tracker knows, and those sheared before, near enough to go back to
    private static List<BeeNest.Nest> nests(AltoClef mod) {
        Set<BlockPos> at = new LinkedHashSet<>();
        for (BlockPos p : mod.getBlockTracker().getKnownLocations(Blocks.BEE_NEST))
            if (mod.getBlockTracker().blockIsValid(p, Blocks.BEE_NEST)) at.add(p.immutable());
        for (BlockPos p : BeeNest.shearedNests())
            if (p.closerToCenterThan(mod.getPlayer().position(), BeeNest.BACK_RANGE)) at.add(p);
        long now = mod.getWorld().getGameTime();
        List<BeeNest.Nest> out = new ArrayList<>();
        for (BlockPos p : at) {
            boolean seen = mod.getChunkTracker().isChunkLoaded(p);
            BlockState s = mod.getWorld().getBlockState(p);
            if (seen && !s.is(Blocks.BEE_NEST)) continue;
            if (BeeNest.waitOn() && BeeNest.letGone(p, now)) continue;
            out.add(new BeeNest.Nest(p, Math.sqrt(p.distToCenterSqr(mod.getPlayer().position())),
                    BeeNest.rank(seen ? s.getValue(BlockStateProperties.LEVEL_HONEY) : -1, BeeNest.since(p, now))));
        }
        return out;
    }

    private void take(BeeNest.Nest nest) {
        _nest = nest.pos();
        _fire = false;
        _full = false;
        _honey = -1;
        _still = 0;
        Debug.logInternal("honeycomb: a nest at " + _nest.toShortString() + ", " + Math.round(nest.distance()) + " off, rank "
                + nest.rank() + " (" + BeeNest.SWITCH + ")");
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.BEE_NEST);
        mod.getBehaviour().pop();
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectHoneycombTask;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " Honeycombs " + (_campfire ? "Peacefully" : "Recklessly");
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    // where the nest's campfire goes (BeeNest.fireBelow)
    private static BlockPos fireSpot(AltoClef mod, BlockPos nest) {
        boolean[] open = new boolean[BeeNest.SMOKE + 1], solid = new boolean[BeeNest.SMOKE + 1];
        for (int i = 0; i <= BeeNest.SMOKE; i++) {
            BlockPos p = nest.below(i + 1);
            BlockState s = mod.getWorld().getBlockState(p);
            open[i] = s.canBeReplaced() && s.getFluidState().isEmpty();
            solid[i] = WorldHelper.isSolid(mod, p);
        }
        return nest.below(BeeNest.fireBelow(open, solid));
    }

    private boolean isCampfireUnderNest(AltoClef mod, BlockPos pos) {
        for (BlockPos underPos : WorldHelper.scanRegion(mod, pos.below(6), pos.below())) {
            if (mod.getWorld().getBlockState(underPos).getBlock() == Blocks.CAMPFIRE)
                return true;
        }
        return false;
    }
}
