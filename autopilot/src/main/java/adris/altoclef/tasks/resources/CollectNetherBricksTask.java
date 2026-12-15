package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.CraftInInventoryTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.container.HomeSmeltTask;
import adris.altoclef.tasks.container.PickupFromContainerTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.CraftingRecipe;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.RecipeTarget;
import adris.altoclef.util.helpers.BaseGuard;
import adris.altoclef.util.helpers.BricksHome;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class CollectNetherBricksTask extends ResourceTask {

    private final int _count;
    // (Tuning bricks_home) decided once at the task's first start: the bed of the base the order is fetched from (BaseGuard's box,
    // which the buddy sets at the order's start) with the switch on, else null and the order runs the way it always did
    private boolean _decided;
    private BlockPos _bed;
    // (bricks_home) the smelt at home, the bricks it was made for, whether it has begun, and the step last said
    private HomeSmeltTask _smelt;
    private int _smeltFor = -1;
    private boolean _smelting;
    private BricksHome.Step _step;

    public CollectNetherBricksTask(int count) {
        super(Items.NETHER_BRICKS, count);
        _count = count;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(Blocks.NETHER_BRICKS);
        if (!_decided) {
            _decided = true;
            BaseGuard.Box box = BaseGuard.box();
            if (box != null && BricksHome.on()) {
                _bed = new BlockPos(box.x(), box.y(), box.z());
                Debug.logInternal("nether bricks: " + _count + " from the base at " + _bed.toShortString()
                        + ": netherrack from the nether, the smelt in the base's furnaces (bricks_home)");
            }
        }
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {

        if (_bed != null) {
            return homeTick(mod);
        }

        /*
         * If we find nether bricks, mine them.
         *
         * Otherwise craft them from the "nether_brick" item.
         */

        if (mod.getBlockTracker().anyFound(Blocks.NETHER_BRICKS)) {
            return new MineAndCollectTask(Items.NETHER_BRICKS, _count, new Block[]{Blocks.NETHER_BRICKS}, MiningRequirement.WOOD);
        }

        return craft();
    }

    private Task craft() {
        ItemTarget b = new ItemTarget(Items.NETHER_BRICK, 1);
        return new CraftInInventoryTask(new RecipeTarget(Items.NETHER_BRICKS, _count, CraftingRecipe.newShapedRecipe("nether_brick", new ItemTarget[]{b, b, b, b}, 1)));
    }

    // (Tuning bricks_home, a rule of 1 Dec 2026, on) the order from a base (BricksHome has the steps): blocks in view in the nether
    // mined; the netherrack dug in the nether by the base's portal and kept the whole way home; the smelt only by the base's bed,
    // in its furnaces (HomeSmeltTask); the bricks crafted into blocks in the inventory's grid
    private Task homeTick(AltoClef mod) {
        // (1 Dec 2026) the bag with the 2x2 grid and the cursor: the craft drags the bricks into the grid, and counted without it
        // the bag held 72 of 128, the step went to the nether, the grid was emptied, the step was the craft again: 8 minutes of
        // that loop till the stall clock in both of the steen5 smoke's runs
        int blocks = mod.getItemStorage().getItemCount(Items.NETHER_BRICKS);
        int bricks = mod.getItemStorage().getItemCount(Items.NETHER_BRICK);
        int rack = mod.getItemStorage().getItemCountInventoryOnly(Items.NETHERRACK);
        boolean hold = BricksHome.hold();
        int inFurnaces = HomeSmeltTask.heldNear(mod, _bed, BricksHome.furnaceReach(hold), Items.NETHERRACK, Items.NETHER_BRICK);
        Dimension dim = WorldHelper.getCurrentDimension();
        boolean overworld = dim == Dimension.OVERWORLD;
        boolean nether = dim == Dimension.NETHER;
        Vec3 me = mod.getPlayer().position();
        double bedDistance = overworld ? Math.sqrt(_bed.distToCenterSqr(me)) : Double.POSITIVE_INFINITY;
        // in view: within BRICKS_IN_VIEW of the buddy, in the nether (in the overworld a nether brick block is a player's build)
        boolean inView = nether && mod.getBlockTracker().getNearestTracking(me,
                p -> BricksHome.inView(Math.sqrt(p.distToCenterSqr(me))), Blocks.NETHER_BRICKS).isPresent();
        int need = BricksHome.bricksNeed(_count, blocks);
        int rackShort = BricksHome.netherrackShort(_count, blocks, bricks, inFurnaces, rack);
        // the base's chests first: nether bricks (the item), then netherrack, by the container tracker's last look
        Item stockItem = null;
        Optional<BlockPos> stock = Optional.empty();
        if (overworld && rackShort > 0) {
            stock = HomeSmeltTask.chestNear(mod, _bed, Items.NETHER_BRICK);
            stockItem = Items.NETHER_BRICK;
            if (stock.isEmpty()) {
                stock = HomeSmeltTask.chestNear(mod, _bed, Items.NETHERRACK);
                stockItem = Items.NETHERRACK;
            }
        }
        BricksHome.Step step = BricksHome.step(_count, blocks, bricks, rack, inFurnaces, BricksHome.where(overworld, nether),
                bedDistance, _smelting, inView, stock.isPresent(), hold);
        // the netherrack and the bricks kept up to the need on this task's own level, under all it runs (the walk home through the
        // portal too): the movements build with what is held above it, and the buddy's full-bag throw spares what is protected.
        // without it the junk rule kept 64 netherrack of the 128
        if (behaviourLevel() != null) {
            Map<Item, Integer> keep = new HashMap<>();
            keep.put(Items.NETHERRACK, BricksHome.netherrackNeed(_count, blocks, bricks, inFurnaces));
            keep.put(Items.NETHER_BRICK, need);
            mod.getBehaviour().reserveProtectedItems(behaviourLevel(), keep);
        }
        _smelting = step == BricksHome.Step.SMELT;
        if (step != _step) {
            _step = step;
            Debug.logInternal("nether bricks: " + step.name().toLowerCase(Locale.ROOT) + " (" + blocks + " of " + _count + " blocks, "
                    + bricks + " bricks, " + rack + " netherrack in the bag, " + inFurnaces + " in the base's furnaces, "
                    + (overworld ? Math.round(bedDistance) + " blocks from the bed" : dim.name().toLowerCase(Locale.ROOT)) + ") (bricks_home)");
        }
        switch (step) {
            case DONE -> {
                return null;
            }
            case CRAFT -> {
                setDebugState("Crafting the bricks into blocks");
                return craft();
            }
            case MINE_BLOCKS -> {
                setDebugState("Mining the nether bricks in view");
                return new MineAndCollectTask(Items.NETHER_BRICKS, _count, new Block[]{Blocks.NETHER_BRICKS}, MiningRequirement.WOOD);
            }
            case STOCK -> {
                setDebugState("Taking " + (stockItem == Items.NETHER_BRICK ? "nether bricks" : "netherrack") + " from the base's chest");
                int want = stockItem == Items.NETHER_BRICK ? need : rack + rackShort;
                return new PickupFromContainerTask(stock.get(), new ItemTarget(stockItem, want));
            }
            case TO_NETHER -> {
                setDebugState("To the nether for " + rackShort + " netherrack");
                return new DefaultGoToDimensionTask(Dimension.NETHER);
            }
            case DIG -> {
                setDebugState("Digging " + rackShort + " netherrack");
                return TaskCatalogue.getItemTask(Items.NETHERRACK, rack + rackShort);
            }
            case HOME -> {
                setDebugState("Home with the netherrack");
                return new DefaultGoToDimensionTask(Dimension.OVERWORLD);
            }
            case TO_BED -> {
                setDebugState("To the base's bed for the smelt");
                return new GetWithinRangeOfBlockTask(_bed, 3);
            }
            default -> {
                if (_smelt == null || _smeltFor != need) {
                    _smelt = new HomeSmeltTask(Items.NETHER_BRICK, new Item[]{Items.NETHERRACK}, need, _bed);
                    _smeltFor = need;
                }
                setDebugState("Smelting at home");
                return _smelt;
            }
        }
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.NETHER_BRICKS);
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectNetherBricksTask;
    }

    @Override
    protected String toDebugStringName() {
        return "Collecting " + _count + " nether bricks.";
    }
}
