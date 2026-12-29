package adris.altoclef.tasks.container;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.slot.MoveItemToSlotFromInventoryTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.CraftMath;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.Stonecut;
import adris.altoclef.util.slots.StonecutterSlot;
import adris.altoclef.util.time.TimerGame;
import baritone.Baritone;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Blocks;

/**
 * Makes an item at a stonecutter ({@link Stonecut}): the blocks first, then the stonecutter (one that stands near, else its own),
 * the blocks in, the item chosen, the result out. An order the bag can already craft whole at the table is crafted there.
 */
public class StonecutTask extends ResourceTask {

    // two stone smelts and an ingot are the price of an own one: a longer walk to a mason's than this is not worth it
    private static final double REACH = 48;

    private final Item _output;
    private final int _count;
    private final ItemTarget _input;
    private final Stonecut.Cut _cut;
    private final RecipeTarget _craft;
    private final Supplier<ResourceTask> _table;
    private final Task _inner = new AtStonecutter();
    private Task _tableTask;
    private boolean _asked;

    public StonecutTask(Item output, int count, Stonecut.Cut cut, RecipeTarget craft, Supplier<ResourceTask> table) {
        super(output, count);
        _output = output;
        _count = count;
        _cut = cut;
        _input = new ItemTarget(cut.input(), 1);
        _craft = craft;
        _table = table;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        _asked = false;
        _tableTask = null;
    }

    // still to cut, in blocks: the result slot shows what a cut would give, it is not made yet, so only the bag counts
    private int blocksOwed(AltoClef mod) {
        return _cut.blocks(_count, mod.getItemStorage().getItemCountInventoryOnly(_output));
    }

    private int blocksIn(AltoClef mod) {
        if (!(mod.getPlayer().containerMenu instanceof StonecutterMenu)) return 0;
        ItemStack in = StorageHelper.getItemStackInSlot(StonecutterSlot.INPUT_SLOT);
        return _input.matches(in.getItem()) ? in.getCount() : 0;
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (!_asked) {
            _asked = true;
            int crafts = CraftMath.craftsStillOwed(_count, mod.getItemStorage().getItemCountInventoryOnly(_output), _craft.getRecipe().outputCount());
            if (crafts > 0 && StorageHelper.craftsPossible(mod, _craft.getRecipe(), crafts) >= crafts) {
                _tableTask = _table.get();
            } else {
                Debug.logInternal("stonecut: " + _count + " " + _output.getDescriptionId() + " from " + blocksOwed(mod) + " " + _cut.input()
                        + " at a stonecutter (copper_stonecut)");
            }
        }
        if (_tableTask != null) return _tableTask;
        int owed = blocksOwed(mod);
        if (mod.getItemStorage().getItemCountInventoryOnly(_input.getMatches()) + blocksIn(mod) < owed) {
            setDebugState("Getting the blocks to cut");
            return TaskCatalogue.getItemTask(_cut.input(), owed);
        }
        setDebugState("Cutting...");
        return _inner;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof StonecutTask task && task._output == _output && task._count == _count;
    }

    @Override
    protected String toHudString() {
        return "Cutting " + HudText.items(new ItemTarget(_output, _count));
    }

    @Override
    protected String toDebugStringName() {
        return "Cutting " + _cut.input() + " -> " + _output.getDescriptionId() + " x" + _count;
    }

    private class AtStonecutter extends DoStuffInContainerTask {

        private final TimerGame _pace = new TimerGame(0);

        AtStonecutter() {
            super(Blocks.STONECUTTER, new ItemTarget("stonecutter"));
        }

        @Override
        protected String toHudString() {
            return StonecutTask.this.toHudString();
        }

        @Override
        protected boolean isSubTaskEqual(DoStuffInContainerTask other) {
            return true;
        }

        @Override
        protected boolean isContainerOpen(AltoClef mod) {
            return mod.getPlayer().containerMenu instanceof StonecutterMenu;
        }

        @Override
        protected double worldReach() {
            return REACH;
        }

        @Override
        protected Task containerSubTask(AltoClef mod) {
            int owed = blocksOwed(mod);
            // (before the pace: the move is a task of its own and has to stay the child until it is through)
            ItemStack in = StorageHelper.getItemStackInSlot(StonecutterSlot.INPUT_SLOT);
            if ((in.isEmpty() || _input.matches(in.getItem())) && in.getCount() < Math.min(owed, in.isEmpty() ? 64 : in.getMaxStackSize())) {
                return new MoveItemToSlotFromInventoryTask(new ItemTarget(_input, Math.min(owed, 64)), StonecutterSlot.INPUT_SLOT);
            }
            _pace.setInterval(Baritone.settings().altoContainerItemMoveDelay.value);
            if (!_pace.elapsed()) return null;
            _pace.reset();
            if (!in.isEmpty() && !_input.matches(in.getItem())) {
                // someone's block was left in it
                mod.getSlotHandler().clickSlot(StonecutterSlot.INPUT_SLOT, 0, ContainerInput.QUICK_MOVE);
                return null;
            }
            StonecutterMenu menu = (StonecutterMenu) mod.getPlayer().containerMenu;
            int choice = choiceOf(mod, menu);
            if (choice < 0) {
                setDebugState("Waiting for the stonecutter's choices");
                return null;
            }
            if (menu.getSelectedRecipeIndex() != choice) {
                if (menu.clickMenuButton(mod.getPlayer(), choice)) {
                    Minecraft.getInstance().gameMode.handleInventoryButtonClick(menu.containerId, choice);
                }
                return null;
            }
            if (StorageHelper.getItemStackInSlot(StonecutterSlot.OUTPUT_SLOT).is(_output)) {
                mod.getSlotHandler().clickSlot(StonecutterSlot.OUTPUT_SLOT, 0, ContainerInput.QUICK_MOVE);
            }
            return null;
        }

        // which of the choices on the screen makes our item, -1 while there is none
        private int choiceOf(AltoClef mod, StonecutterMenu menu) {
            var context = SlotDisplayContext.fromLevel(mod.getWorld());
            var entries = menu.getVisibleRecipes().entries();
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).recipe().optionDisplay().resolveForFirstStack(context).is(_output)) return i;
            }
            return -1;
        }
    }
}
