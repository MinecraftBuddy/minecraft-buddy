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
import java.util.Optional;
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
            Optional<BlockPos> getNearestNest = mod.getBlockTracker().getNearestTracking(Blocks.BEE_NEST);
            if (getNearestNest.isPresent()) {
                _nest = getNearestNest.get();
                _fire = false;
                Debug.logInternal("honeycomb: a nest at " + _nest.toShortString() + " (" + BeeNest.SWITCH + ")");
            }
        }
        // If we are STILL null
        if (_nest == null) {
            if (_campfire && !mod.getItemStorage().hasItemInventoryOnly(Items.CAMPFIRE)) {
                // May as well get a campfire
                setDebugState("Can't find nest, getting campfire first...");
                return new CataloguedResourceTask(new ItemTarget(Items.CAMPFIRE, 1));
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
                _nest = null;
                return null;
            }
            case GET_FIRE -> {
                setDebugState("Getting a campfire");
                return new CataloguedResourceTask(new ItemTarget(Items.CAMPFIRE, 1));
            }
            case PLACE_FIRE -> {
                setDebugState("Placing campfire");
                return new PlaceBlockTask(_nest.below(2), Blocks.CAMPFIRE);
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
                setDebugState("Waiting for nest to get honey...");
                return null;
            }
            default -> {
                setDebugState("Shearing the nest");
                return new InteractWithBlockTask(Items.SHEARS, _nest);
            }
        }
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

    private boolean isCampfireUnderNest(AltoClef mod, BlockPos pos) {
        for (BlockPos underPos : WorldHelper.scanRegion(mod, pos.below(6), pos.below())) {
            if (mod.getWorld().getBlockState(underPos).getBlock() == Blocks.CAMPFIRE)
                return true;
        }
        return false;
    }
}
