package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.ClearLiquidTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.construction.PlaceBlockNearbyTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Concrete: no recipe makes it, its powder sets where it touches water. A block of powder is put down, a bucket of water poured on top,
 * the water scooped up again and the concrete mined with a pickaxe, one block after the other, as a player does with one bucket.
 */
public class CollectConcreteTask extends ResourceTask {

    enum Step {NONE, POUR, SCOOP, BREAK}

    private static final double DROP_WAIT_SECONDS = 2;
    // the scoop's chance before the block is broken with the water still standing on it
    static final int SCOOP_TICKS = 200;
    // nothing that the water would wash away this near the powder (torches, rails, crops, redstone): it runs for a second or two
    static final int CLEAR_ROUND = 3;

    private final Item _concrete;
    private final Item _powder;
    private final Block _concreteBlock;
    private final Block _powderBlock;
    private final int _targetCount;
    private final TimerGame _dropWait = new TimerGame(DROP_WAIT_SECONDS);
    private PlaceBlockNearbyTask _placer;
    private BlockPos _placed;
    private int _heldWhileStanding;
    private boolean _waitingForDrop;
    private int _scoopTicks;

    public CollectConcreteTask(Item concrete, Item powder, int count) {
        super(new ItemTarget(concrete, count));
        _concrete = concrete;
        _powder = powder;
        _concreteBlock = Block.byItem(concrete);
        _powderBlock = Block.byItem(powder);
        _targetCount = count;
    }

    // what the block that was put down asks for
    static Step step(boolean powder, boolean concrete, boolean waterOnTop, boolean emptyBucket, int scoopTicks) {
        if (powder) return Step.POUR;
        if (!concrete) return Step.NONE;
        return waterOnTop && emptyBucket && scoopTicks < SCOOP_TICKS ? Step.SCOOP : Step.BREAK;
    }

    private static boolean waterAt(AltoClef mod, BlockPos pos) {
        var fluid = mod.getWorld().getFluidState(pos);
        return fluid.is(FluidTags.WATER) && fluid.isSource();
    }

    private static boolean dryAndClear(AltoClef mod, BlockPos pos) {
        if (!mod.getWorld().getBlockState(pos.above()).canBeReplaced()) return false;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-CLEAR_ROUND, 0, -CLEAR_ROUND), pos.offset(CLEAR_ROUND, 1, CLEAR_ROUND))) {
            BlockState state = mod.getWorld().getBlockState(p);
            if (!state.getFluidState().isEmpty() || !state.canBeReplaced() && state.getCollisionShape(mod.getWorld(), p).isEmpty()) return false;
        }
        return true;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        var storage = mod.getItemStorage();
        if (isInWrongDimension(mod)) {
            setDebugState("To where water can be poured");
            return getToCorrectDimensionTask(mod);
        }
        int held = storage.getItemCount(_concrete);
        if (_placer != null) {
            boolean placed = _placer.isFinished(mod);
            if (!placed && storage.getItemCount(_powder) > 0) {
                setDebugState("Putting down the powder");
                return _placer;
            }
            if (placed) {
                _placed = _placer.getPlaced();
                _scoopTicks = 0;
            } else {
                dropChild(mod);
            }
            _placer = null;
            _waitingForDrop = false;
        }
        if (_placed != null && mod.getBlockTracker().unreachable(_placed)) {
            _placed = null;
        }
        if (_placed != null) {
            BlockState state = mod.getWorld().getBlockState(_placed);
            BlockPos top = _placed.above();
            switch (step(state.is(_powderBlock), state.is(_concreteBlock), waterAt(mod, top), storage.hasItem(Items.BUCKET), _scoopTicks)) {
                case POUR -> {
                    _heldWhileStanding = held;
                    if (!storage.hasItem(Items.WATER_BUCKET)) {
                        setDebugState("Water for the powder");
                        return TaskCatalogue.getItemTask("water_bucket", 1);
                    }
                    setDebugState("Pouring water on the powder");
                    return new InteractWithBlockTask(new ItemTarget(Items.WATER_BUCKET, 1), Direction.UP, _placed, false);
                }
                case SCOOP -> {
                    _heldWhileStanding = held;
                    if (++_scoopTicks == SCOOP_TICKS) {
                        Debug.logInternal("concrete: the water at " + top.toShortString() + " would not go back into the bucket");
                    }
                    setDebugState("Taking the water back");
                    return new ClearLiquidTask(top);
                }
                case BREAK -> {
                    _heldWhileStanding = held;
                    _waitingForDrop = false;
                    if (!StorageHelper.miningRequirementMetInventory(mod, MiningRequirement.WOOD)) {
                        setDebugState("A pickaxe for the concrete");
                        return TaskCatalogue.getItemTask("wooden_pickaxe", 1);
                    }
                    setDebugState("Mining the concrete");
                    return new DestroyBlockTask(_placed);
                }
                default -> {
                    if (!_waitingForDrop) {
                        _waitingForDrop = true;
                        _dropWait.reset();
                    }
                    if (held <= _heldWhileStanding && !_dropWait.elapsed()) {
                        setDebugState("Waiting for the concrete to land in the bag");
                        return null;
                    }
                    _placed = null;
                    _waitingForDrop = false;
                }
            }
        }
        int owed = _targetCount - held;
        if (owed > 0 && storage.getItemCount(_powder) == 0) {
            setDebugState("Getting concrete powder");
            return TaskCatalogue.getItemTask(_powder, Math.min(owed, 64));
        }
        if (!storage.hasItem(Items.WATER_BUCKET)) {
            setDebugState("Water for the powder");
            return TaskCatalogue.getItemTask("water_bucket", 1);
        }
        // the old child goes first, or Task.tick keeps ticking it for the new placer (CollectStrippedBambooTask)
        dropChild(mod);
        _placer = new PlaceBlockNearbyTask(pos -> dryAndClear(mod, pos), _powderBlock);
        setDebugState("Putting down the powder");
        return _placer;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        if (_placer != null && _placer.getPlaced() != null) {
            _placed = _placer.getPlaced();
            _scoopTicks = 0;
            _waitingForDrop = false;
        }
        _placer = null;
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectConcreteTask task && task._targetCount == _targetCount && task._concrete == _concrete;
    }

    @Override
    protected String toHudString() {
        return "Setting concrete";
    }

    @Override
    protected String toDebugStringName() {
        return "Collect " + _concrete;
    }
}
