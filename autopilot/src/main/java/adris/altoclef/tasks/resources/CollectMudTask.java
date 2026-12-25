package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.construction.PlaceBlockNearbyTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.PotionHelper;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Mud: it lies about in mangrove swamps alone, and a water bottle emptied on dirt makes it anywhere. A bottle is filled first, so the
 * dirt goes down beside the water, then the bottle is emptied on it and the mud dug, one block after the other.
 */
public class CollectMudTask extends ResourceTask {

    enum Step {NONE, POUR, WAIT, BREAK}

    private static final double DROP_WAIT_SECONDS = 2;
    // a bottle was emptied and the block is still dirt: the server's answer is on its way. a click on the mud itself would drink the next one
    static final int POUR_WAIT_TICKS = 20;
    // no bottle emptied on the block for this long: another place. on a slope the dirt went down two over the feet with no way up to its
    // top, and the click tried for 90 s, twice (realfort-modderplant-proef run 14)
    static final int POUR_TRY_TICKS = 300;

    private final int _targetCount;
    private final TimerGame _dropWait = new TimerGame(DROP_WAIT_SECONDS);
    private PlaceBlockNearbyTask _placer;
    private BlockPos _placed;
    private int _heldWhileStanding;
    private boolean _waitingForDrop;
    private int _waterBefore = -1;
    private int _pourWait;
    private int _pourTicks;

    public CollectMudTask(int count) {
        super(new ItemTarget(Items.MUD, count));
        _targetCount = count;
    }

    // what the block that was put down asks for
    static Step step(boolean dirt, boolean mud, int waitTicks) {
        if (mud) return Step.BREAK;
        if (!dirt) return Step.NONE;
        return waitTicks > 0 ? Step.WAIT : Step.POUR;
    }

    // the top of a block put down there can be clicked from where the buddy stands: no higher than the feet, and not down a hole
    static boolean topInReach(int y, int feetY) {
        return y <= feetY && y >= feetY - 2;
    }

    // the slot (0 to 35) of a water bottle, -1 for none: any other potion is the same item, and a click with it on dirt drinks it
    private static int waterSlot(AltoClef mod) {
        var inventory = mod.getPlayer().getInventory();
        for (int i = 0; i < 36; i++) {
            if (PotionHelper.is(inventory.getItem(i), Potions.WATER)) return i;
        }
        return -1;
    }

    private static boolean dry(AltoClef mod, BlockPos pos) {
        BlockState at = mod.getWorld().getBlockState(pos);
        BlockState above = mod.getWorld().getBlockState(pos.above());
        return at.getFluidState().isEmpty() && above.canBeReplaced() && above.getFluidState().isEmpty();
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
            setDebugState("To where there is water");
            return getToCorrectDimensionTask(mod);
        }
        int held = storage.getItemCount(Items.MUD);
        int water = PotionHelper.count(mod, Potions.WATER);
        if (_placer != null) {
            boolean placed = _placer.isFinished(mod);
            if (!placed && storage.getItemCount(Items.DIRT) > 0) {
                setDebugState("Putting down the dirt");
                return _placer;
            }
            if (placed) {
                _placed = _placer.getPlaced();
                _waterBefore = -1;
                _pourWait = 0;
                _pourTicks = 0;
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
            if (_waterBefore > water) {
                _pourWait = POUR_WAIT_TICKS;
                _pourTicks = 0;
            } else if (_pourWait > 0) {
                _pourWait--;
            }
            _waterBefore = water;
            switch (step(state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK), state.is(Blocks.MUD), _pourWait)) {
                case WAIT -> {
                    _heldWhileStanding = held;
                    setDebugState("Waiting for the mud");
                    return null;
                }
                case POUR -> {
                    _heldWhileStanding = held;
                    if (water == 0) {
                        setDebugState("Water for the dirt");
                        return TaskCatalogue.getItemTask("water_bottle", 1);
                    }
                    if (state.is(Blocks.GRASS_BLOCK)) {
                        // grass has crept over it, and grass takes no water: dug and put down again
                        setDebugState("Digging the dirt up again");
                        return new DestroyBlockTask(_placed);
                    }
                    if (++_pourTicks > POUR_TRY_TICKS) {
                        Debug.logInternal("mud: no bottle emptied on the dirt at " + _placed.toShortString() + " in " + POUR_TRY_TICKS / 20 + " s, another place");
                        _placed = null;
                        _pourTicks = 0;
                        break;
                    }
                    int slot = waterSlot(mod);
                    if (slot >= 0 && !PotionHelper.is(mod.getPlayer().getMainHandItem(), Potions.WATER)) {
                        mod.getSlotHandler().forceEquipSlot(Slot.getFromCurrentScreenInventory(slot));
                    }
                    setDebugState("Emptying a water bottle on the dirt");
                    return new InteractWithBlockTask(new ItemTarget(Items.POTION, 1), Direction.UP, _placed, false).onlyWith();
                }
                case BREAK -> {
                    _heldWhileStanding = held;
                    _waitingForDrop = false;
                    setDebugState("Digging the mud");
                    return new DestroyBlockTask(_placed);
                }
                default -> {
                    if (!_waitingForDrop) {
                        _waitingForDrop = true;
                        _dropWait.reset();
                    }
                    if (held <= _heldWhileStanding && !_dropWait.elapsed()) {
                        setDebugState("Waiting for the mud to land in the bag");
                        return null;
                    }
                    _placed = null;
                    _waitingForDrop = false;
                }
            }
        }
        int owed = _targetCount - held;
        if (owed > 0 && storage.getItemCount(Items.DIRT) == 0) {
            setDebugState("Getting dirt");
            return TaskCatalogue.getItemTask("dirt", Math.min(owed, 64));
        }
        if (water == 0) {
            setDebugState("Water for the dirt");
            // every bottle at hand in one go
            return TaskCatalogue.getItemTask("water_bottle", Math.max(1, Math.min(owed, storage.getItemCount(Items.GLASS_BOTTLE))));
        }
        // the old child goes first, or Task.tick keeps ticking it for the new placer (CollectStrippedBambooTask)
        dropChild(mod);
        _placer = new PlaceBlockNearbyTask(pos -> dry(mod, pos) && topInReach(pos.getY(), mod.getPlayer().blockPosition().getY()), Blocks.DIRT);
        setDebugState("Putting down the dirt");
        return _placer;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        if (_placer != null && _placer.getPlaced() != null) {
            _placed = _placer.getPlaced();
            _waitingForDrop = false;
            _waterBefore = -1;
            _pourWait = 0;
            _pourTicks = 0;
        }
        _placer = null;
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectMudTask task && task._targetCount == _targetCount;
    }

    @Override
    protected String toHudString() {
        return "Making mud";
    }

    @Override
    protected String toDebugStringName() {
        return "Collect mud";
    }
}
