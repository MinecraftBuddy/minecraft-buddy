package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.slot.EnsureFreeInventorySlotTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.storage.ContainerCache;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.slots.FurnaceSlot;
import adris.altoclef.util.slots.Slot;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public class PickupFromContainerTask extends AbstractDoToStorageContainerTask {

    private final BlockPos _targetContainer;
    private final ItemTarget[] _targets;

    private final EnsureFreeInventorySlotTask _freeInventoryTask = new EnsureFreeInventorySlotTask();

    public PickupFromContainerTask(BlockPos targetContainer, ItemTarget... targets) {
        _targets = targets;
        _targetContainer = targetContainer;
    }

    // only stacks this says yes to are taken and counted (a potion of one kind: the item alone is a water bottle as well);
    // null for every stack of the targets' items
    private java.util.function.Predicate<ItemStack> _only;

    public PickupFromContainerTask only(java.util.function.Predicate<ItemStack> only) {
        _only = only;
        return this;
    }

    private boolean takes(ItemStack stack) {
        return _only == null || _only.test(stack);
    }

    // with _only: the player's 36 slots and the offhand, the stacks of the target's items it says yes to
    private int countOnly(AltoClef mod, ItemTarget target) {
        var inv = mod.getPlayer().getInventory();
        List<ItemStack> stacks = new java.util.ArrayList<>(37);
        for (int i = 0; i < 36; i++) stacks.add(inv.getItem(i));
        stacks.add(mod.getPlayer().getOffhandItem());
        return counted(stacks, stack -> target.matches(stack.getItem()), _only, ItemStack::isEmpty, ItemStack::getCount);
    }

    // the count of the stacks that are of the target's items and that the filter says yes to. the filter alone is not enough:
    // the costly things' filter (Costly.KEEPS) says yes to nearly every stack, so the cobblestone and food in the bag counted
    // for an iron chestplate, every take with a costly thing switched off was over before it began, and the pass from a base
    // took nothing at all. pure, for the test
    static <S> int counted(Iterable<S> stacks, java.util.function.Predicate<S> ofTarget, java.util.function.Predicate<S> only,
                           java.util.function.Predicate<S> empty, java.util.function.ToIntFunction<S> count) {
        int n = 0;
        for (S s : stacks) if (!empty.test(s) && ofTarget.test(s) && only.test(s)) n += count.applyAsInt(s);
        return n;
    }

    public static Optional<Slot> getBestSlotToTransfer(AltoClef mod, ItemTarget itemToMove, int currentItemQuantity, List<Slot> grabPotentials, Function<ItemStack, Boolean> canStackFit) {
        Slot bestPotential = null;
        int leftNeeded = itemToMove.getTargetCount() - currentItemQuantity;
        for (Slot slot : grabPotentials) {
            ItemStack stack = StorageHelper.getItemStackInSlot(slot);
            if (itemToMove.matches(stack.getItem())) {
                if (bestPotential == null) {
                    bestPotential = slot;
                    continue;
                }
                ItemStack currBest = StorageHelper.getItemStackInSlot(bestPotential);
                int overshoot = stack.getCount() - leftNeeded;
                int currBestOverhoot = currBest.getCount() - leftNeeded;
                boolean canFit = canStackFit.apply(stack);
                boolean currBestCanFit = canStackFit.apply(currBest);
                // Prioritize "fitting" in our inventory.
                if (canFit || !currBestCanFit) {
                    if (overshoot < 0) {
                        // Prioritize highest that goes under, then lowest that goes over.
                        if (currBestOverhoot > 0 || overshoot > currBestOverhoot)
                            bestPotential = slot;
                    } else if (overshoot > 0) {
                        // Prioritize the smaller overshoot.
                        if (overshoot < currBestOverhoot)
                            bestPotential = slot;
                    } else if (currBestOverhoot != 0) {
                        // We have a "perfect" fit.
                        bestPotential = slot;
                    }
                }
            }
        }
        return Optional.ofNullable(bestPotential);
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof PickupFromContainerTask task) {
            return Objects.equals(_targetContainer, task._targetContainer) && Arrays.equals(_targets, task._targets) && _only == task._only;
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Taking " + HudText.some(_targets) + " from " + (isChest() ? "a chest" : "a container");
    }

    @Override
    protected String toDebugString() {
        return "Picking up from container at (" + _targetContainer.toShortString() + "): " + Arrays.toString(_targets);
    }

    // unloaded chunks read as air, which we'd rather call a chest than "a container"
    private boolean isChest() {
        try {
            Level level = Minecraft.getInstance().level;
            if (level == null) return true;
            Block block = level.getBlockState(_targetContainer).getBlock();
            return block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST || block == Blocks.AIR;
        } catch (Throwable t) {
            return true;
        }
    }

    @Override
    protected Optional<BlockPos> getContainerTarget() {
        return Optional.of(_targetContainer);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        // Free inventory while we're doing it.
        if (_freeInventoryTask.isActive() && !_freeInventoryTask.isFinished(mod) && !mod.getItemStorage().hasEmptyInventorySlot()) {
            setDebugState("Freeing inventory.");
            return _freeInventoryTask;
        }
        return super.onTick(mod);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        if (_only != null) {
            for (ItemTarget target : _targets) if (countOnly(mod, target) < target.getTargetCount()) return false;
            return true;
        }
        return StorageHelper.itemTargetsMetInventoryNoCursor(mod, _targets);
    }

    @Override
    protected Task onContainerOpenSubtask(AltoClef mod, ContainerCache containerCache) {
        for (ItemTarget target : _targets) {
            // Go through each item
            int count = _only != null ? countOnly(mod, target) : mod.getItemStorage().getItemCountInventoryOnly(target.getMatches());
            if (_only == null && target.matches(StorageHelper.getItemStackInCursorSlot().getItem()))
                count -= StorageHelper.getItemStackInCursorSlot().getCount();
            if (count < target.getTargetCount()) {
                setDebugState("Collecting " + target);
                // Grab the item from the current chest that most closely matches our requirements
                List<Slot> potentials = mod.getItemStorage().getSlotsWithItemContainer(target.getMatches());
                if (_only != null) potentials = potentials.stream().filter(slot -> takes(StorageHelper.getItemStackInSlot(slot))).toList();

                // Pick the best slot to grab from.
                Optional<Slot> bestPotential = getBestSlotToTransfer(mod, target, count, potentials, stack -> mod.getItemStorage().getSlotThatCanFitInPlayerInventory(stack, false).isPresent());
                ItemStack cursorStack = StorageHelper.getItemStackInCursorSlot();
                if (!cursorStack.isEmpty()) {
                    Optional<Slot> fit = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursorStack, false);
                    if (fit.isPresent() && target.matches(cursorStack.getItem()) && takes(cursorStack)) {
                        mod.getSlotHandler().clickSlot(fit.get(), 0, ContainerInput.PICKUP);
                        return null;
                    }
                    // throw before the garbage click, same order as EnsureFreeCursorSlotTask. the other way round a cursor
                    // that is as much junk as the garbage pick (cobble on cobble) just trades places with it every tick
                    if (ItemHelper.canDropStack(mod, cursorStack)) {
                        mod.getSlotHandler().clickSlot(Slot.UNDEFINED, 0, ContainerInput.PICKUP);
                        return null;
                    }
                    Optional<Slot> toPlace = fit.or(() -> StorageHelper.getGarbageSlot(mod));
                    if (toPlace.isPresent()) {
                        mod.getSlotHandler().clickSlot(toPlace.get(), 0, ContainerInput.PICKUP);
                        return null;
                    }
                    // a full bag and a held stack: grabbing from the chest now would just swap the cursor with it every tick
                    setDebugState("Freeing inventory.");
                    return _freeInventoryTask;
                }
                if (bestPotential.isPresent()) {
                    // Just pick it up, it's now ours.
                    mod.getSlotHandler().clickSlot(bestPotential.get(), 0, ContainerInput.PICKUP);
                    return null;
                }
                setDebugState("SHOULD NOT HAPPEN! No valid items detected.");
            }
        }

        // We're done.
        setDebugState("Done");
        if (mod.getPlayer().containerMenu instanceof SmokerMenu || mod.getPlayer().containerMenu
                instanceof FurnaceMenu) {
            mod.getSlotHandler().clickSlot(FurnaceSlot.INPUT_SLOT_MATERIALS, 0, ContainerInput.PICKUP);
            return null;
        }
        return null;
    }
}
