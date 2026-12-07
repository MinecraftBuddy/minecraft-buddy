package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.speedrun.gamer.Respawn;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.CraftingRecipe;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.WorldHelper;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public class CollectBedTask extends CraftWithMatchingWoolTask {

    public static final Block[] BEDS = ItemHelper.itemsToBlocks(ItemHelper.BED);

    // beds in the world further than this are left alone and one is crafted (the buddy's fork)
    private static final double BED_REACH = 64;
    // (Tuning world_bed_level) the most a bed in the world may lie above or below the feet to be taken
    private static final double BED_DY = 8;

    private final ItemTarget _visualBedTarget;
    // (Tuning bed_own_colour, a fix of 7 Dec 2026, on) the beds this task takes from the world: its own ones. a blue bed order
    // went after the base's red bed in a chest and the wool's sheep in turn, once a second for 40 game minutes, standing still:
    // 9 of 9 dyed bed orders of the final sweep (lime_bed, blue_bed, mc-test1 wideo2-mc1 run 43); off, any bed as before
    private final Item[] _beds;
    private final Block[] _bedBlocks;

    public CollectBedTask(Item[] beds, ItemTarget wool, int count) {
        // Top 3 are wool, must be the same.
        super(new ItemTarget(beds, count), colorfulItems -> colorfulItems.wool, colorfulItems -> colorfulItems.bed, createBedRecipe(wool), new boolean[]{true, true, true, false, false, false, false, false, false});
        _visualBedTarget = new ItemTarget(beds, count);
        _beds = beds;
        _bedBlocks = ItemHelper.itemsToBlocks(beds);
    }

    // the bed items and blocks taken from the world: the task's own with the switch on, any bed otherwise
    private Item[] takenBeds() {
        return ownColourOn() ? _beds : ItemHelper.BED;
    }

    private Block[] takenBedBlocks() {
        return ownColourOn() ? _bedBlocks : BEDS;
    }

    static boolean ownColourOn() {
        return adris.altoclef.util.helpers.Tuning.get("bed_own_colour", 0) > 0;
    }

    public CollectBedTask(Item bed, String woolCatalogueName, int count) {
        this(new Item[]{bed}, new ItemTarget(woolCatalogueName, 1), count);
    }

    public CollectBedTask(int count) {
        this(ItemHelper.BED, TaskCatalogue.getItemTarget("wool", 1), count);
    }

    static CraftingRecipe createBedRecipe(ItemTarget wool) {
        ItemTarget w = wool;
        ItemTarget p = TaskCatalogue.getItemTarget("planks", 1);
        return CraftingRecipe.newShapedRecipe(new ItemTarget[]{w, w, w, p, p, p, null, null, null}, 1);
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        super.onResourceStart(mod);
        mod.getBlockTracker().trackBlock(takenBedBlocks());
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        super.onResourceStop(mod, interruptTask);
        mod.getBlockTracker().stopTracking(takenBedBlocks());
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // Break beds from the world if possible, that would be pretty fast.
        Block[] copperBlocks = ItemHelper.itemsToBlocks(ItemHelper.COPPER_BLOCKS);
        // the bed we respawn at is not for the taking, however close it is
        // (the buddy's fork: and only a bed within BED_REACH. one 190 blocks off at y -22 had the task go after it and after the
        // wool in turn, every second for the eight game minutes of the kit step, and no bed came, the runner, 2 Nov 2026, attempt 60)
        var me = mod.getPlayer().position();
        // (Tuning world_bed_level, a fix of 18 Nov 2026, on) and only one within BED_DY of the feet' height: a bed at y -16 had an
        // unarmoured buddy dig straight down from y 77 into a cave, where a creeper killed it 8 minutes into a heel run
        boolean level = adris.altoclef.util.helpers.Tuning.get("world_bed_level", 0) > 0;
        Predicate<BlockPos> notSpawn = pos -> !Respawn.isSpawnBed(pos.getX(), pos.getY(), pos.getZ()) && pos.closerToCenterThan(me, BED_REACH)
                && (!level || Math.abs(pos.getY() - me.y) <= BED_DY);
        Optional<BlockPos> nearestBed = mod.getBlockTracker().getNearestTracking(notSpawn, takenBedBlocks());
        if (nearestBed.isPresent() && WorldHelper.canBreak(mod, nearestBed.get())) {
            for (Block CopperBlock : copperBlocks) {
                Block blockBelow = mod.getWorld().getBlockState(nearestBed.get().below()).getBlock();
                if (blockBelow == CopperBlock) {
                    Debug.logMessage("Blacklisting bed in trial chambers.");
                    mod.getBlockTracker().requestBlockUnreachable(nearestBed.get(), 0);
                }
            }
            // Failure + blacklisting is encapsulated within THIS task)
            return new MineAndCollectTask(new ItemTarget(takenBeds()), takenBedBlocks(), MiningRequirement.HAND).onlyWhere(notSpawn);
        }
        return super.onResourceTick(mod);
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof CollectBedTask task) {
            return task._visualBedTarget.equals(_visualBedTarget);
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Crafting " + HudText.items(_visualBedTarget);
    }

    @Override
    protected String toDebugStringName() {
        return "Crafting bed: " + _visualBedTarget;
    }
}
