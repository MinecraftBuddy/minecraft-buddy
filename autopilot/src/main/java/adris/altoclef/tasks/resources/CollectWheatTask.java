package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.CraftingRecipe;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.CropRules;
import adris.altoclef.util.helpers.WheatField;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public class CollectWheatTask extends ResourceTask {

    private final int _count;
    // (Tuning wheat_field) read once at the task's start, so one task runs one way from its start to its end
    private boolean _fieldOn;
    // whether ripe wheat is known, looked at once a second
    private boolean _ripeKnown;
    private long _ripeLookAt = Long.MIN_VALUE;
    private WheatFieldTask _field;

    public CollectWheatTask(int targetCount) {
        super(Items.WHEAT, targetCount);
        _count = targetCount;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(Blocks.HAY_BLOCK);
        _fieldOn = WheatField.on();
        if (_fieldOn) {
            // (wheat_field) the wheat blocks known, for the field's trigger; and on this task's own level, under every task it
            // runs (the field's, the pickup of its drops), the walk keeps off the field's rows and its soil is never broken
            mod.getBlockTracker().trackBlock(Blocks.WHEAT);
            mod.getBehaviour().avoidWalkingThrough(pos -> WheatField.ORDER.keepsOff(pos.getX(), pos.getY(), pos.getZ()));
            mod.getBehaviour().avoidBlockBreaking(pos -> WheatField.ORDER.noBreak(pos.getX(), pos.getY(), pos.getZ()));
        }
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // We may have enough hay blocks to meet our needs.
        int potentialCount = mod.getItemStorage().getItemCount(Items.WHEAT) + 9 * mod.getItemStorage().getItemCount(Items.HAY_BLOCK);
        if (potentialCount >= _count) {
            setDebugState("Crafting wheat");
            return new CraftInInventoryTask(new RecipeTarget(Items.WHEAT, _count, CraftingRecipe.newShapedRecipe("wheat", new ItemTarget[]{new ItemTarget(Items.HAY_BLOCK, 1), null, null, null}, 9)));
        }
        // (Tuning base_grounds) a bale the base's guard keeps is no source, as in CollectHayBlockTask: the mine task would find
        // nothing it may take, and the order neither looked for wheat nor for another village (19 Dec 2026)
        if (mod.getBlockTracker().anyFound(p -> !mod.getExtraBaritoneSettings().shouldAvoidBreaking(p), Blocks.HAY_BLOCK) || mod.getEntityTracker().itemDropped(Items.HAY_BLOCK)) {
            return new MineAndCollectTask(Items.HAY_BLOCK, 99999999, new Block[]{Blocks.HAY_BLOCK}, MiningRequirement.HAND);
        }
        // (wheat_field) no ripe wheat and no hay for long enough: a field of the buddy's own
        if (_fieldOn) {
            Task field = fieldTick(mod);
            if (field != null || WheatField.ORDER.gaveUp()) return field;
        }
        // Collect wheat
        return new CollectCropTask(new ItemTarget(Items.WHEAT, _count), new Block[]{Blocks.WHEAT}, Items.WHEAT_SEEDS);
    }

    // (wheat_field) the field once it has begun in this order, or its trigger: AFTER_TICKS of this task with no ripe wheat block
    // known (hay is taken above), in the overworld. null leaves the crop task as before
    private Task fieldTick(AltoClef mod) {
        WheatField.Order o = WheatField.ORDER;
        if (o.gaveUp()) {
            setDebugState("Given up: the order ends");
            return null;
        }
        if (mod.getWorld() == null || mod.getPlayer() == null) return null;
        long now = mod.getWorld().getGameTime();
        if (!o.started()) {
            if (WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) return null;
            if (_ripeLookAt == Long.MIN_VALUE || now - _ripeLookAt >= 20 || now < _ripeLookAt) {
                _ripeLookAt = now;
                _ripeKnown = mod.getBlockTracker().anyFound(pos -> mod.getChunkTracker().isChunkLoaded(pos) && WorldHelper.canReach(mod, pos)
                        && CropRules.ripe(mod.getWorld().getBlockState(pos)), Blocks.WHEAT);
            }
            o.dryTick(now, _ripeKnown);
            if (!o.shouldStart(_ripeKnown, false)) return null;
            int wheat = mod.getItemStorage().getItemCount(Items.WHEAT);
            int seeds = mod.getItemStorage().getItemCount(Items.WHEAT_SEEDS);
            o.start(now, _count - wheat, seeds);
            Debug.logInternal("wheat field: begun after " + o.dry() / 1200 + " game minutes with no ripe wheat or hay known: " + wheat
                    + " of " + _count + " wheat, " + seeds + " seeds, " + o.seedTarget() + " wanted (" + WheatField.SWITCH + ")");
        }
        if (_field == null) _field = new WheatFieldTask(_count);
        return _field;
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        if (super.isFinished(mod)) return true;
        // (wheat_field) a give-up nobody took (a #get with no buddy to end the order) ends the task; its reason stays
        return _fieldOn && mod.getWorld() != null && WheatField.ORDER.untaken(mod.getWorld().getGameTime());
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.HAY_BLOCK);
        if (_fieldOn) mod.getBlockTracker().stopTracking(Blocks.WHEAT);
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectWheatTask;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " wheat.";
    }

}
