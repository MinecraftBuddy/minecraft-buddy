package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.speedrun.gamer.tasks.CornerWallTask;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.AbstractDoToClosestObjectTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.movement.PickupDroppedItemTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.BanPolicy;
import adris.altoclef.trackers.Bans;
import adris.altoclef.trackers.EntityTracker;
import adris.altoclef.tasks.speedrun.gamer.RunState;
import adris.altoclef.tasks.speedrun.gamer.SmeltSurface;
import adris.altoclef.tasks.speedrun.gamer.tasks.NetherSweepPlanner;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.AntiXray;
import adris.altoclef.util.helpers.BuriedLogs;
import adris.altoclef.util.helpers.FloatingBlock;
import adris.altoclef.util.helpers.GameClock;
import baritone.Baritone;
import baritone.api.utils.Dimension;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.ItemPickupRules;
import adris.altoclef.util.helpers.KelpReach;
import adris.altoclef.util.helpers.LocalBlockSearch;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.HotbarTools;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.DropPatience;
import adris.altoclef.util.helpers.DropWatch;
import adris.altoclef.util.helpers.MineAnchor;
import adris.altoclef.util.helpers.MineStick;
import adris.altoclef.util.helpers.NoPathScope;
import adris.altoclef.util.helpers.PlacedByUs;
import adris.altoclef.util.helpers.StoneDigRank;
import adris.altoclef.util.helpers.StoneTunnel;
import adris.altoclef.util.helpers.TreeChop;
import adris.altoclef.util.helpers.TreeReach;
import adris.altoclef.util.helpers.TreeReachScan;
import adris.altoclef.util.helpers.TreeStrikes;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import net.minecraft.world.inventory.ContainerInput;
import adris.altoclef.util.slots.PlayerSlot;
import adris.altoclef.util.time.TimerGame;
import adris.altoclef.ui.HudText;
import java.util.*;
import net.minecraft.client.Minecraft;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class MineAndCollectTask extends ResourceTask {

    private final Block[] _blocksToMine;
    // the order wants what falls out of leaves (ToolPick.wantsLeafLoot), worked out at the first tick
    private Boolean _leafLoot;

    private final MiningRequirement _requirement;

    private final TimerGame _cursorStackTimer = new TimerGame(3);

    private final MineOrCollectTask _subtask;
    // (drown_ore_ban, a fault fix of 21 Dec 2026) the block the pursuit is after and the tick of it, for WorldSurvivalChain: the drown
    // escape leaves the target too, not only the block the path was breaking on the way to it (realfort-nooit2 run 56: the path broke
    // dirt over sand under water, the ban fell on the dirt, and the task went back for the same sand 36 times in half an hour)
    private static volatile BlockPos _targetNow;
    private static volatile int _targetAt = Integer.MIN_VALUE / 2;

    // the target of a pursuit that ticked within the last two seconds, or null
    public static BlockPos targetNow(int now) {
        // (the ticks count from the connection: after a reconnect an old target's tick lies ahead)
        return now >= _targetAt && now - _targetAt <= 40 ? _targetNow : null;
    }

    // the catalogue's ores, the ones CataloguedResourceTask is allowed to mine as one (see together)
    private boolean _ore;

    // a together task's ores and which of them each block counts for. null on every other task, which is the whole point:
    // a plain miner never looks at any of this
    private final List<Part> _parts;
    private final Map<Block, List<Part>> _partsOf;
    // what is still short, worked out once a tick (see refreshShort). the pick asks per tracked block, and an inventory
    // count per block per ore per tick adds up fast
    private int _shortAt = Integer.MIN_VALUE;
    private Set<Block> _wantedNow = new HashSet<>();
    private Block[] _shortBlocks = new Block[0];
    private ItemTarget[] _shortTargets = new ItemTarget[0];
    private MiningRequirement _requirementNow;

    // one ore of a together task: what we want out of it, the pick it takes, the blocks it comes out of
    record Part(ItemTarget target, MiningRequirement requirement, Block[] blocks) {
    }

    // blocks to build a tower with, dug by hand before the log that needs one (see dirtFirst)
    private Task _dirtTask;
    private int _dirtSince;
    private BlockPos _dirtLog;
    // how long the dirt trip gets, and how long a trip that got us nothing to place with keeps the high logs off the menu
    private static final int DIRT_PATIENCE_TICKS = 1200;
    private static final int DIRT_OFF_TICKS = 6000;
    // a tree we already dug for is not dug for again for this long
    private static final int DIRT_TREE_TICKS = 3600;

    public MineAndCollectTask(ItemTarget[] itemTargets, Block[] blocksToMine, MiningRequirement requirement) {
        this(itemTargets, blocksToMine, requirement, null);
    }

    private MineAndCollectTask(ItemTarget[] itemTargets, Block[] blocksToMine, MiningRequirement requirement, List<Part> parts) {
        super(itemTargets);
        _requirement = requirement;
        _blocksToMine = blocksToMine;
        _subtask = new MineOrCollectTask(_blocksToMine, _itemTargets);
        _parts = parts;
        _partsOf = parts == null ? null : partsOf(parts);
        _requirementNow = requirement;
        if (parts != null) {
            // a met ore's blocks stop being picks and its drops stop being worth a walk, or it eats the bag space the bill
            // planned for the others
            _subtask._only = this::wantedAt;
            _subtask._dropsFor = () -> {
                refreshShort(AltoClef.getInstance());
                return _shortTargets;
            };
        }
    }

    // whether the miner would go for this block at all (MineOrCollectTask.nearUnarmoured: under legitMine and below 15
    // armour only an ore within 5 blocks), for a caller that picks targets for one (the take-along)
    public static boolean minerTakes(AltoClef mod, BlockPos pos, Block[] blocks) {
        return MineOrCollectTask.nearUnarmoured(mod, pos, blocks);
    }

    // several catalogue ores as one task that always goes for the nearest block of whichever ores are still short. one
    // at a time walked right past the diamonds on the way to the iron, then all the way back for them
    public static MineAndCollectTask together(List<MineAndCollectTask> ores) {
        List<Part> parts = new ArrayList<>();
        List<ItemTarget> targets = new ArrayList<>();
        // insertion order, so the same ores rebuilt next pass are the same task (isEqualResource is an array compare)
        Set<Block> blocks = new LinkedHashSet<>();
        MiningRequirement lowest = null;
        for (MineAndCollectTask ore : ores) {
            for (ItemTarget target : ore._itemTargets) {
                parts.add(new Part(target, ore._requirement, ore._blocksToMine));
                targets.add(target);
            }
            blocks.addAll(Arrays.asList(ore._blocksToMine));
            if (lowest == null || ore._requirement.ordinal() < lowest.ordinal()) {
                lowest = ore._requirement;
            }
        }
        return new MineAndCollectTask(targets.toArray(ItemTarget[]::new), blocks.toArray(Block[]::new), lowest, parts);
    }

    public MineAndCollectTask ore() {
        _ore = true;
        return this;
    }

    public boolean isOre() {
        return _ore;
    }

    // block -> the ores it counts for. usually one, but two parts can be the same ore (a coal 5 next to a coal 10)
    static Map<Block, List<Part>> partsOf(List<Part> parts) {
        Map<Block, List<Part>> out = new LinkedHashMap<>();
        for (Part part : parts) {
            for (Block block : part.blocks()) {
                out.computeIfAbsent(block, k -> new ArrayList<>()).add(part);
            }
        }
        return out;
    }

    // the cheapest pick among the ores still short, null when none are. iron + diamond on a stone pick mines the iron
    // first and only then goes for the iron pick, which is where the one at a time order ended up anyway
    static MiningRequirement lowestShort(List<Part> parts, Predicate<Part> isShort) {
        MiningRequirement lowest = null;
        for (Part part : parts) {
            if (isShort.test(part) && (lowest == null || part.requirement().ordinal() < lowest.ordinal())) {
                lowest = part.requirement();
            }
        }
        return lowest;
    }

    // blocks worth breaking right now: some ore they count for is short and we hold the pick for it
    static Set<Block> wantedBlocks(Map<Block, List<Part>> partsOf, Predicate<Part> isShort, Predicate<MiningRequirement> canMine) {
        Set<Block> out = new HashSet<>();
        for (Map.Entry<Block, List<Part>> entry : partsOf.entrySet()) {
            for (Part part : entry.getValue()) {
                if (isShort.test(part) && canMine.test(part.requirement())) {
                    out.add(entry.getKey());
                    break;
                }
            }
        }
        return out;
    }

    // the blocks of every short ore, pick or no pick. a world that only has the met ores in it is still the wrong one
    static Block[] shortBlocks(List<Part> parts, Predicate<Part> isShort) {
        Set<Block> out = new LinkedHashSet<>();
        for (Part part : parts) {
            if (isShort.test(part)) {
                out.addAll(Arrays.asList(part.blocks()));
            }
        }
        return out.toArray(Block[]::new);
    }

    // the drops still worth chasing, in part order
    static ItemTarget[] shortTargets(List<Part> parts, Predicate<Part> isShort) {
        List<ItemTarget> out = new ArrayList<>();
        for (Part part : parts) {
            if (isShort.test(part)) {
                out.add(part.target());
            }
        }
        return out.toArray(ItemTarget[]::new);
    }

    // short the way isFinished counts it. getItemCount counts the cursor and an open grid too, so an ore could look met
    // while the task isn't done, every block gets filtered out and we wander forever
    private static boolean isShort(AltoClef mod, Part part) {
        return !StorageHelper.itemTargetsMetInventoryNoCursor(mod, part.target());
    }

    private void refreshShort(AltoClef mod) {
        int now = WorldHelper.getTicks();
        if (now == _shortAt) {
            return;
        }
        _shortAt = now;
        Predicate<Part> isShort = part -> isShort(mod, part);
        _wantedNow = wantedBlocks(_partsOf, isShort, req -> StorageHelper.miningRequirementMet(mod, req));
        _shortBlocks = shortBlocks(_parts, isShort);
        _shortTargets = shortTargets(_parts, isShort);
        MiningRequirement lowest = lowestShort(_parts, isShort);
        // nothing short means we're done, isFinished gets there before this matters
        _requirementNow = lowest != null ? lowest : _requirement;
    }

    // the block at pos is one of an ore we still want and can mine
    private boolean wantedAt(BlockPos pos) {
        AltoClef mod = AltoClef.getInstance();
        refreshShort(mod);
        if (mod.getChunkTracker().isChunkLoaded(pos)) {
            return _wantedNow.contains(mod.getWorld().getBlockState(pos).getBlock());
        }
        // out past render distance the world says air, which would make every remembered vein over there a no. the
        // tracker still knows what it saw (same trust blockIsValid gives an unloaded spot)
        return _wantedNow.contains(mod.getBlockTracker().knownBlockAt(pos));
    }

    public MineAndCollectTask(ItemTarget[] blocksToMine, MiningRequirement requirement) {
        this(blocksToMine, itemTargetToBlockList(blocksToMine), requirement);
    }

    public MineAndCollectTask(ItemTarget target, Block[] blocksToMine, MiningRequirement requirement) {
        this(new ItemTarget[]{target}, blocksToMine, requirement);
    }

    public MineAndCollectTask(Item item, int count, Block[] blocksToMine, MiningRequirement requirement) {
        this(new ItemTarget(item, count), blocksToMine, requirement);
    }

    // the subtask found nothing to go to this tick and is wandering for a block (NetherGoldTask treats that as the end of the dig)
    public boolean wandering() {
        return _subtask.wasWandering();
    }

    // only ever pick blocks that pass this as the next one to break (the coal detour: only coal we can see). a block already
    // being broken is not asked again, the swing that is halfway through finishes
    public MineAndCollectTask onlyWhere(Predicate<BlockPos> only) {
        // on top of the together filter, not instead of it
        _subtask._only = _subtask._only.and(only);
        return this;
    }

    // onlyWhere for the drops: a pile from another life counts as ours wherever it lies
    public MineAndCollectTask dropsOnlyWhere(Predicate<BlockPos> only) {
        _subtask._onlyDrops = only;
        return this;
    }

    // when the tracker's blocks all get refused, look at the world itself this far round the feet before calling it empty.
    // only for a caller whose onlyWhere is narrow, the tracker's short list has no reason to hold the blocks it wants
    public MineAndCollectTask localSearch(int radius) {
        _subtask._localSearchRadius = radius;
        return this;
    }

    @Override
    public MineAndCollectTask noReserve() {
        super.noReserve();
        return this;
    }

    public static Block[] itemTargetToBlockList(ItemTarget[] targets) {
        List<Block> result = new ArrayList<>(targets.length);
        for (ItemTarget target : targets) {
            for (Item item : target.getMatches()) {
                Block block = Block.byItem(item);
                if (block != null && !WorldHelper.isAir(block)) {
                    result.add(block);
                }
            }
        }
        return result.toArray(Block[]::new);
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBehaviour().push();
        mod.getBlockTracker().trackBlock(_blocksToMine);

        // We're mining, so don't throw away pickaxes.
        mod.getBehaviour().addProtectedItems(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);

        _subtask.resetSearch();
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        // Picking up is controlled by a separate task here.
        return true;
    }

    // MineOrCollectTask does the drops (the whole tree, then the sweep), a parent grabbing them restarts us and we forget the tree
    @Override
    public boolean ownsDrops() {
        return true;
    }

    // the catalogue puts mineIfPresent on logs and flowers with the very blocks we break. saplings come out of leaves, a
    // placed sapling is not in our list, so that one still gets the extra miner
    @Override
    protected boolean minesOnItsOwn(Block[] blocks) {
        return coversAll(blocks, _blocksToMine);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // an axe for wood, a shovel for dirt and sand, out of the bag and into the hotbar where ToolSet can see them
        HotbarTools.forBlocks(mod, _blocksToMine);
        // (leaf_loot_hand) an apple or a sapling falls out of leaves broken without shears or Silk Touch
        if (_leafLoot == null) {
            java.util.Set<net.minecraft.world.item.Item> wanted = new java.util.HashSet<>();
            for (ItemTarget target : _itemTargets) wanted.addAll(java.util.Arrays.asList(target.getMatches()));
            _leafLoot = adris.altoclef.util.helpers.ToolPick.wantsLeafLoot(_blocksToMine, wanted);
        }
        if (_leafLoot) {
            adris.altoclef.util.helpers.ToolPick.leafLoot(System.currentTimeMillis() + 2000);
            Task hoe = leafHoe(mod);
            if (hoe != null) return hoe;
        }
        MiningRequirement requirement = _requirement;
        if (_parts != null) {
            refreshShort(mod);
            requirement = _requirementNow;
        }
        if (!StorageHelper.miningRequirementMet(mod, requirement)) {
            return new SatisfyMiningRequirementTask(requirement);
        }

        Task dirt = dirtFirst(mod);
        if (dirt != null) {
            setDebugState("Digging blocks to tower up to a log");
            return dirt;
        }

        if (_subtask.isMining()) {
            makeSureToolIsEquipped(mod);
        }

        // Wrong dimension check.
        // (Tuning dimension_first, a fix of 1 Dec 2026, off: see Tuning) a block of the forced dimension seen in the wrong one is a few
        // strays, not the source: an order of nether bricks went for an ocean's ruined portal, netherrack 12 blocks under the
        // water no path reaches, and banned and retried its blocks for 40 minutes with the base's portal lit (start b2 on two
        // boxes, 30 Nov). so the nether first, whatever the overworld shows; the other way round as before (gravel in the
        // nether is no stray)
        if (isInWrongDimension(mod) && (dimensionFirstOn() && forcedDimension() == Dimension.NETHER
                || _subtask.wasWandering() && !mod.getBlockTracker().anyFound(_parts != null ? _shortBlocks : _blocksToMine))) {
            return getToCorrectDimensionTask(mod);
        }

        return _subtask;
    }

    // (Tuning pack_leaf_hoe) a hoe for the leaves, down into the hotbar. one is made only with the iron or the rock, the sticks and a
    // table in the bag: the catalogue would go and mine or chop for them, and the leaves come down by hand too
    private Task leafHoe(AltoClef mod) {
        if (adris.altoclef.util.helpers.Tuning.get("pack_leaf_hoe", 0) <= 0) return null;
        var items = mod.getItemStorage();
        if (_hoeTask != null) {
            // one begun is made: the table stands in the world by then and the iron lies in its grid, so the bag says no. asking it
            // again cut the craft the moment the table was down and left the table there (realfort-hak1-proef run 3, 29 Dec 2026)
            if (!items.hasItem(LEAF_HOES) && !_hoeTimer.elapsed()) {
                setDebugState("Making a hoe for the leaves");
                return _hoeTask;
            }
            if (!items.hasItem(LEAF_HOES)) {
                _hoeGivenUp = true;
                Debug.logInternal("no hoe for the leaves after " + HOE_SECONDS + " s, on with what is in the bag");
            }
            _hoeTask = null;
            // (the text stays till the next one is set: half an hour of breaking leaves read as making a hoe)
            setDebugState("Breaking leaves");
        }
        if (_hoeGivenUp) {
            HotbarTools.bringDown(mod, "hoe");
            return null;
        }
        String make = adris.altoclef.util.helpers.ToolPick.leafHoeToMake(items.hasItem(LEAF_HOES), items.getItemCount(net.minecraft.world.item.Items.IRON_INGOT),
                items.getItemCount(net.minecraft.world.item.Items.COBBLESTONE), items.getItemCount(net.minecraft.world.item.Items.STICK),
                items.hasItem(net.minecraft.world.item.Items.CRAFTING_TABLE));
        if (make != null) {
            setDebugState("Making a hoe for the leaves");
            _hoeTask = adris.altoclef.TaskCatalogue.getItemTask(make, 1);
            _hoeTimer.reset();
            return _hoeTask;
        }
        HotbarTools.bringDown(mod, "hoe");
        return null;
    }

    // the hoe being made for the leaves, and no other try in this task once one took longer than a minute
    private static final int HOE_SECONDS = 60;
    private final adris.altoclef.util.time.TimerGame _hoeTimer = new adris.altoclef.util.time.TimerGame(HOE_SECONDS);
    private Task _hoeTask;
    private boolean _hoeGivenUp;

    private static final net.minecraft.world.item.Item[] LEAF_HOES = {net.minecraft.world.item.Items.IRON_HOE, net.minecraft.world.item.Items.DIAMOND_HOE,
            net.minecraft.world.item.Items.NETHERITE_HOE, net.minecraft.world.item.Items.COPPER_HOE, net.minecraft.world.item.Items.STONE_HOE};

    // (dimension_first) the forced dimension before any block of it the wrong dimension shows
    static boolean dimensionFirstOn() {
        return adris.altoclef.util.helpers.Tuning.get("dimension_first", 0) > 0;
    }

    // a canopy log past the shaft needs a tower, and a tower needs something to place. dirt is the one block that comes out of
    // the ground by hand (same reasoning as NetherRecoverTask), so the trip happens once, before the walk to the log
    private Task dirtFirst(AltoClef mod) {
        int now = WorldHelper.getTicks();
        if (_dirtTask != null) {
            // the task's own count, not "anything to place": one dirt in the bag is a tower one block high
            boolean done = _dirtTask.isFinished(mod);
            boolean late = GameClock.since(_dirtSince, now) > DIRT_PATIENCE_TICKS;
            if (!done && !late) {
                return _dirtTask;
            }
            _dirtTask = null;
            // the stall clock still has its baseline from before the walk, it would call the first tick back a stall
            _subtask.backFromDirt();
            if (done) {
                // one trip per tree: the tower eats the blocks as it goes up, and a trip for "the shortfall" every time they
                // dip would drag us off a half built tower
                MineOrCollectTask.dirtTrip(_dirtLog, now);
            } else {
                // fell short (bag full, no dirt where we looked): not worth another go any time soon, for any tree
                MineOrCollectTask.dirtOff(now, DIRT_OFF_TICKS);
                Debug.logMessage("could not dig enough dirt to tower with, leaving the high logs alone for a while");
            }
            return null;
        }
        int want = _subtask.dirtWanted(mod);
        if (want <= 0) {
            return null;
        }
        Debug.logMessage("that log is too high to reach from the ground, digging " + want + " more dirt to tower up");
        _dirtSince = now;
        _dirtLog = _subtask.takeDirtLog();
        _dirtTask = TaskCatalogue.getItemTask(Items.DIRT, mod.getItemStorage().getItemCount(Items.DIRT) + want);
        return _dirtTask;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        _dirtTask = null;
        mod.getBlockTracker().stopTracking(_blocksToMine);
        mod.getBehaviour().pop();
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof MineAndCollectTask task) {
            return Arrays.equals(task._blocksToMine, _blocksToMine);
        }
        return false;
    }

    @Override
    protected String toDebugStringName() {
        return _parts != null ? "Mine Ores Together" : "Mine And Collect";
    }

    @Override
    protected String toHudString() {
        return "Mining " + HudText.some(_itemTargets);
    }

    // the cursor slot is window index -1, which forceEquipSlot turned into a click outside the window: the better pick went on the
    // floor. a pickup click on the hand slot trades the cursor for what we hold, the old tool goes back to the bag from the cursor
    private static void equipFromCursor(AltoClef mod) {
        mod.getSlotHandler().clickSlot(PlayerSlot.getEquipSlot(), 0, ContainerInput.PICKUP);
    }

    private void makeSureToolIsEquipped(AltoClef mod) {
        if (_cursorStackTimer.elapsed() && !mod.getFoodChain().needsToEat()) {
            assert Minecraft.getInstance().player != null;
            ItemStack cursorStack = StorageHelper.getItemStackInCursorSlot();
            if (cursorStack != null && !cursorStack.isEmpty()) {
                // We have something in our cursor stack
                if (cursorStack.isCorrectToolForDrops(mod.getWorld().getBlockState(_subtask.miningPos()))) {
                    // Our cursor stack would help us mine our current block
                    Item currentlyEquipped = StorageHelper.getItemStackInSlot(PlayerSlot.getEquipSlot()).getItem();
                    if (ItemHelper.isDigger(cursorStack.getItem())) {
                        if (ItemHelper.isDigger(currentlyEquipped)) {
                            Item swapPick = cursorStack.getItem();
                            if (ItemHelper.getMiningSpeed(swapPick) > ItemHelper.getMiningSpeed(currentlyEquipped)) {
                                // We can equip a better pickaxe.
                                equipFromCursor(mod);
                            }
                        } else {
                            // We're not equipped with a pickaxe...
                            equipFromCursor(mod);
                        }
                    }
                }
            }
            _cursorStackTimer.reset();
        }
    }

    // (Tuning next_pick_more, a fix of 14 Nov 2026, on) the log climb of log_far_surface begun from outside: a deep mine whose next
    // pickaxe lacks the wood, so the next log search goes up to the surface first. true while a climb is under way; false with
    // log_far_surface off, no roof over the feet, or the last climb given up less than five minutes ago
    public static boolean climbForLogs(AltoClef mod, String why) {
        return adris.altoclef.util.helpers.LogReach.on() && MineOrCollectTask.startClimb(mod, why);
    }

    // (RunMemory) what the collecting keeps for the run: the pits dug, the dry spots walked to, the climb for logs, the trees
    // given up in a row
    public static long collectMemoryKept() {
        return MineOrCollectTask.PITS.size() + MineOrCollectTask.DRY_TRIED.size()
                + (MineOrCollectTask.climbSince != Long.MIN_VALUE ? 1 : 0) + MineOrCollectTask.treesRow;
    }

    public static void forgetCollectMemory() {
        MineOrCollectTask.PITS.clear();
        MineOrCollectTask.DRY_TRIED.clear();
        MineOrCollectTask.pitEndAt = Long.MIN_VALUE / 2;
        MineOrCollectTask.pitWorld = 0;
        forgetLogClimb();
    }

    // an order stopped in its climb for logs left the climb's start and height to the next one, which then gave up at once
    public static void forgetLogClimb() {
        MineOrCollectTask.climbSince = Long.MIN_VALUE;
        MineOrCollectTask.climbY = 0;
        MineOrCollectTask.climbTask = null;
        MineOrCollectTask.climbTrail = false;
        MineOrCollectTask.climbOffUntil = Long.MIN_VALUE;
        MineOrCollectTask.treesRow = 0;
        MineOrCollectTask.rowLogs = 0;
    }

    private static class MineOrCollectTask extends AbstractDoToClosestObjectTask<Object> {

        private final Block[] _blocks;
        private final boolean _stoneOnly;
        private final ItemTarget[] _targets;
        private final MovementProgressChecker _progressChecker = new MovementProgressChecker();
        // empty searches since we handed baritone this block, and the tick we were last driving (see noPathVerdict)
        private final NoPathScope.Watch _noPath = new NoPathScope.Watch();
        private int _lastTickAt = Integer.MIN_VALUE / 2;
        // (stall_vein_still) where the feet stood at the last 'got nowhere', the tick of it, and how many came from about there
        private BlockPos _stallFeet;
        private int _stallFeetAt;
        private int _stallStill;
        // (nopath_cluster) the block the last timed-out search was for, and its tick
        private final NoPathScope.WaterTopRow _waterTopRow = new NoPathScope.WaterTopRow();
        private BlockPos _timedOutPos;
        private int _timedOutAt;
        private Task _pickupTask;
        // what _pickupTask was built for
        private ItemTarget[] _pickupFor;
        // the targets whose drops are worth chasing, null for all of them. a together task hands in only the short ones
        private Supplier<ItemTarget[]> _dropsFor;
        private final MineStick _stick = new MineStick();
        private final DropPatience _patience = new DropPatience();
        private final boolean _logsOnly;
        // (city_wool_hard) a task of wool alone: its cells are asked DeepDarkRules.cityWoolCell, read or not
        private final boolean _woolOnly;
        private BlockPos _miningPos;
        // the last block we broke, while there is more around it (see MineAnchor)
        private BlockPos _anchor;
        private boolean _anchorAnnounced;
        private ItemEntity _lockedDrop;
        // a caller's extra say on which blocks may be picked (see onlyWhere). last in the test, it may be the costly one
        private Predicate<BlockPos> _only = check -> true;
        private Predicate<BlockPos> _onlyDrops = check -> true;
        // see localSearch, -1 is off. the tick the last look came back empty, and whether the first hit got its log line
        private int _localSearchRadius = -1;
        private int _localSearchEmptyAt = Integer.MIN_VALUE / 2;
        private boolean _localSearchLogged;
        // failed breaks per tree. static because the parent rebuilds this task whenever it likes and the count has to outlive that
        private static final TreeStrikes STRIKES = new TreeStrikes();
        private final TreeReachScan _scan = new TreeReachScan();
        private final BuriedLogs _buried = new BuriedLogs();
        // the blocks seen hanging in the nether (FloatingBlock.Seen)
        private final FloatingBlock.Seen<BlockPos> _hanging = new FloatingBlock.Seen<>();
        // (Tuning built_log_skip) the logs of something built found so far (the same latch as the buried ones)
        private final BuriedLogs _built = new BuriedLogs();
        // no digging for dirt before this tick. static for the same reason as the strikes, a rebuilt task would start another trip
        private static int dirtOffUntil = Integer.MIN_VALUE;
        // the last tree we dug dirt for, and when
        private static BlockPos dirtTreeAt;
        private static int dirtTreeTick = Integer.MIN_VALUE;
        // how many trips that tree got (see TreeChop.tripsFor)
        private static int dirtTreeTrips;
        // a log baritone found no way to, waiting on the dirt trip it asked for (see askForDirt), and the tower it needs
        private BlockPos _dirtAsk;
        private int _dirtAskGap;
        // the tree whose drops we pick up once it is down, see treeSweep
        private BlockPos _sweepTree;

        public MineOrCollectTask(Block[] blocks, ItemTarget[] targets) {
            _blocks = blocks;
            _stoneOnly = StoneDigRank.stoneOnly(blocks);
            _logsOnly = MineAnchor.logsOnly(blocks);
            _woolOnly = DeepDarkRules.woolOnly(blocks);
            _targets = targets;
            _pickupTask = new PickupDroppedItemTask(_targets, true);
            _pickupFor = _targets;
        }

        private ItemTarget[] dropTargets() {
            return _dropsFor == null ? _targets : _dropsFor.get();
        }

        // the same pickup task while the wanted drops stay the same, a fresh one once an ore is met and its drops stop counting
        private Task pickupTask() {
            ItemTarget[] want = dropTargets();
            if (!Arrays.equals(want, _pickupFor)) {
                _pickupFor = want;
                _pickupTask = new PickupDroppedItemTask(want, true);
            }
            return _pickupTask;
        }

        @Override
        protected Vec3 getPos(AltoClef mod, Object obj) {
            if (obj instanceof BlockPos b) {
                return WorldHelper.toVec3d(b);
            }
            if (obj instanceof ItemEntity item) {
                return item.position();
            }
            throw new UnsupportedOperationException("Shouldn't try to get the position of object " + obj + " of type " + (obj != null ? obj.getClass().toString() : "(null object)"));
        }

        // exposure is six world reads, so only the stone near enough to matter pays for it. past this the walk is the
        // whole story and a buried block 40 away is as far as an exposed one
        private static final double EXPOSURE_RANGE = 24;

        private double stoneScore(AltoClef mod, double fx, double fy, double fz, double tx, double ty, double tz) {
            int bx = (int) Math.floor(tx);
            int by = (int) Math.floor(ty);
            int bz = (int) Math.floor(tz);
            boolean exposed = true;
            int falling = 0;
            if (Math.abs(tx - fx) <= EXPOSURE_RANGE && Math.abs(tz - fz) <= EXPOSURE_RANGE && Math.abs(ty - fy) <= EXPOSURE_RANGE) {
                exposed = hasAirFace(mod, bx, by, bz);
                // gravel on top of the stone doesn't show up in hasAirFace, it's a block. it comes down on whoever digs it
                falling = WorldHelper.fallingAbove(mod.getWorld(), new BlockPos(bx, by, bz));
            }
            if (_tunnel.latched()) {
                return StoneDigRank.tunnelScore(fx, fy, fz, bx, by, bz, exposed, falling, _tunnel.floor());
            }
            return StoneDigRank.score(fx, fy, fz, bx, by, bz, exposed, falling);
        }

        // stoneScore from where we stand
        private double stoneScoreFromHere(AltoClef mod, BlockPos at) {
            Vec3 me = mod.getPlayer().position();
            return stoneScore(mod, me.x, me.y, me.z, at.getX(), at.getY(), at.getZ());
        }

        // stoneScoreFromHere minus STANDING_ON, for switchCall. the pick still pays it, so the first choice keeps off the
        // column under us
        private double switchScore(AltoClef mod, BlockPos at) {
            Vec3 me = mod.getPlayer().position();
            return stoneScoreFromHere(mod, at) - StoneDigRank.standingOnPart(me.x, me.y, me.z, at.getX(), at.getY(), at.getZ());
        }

        private static boolean hasAirFace(AltoClef mod, int x, int y, int z) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (Direction d : Direction.values()) {
                at.set(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
                if (mod.getWorld().getBlockState(at).isAir()) {
                    return true;
                }
            }
            return false;
        }

        @Override
        protected Optional<Object> getClosestTo(AltoClef mod, Vec3 pos) {
            noteBreak(mod);
            Optional<Object> pick = pick(mod, pos);
            // the drop we hand out is the one we stay on, see DropPatience
            if (pick.isPresent() && pick.get() instanceof ItemEntity drop) {
                _lockedDrop = drop;
                _patience.lock(drop.getId());
            }
            return pick;
        }

        private Optional<Object> pick(AltoClef mod, Vec3 pos) {
            int now = WorldHelper.getTicks();
            boolean paused = mod.getExtraBaritoneSettings().isInteractionPaused();
            ItemEntity locked = lockedDrop(mod);

            // We can't mine right now.
            if (paused) {
                Optional<ItemEntity> drop = locked != null ? Optional.of(locked) : nearestDrop(mod, pos, true);
                return (drop.isPresent() ? drop : nearestDrop(mod, pos, false)).map(Object.class::cast);
            }

            // halfway through a block is not the time to go and get a drop. the drop gets its turn when the block is gone
            // (a drop we are already walking to is not traded for a block that happens to be cracking behind us)
            BlockPos breaking = mod.getControllerExtras().getBreakingBlockPos();
            // only the crack on the block we picked is a commitment. a stray click a frame after re-aiming lands on the neighbour,
            // and adopting that one aimed us back at it, whose first click landed on the first one: two dirt blocks took turns
            // every tick for four minutes and neither ever broke
            if (locked == null && breaking != null && breaking.equals(_miningPos) && mod.getControllerExtras().isBreakingBlock()
                    && stillOurs(mod, breaking)) {
                _stick.breaking(now, breaking);
            } else if (locked == null) {
                beginHold(mod, now);
            }
            BlockPos held = _stick.holdOn(now, check -> stillOurs(mod, check));
            if (held != null && !mod.getControllerExtras().isBreakingBlock() && despawningDropNear(mod, now, pos)) {
                // the one exception: a drop a few seconds from gone is worth a block we have not cracked yet (mid crack the base task
                // refuses every switch anyway, and a lock it never acts on would just burn the patience)
                _stick.clear();
                held = null;
            }
            if (held != null) {
                return Optional.of(held);
            }

            // and once we are on a drop nothing takes us off it. no maths, no second opinions, until it is in the bag
            if (locked != null && spendOn(mod, locked)) {
                return Optional.of(locked);
            }

            Optional<BlockPos> closestBlock = pickBlock(mod, pos);
            // pickBlock lets go of the anchor when its tree is out of logs, so a block with the anchor still set is from the tree
            boolean onTree = _logsOnly && _anchor != null && closestBlock.isPresent();
            if (onTree) {
                _sweepTree = _anchor;
            }
            if (_sweepTree != null) {
                Optional<ItemEntity> sweep = treeSweep(mod, pos, onTree);
                if (sweep.isPresent()) {
                    return sweep.map(Object.class::cast);
                }
            }
            Optional<ItemEntity> closestDrop = nearestDrop(mod, pos, true);
            if (closestDrop.isEmpty() && closestBlock.isEmpty()) {
                // nothing else to do with our hands: a drop in reach is still better than wandering off from it
                closestDrop = nearestDrop(mod, pos, false);
            }

            double blockSq = closestBlock.isEmpty() ? Double.POSITIVE_INFINITY : closestBlock.get().distToCenterSqr(pos);
            double rawDropSq = closestDrop.isEmpty() ? Double.POSITIVE_INFINITY : closestDrop.get().distanceToSqr(pos);
            boolean despawning = closestDrop.isPresent() && MineStick.aboutToDespawn(closestDrop.get().getAge());
            boolean bagFull = closestDrop.isPresent() && mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(closestDrop.get().getItem(), false).isEmpty();

            if (TreeChop.dropWins(onTree, despawning, bagFull, rawDropSq, blockSq)) {
                return closestDrop.map(Object.class::cast);
            } else {
                return closestBlock.map(Object.class::cast);
            }
        }

        // the drops of the tree we are on (or just finished). mid tree only once they cover what we came for, the logs still
        // standing would be overchop. once the tree is down, all of them, nearest first from wherever we are standing
        private Optional<ItemEntity> treeSweep(AltoClef mod, Vec3 pos, boolean onTree) {
            if (!mod.getEntityTracker().itemDropped(_targets)) {
                if (!onTree) {
                    _sweepTree = null;
                }
                return Optional.empty();
            }
            List<ItemEntity> lying = countableDrops(mod, _sweepTree);
            if (onTree) {
                if (!enoughWith(mod, lying)) {
                    return Optional.empty();
                }
            } else if (lying.isEmpty()) {
                _sweepTree = null;
                return Optional.empty();
            }
            // nearest of the counted ones, not nearestDrop: that one doesn't ask isValid, and a drop in the pond next door
            // would win every tick and get dropped by lockedDrop every tick
            ItemEntity best = null;
            for (ItemEntity drop : lying) {
                if (best == null || drop.distanceToSqr(pos) < best.distanceToSqr(pos)) {
                    best = drop;
                }
            }
            return Optional.ofNullable(best);
        }

        // our drops lying around the tree that we can still count on, see TreeChop.countable
        private List<ItemEntity> countableDrops(AltoClef mod, BlockPos tree) {
            List<ItemEntity> out = new ArrayList<>();
            for (ItemEntity drop : mod.getEntityTracker().getDroppedItems()) {
                if (!TreeChop.countable(!mod.getEntityTracker().isEntityReachable(drop), drop.getAge())) continue;
                if (!TreeStrikes.sameTree(tree, drop.blockPosition()) || !isValid(mod, drop)) continue;
                out.add(drop);
            }
            return out;
        }

        // every target covered by what we hold plus what is on the floor
        private boolean enoughWith(AltoClef mod, List<ItemEntity> lying) {
            for (ItemTarget target : _targets) {
                int onFloor = 0;
                for (ItemEntity drop : lying) {
                    if (target.matches(drop.getItem().getItem())) {
                        onFloor += drop.getItem().getCount();
                    }
                }
                if (!TreeChop.enough(mod.getItemStorage().getItemCount(target), onFloor, target.getTargetCount())) {
                    return false;
                }
            }
            return true;
        }

        // the block we were handed counts as started once we can reach it, not only once the controller reports the crack: a
        // drop from the last block rolling out of the pickup box in between used to win and the block was never touched
        private void beginHold(AltoClef mod, int now) {
            BlockPos at = _miningPos;
            if (at == null || !_stick.wouldBegin(at) || !stillOurs(mod, at)) {
                return;
            }
            _stick.begin(now, at);
            if (mod.getEntityTracker().itemDropped(_targets)) {
                // once per block, so the unprotected first ticks can be counted instead of guessed at
                Debug.logInternal("mine: holding " + at.toShortString() + " from the first tick, a drop is in sight");
            }
        }

        // a drop within the first-pick range that has been around long enough to be nearly gone. every 5th tick, this is
        // the exception and not worth a tracker query per tick of every break
        private boolean despawningDropNear(AltoClef mod, int now, Vec3 pos) {
            if (now % 5 != 0) {
                return false;
            }
            Optional<ItemEntity> drop = nearestDrop(mod, pos, true);
            return drop.isPresent() && MineStick.aboutToDespawn(drop.get().getAge()) && drop.get().distanceToSqr(pos) <= DROP_FIRST_RANGE_SQ;
        }

        // the next block to break. around the one we just broke while there is anything there, otherwise the nearest
        private Optional<BlockPos> pickBlock(AltoClef mod, Vec3 pos) {
            Optional<BlockPos> pick = pickBlock(mod, pos, _logsOnly);
            if (pick.isEmpty() && _logsOnly) {
                // every log left is one we can't get at and can't tower to. a log we might fail on beats standing still, and
                // the strikes (see giveUpTree) are what move us on from the tree
                pick = pickBlock(mod, pos, false);
            }
            return pick.isPresent() ? pick : localPick(mod);
        }

        // the tracker keeps a handful per type and they don't have to be anywhere near what _only will take, with a wall of the
        // right stuff in arm's reach it can still come back with nothing. same idea as localStones, but for whoever asks
        private Optional<BlockPos> localPick(AltoClef mod) {
            int now = WorldHelper.getTicks();
            if (_localSearchRadius < 0 || LocalBlockSearch.emptyStands(pursuing() != null, now, _localSearchEmptyAt)) {
                return Optional.empty();
            }
            // the type first, the rules are the costly part and most of the cube is air or lava anyway
            Optional<BlockPos> hit = LocalBlockSearch.nearest(mod.getPlayer().blockPosition(), _localSearchRadius,
                    check -> isOneOfOurs(mod.getWorld().getBlockState(check)) && usable(mod, check, false));
            if (hit.isEmpty()) {
                _localSearchEmptyAt = now;
            } else if (!_localSearchLogged) {
                _localSearchLogged = true;
                BlockPos at = hit.get();
                Debug.logInternal("restock: tracker had nothing usable, local pick at " + at.getX() + " " + at.getY() + " " + at.getZ());
            }
            return hit;
        }

        private boolean isOneOfOurs(BlockState state) {
            for (Block block : _blocks) {
                if (state.is(block)) return true;
            }
            return false;
        }

        private boolean usable(AltoClef mod, BlockPos check, boolean sparing) {
            if (mod.getBlockTracker().unreachable(check)) return false;
            // (Tuning city_wool_hard) an ancient city's wool is never mined, banned yet or not (DeepDarkRules.cityWool)
            if (cityWool(mod, check)) return false;
            if (byWarden(mod, check)) return false;
            // (Tuning base_grounds) an order's wool blocks anywhere, and leaves round its base, are no target
            if (adris.altoclef.util.helpers.BaseGuard.refusesTarget(mod.getWorld(), check)) return false;
            // (Tuning home_climb_blocks) the blocks for the climb home come from the ground: not from the pillar it left hanging,
            // nor from under its feet, nor from a block it placed itself
            if (adris.altoclef.tasks.movement.HomeWalkTask.refusesBlock(mod, check)) return false;
            // (Tuning exposed_targets_only) a kind the anti-xray hides counts only with an open face: the local pick reads the
            // world, not the tracker, and the world is full of fakes in the rock
            if (!AntiXray.countsHere(mod.getWorld(), check)) return false;
            if (hangsInTheNether(mod, check)) return false;
            // ahead of worthTheTrip, so a mine post doesn't spend a column scan on the way out
            if (buriedLog(mod, check)) return false;
            if (builtLog(mod, check)) return false;
            return WorldHelper.canBreak(mod, check) && _only.test(check) && (!sparing || worthTheTrip(mod, check));
        }

        // (Tuning warden_ore) an ore near where a warden was seen of late; stone and wood are free, the climb home needs them
        private static boolean byWarden(AltoClef mod, BlockPos pos) {
            if (adris.altoclef.util.helpers.WardenSpot.size() == 0) return false;
            return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mod.getWorld().getBlockState(pos).getBlock()).getPath().endsWith("_ore")
                    && adris.altoclef.util.helpers.WardenSpot.refusesOre(mod.getPlayer(), pos);
        }

        // (city_wool_hard) a city's wool: for a task of wool alone any cell low down or in the deep dark, its chunk loaded or not
        private boolean cityWool(AltoClef mod, BlockPos pos) {
            return _woolOnly ? DeepDarkRules.cityWoolCell(mod.getWorld(), pos) : DeepDarkRules.cityWool(mod.getWorld(), pos);
        }

        // (Tuning built_log_skip) a log of something built (BuiltLog) is no tree; once caught it stays caught, as a buried one
        private boolean builtLog(AltoClef mod, BlockPos pos) {
            return _logsOnly && adris.altoclef.util.helpers.BuiltLog.on()
                    && _built.buried(pos, check -> adris.altoclef.util.helpers.BuiltLog.built(check,
                    cell -> adris.altoclef.util.helpers.BuiltLog.foreign(mod.getWorld().getBlockState(cell))));
        }

        // sparing leaves out the logs we have no way up to (TreeReach.skip)
        private Optional<BlockPos> pickBlock(AltoClef mod, Vec3 pos, boolean sparing) {
            // (the buddy's fork: unarmoured, only the ores its own tunnel opens, see nearUnarmoured)
            Predicate<BlockPos> usable = check -> usable(mod, check, sparing) && nearUnarmoured(mod, check, _blocks);
            // what we put down ourselves is scaffolding, not a resource. it is the best looking stone there is (exposed, at
            // our feet) and eating it is how the table placement looped. only when nothing else is close do we take it
            long gameTime = mod.getWorld().getGameTime();
            Predicate<BlockPos> notOurs = check -> usable.test(check) && !PlacedByUs.GLOBAL.recent(check.getX(), check.getY(), check.getZ(), gameTime);

            if (_anchor != null) {
                Predicate<BlockPos> inTree = check -> mod.getBlockTracker().blockIsValid(check, _blocks) && notOurs.test(check);
                Optional<BlockPos> around = topDown(mod, inTree);
                if (around.isEmpty()) {
                    around = MineAnchor.nearest(_anchor, mod.getBlockTracker().getKnownLocations(_blocks), _logsOnly, pos.x, pos.y, pos.z, inTree);
                }
                if (around.isPresent()) {
                    if (!_anchorAnnounced) {
                        _anchorAnnounced = true;
                        BlockPos at = around.get();
                        Debug.logDebug("sticking with the " + (_logsOnly ? "tree" : "vein") + " at " + at.getX() + " " + at.getY() + " " + at.getZ());
                    }
                    return around;
                }
                // nothing left around it, that one is done. back to the nearest
                if (_anchorAnnounced) {
                    Debug.logDebug("done with that " + (_logsOnly ? "tree" : "vein"));
                }
                _anchor = null;
                _anchorAnnounced = false;
            }

            if (_stoneOnly) {
                return pickStone(mod, pos, usable, notOurs);
            }
            return orOwnBlock(mod, pos, usable, nearestBlock(mod, pos, notOurs));
        }

        // not a tree, see TreeReach.buried. all three asks go through here (the pick, isValid, stillOurs): a pursuit that is already
        // on its way never hears from the pick again, and a cached log in an unloaded chunk only shows what it is once we get close
        private boolean buriedLog(AltoClef mod, BlockPos pos) {
            return _logsOnly && _buried.buried(pos, check -> TreeReachScan.buried(mod, check));
        }

        // nothing of the real stuff within 16: a block we placed ourselves is a fair meal after all
        private Optional<BlockPos> orOwnBlock(AltoClef mod, Vec3 pos, Predicate<BlockPos> usable, Optional<BlockPos> closestBlock) {
            if (closestBlock.isEmpty() || closestBlock.get().distToCenterSqr(pos) > OWN_BLOCK_RANGE_SQ) {
                Optional<BlockPos> anything = nearestBlock(mod, pos, usable);
                if (anything.isPresent() && (closestBlock.isEmpty() || anything.get().distToCenterSqr(pos) < closestBlock.get().distToCenterSqr(pos))) {
                    return anything;
                }
            }
            return closestBlock;
        }

        // (the buddy's fork, Tuning stone_pit_first, a fix of 13 Nov 2026, on) the pit for the first stone where the server hides
        // what is buried (legitMine, the overworld): see StoneDigRank's pit rules. _pit the dig under way, _pitAt its column at
        // its floor's height, _pitSince when it began (game ticks), _pits this task's, _pitLookAt the last look for one
        private Task _pit;
        private BlockPos _pitAt;
        private long _pitSince;
        private int _pits;
        private int _pitLookAt;
        // (Tuning stone_pit_direct) the pit dug by breaking the block under the feet, one at a time: _pitDirect for the pit
        // under way, _pitTop its column at the feet's height when it began, _pitDig the break under way and _pitDigAt its
        // block, _pitTries the pits begun by this task (empty ones too), _pitWait while the buddy drops into the cell broken
        private boolean _pitDirect;
        private BlockPos _pitTop;
        private Task _pitDig;
        private BlockPos _pitDigAt;
        private int _pitTries;
        private final Task _pitWait = new adris.altoclef.tasks.movement.IdleTask();
        // (Tuning stone_pit_dry, a fix of 21 Nov 2026, look 198) the walk to a dry spot for the pit when the buddy stands in water
        // or no column at the feet will do: the walk under way, its spot, when it began (game time), the walks this task made,
        // and until when no new look for a spot is taken after none was found. DRY_TRIED holds the spots walked to (per world,
        // as PITS: the parent builds this task again after every craft), each tried once
        private Task _dryWalk;
        private BlockPos _dryAt;
        private long _drySince;
        private int _dryWalks;
        private long _dryNoneUntil = Long.MIN_VALUE / 2;
        private static final Set<Long> DRY_TRIED = new HashSet<>();
        // how far the look for a dry spot goes (sideways and up or down), how long a walk to one may take, how long after none
        // was found the next look waits (game ticks), and the walks a task makes at most
        static final int DRY_REACH = 12;
        static final int DRY_UP = 3;
        static final long DRY_WALK_TICKS = 30 * 20;
        static final long DRY_NONE_TICKS = 10 * 20;
        static final int DRY_MAX = 3;
        // the pits dug lately by any task ({x, z, game time}) and when the last ended, kept per world as the band memory is: the
        // parent builds this task again after every craft
        private static final List<long[]> PITS = new ArrayList<>();
        private static long pitEndAt = Long.MIN_VALUE / 2;
        private static int pitWorld;
        // a stone this close to the eye ends the pit, the pick hits it from where we stand
        private static final double PIT_REACH_SQ = 4.5 * 4.5;

        private static void pitMemory(AltoClef mod) {
            int world = System.identityHashCode(mod.getWorld());
            if (world != pitWorld) {
                PITS.clear();
                DRY_TRIED.clear();
                pitEndAt = Long.MIN_VALUE / 2;
                pitWorld = world;
            }
        }

        // the pit under way, a new one when it is wanted, else null. a pit that ends starts the search afresh, so the stone it
        // showed is picked over the one far below
        private Task stonePit(AltoClef mod) {
            var player = mod.getPlayer();
            if (player == null || mod.getWorld() == null) {
                return null;
            }
            pitMemory(mod);
            long now = mod.getWorld().getGameTime();
            boolean on = adris.altoclef.util.helpers.Tuning.get("stone_pit_first", 0) > 0 && _stoneOnly
                    && Baritone.settings().legitMine.value && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD;
            BlockPos feet = player.blockPosition();
            if (_pit != null) {
                String end = on ? StoneDigRank.pitEnd(feet.getY(), _pitAt.getY(), player.onGround(), stoneInReach(mod, player), now - _pitSince)
                        : "switched off or left the overworld";
                // in the column, the next cell down wet, or still standing over no floor (what the server showed once the first
                // broke). a next cell of air is the one just broken, the fall a tick away
                int x = feet.getX(), z = feet.getZ(), next = feet.getY() - 1;
                if (end == null && player.onGround() && x == _pitAt.getX() && z == _pitAt.getZ() && feet.getY() > _pitAt.getY()
                        && (wetAround(mod, x, next, z) || !mod.getWorld().getBlockState(new BlockPos(x, next, z)).isAir() && !floorHolds(mod, x, next - 1, z))) {
                    end = "water, lava or a drop under the next cell";
                }
                if (end == null && _pitDirect) {
                    end = directPitEnd(mod, player, feet);
                }
                if (end == null) {
                    setDebugState("Digging a pit at " + _pitAt.getX() + " " + _pitAt.getZ() + " so the stone under the ground shows");
                    return _pitDirect ? directPitStep(mod, player, feet) : _pit;
                }
                // (Tuning stone_pit_direct) a pit that dug nothing is no pit: it does not count against PIT_MAX
                boolean counts = !_pitDirect || StoneDigRank.pitCounts(_pitTop.getY(), feet.getY());
                if (!counts) {
                    _pits--;
                }
                Debug.logInternal("stone pit at " + _pitAt.getX() + " " + _pitAt.getZ() + " ends at y " + feet.getY() + ": " + end
                        + " after " + (now - _pitSince) / 20 + " s" + (_pitDirect ? (counts ? ", dug directly" : ", nothing dug, not counted") + " (stone_pit_direct)" : " (stone_pit_first)"));
                _pit = null;
                _pitDig = null;
                _pitDigAt = null;
                pitEndAt = now;
                resetSearch();
                _miningPos = null;
                _progressChecker.newTarget();
                _noPath.disarm();
                return null;
            }
            if (!on) {
                _dryWalk = null;
                return null;
            }
            // (Tuning stone_pit_dry) the walk to a dry spot, kept across ticks before the look's throttle: on the spot the pit
            // begins as before, at once; a spot not reached in DRY_WALK_TICKS is left. test heel, look 198: a swamp start stood
            // in water 65 of 74 samples, the pit never began (wet feet, wet columns), 6 min lost till the night
            boolean dry = adris.altoclef.util.helpers.Tuning.get("stone_pit_dry", 0) > 0;
            if (_dryWalk != null) {
                if (!dry) {
                    _dryWalk = null;
                } else if (feet.equals(_dryAt) && player.onGround() && !player.isInWater()) {
                    Debug.logInternal("stone pit: at the dry spot " + _dryAt.getX() + " " + _dryAt.getY() + " " + _dryAt.getZ() + " after "
                            + (now - _drySince) / 20 + " s (stone_pit_dry)");
                    _dryWalk = null;
                    _pitLookAt = WorldHelper.getTicks() - 20;
                } else if (now - _drySince > DRY_WALK_TICKS) {
                    Debug.logInternal("stone pit: the dry spot " + _dryAt.getX() + " " + _dryAt.getY() + " " + _dryAt.getZ() + " not reached in "
                            + DRY_WALK_TICKS / 20 + " s, left (stone_pit_dry)");
                    _dryWalk = null;
                } else {
                    setDebugState("To a dry spot at " + _dryAt.getX() + " " + _dryAt.getZ() + " for the pit");
                    return _dryWalk;
                }
            }
            int t = WorldHelper.getTicks();
            if (t >= _pitLookAt && t - _pitLookAt < 20) {
                return null;
            }
            _pitLookAt = t;
            // in water the pit never begins here; with stone_pit_dry a dry spot is looked for below, once the pit is wanted
            boolean wet = player.isInWater();
            if (wet ? !dry : !player.onGround()) {
                return null;
            }
            Integer bestY = _miningPos != null ? _miningPos.getY() : null;
            if (!StoneDigRank.pitWanted(_tunnel.latched(), feet.getY(), bestY, _miningPos == null && wasWandering())) {
                return null;
            }
            boolean direct = adris.altoclef.util.helpers.Tuning.get("stone_pit_direct", 0) > 0;
            if (!StoneDigRank.pitAllowed(_pits, direct ? _pitTries : 0, now - pitEndAt, StoneDigRank.nearPit(PITS, feet.getX(), feet.getZ(), now))) {
                return null;
            }
            // a stone in reach already (a wall beside us): the pick takes that one
            if (stoneInReach(mod, player)) {
                return null;
            }
            BlockPos column = wet ? null : pitColumn(mod, feet, direct);
            if (column == null) {
                return dry ? dryWalk(mod, feet, direct, now, wet) : null;
            }
            int floorY = column.getY() - StoneDigRank.PIT_DEPTH;
            // (Tuning stone_pit_direct) no search through the fake ores: the block under the feet is broken where the buddy
            // stands, the step into a column beside the feet first
            _pitDirect = direct;
            _pit = direct ? _pitWait : new adris.altoclef.tasks.movement.GetDownColumnTask(column.getX(), column.getZ(), floorY, false);
            _pitTop = column;
            _pitDig = null;
            _pitDigAt = null;
            _pitAt = new BlockPos(column.getX(), floorY, column.getZ());
            _pitSince = now;
            _pits++;
            _pitTries++;
            PITS.add(new long[]{column.getX(), column.getZ(), now});
            if (PITS.size() > 32) {
                PITS.remove(0);
            }
            Debug.logInternal("no stone within reach, " + (bestY == null ? "none known" : "the best " + (feet.getY() - bestY) + " below the feet")
                    + ": a pit " + StoneDigRank.PIT_DEPTH + " deep at " + column.getX() + " " + column.getY() + " " + column.getZ()
                    + " first, so the stone under the ground shows" + (direct ? ", dug directly (stone_pit_direct)" : " (stone_pit_first)"));
            setDebugState("Digging a pit at " + column.getX() + " " + column.getZ() + " so the stone under the ground shows");
            return _pit;
        }

        // a stone of ours the client sees within PIT_REACH_SQ of the eye, from the live look round the feet
        private boolean stoneInReach(AltoClef mod, net.minecraft.client.player.LocalPlayer player) {
            Vec3 eye = player.getEyePosition();
            long gameTime = mod.getWorld().getGameTime();
            for (StoneDigRank.Scored s : localStones(mod, player.position())) {
                BlockPos at = s.pos();
                if (eye.distanceToSqr(Vec3.atCenterOf(at)) > PIT_REACH_SQ) {
                    continue;
                }
                if (mod.getBlockTracker().unreachable(at) || PlacedByUs.GLOBAL.recent(at.getX(), at.getY(), at.getZ(), gameTime)) {
                    continue;
                }
                return true;
            }
            return false;
        }

        // (Tuning stone_pit_direct) why the pit dug directly ends, null while it goes on: out of its column below its top, or the
        // block under the feet one the buddy does not break (no block to break, Baritone's avoid: water above or beside, a
        // loose block beside over air; or banned, a break too slow). the world is read again every tick, so a fake block
        // shows what it is once the one above it is broken
        private String directPitEnd(AltoClef mod, net.minecraft.client.player.LocalPlayer player, BlockPos feet) {
            if (feet.getX() != _pitTop.getX() || feet.getZ() != _pitTop.getZ()) {
                return feet.getY() == _pitTop.getY() ? null : "out of its column";
            }
            if (!player.onGround()) {
                return null;
            }
            BlockPos next = feet.below();
            BlockState state = mod.getWorld().getBlockState(next);
            if (state.isAir()) {
                return null;
            }
            if (!pitCell(mod, next.getX(), next.getY(), next.getZ())) {
                return "the next cell is no block to break";
            }
            if (baritone.pathing.movement.MovementHelper.avoidBreaking(mod.getClientBaritone().bsi, next.getX(), next.getY(), next.getZ(), state)) {
                return "the next cell is one Baritone avoids (water or a loose block beside)";
            }
            if (mod.getBlockTracker().unreachable(next)) {
                return "the next cell is refused";
            }
            return null;
        }

        // (Tuning stone_pit_direct) the pit's next step: into its column when it is beside the feet, else the block under the
        // feet broken where the buddy stands (DestroyBlockTask: the look, the swing and the reach as every break), and a wait
        // while the buddy drops into the cell
        private Task directPitStep(AltoClef mod, net.minecraft.client.player.LocalPlayer player, BlockPos feet) {
            if (feet.getX() != _pitTop.getX() || feet.getZ() != _pitTop.getZ()) {
                return new adris.altoclef.tasks.movement.GetToBlockTask(_pitTop);
            }
            BlockPos next = feet.below();
            if (!player.onGround()) {
                return _pitWait;
            }
            // the cell broken and the buddy still on its edge (the body on the block beside it): a step into it. test heel: the
            // grass went in a second and the buddy stood on the edge over the hole for the rest of the 30 s
            if (mod.getWorld().getBlockState(next).getCollisionShape(mod.getWorld(), next).isEmpty()) {
                return new adris.altoclef.tasks.movement.GetToBlockTask(next);
            }
            if (_pitDig == null || !next.equals(_pitDigAt)) {
                pitHand(mod, mod.getWorld().getBlockState(next));
                _pitDig = new DestroyBlockTask(next);
                _pitDigAt = next;
            }
            return _pitDig;
        }

        // (Tuning stone_pit_direct) never a block in the hand for the pit: with no tool in the bag better for the cell (the
        // break swaps to one that is), the hotbar slot that is empty, else one with no block and no tool. test heel: the
        // grass went with the crafting table just placed in the hand
        private static void pitHand(AltoClef mod, BlockState state) {
            var inv = mod.getPlayer().getInventory();
            ItemStack held = inv.getNonEquipmentItems().get(inv.getSelectedSlot());
            if (!(held.getItem() instanceof net.minecraft.world.item.BlockItem) || StorageHelper.getBestToolSlot(mod, state).isPresent()) {
                return;
            }
            int other = -1;
            for (int i = 0; i < 9; i++) {
                ItemStack at = inv.getNonEquipmentItems().get(i);
                if (at.isEmpty()) {
                    mod.getClientBaritone().getInventoryBehavior().selectHotbar(i, "pit");
                    return;
                }
                if (other < 0 && !(at.getItem() instanceof net.minecraft.world.item.BlockItem) && !at.isDamageableItem()) {
                    other = i;
                }
            }
            if (other >= 0) {
                mod.getClientBaritone().getInventoryBehavior().selectHotbar(other, "pit");
            }
        }

        // the feet's column for the pit, else one beside the feet with room to step into it; null when none will do. direct
        // (Tuning stone_pit_direct): the ground under the feet dry too, and no cell Baritone's avoid refuses
        private static BlockPos pitColumn(AltoClef mod, BlockPos feet, boolean direct) {
            if (pitColumnOk(mod, feet, direct)) {
                return feet;
            }
            var world = mod.getWorld();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos c = feet.relative(d);
                BlockState at = world.getBlockState(c);
                BlockState head = world.getBlockState(c.above());
                if (!at.getCollisionShape(world, c).isEmpty() || !head.getCollisionShape(world, c.above()).isEmpty()
                        || !at.getFluidState().isEmpty() || !head.getFluidState().isEmpty()) {
                    continue;
                }
                if (pitColumnOk(mod, c, direct)) {
                    return c;
                }
            }
            return null;
        }

        // (Tuning stone_pit_dry) the walk to the nearest stand within DRY_REACH sideways and DRY_UP up or down where a pit can
        // begin: feet and head dry and free, a whole floor, a column pitColumnOk takes; a spot once a world, DRY_MAX walks a task.
        // null with none (the next look after DRY_NONE_TICKS)
        private Task dryWalk(AltoClef mod, BlockPos feet, boolean direct, long now, boolean wet) {
            if (now < _dryNoneUntil || _dryWalks >= DRY_MAX) {
                return null;
            }
            List<BlockPos> stands = new ArrayList<>();
            for (int dx = -DRY_REACH; dx <= DRY_REACH; dx++) {
                for (int dz = -DRY_REACH; dz <= DRY_REACH; dz++) {
                    for (int dy = -DRY_UP; dy <= DRY_UP; dy++) {
                        BlockPos c = feet.offset(dx, dy, dz);
                        if (c.equals(feet) || DRY_TRIED.contains(c.asLong()) || !standDry(mod, c)) {
                            continue;
                        }
                        stands.add(c);
                    }
                }
            }
            stands.sort(Comparator.comparingDouble(c -> c.distSqr(feet)));
            for (BlockPos c : stands) {
                if (!pitColumnOk(mod, c, direct)) {
                    continue;
                }
                // (Tuning dry_walk_pit_free, a fix of 22 Nov 2026, on) not beside a pit already tried: a pit there is refused at
                // the stand (nearPit, PIT_SAME_RANGE), so the walk was spent: two of three walks went 1-2 blocks from the empty
                // pit and dug nothing, while a dry spot 8 off was in reach (box 1 heel-199-mc1 r3, look 219)
                if (adris.altoclef.util.helpers.Tuning.get("dry_walk_pit_free", 0) > 0 && StoneDigRank.nearPit(PITS, c.getX(), c.getZ(), now)) {
                    continue;
                }
                DRY_TRIED.add(c.asLong());
                if (DRY_TRIED.size() > 256) {
                    DRY_TRIED.clear();
                    DRY_TRIED.add(c.asLong());
                }
                _dryAt = c.immutable();
                _drySince = now;
                _dryWalks++;
                _dryWalk = new adris.altoclef.tasks.movement.GetToBlockTask(_dryAt);
                Debug.logInternal(String.format(Locale.ROOT, "stone pit: %s, a dry spot at %d %d %d, %.1f off, walk %d of %d (stone_pit_dry)",
                        wet ? "the buddy in water" : "no dry column at the feet", c.getX(), c.getY(), c.getZ(), Math.sqrt(c.distSqr(feet)),
                        _dryWalks, DRY_MAX));
                setDebugState("To a dry spot at " + c.getX() + " " + c.getZ() + " for the pit");
                return _dryWalk;
            }
            _dryNoneUntil = now + DRY_NONE_TICKS;
            Debug.logInternal("stone pit: " + (wet ? "the buddy in water" : "no dry column at the feet") + ", no dry spot within " + DRY_REACH
                    + " (stone_pit_dry)");
            return null;
        }

        // a stand for the dry walk: feet and head free of blocks and fluid, a whole floor under the feet
        private static boolean standDry(AltoClef mod, BlockPos c) {
            var world = mod.getWorld();
            BlockState at = world.getBlockState(c);
            BlockState head = world.getBlockState(c.above());
            if (!at.getCollisionShape(world, c).isEmpty() || !head.getCollisionShape(world, c.above()).isEmpty()
                    || !at.getFluidState().isEmpty() || !head.getFluidState().isEmpty()) {
                return false;
            }
            return floorHolds(mod, c.getX(), c.getY() - 1, c.getZ());
        }

        private static boolean pitColumnOk(AltoClef mod, BlockPos top, boolean direct) {
            int x = top.getX();
            int z = top.getZ();
            return StoneDigRank.pitColumn(top.getY(), StoneDigRank.PIT_DEPTH,
                    y -> pitCell(mod, x, y, z) && !(direct && baritone.pathing.movement.MovementHelper.avoidBreaking(mod.getClientBaritone().bsi,
                            x, y, z, mod.getWorld().getBlockState(new BlockPos(x, y, z)))),
                    y -> wetAround(mod, x, y, z), y -> floorHolds(mod, x, y, z), direct);
        }

        // a cell of the pit: a block to break (no air, no bedrock, nothing with contents, nothing protected)
        private static boolean pitCell(AltoClef mod, int x, int y, int z) {
            BlockPos at = new BlockPos(x, y, z);
            var world = mod.getWorld();
            BlockState state = world.getBlockState(at);
            if (state.isAir() || state.getDestroySpeed(world, at) < 0 || world.getBlockEntity(at) != null) {
                return false;
            }
            return WorldHelper.canBreak(mod, at);
        }

        // water or lava in the cell or beside it, above or under it
        private static boolean wetAround(AltoClef mod, int x, int y, int z) {
            BlockPos at = new BlockPos(x, y, z);
            var world = mod.getWorld();
            if (!world.getFluidState(at).isEmpty()) {
                return true;
            }
            for (Direction d : Direction.values()) {
                if (!world.getFluidState(at.relative(d)).isEmpty()) {
                    return true;
                }
            }
            return false;
        }

        // a floor to stand on at the pit's bottom: no air, no fluid, a whole top face
        private static boolean floorHolds(AltoClef mod, int x, int y, int z) {
            BlockPos at = new BlockPos(x, y, z);
            var world = mod.getWorld();
            BlockState state = world.getBlockState(at);
            return !state.isAir() && state.getFluidState().isEmpty() && state.isFaceSturdy(world, at, Direction.UP);
        }

        // the tunnel we dig along once the only stone worth having is under our feet (see StoneTunnel)
        private final StoneTunnel _tunnel = new StoneTunnel();
        // the live look around our feet (see localStones) and what it was taken for
        private List<StoneDigRank.Scored> _local = List.of();
        private BlockPos _localFeet;
        private int _localFloor;
        private int _localTick;
        private boolean _localStale = true;
        // where latchTunnel last came up empty, see there
        private BlockPos _noTunnelAt;
        // (Tuning tunnel_no_fakes) the band's picks in a row that ended no path, the band let go for that (its floor and where,
        // refused again for the rest of the task near there), and when the last line about a band refused went out
        private int _bandNoPath;
        private final StoneTunnel _deadBand = new StoneTunnel();
        private int _bandLogAt = Integer.MIN_VALUE / 2;
        // how far around the feet the live look goes, and how long it is good for when nothing else changed. the walls of
        // the hole we just dug are the cheapest stone there is, and the tracker's snapshot (every 7 s, 25 a type, nearest
        // in plain 3d) is the last to hear about them
        private static final int LOCAL_RADIUS = 4;
        private static final int LOCAL_TICKS = 20;
        private static final int NO_FLOOR = Integer.MIN_VALUE;

        private Optional<BlockPos> pickStone(AltoClef mod, Vec3 pos, Predicate<BlockPos> usable, Predicate<BlockPos> notOurs) {
            Predicate<BlockPos> ok = check -> mod.getBlockTracker().blockIsValid(check, _blocks) && notOurs.test(check);
            String over = tunnelOver(mod, pos, ok);
            if (over != null) {
                Debug.logInternal("stone tunnel at floor y " + _tunnel.floor() + " let go: " + over);
                _tunnel.unlatch();
            }
            Optional<BlockPos> best = bestStone(mod, pos, usable, notOurs, ok);
            if (best.isPresent() && latchTunnel(mod, pos, best.get(), ok)) {
                // the pick above was priced for the surface, the band prices things differently
                best = bestStone(mod, pos, usable, notOurs, ok);
            }
            return best.map(b -> reachableStone(mod, pos, b, ok));
        }

        // the tracker's best and the live look's best, whichever scores lower, then the own block fallback like everybody
        private Optional<BlockPos> bestStone(AltoClef mod, Vec3 pos, Predicate<BlockPos> usable, Predicate<BlockPos> notOurs, Predicate<BlockPos> ok) {
            Optional<BlockPos> cached = nearestBlock(mod, pos, notOurs);
            StoneDigRank.Scored local = firstOk(localStones(mod, pos), ok);
            Optional<BlockPos> best = cached;
            if (local != null && (cached.isEmpty() || local.score() < stoneScore(mod, pos.x, pos.y, pos.z, cached.get().getX(), cached.get().getY(), cached.get().getZ()))) {
                best = Optional.of(local.pos());
            }
            return orOwnBlock(mod, pos, usable, best);
        }

        // the cheapest one that passes, the list is sorted
        private static StoneDigRank.Scored firstOk(List<StoneDigRank.Scored> stones, Predicate<BlockPos> ok) {
            for (StoneDigRank.Scored s : stones) {
                if (ok.test(s.pos())) {
                    return s;
                }
            }
            return null;
        }

        // the stone we were asked for around the feet, read straight off the world, scored and sorted (see scanAround).
        // kept while we stand in the same block, the tunnel is the same and nothing broke, the walk in between does not
        // need 300 reads a tick
        private List<StoneDigRank.Scored> localStones(AltoClef mod, Vec3 pos) {
            BlockPos feet = mod.getPlayer().blockPosition();
            int floor = _tunnel.latched() ? _tunnel.floor() : NO_FLOOR;
            int now = WorldHelper.getTicks();
            boolean fresh = !_localStale && feet.equals(_localFeet) && floor == _localFloor && now >= _localTick && now - _localTick < LOCAL_TICKS;
            if (fresh) {
                return _local;
            }
            _localStale = false;
            _localFeet = feet;
            _localFloor = floor;
            _localTick = now;
            _local = scanAround(mod, pos, feet, floor);
            return _local;
        }

        // the rows around our feet, and the band when there is one. the rows in between are a climb from the band and the
        // band is free, so they never win while it has stone, and from up top reading them all was ten thousand reads a scan
        private List<StoneDigRank.Scored> scanAround(AltoClef mod, Vec3 pos, BlockPos feet, int floor) {
            List<StoneDigRank.Scored> out = new ArrayList<>();
            int low = feet.getY() - 1;
            int high = feet.getY() + 2;
            for (int y = low; y <= high; y++) {
                scanRow(mod, pos, feet, y, out);
            }
            if (floor != NO_FLOOR) {
                for (int y = floor; y <= floor + 1; y++) {
                    if (y < low || y > high) {
                        scanRow(mod, pos, feet, y, out);
                    }
                }
            }
            out.sort(Comparator.comparingDouble(StoneDigRank.Scored::score));
            return out;
        }

        private void scanRow(AltoClef mod, Vec3 pos, BlockPos feet, int y, List<StoneDigRank.Scored> out) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int x = feet.getX() - LOCAL_RADIUS; x <= feet.getX() + LOCAL_RADIUS; x++) {
                for (int z = feet.getZ() - LOCAL_RADIUS; z <= feet.getZ() + LOCAL_RADIUS; z++) {
                    if (isOneOfOurs(mod.getWorld().getBlockState(at.set(x, y, z)).getBlock())) {
                        out.add(new StoneDigRank.Scored(new BlockPos(x, y, z), stoneScore(mod, pos.x, pos.y, pos.z, x, y, z)));
                    }
                }
            }
        }

        private boolean isOneOfOurs(Block block) {
            for (Block b : _blocks) {
                if (b == block) {
                    return true;
                }
            }
            return false;
        }

        // the tunnel stops being a tunnel: we walked off, changed dimension, or the band ran out around us (a cave, water,
        // lava, a ravine took it). the next pick is a surface pick again and may latch a new one
        // the reason, null while it goes on
        private String tunnelOver(AltoClef mod, Vec3 pos, Predicate<BlockPos> ok) {
            if (!_tunnel.latched()) {
                return null;
            }
            BlockPos feet = mod.getPlayer().blockPosition();
            if (_tunnel.left(feet.getX(), feet.getZ(), WorldHelper.getCurrentDimension())) {
                return "walked off it or left the dimension";
            }
            return bandLeft(mod, pos, _tunnel.floor(), ok) ? null : "no stone of its band left near";
        }

        // some stone left in the band near us. the live look first, then what the tracker knows: a room we cleared out past
        // the live look still has walls, and walking to one beats calling the tunnel done and going down
        private boolean bandLeft(AltoClef mod, Vec3 pos, int floor, Predicate<BlockPos> ok) {
            Predicate<BlockPos> inBand = check -> StoneDigRank.inBand(check.getY(), floor) && ok.test(check);
            for (StoneDigRank.Scored s : localStones(mod, pos)) {
                if (inBand.test(s.pos())) {
                    return true;
                }
            }
            for (BlockPos known : mod.getBlockTracker().getKnownLocations(_blocks)) {
                if (known.distToCenterSqr(pos) <= BAND_KNOWN_SQ && inBand.test(known)) {
                    return true;
                }
            }
            return false;
        }

        // 16 blocks, squared. a band wall further than this is a walk, not the tunnel we are in
        private static final double BAND_KNOWN_SQ = 256;

        // the floor we last walked, kept past the task (the parent rebuilds it after every craft) so coming back to the same
        // room gets the same band. see StoneTunnel.reuse and StoneDigRank.pickFloor. and which world it is from: a new
        // world's spawn can sit right where the old one's tunnel was
        private static final StoneTunnel BAND_MEMORY = new StoneTunnel();
        private static int bandWorld;

        private static StoneTunnel bandMemory(AltoClef mod) {
            int world = System.identityHashCode(mod.getWorld());
            if (world != bandWorld) {
                BAND_MEMORY.clear();
                bandWorld = world;
            }
            return BAND_MEMORY;
        }

        // the best stone is under our feet and nothing near is cheap, which is how a column straight down started. find the
        // stone line under us and commit to walking it instead. true when we latched
        private boolean latchTunnel(AltoClef mod, Vec3 pos, BlockPos best, Predicate<BlockPos> ok) {
            BlockPos feet = mod.getPlayer().blockPosition();
            // a spot that already said no (no stone line, or a cave where the band would be) says no until we step off it,
            // the deep look is not something to redo every tick
            if (_tunnel.latched() || feet.equals(_noTunnelAt)) {
                return false;
            }
            if (!StoneDigRank.shouldTunnel(feet.getY(), best.getY(), stoneScore(mod, pos.x, pos.y, pos.z, best.getX(), best.getY(), best.getZ()))) {
                return false;
            }
            var dim = WorldHelper.getCurrentDimension();
            boolean noFakes = tunnelNoFakes();
            // (Tuning tunnel_no_fakes) where the server hides what is buried (legitMine, the overworld), a buried cell that may be
            // one of its fakes ends the scan
            Block[] fake = Baritone.settings().legitMine.value && dim == Dimension.OVERWORLD && noFakes ? new Block[1] : null;
            int[] fakeY = new int[1];
            OptionalInt world = floorUnder(mod, feet, fake, fakeY);
            if (fake != null && fake[0] != null) {
                bandLog("stone tunnel: the column under the feet at y " + feet.getY() + " meets a buried "
                        + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(fake[0]).getPath() + " at y " + fakeY[0]
                        + ", maybe one of the anti-xray's fakes: no stone line latched under it (tunnel_no_fakes)");
            }
            OptionalInt floor = StoneDigRank.pickFloor(world, bandMemory(mod).reuse(feet.getX(), feet.getZ(), feet.getY(), dim));
            // the remembered one can be empty where the world's one isn't, so that gets its own go
            if (tryBand(mod, pos, feet, floor, ok, best, noFakes) || (!floor.equals(world) && tryBand(mod, pos, feet, world, ok, best, noFakes))) {
                return true;
            }
            _noTunnelAt = feet;
            return false;
        }

        // latch on floor if its band has stone near us. a band with nothing in it is a cave floor, not a tunnel
        private boolean tryBand(AltoClef mod, Vec3 pos, BlockPos feet, OptionalInt floor, Predicate<BlockPos> ok, BlockPos best, boolean noFakes) {
            if (floor.isEmpty()) {
                return false;
            }
            var dim = WorldHelper.getCurrentDimension();
            int f = floor.getAsInt();
            // (Tuning tunnel_no_fakes) not the band let go for its no paths, and not a band under the stone the pick had: that one
            // is taken where it is
            if (noFakes) {
                String no = _deadBand.latched() && _deadBand.floor() == f && !_deadBand.left(feet.getX(), feet.getZ(), dim)
                        ? StoneDigRank.BAND_NO_PATH + " of its picks in a row ended no path"
                        : StoneDigRank.bandUnder(f, best.getY()) ? "it lies under the stone the pick had, at y " + best.getY() : null;
                if (no != null) {
                    bandLog("stone tunnel at floor y " + f + " refused at feet y " + feet.getY() + ": " + no + " (tunnel_no_fakes)");
                    return false;
                }
            }
            // latched first so the live look reaches the band (and its scores are band scores, it keys on the floor)
            _tunnel.latch(f, feet.getX(), feet.getZ(), dim);
            if (!bandLeft(mod, pos, f, ok)) {
                _tunnel.clear();
                return false;
            }
            bandMemory(mod).latch(f, feet.getX(), feet.getZ(), dim);
            _bandNoPath = 0;
            Debug.logInternal("stone tunnel latched at floor y " + f + ", feet at y " + feet.getY() + ": the best stone at y " + best.getY()
                    + " and none near cheaper, so the band is walked");
            return true;
        }

        // (Tuning tunnel_no_fakes) the key
        private static boolean tunnelNoFakes() {
            return adris.altoclef.util.helpers.Tuning.get("tunnel_no_fakes", 0) > 0;
        }

        // a line about a band refused, once in BAND_LOG_TICKS at most: the latch is looked at again at every step
        private static final int BAND_LOG_TICKS = 600;

        private void bandLog(String line) {
            int t = WorldHelper.getTicks();
            if (t >= _bandLogAt && t - _bandLogAt < BAND_LOG_TICKS) {
                return;
            }
            _bandLogAt = t;
            Debug.logInternal(line);
        }

        // StoneDigRank.tunnelFloor, asked about the world under our feet. with fake set (Tuning tunnel_no_fakes) a buried cell
        // the server may show wrong ends the scan, fake[0] and fakeY[0] then say which and where
        private static OptionalInt floorUnder(AltoClef mod, BlockPos feet, Block[] fake, int[] fakeY) {
            long gameTime = mod.getWorld().getGameTime();
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            return StoneDigRank.tunnelFloor(feet.getY(), underStoneLine(mod, feet, gameTime),
                    y -> naturalStone(mod, at.set(feet.getX(), y, feet.getZ()), gameTime),
                    y -> openCell(mod, at.set(feet.getX(), y, feet.getZ())),
                    y -> {
                        if (fake == null) {
                            return false;
                        }
                        BlockPos cell = new BlockPos(feet.getX(), y, feet.getZ());
                        Block shown = mod.getWorld().getBlockState(cell).getBlock();
                        if (!StoneDigRank.untrusted(buried(mod, cell), shown)) {
                            return false;
                        }
                        fake[0] = shown;
                        fakeY[0] = y;
                        return true;
                    });
        }

        // no air or fluid on any side: a cell the server may hide
        private static boolean buried(AltoClef mod, BlockPos cell) {
            for (Direction d : Direction.values()) {
                if (openCell(mod, cell.relative(d))) {
                    return false;
                }
            }
            return true;
        }

        // air or fluid: a hole in the column, see tunnelFloor
        private static boolean openCell(AltoClef mod, BlockPos at) {
            var state = mod.getWorld().getBlockState(at);
            return state.isAir() || !state.getFluidState().isEmpty();
        }

        // already in the stone: stone under us and beside our feet. that is the level we keep
        private static boolean underStoneLine(AltoClef mod, BlockPos feet, long gameTime) {
            if (!naturalStone(mod, feet.below(), gameTime)) {
                return false;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (naturalStone(mod, feet.relative(d), gameTime)) {
                    return true;
                }
            }
            return false;
        }

        // stone the world made, not a block we put there
        private static boolean naturalStone(AltoClef mod, BlockPos at, long gameTime) {
            return StoneDigRank.stoneLine(mod.getWorld().getBlockState(at).getBlock())
                    && !PlacedByUs.GLOBAL.recent(at.getX(), at.getY(), at.getZ(), gameTime);
        }

        // up on a tower next to the trunk, the highest log in reach first (TreeChop.topDown)
        private Optional<BlockPos> topDown(AltoClef mod, Predicate<BlockPos> inTree) {
            if (!_logsOnly) {
                return Optional.empty();
            }
            int feetY = mod.getPlayer().blockPosition().getY();
            // the whole trunk, not the anchor box: that one only goes LOG_DOWN under the last break, so its "base" was always
            // right under our hands and the tower never counted as a tower
            List<BlockPos> tree = new ArrayList<>();
            for (BlockPos at : mod.getBlockTracker().getKnownLocations(_blocks)) {
                if (TreeChop.inTrunk(_anchor, at) && inTree.test(at)) {
                    tree.add(at);
                }
            }
            Vec3 eye = mod.getPlayer().getEyePosition();
            return Optional.ofNullable(TreeChop.topDown(tree, feetY, check -> eye.distanceToSqr(Vec3.atCenterOf(check)) <= HOLD_REACH_SQ));
        }

        // the last reach decision. the pick runs every tick and raycasts aren't free, so standing in the same block with the
        // same best we just reuse the answer
        private BlockPos _reachFeet;
        private BlockPos _reachBest;
        private BlockPos _reachPick;
        // only stone this close to the eye gets a raycast, past it nothing is going to be in reach anyway
        private static final double REACH_LOOK_SQ = 5 * 5;

        // the score ranks from the feet and doesn't care about the dirt in front of the face, so the best stone can be one
        // we have to walk to while one just as good is right there to hit. when the best is out of reach, a near tie we can
        // hit from here wins (see StoneDigRank.preferReachable)
        private BlockPos reachableStone(AltoClef mod, Vec3 pos, BlockPos best, Predicate<BlockPos> ok) {
            BlockPos feet = mod.getPlayer().blockPosition();
            if (feet.equals(_reachFeet) && best.equals(_reachBest) && (_reachPick.equals(best) || ok.test(_reachPick))) {
                return _reachPick;
            }
            _reachFeet = feet;
            _reachBest = best;
            _reachPick = best;
            if (LookHelper.getReach(best).isPresent()) {
                return best;
            }
            Vec3 eye = mod.getPlayer().getEyePosition();
            double bestScore = stoneScore(mod, pos.x, pos.y, pos.z, best.getX(), best.getY(), best.getZ());
            List<StoneDigRank.Scored> near = new ArrayList<>();
            Set<BlockPos> seen = new HashSet<>();
            seen.add(best);
            for (StoneDigRank.Scored local : localStones(mod, pos)) {
                // sorted, so past the margin there is nothing preferReachable would take anyway
                if (local.score() > bestScore + StoneDigRank.REACH_MARGIN) {
                    break;
                }
                if (seen.add(local.pos()) && eye.distanceToSqr(Vec3.atCenterOf(local.pos())) <= REACH_LOOK_SQ && ok.test(local.pos())) {
                    near.add(local);
                }
            }
            for (BlockPos check : mod.getBlockTracker().getKnownLocations(_blocks)) {
                if (!seen.add(check) || eye.distanceToSqr(Vec3.atCenterOf(check)) > REACH_LOOK_SQ || !ok.test(check)) {
                    continue;
                }
                near.add(new StoneDigRank.Scored(check, stoneScore(mod, pos.x, pos.y, pos.z, check.getX(), check.getY(), check.getZ())));
            }
            BlockPos hittable = StoneDigRank.preferReachable(near, bestScore, StoneDigRank.REACH_MARGIN, StoneDigRank.REACH_CHECKS,
                    check -> LookHelper.getReach(check).isPresent());
            if (hittable != null) {
                _reachPick = hittable;
            }
            return _reachPick;
        }

        // a block of ours going away is a break, and its drop is a tick or two from existing. picking the next block
        // right now is how a log fell and the bot walked off to the next one (-119,69,71 then -119,70,71, no pickup between),
        // so we stand still until the drop shows. the pick that follows has the patience lock for the walk to it
        @Override
        protected void onPursuitGone(AltoClef mod, Object gone) {
            if (!(gone instanceof BlockPos pos) || !pos.equals(_miningPos)) {
                return;
            }
            // a tunnel's cobble lands in vacuum range on its own while the next block cracks, stopping for it is pure cost.
            // the hole it left gave its neighbours an air face though, so the live look goes again
            if (_stoneOnly) {
                _localStale = true;
                // (Tuning tunnel_no_fakes) a stone gone and not banned was broken: the band's no paths are no longer in a row
                if (!mod.getBlockTracker().unreachable(pos)) {
                    _bandNoPath = 0;
                }
                return;
            }
            if (mod.getBlockTracker().unreachable(pos) || mod.getBlockTracker().blockIsValid(pos, _blocks)) {
                // nobody broke it and nobody banned it, it just stopped being a tree. left set, the stall checker and dirtWanted
                // would go on working on that log the whole wander
                if (buriedLog(mod, pos)) {
                    _miningPos = null;
                }
                return;
            }
            if (revealedFake(mod, pos)) {
                // (Tuning exposed_targets_only) a fake of the anti-xray, put right by the server as the dig came near: out for the
                // run, and no break to wait for a drop from (the wait and the next fake were how 975 glowstone went by)
                StringBuilder was = new StringBuilder();
                for (Block block : _blocks) {
                    was.append(was.isEmpty() ? "" : "/").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath());
                }
                Block now = mod.getWorld().getBlockState(pos).getBlock();
                BanPolicy.antiXrayFake(mod.getBans(), WorldHelper.getCurrentDimension(), pos.getX(), pos.getY(), pos.getZ(),
                        was + " turned into " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(now).getPath() + " unbroken");
                _miningPos = null;
                _progressChecker.newTarget();
                _noPath.disarm();
                return;
            }
            Vec3 spot = Vec3.atCenterOf(pos);
            if (mod.getPlayer().getEyePosition().distanceToSqr(spot) > HOLD_REACH_SQ) {
                if (Arrays.asList(_blocks).contains(net.minecraft.world.level.block.Blocks.ANCIENT_DEBRIS)) {
                    Debug.logInternal("debris gone at " + pos.toShortString() + ", too far off to wait for its drop (debris_lava_hold)");
                }
                return;
            }
            // the break is booked (anchor and all) now, the wait must not look like a block we are failing to mine
            noteBreak(mod);
            _miningPos = null;
            _progressChecker.reset();
            expectDrop(false, spot);
            if (adris.altoclef.util.helpers.DebrisHold.on() && Arrays.asList(_blocks).contains(net.minecraft.world.level.block.Blocks.ANCIENT_DEBRIS)) {
                _debrisAt = pos.immutable();
                _debrisHold.begin(WorldHelper.getTicks(), mod.getItemStorage().getItemCount(Items.ANCIENT_DEBRIS), pos.toShortString());
            }
        }

        // (debris_lava_hold) the debris just mined, and the wait for its drop beside lava (DebrisHold)
        private final adris.altoclef.util.helpers.DebrisHold _debrisHold = new adris.altoclef.util.helpers.DebrisHold();
        private BlockPos _debrisAt;
        // who holds the sneak of the block put into the lava (debris_lava_plug)
        private final Object _plugKeys = new Object();

        // the stack going out for it, null while there is room
        private Task _roomForDebris;

        private boolean debrisHold(AltoClef mod) {
            _roomForDebris = null;
            if (!_debrisHold.isLive()) {
                mod.getInputControls().releaseOwnedBy(_plugKeys);
                return false;
            }
            net.minecraft.client.player.LocalPlayer me = mod.getPlayer();
            net.minecraft.world.level.Level world = mod.getWorld();
            ItemEntity drop = null;
            for (ItemEntity e : world.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(_debrisAt).inflate(1.5),
                    e -> e.isAlive() && e.getItem().is(Items.ANCIENT_DEBRIS))) {
                if (drop == null || e.distanceToSqr(me) < drop.distanceToSqr(me)) drop = e;
            }
            ItemPickupRules.Lava lava = ItemPickupRules.lava(world);
            BlockPos feet = me.blockPosition();
            boolean atUs = false;
            for (int up = 0; up <= 2; up++) atUs |= lava.at(feet.getX(), feet.getY() + up, feet.getZ());
            // the game's own pickup box (Player.aiStep)
            boolean reach = drop != null && me.getBoundingBox().inflate(1.0, 0.5, 1.0).intersects(drop.getBoundingBox());
            String danger = debrisDanger(me, world);
            BlockPos low = _debrisAt.below();
            boolean near = lava.at(_debrisAt.getX(), _debrisAt.getY(), _debrisAt.getZ()) || lava.at(low.getX(), low.getY(), low.getZ());
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos side = _debrisAt.relative(d);
                near |= lava.at(side.getX(), side.getY(), side.getZ());
            }
            boolean under = adris.altoclef.util.helpers.DebrisHold.plugOn() && lava.at(low.getX(), low.getY(), low.getZ())
                    && CornerWallTask.wallItems(mod, low).length > 0
                    && CornerWallTask.support(world, me, low, CornerWallTask.BESIDE_SUPPORT) != null;
            StorageHelper.Room room = null;
            if (drop != null && mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(drop.getItem(), false).isEmpty()) {
                StorageHelper.Room r = StorageHelper.garbageView(mod).room(drop.getItem());
                if (r.kind() == adris.altoclef.util.helpers.DropRoom.Kind.EVICT) room = r;
            }
            int[] stand = drop == null || !adris.altoclef.util.helpers.DebrisHold.stepOn()
                    || mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(drop.getItem(), false).isEmpty() ? null
                    : ItemPickupRules.squareStand(ItemPickupRules.terrain(world), lava, _debrisAt.getX(), _debrisAt.getY(), _debrisAt.getZ(),
                    feet.getX(), feet.getY(), feet.getZ());
            boolean hold = _debrisHold.hold(WorldHelper.getTicks(), new adris.altoclef.util.helpers.DebrisHold.View(drop != null,
                    drop != null && ItemPickupRules.lavaBlocksPickup(drop), reach, drop == null ? 0 : drop.getY(),
                    lava.at(_debrisAt.getX(), _debrisAt.getY(), _debrisAt.getZ()), atUs, danger,
                    mod.getItemStorage().getItemCount(Items.ANCIENT_DEBRIS), under, near, stand != null, room != null));
            if (hold && _debrisHold.plug()) {
                CornerWallTask.click(mod, me, world, low, CornerWallTask.BESIDE_SUPPORT, _plugKeys);
            } else {
                mod.getInputControls().releaseOwnedBy(_plugKeys);
                if (hold && _debrisHold.step() && stand != null) debrisStep(mod, me, stand);
                if (hold && _debrisHold.makeRoom() && room != null) {
                    _roomForDebris = new adris.altoclef.tasks.slot.EnsureFreeInventorySlotTask(room.slot().get(), room.victim());
                }
            }
            String said = _debrisHold.log();
            if (said != null) {
                Debug.logInternal(said + String.format(java.util.Locale.ROOT, "; the buddy at %.2f %.2f %.2f", me.getX(), me.getY(), me.getZ())
                        + (drop == null ? "" : String.format(java.util.Locale.ROOT, ", the drop at %.2f %.2f %.2f%s", drop.getX(), drop.getY(), drop.getZ(),
                        mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(drop.getItem(), false).isEmpty() ? ", no room in the bag" : "")));
            }
            return hold;
        }

        // (debris_lava_step) creep to the middle of the cell square to the drop: sneaking never goes over an edge, nor past the middle
        private void debrisStep(AltoClef mod, net.minecraft.client.player.LocalPlayer me, int[] stand) {
            double x = stand[0] + 0.5, z = stand[2] + 0.5;
            mod.getClientBaritone().getPathingBehavior().requestPause();
            mod.getInputControls().hold(baritone.api.utils.input.Input.SNEAK, _plugKeys);
            if (Math.hypot(me.getX() - x, me.getZ() - z) < 0.12) return;
            LookHelper.lookAt(mod, new Vec3(x, me.getEyeY(), z));
            mod.getInputControls().hold(baritone.api.utils.input.Input.MOVE_FORWARD, _plugKeys);
        }

        // what cuts the wait for a debris' drop short: a hit, a ghast in sight, or a foe that can get at us in that second. one behind
        // rock is none of them: a deep tunnel in the deltas has a magma cube within 12 blocks nearly always
        private String debrisDanger(net.minecraft.client.player.LocalPlayer me, net.minecraft.world.level.Level world) {
            if (me.hurtTime > 0) return "hit";
            for (net.minecraft.world.entity.Entity e : world.getEntities(me, me.getBoundingBox().inflate(48), e -> e.isAlive()
                    && e instanceof net.minecraft.world.entity.monster.Enemy
                    && !(e instanceof net.minecraft.world.entity.monster.zombie.ZombifiedPiglin)
                    && !(e instanceof net.minecraft.world.entity.monster.piglin.Piglin))) {
                double d = Math.sqrt(e.distanceToSqr(me));
                boolean counts = e instanceof net.minecraft.world.entity.monster.Ghast || d <= adris.altoclef.util.helpers.TradeGoldRules.DANGER_BLOCKS;
                if (d <= DEBRIS_FOE_CLOSE || counts && me.hasLineOfSight(e)) {
                    return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath()
                            + String.format(java.util.Locale.ROOT, " %.1f off", d);
                }
            }
            return null;
        }

        private static final double DEBRIS_FOE_CLOSE = 4;

        private void debrisSaid() {
            String said = _debrisHold.log();
            if (said != null) Debug.logInternal(said);
        }

        // the block we were on, of kinds the anti-xray hides alone, is another solid block now (see AntiXray.revealedFake)
        private boolean revealedFake(AltoClef mod, BlockPos pos) {
            if (!AntiXray.on() || !mod.getChunkTracker().isChunkLoaded(pos)) return false;
            Dimension dim = WorldHelper.getCurrentDimension();
            boolean hiddenKinds = _blocks.length > 0;
            for (Block block : _blocks) {
                hiddenKinds &= AntiXray.hidden(dim, block);
            }
            return AntiXray.revealedFake(hiddenKinds, mod.getWorld().getBlockState(pos));
        }

        @Override
        protected boolean dropSeen(AltoClef mod, Vec3 spot) {
            return DropWatch.anyNear(mod, spot, DROP_SEEN_RADIUS);
        }

        // a drop that fell further from the block than this was somebody else's
        private static final double DROP_SEEN_RADIUS = 5;

        // the block we were on is gone and we did not give up on it: that was a break, so that is where we are working.
        // stone has its own idea of where to dig next (see StoneDigRank), a neighbourhood would walk it down a shaft
        private void noteBreak(AltoClef mod) {
            BlockPos was = _miningPos;
            if (was == null || _stoneOnly || mod.getBlockTracker().unreachable(was)) {
                return;
            }
            if (!mod.getBlockTracker().blockIsValid(was, _blocks)) {
                _anchor = was;
                _miningPos = null;
            }
        }

        // the drop we are on, or null when there is none or it stopped being worth it
        private ItemEntity lockedDrop(AltoClef mod) {
            ItemEntity drop = _lockedDrop;
            if (drop == null) {
                return null;
            }
            if (!isValid(mod, drop)) {
                _lockedDrop = null;
                _patience.unlock();
                return null;
            }
            return drop;
        }

        // a tick spent walking to the locked drop (not one spent cracking a log on the way, or paused). false when the
        // patience ran out: stuck in leaves, a hole, a pathing hole. the pickup task would take it right back as nearest,
        // so it is banned there too
        private boolean spendOn(AltoClef mod, ItemEntity drop) {
            _patience.tick();
            _patience.progress(mod.getPlayer().distanceTo(drop));
            if (!_patience.expired()) {
                return true;
            }
            Debug.logInternal("Giving up on a drop that never came");
            _patience.giveUp();
            BanPolicy.dropGaveUp(mod.getBans(), drop.getId(), EntityTracker.describe(drop));
            mod.getClientBaritone().getPathingBehavior().forceCancel();
            _lockedDrop = null;
            return false;
        }

        // the nearest drop we want. skipInReach leaves out the ones vanilla is about to put in the bag for us, as long as
        // there is room for them (a full bag is the pickup task's job, it frees a slot when it is touching the drop)
        private Optional<ItemEntity> nearestDrop(AltoClef mod, Vec3 pos, boolean skipInReach) {
            ItemTarget[] wanted = dropTargets();
            if (wanted.length == 0 || !mod.getEntityTracker().itemDropped(wanted)) {
                return Optional.empty();
            }
            Vec3 feet = mod.getPlayer().position();
            Predicate<ItemEntity> worthIt = drop -> {
                if (!mod.getEntityTracker().isEntityReachable(drop) || !_onlyDrops.test(drop.blockPosition())) return false;
                if (!skipInReach) return true;
                Vec3 at = drop.position();
                return !DropPatience.alreadyInReach(at.x - feet.x, at.y - feet.y, at.z - feet.z)
                        || mod.getItemStorage().getSlotsThatCanFitInPlayerInventory(drop.getItem(), false).isEmpty();
            };
            return mod.getEntityTracker().getClosestItemDrop(pos, worthIt, wanted);
        }

        // 6 blocks, squared. anything this close gets picked up before we mine another block
        private static final double DROP_FIRST_RANGE_SQ = TreeChop.DROP_FIRST_RANGE_SQ;

        // 16 blocks, squared. past this a block we placed ourselves is a fair meal
        private static final double OWN_BLOCK_RANGE_SQ = 256;

        private Optional<BlockPos> nearestBlock(AltoClef mod, Vec3 pos, Predicate<BlockPos> usable) {
            // stone gets its own idea of near: sideways and at our level, not the floor (see StoneDigRank)
            if (_stoneOnly) {
                return mod.getBlockTracker().getNearestTracking(pos, usable, (fx, fy, fz, tx, ty, tz) -> stoneScore(mod, fx, fy, fz, tx, ty, tz), _blocks);
            }
            // logs want plain distance: baritone's heuristic prices up like sideways, so the log above us tied with the
            // one next door and below us was nearly free. ores keep the old pick, mining down to them is the point
            if (_logsOnly) {
                return mod.getBlockTracker().getNearestTracking(pos, usable, MineAnchor::distSq, _blocks);
            }
            return mod.getBlockTracker().getNearestTracking(pos, usable, _blocks);
        }

        // something to place with, asked the way the planner asks, so a tower we count on is one it will plan
        private static boolean hasThrowaway(AltoClef mod) {
            return mod.getClientBaritoneSettings().allowPlace.value && mod.getClientBaritone().getInventoryBehavior().hasGenericThrowaway();
        }

        // with placing off nothing we dig could be used, so there is no point in the trip
        private boolean dirtPossible(AltoClef mod, int now) {
            return !dirtLockedOut(now) && mod.getClientBaritoneSettings().allowPlace.value && _scan.dirtAround(mod, now);
        }

        // a lockout further off than any we set is from a world whose clock was not ours
        private static boolean dirtLockedOut(int now) {
            return now < dirtOffUntil && dirtOffUntil - now <= DIRT_OFF_TICKS;
        }

        // baritone has no way to the log and we have nothing to tower with: that's what dirt is for, the log isn't banned yet.
        // no dirtAround here, the getItemTask finds dirt on its own and a log we can't otherwise get is worth the walk
        private boolean askForDirt(AltoClef mod, BlockPos stuck) {
            // nether stems: no dirt down there, the trip would wander a minute and lock every high log out for five
            if (WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
                return false;
            }
            // down a mine the tower goes nowhere, the gamer climbs out first (SmeltSurface.logTick)
            if (!TreeChop.dirtDepthOk(SmeltSurface.depthBelowSky(mod), SmeltSurface.GO_UP_DEPTH)) {
                return false;
            }
            int now = WorldHelper.getTicks();
            int gap = askGap(mod, stuck, now);
            // a log in swinging range isn't missing a tower, the trip would come back with dirt and still no path
            if (!TreeChop.highUp(gap)) {
                return false;
            }
            boolean placing = mod.getClientBaritoneSettings().allowPlace.value;
            boolean holding = mod.getClientBaritone().getInventoryBehavior().hasGenericThrowaway();
            if (!TreeChop.noPathDirt(placing, holding, dirtLockedOut(now), tripsOn(stuck, now), TreeChop.tripsFor(gap))) {
                return false;
            }
            _dirtAsk = stuck.immutable();
            _dirtAskGap = gap;
            return true;
        }

        // how high the tower goes. a flagged log knows its floor, an unflagged one is measured from our feet (it has a trunk
        // under it, so the no path is about getting near it, not up to it)
        private int askGap(AltoClef mod, BlockPos log, int now) {
            TreeReachScan.Look look = _scan.look(mod, log, now);
            if (look.flagged()) {
                return look.gap();
            }
            return Math.max(0, log.getY() - mod.getPlayer().blockPosition().getY());
        }

        // the log the next dirt trip is for, and the ask is used up
        BlockPos takeDirtLog() {
            BlockPos at = _dirtAsk != null ? _dirtAsk : _miningPos;
            _dirtAsk = null;
            return at;
        }

        void backFromDirt() {
            _progressChecker.newTarget();
            _noPath.disarm();
        }

        // false for a log high over the ground (canopy, or a trunk with its bottom cut away) when we have nothing to tower
        // with and no dirt to get it from. an intact trunk is never flagged, it opens up as it is cut
        private boolean worthTheTrip(AltoClef mod, BlockPos log) {
            int now = WorldHelper.getTicks();
            TreeReachScan.Look look = _scan.look(mod, log, now);
            // most logs are not even flagged, and the bag and the dirt look are not free
            if (!look.flagged() || look.fromGround()) {
                return true;
            }
            return !TreeReach.skip(true, false, hasThrowaway(mod), dirtPossible(mod, now));
        }

        // how much more dirt to dig before the log we are on. 0 when that one needs no tower, or we hold enough blocks for the
        // climb, or we are mid swing at it, or there is no dirt about
        private int dirtWanted(AltoClef mod) {
            if (_dirtAsk != null) {
                // askForDirt only asks with nothing to place in the bag, so the whole tower
                return TreeReach.dirtWanted(_dirtAskGap);
            }
            BlockPos at = _miningPos;
            if (!_logsOnly || at == null || mod.getControllerExtras().isBreakingBlock()) {
                return 0;
            }
            int now = WorldHelper.getTicks();
            TreeReachScan.Look look = _scan.look(mod, at, now);
            if (!look.flagged() || look.fromGround() || !dirtPossible(mod, now)) {
                return 0;
            }
            // one trip per tree on this road. a second one for a giant only comes from askForDirt, once the tower ran dry
            if (tripsOn(at, now) > 0) {
                return 0;
            }
            // what the planner places from, the same list hasGenericThrowaway goes by. the old hardcoded four missed the rest
            // of the list, so a bag full of andesite still sent us off digging dirt
            List<Item> throwaways = mod.getClientBaritoneSettings().acceptableThrowawayItems.value;
            int held = mod.getItemStorage().getItemCount(throwaways.toArray(Item[]::new));
            return TreeReach.dirtShortfall(look.gap(), held);
        }

        private static void dirtOff(int now, int ticks) {
            dirtOffUntil = now + ticks;
        }

        private static void dirtTrip(BlockPos log, int now) {
            dirtTreeTrips = tripsOn(log, now) + 1;
            dirtTreeAt = log;
            dirtTreeTick = now;
        }

        // trips already made for this log's tree, while they still count
        private static int tripsOn(BlockPos log, int now) {
            boolean recent = dirtTreeAt != null && log != null && now >= dirtTreeTick && now - dirtTreeTick < DIRT_TREE_TICKS
                    && TreeStrikes.sameTree(dirtTreeAt, log);
            return recent ? dirtTreeTrips : 0;
        }

        // the nether has no floating blocks of its own, so one over a drop is a bridge of ours (or a ledge) and stays up
        private boolean hangsInTheNether(AltoClef mod, BlockPos at) {
            if (WorldHelper.getCurrentDimension() != Dimension.NETHER) return false;
            boolean inView = mod.getChunkTracker().isChunkLoaded(at)
                    || adris.altoclef.util.helpers.Tuning.get("hang_in_view", 1) <= 0;
            return _hanging.hangs(at.immutable(), inView, k -> {
                BlockState below = mod.getWorld().getBlockState(at.below(k));
                return below.isAir() || below.getFluidState().is(FluidTags.LAVA);
            });
        }

        // one of the blocks we are after, still standing, not given up on, and close enough to keep swinging at
        private boolean stillOurs(AltoClef mod, BlockPos pos) {
            if (mod.getBlockTracker().unreachable(pos)) return false;
            if (hangsInTheNether(mod, pos)) return false;
            if (buriedLog(mod, pos)) return false;
            if (!mod.getBlockTracker().blockIsValid(pos, _blocks)) return false;
            // same answer as isValid, or a block that went unbreakable got dropped there and handed straight back here
            if (!WorldHelper.canBreak(mod, pos)) return false;
            // a block we placed is scaffolding, holding on to it skipped the notOurs filter in pickBlock. stone only: everyone
            // else has the "nothing else within 16, take our own" fallback, and dropping that pick every tick would just repick it
            if (_stoneOnly && PlacedByUs.GLOBAL.recent(pos.getX(), pos.getY(), pos.getZ(), mod.getWorld().getGameTime())) return false;
            return mod.getPlayer().getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= HOLD_REACH_SQ;
        }

        // the mid-break block is only worth holding on to while we can still hit it
        private static final double HOLD_REACH_SQ = 5.5 * 5.5;

        // the block we are breaking beats a never-tried one no matter how close the new one is. a drop beats a block we
        // haven't started yet: getClosestTo only hands one out when it should win, and the one the break just made shows up
        // a tick after the block is gone, by when we already picked the next log. once the block is started (MineStick) or
        // we are on a drop, nothing but a drop about to despawn moves us
        @Override
        protected boolean mustSwitchTo(AltoClef mod, Object current, Object candidate) {
            if (candidate instanceof ItemEntity drop) {
                boolean held = current instanceof BlockPos at && _stick.isHolding(at);
                return MineStick.dropMayTakeOver(current instanceof ItemEntity, held, MineStick.aboutToDespawn(drop.getAge()));
            }
            return candidate instanceof BlockPos b && _stick.isHolding(b);
        }

        // stone goes by its own score, not distance. the remembered heuristic retry is out: it compares path costs baritone
        // worked out from wherever we stood back then, and a deep stone that once looked cheap keeps winning on that. a new
        // stone takes over when it is SWITCH_MARGIN cheaper from where we stand, a drop the way it always did minus the retry
        @Override
        protected SwitchCall switchCall(AltoClef mod, Object current, Object candidate) {
            if (!_stoneOnly) {
                return SwitchCall.NO_OPINION;
            }
            if (mustSwitchTo(mod, current, candidate)) {
                return SwitchCall.SWITCH;
            }
            if (current instanceof BlockPos now && candidate instanceof BlockPos next) {
                // without the standing-on part: two stones side by side under us each pay it from their own column, one
                // step after either moves our feet over the line, and they took turns every tick while we stood there
                return StoneDigRank.switches(switchScore(mod, now), switchScore(mod, next)) ? SwitchCall.SWITCH : SwitchCall.STAY;
            }
            Vec3 me = mod.getPlayer().position();
            return MineStick.clearlyCloser(getPos(mod, candidate).distanceToSqr(me), getPos(mod, current).distanceToSqr(me)) ? SwitchCall.SWITCH : SwitchCall.STAY;
        }

        @Override
        public void resetSearch() {
            super.resetSearch();
            forgetFocus();
        }

        private void forgetFocus() {
            forgetDropExpect();
            _debrisHold.clear();
            debrisSaid();
            _anchor = null;
            _anchorAnnounced = false;
            _lockedDrop = null;
            _patience.clear();
            _dirtAsk = null;
            _sweepTree = null;
            if (_tunnel.latched()) {
                Debug.logInternal("stone tunnel at floor y " + _tunnel.floor() + " let go: the search starts afresh");
            }
            _tunnel.clear();
            _localStale = true;
            _noTunnelAt = null;
        }

        @Override
        protected Vec3 getOriginPos(AltoClef mod) {
            return mod.getPlayer().position();
        }

        // the buddy's fork: with ores hidden from the client (legitMine) the ores it sees are a cave's, and a cave killed it
        // without iron armour, to zombies and skeletons, within minutes (the runner, 1 Nov 2026). until it wears the whole iron
        // set (15 points) an ore counts within five blocks only, the ones its own branch tunnel opens; the rest is the branch
        // mine's (getWanderTask below). (10, a chestplate and leggings, let it walk into a cave to an ore it saw there, where
        // two skeletons shot it dead, the runner, 2 Nov 2026)
        // (by what is looked for, not by the block in the world: an ore the tracker knows 200 blocks off lies in a chunk the
        // client has unloaded, where the world says air, and the rule let it through; it walked to coal 200 blocks off
        // through the caves without armour, for its shield's smelting, the runner, 2 Nov 2026, attempt 87)
        static boolean nearUnarmoured(AltoClef mod, BlockPos pos, Block[] blocks) {
            if (!Baritone.settings().legitMine.value || mod.getPlayer() == null) return true;
            // (debris_tunnel) a debris the tunnel has just opened counts once the server has had time to put a fake right
            if (adris.altoclef.util.helpers.DebrisLine.on() && mod.getWorld().getBlockState(pos).is(net.minecraft.world.level.block.Blocks.ANCIENT_DEBRIS)
                    && !adris.altoclef.util.helpers.DebrisLine.ORDER.settled(pos.asLong(), mod.getWorld().getGameTime())) return false;
            boolean ore = false, gold = false;
            for (Block b : blocks) {
                String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
                ore |= id.endsWith("_ore");
                gold |= id.endsWith("gold_ore") && !id.contains("nether");
            }
            // (Tuning gold_poke_shafts) an ore whose face the gold mine's poke holes showed counts wherever it lies: a hole's far
            // end shows rock 5 to the side, and the buddy walks on along the tunnel
            if (!ore || pos.closerToCenterThan(mod.getPlayer().position(), 5)
                    || adris.altoclef.tasks.movement.PokeMineTask.oreShown(pos)) return true;
            if (mod.getPlayer().getArmorValue() < 15) return false;
            // (the buddy's fork, Tuning gold_cave_safe, on by default, 12 Nov 2026, steering 170: with the golden helmet on (15
            // armour) the cave gold the tracker knows counts, not only the tunnel's own walls; none within SCULK_GUARD of sculk
            // (the deep dark, where a warden killed a buddy in full iron, 3 Nov) and none beside lava)
            if (gold && adris.altoclef.util.helpers.Tuning.get("gold_cave_safe", 0) > 0) {
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                    if (mod.getWorld().getFluidState(pos.relative(d)).is(net.minecraft.tags.FluidTags.LAVA)) return false;
                }
                if (sculkNear(mod, pos)) return false;
            }
            return true;
        }

        // (gold_cave_safe) sculk within SCULK_GUARD of a far ore, looked up once a SCULK_LOOK_TICKS for each ore (a scan of
        // that cube is some 36,000 blocks)
        static final int SCULK_GUARD = 16;
        static final long SCULK_LOOK_TICKS = 600;
        private static final java.util.Map<Long, long[]> SCULK_SEEN = new java.util.HashMap<>();

        private static boolean sculkNear(AltoClef mod, BlockPos pos) {
            long now = mod.getWorld().getGameTime();
            long[] seen = SCULK_SEEN.get(pos.asLong());
            if (seen != null && now >= seen[0] && now - seen[0] < SCULK_LOOK_TICKS) return seen[1] != 0;
            if (SCULK_SEEN.size() > 512) SCULK_SEEN.clear();
            boolean near = adris.altoclef.tasks.movement.BranchMineTask.nearestSculk(mod, pos, SCULK_GUARD) != null;
            SCULK_SEEN.put(pos.asLong(), new long[]{now, near ? 1 : 0});
            return near;
        }

        // (debris_tunnel) the tunnel's next leg, or null while there is none
        private static Task debrisTunnel(AltoClef mod) {
            net.minecraft.world.level.Level world = mod.getWorld();
            BlockPos feet = mod.getPlayer().blockPosition();
            int[] to = adris.altoclef.util.helpers.DebrisLine.ORDER.tick(world.getGameTime(), feet.getX(), feet.getY(), feet.getZ(), (x, y, z) -> {
                if (!world.hasChunk(x >> 4, z >> 4)) return adris.altoclef.util.helpers.DebrisLine.Cell.UNKNOWN;
                BlockPos at = new BlockPos(x, y, z);
                net.minecraft.world.level.block.state.BlockState st = world.getBlockState(at);
                if (st.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) return adris.altoclef.util.helpers.DebrisLine.Cell.LAVA;
                return st.getCollisionShape(world, at).isEmpty() ? adris.altoclef.util.helpers.DebrisLine.Cell.OPEN
                        : adris.altoclef.util.helpers.DebrisLine.Cell.SOLID;
            });
            String said = adris.altoclef.util.helpers.DebrisLine.ORDER.log();
            if (said != null) adris.altoclef.Debug.logInternal(said);
            if (to == null) return null;
            // the diamond pickaxe is for the debris while a cheaper one digs the netherrack, brought from the bag into the hotbar,
            // where baritone's tools look. with the iron one left in the bag 600 blocks of tunnel wore the diamond one through,
            // and a new one took a quarter of an hour in the overworld
            adris.altoclef.util.helpers.ToolPick.kitOffRock(System.currentTimeMillis() + 30_000);
            adris.altoclef.util.helpers.HotbarTools.forBlocks(mod, net.minecraft.world.level.block.Blocks.NETHERRACK);
            return new adris.altoclef.tasks.movement.GetToBlockTask(new BlockPos(to[0], to[1], to[2]));
        }

        @Override
        protected Task getWanderTask(AltoClef mod) {
            // (Tuning fly_scout, off) a wander for a block that grows in some biomes only is said to the buddy, whose
            // scouting flight may take it to such a biome (BiomeWant)
            if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD && mod.getWorld() != null) {
                adris.altoclef.util.helpers.BiomeWant.wander(_blocks, mod.getWorld().getGameTime());
                // (surface_wander) and a wander for something only on the surface says so: the wander's depth line, the
                // explore's aim at the surface and the climb out read it (SurfaceWant)
                adris.altoclef.util.helpers.SurfaceWant.wander(_blocks, mod.getWorld().getGameTime());
            }
            // (Tuning wart_fortress_search, a fault fix of 16 Dec 2026, on) nether wart grows in a fortress's gardens only: with
            // none in view the wander is the blaze rods' fortress search (the sweep of the structure cells, then the old search
            // that travels round the chunks of nether bricks), not a walk in one direction. one wart order wandered 40 minutes
            // south-east with the fortress's gardens 280 blocks north-west; another arrived on a fortress's bricks, took the one
            // wart in view and wandered off for 40 minutes (realfort-wrat1 r16 and r12, 16 Dec 2026)
            if (wartFortressSearchOn() && WorldHelper.getCurrentDimension() == Dimension.NETHER
                    && Arrays.asList(_blocks).contains(net.minecraft.world.level.block.Blocks.NETHER_WART)) {
                return wartFortressSearch(mod);
            }
            // (Tuning forest_sweep, 18 Dec 2026, off) a block that grows in one nether forest only: with none in view the wander
            // is that forest's sweep of the structure cells round the portal (ObtainSweep.forest), not Baritone's explore round
            // the start, whose rings of about 250 blocks are smaller than the nether's biomes
            if (forestSweepOn() && WorldHelper.getCurrentDimension() == Dimension.NETHER) {
                Task forest = forestSweep(mod);
                if (forest != null) return forest;
            }
            // (Tuning forest_line, on) or a wander that goes one way out after its rings: it is told which forest (ForestLine)
            if (adris.altoclef.util.helpers.ForestLine.on() && WorldHelper.getCurrentDimension() == Dimension.NETHER) {
                List<String> paths = new ArrayList<>();
                for (Block b : _blocks) {
                    paths.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath());
                }
                NetherSweepPlanner.Goal goal = ObtainSweep.forestFor(paths);
                if (goal != null) {
                    adris.altoclef.util.helpers.ForestLine.ORDER.want(goal.name().toLowerCase(java.util.Locale.ROOT),
                            mod.getWorld().getGameTime(), mod.getPlayer().getX(), mod.getPlayer().getZ());
                }
            }
            // (Tuning debris_tunnel, on) ancient debris is dug for: a stair down to its height and a tunnel there (DebrisLine)
            if (adris.altoclef.util.helpers.DebrisLine.on() && WorldHelper.getCurrentDimension() == Dimension.NETHER
                    && Arrays.asList(_blocks).contains(net.minecraft.world.level.block.Blocks.ANCIENT_DEBRIS)) {
                Task dig = debrisTunnel(mod);
                if (dig != null) return dig;
            }
            // the buddy's fork: with ores hidden from the client (legitMine) a walk over the ground never shows one. down to
            // the ore's height and a branch mine there instead
            if (Baritone.settings().legitMine.value && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
                Integer y = adris.altoclef.tasks.movement.BranchMineTask.bestY(_blocks);
                if (y != null) {
                    return new adris.altoclef.tasks.movement.BranchMineTask(_blocks, y);
                }
            }
            return super.getWanderTask(mod);
        }

        @Override
        protected boolean stillLooking(AltoClef mod) {
            // a drop we can see is an answer too, but getClosestTo already counts those before we get asked
            return mod.getBlockTracker().scanPending(_blocks);
        }

        @Override
        protected Task onTick(AltoClef mod) {
            if (_miningPos != null) {
                _targetNow = _miningPos.immutable();
                _targetAt = WorldHelper.getTicks();
            }
            if (debrisHold(mod)) {
                setDebugState("Standing still for the debris beside lava");
                return _roomForDebris;
            }
            // (Tuning stone_pit_first) the pit first, ahead of the pursuit's watches: what it digs is no stone of ours
            Task pit = stonePit(mod);
            if (pit != null) {
                return pit;
            }
            // (Tuning log_far_surface) up to the surface first, the logs are out of reach from down here
            Task up = logClimb(mod);
            if (up != null) {
                return up;
            }
            if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
                _progressChecker.reset();
            }
            NoPathScope.Verdict noPath = noPathVerdict(mod);
            if (noPath != NoPathScope.Verdict.NONE) {
                giveUpNoPath(mod, noPath);
            }
            if (_miningPos != null && !_progressChecker.check(mod, _miningPos)) {
                mod.getClientBaritone().getPathingBehavior().forceCancel();
                if (_logsOnly && farLog(mod, _miningPos) && startClimb(mod, "got nowhere on the log at " + _miningPos.toShortString())) {
                    // (log_far_surface) no ban, no strike and no dirt trip: the log is no worse than any other from up there
                    _miningPos = null;
                    _progressChecker.newTarget();
                    return logClimb(mod);
                }
                if (_logsOnly && askForDirt(mod, _miningPos)) {
                    // same deal as giveUpNoPath: a path that goes nowhere with an empty bag gets a tower before a ban
                    Debug.logMessage("Got nowhere on the log at " + _miningPos.toShortString() + ", getting dirt to tower up to it.");
                    _miningPos = null;
                    _progressChecker.newTarget();
                    return super.onTick(mod);
                }
                Debug.logMessage("Failed to mine block. Suggesting it may be unreachable.");
                // a short ban right away (the tracker honours it, so the next pick is somewhere else) and a strike, three of which
                // is the long one. the short one used to be a set of this task's own that no other task could see
                BanPolicy.miningStalled(mod.getBans(), WorldHelper.getCurrentDimension(), _miningPos.getX(), _miningPos.getY(), _miningPos.getZ());
                mod.getBlockTracker().requestBlockUnreachable(_miningPos, 2, "mining got nowhere");
                if (_logsOnly) {
                    giveUpTree(mod, _miningPos);
                } else if (!_stoneOnly && stallVeinStillOn()) {
                    stallStill(mod, _miningPos);
                }
                _miningPos = null;
                _progressChecker.newTarget();
            }
            return super.onTick(mod);
        }

        // (Tuning stall_vein_still, a fix of 19 Nov 2026, on) a second 'got nowhere' within a minute with the feet still within
        // three blocks of where the first left them takes the rest of the vein out for five minutes. one cell's minute at a
        // time, a pond's 25 cells of sand under water went round for the whole five-minute limit with the buddy afloat over them
        static boolean stallVeinStillOn() {
            return adris.altoclef.util.helpers.Tuning.get("stall_vein_still", 0) > 0;
        }

        // (Tuning nopath_cluster, a fix of 3 Dec 2026, on) records a timed-out search and says whether the one before was for a
        // block of the same patch (NoPathScope.clusterRepeat); stone and logs keep their own rules
        private boolean clusterRepeat(BlockPos stuck, NoPathScope.Verdict verdict) {
            if (verdict != NoPathScope.Verdict.TIMED_OUT || _stoneOnly || _logsOnly
                    || adris.altoclef.util.helpers.Tuning.get("nopath_cluster", 0) <= 0) {
                return false;
            }
            int now = WorldHelper.getTicks();
            boolean again = NoPathScope.clusterRepeat(_timedOutPos, _timedOutAt, stuck, now);
            _timedOutPos = again ? null : stuck.immutable();
            _timedOutAt = now;
            return again;
        }

        // (Tuning water_top_scope, a fix of 31 Dec 2026, on) the third timed-out search in a row from the water's top for a block
        // under water (NoPathScope.WaterTopRow); stone and logs keep their own rules
        private boolean waterTopRepeat(AltoClef mod, BlockPos stuck, NoPathScope.Verdict verdict) {
            if (verdict != NoPathScope.Verdict.TIMED_OUT || _stoneOnly || _logsOnly || !NoPathScope.waterTopOn()) return false;
            BlockPos feet = mod.getPlayer().blockPosition();
            int top = waterTop(mod, feet);
            boolean afloat = top != Integer.MIN_VALUE && Math.abs(feet.getY() - top) <= 1 && underWater(mod, stuck);
            return _waterTopRow.timedOut(afloat, WorldHelper.getTicks());
        }

        private static boolean underWater(AltoClef mod, BlockPos pos) {
            int top = waterTop(mod, pos);
            return top != Integer.MIN_VALUE && pos.getY() < top;
        }

        // the y of the water a column ends in, MIN_VALUE for land, ice or a column out of view
        private static int waterTop(AltoClef mod, BlockPos pos) {
            var level = mod.getWorld();
            if (!mod.getChunkTracker().isChunkLoaded(pos)) return Integer.MIN_VALUE;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) - 1;
            return level.getFluidState(new BlockPos(pos.getX(), top, pos.getZ())).is(net.minecraft.tags.FluidTags.WATER) ? top : Integer.MIN_VALUE;
        }

        static boolean sameSpot(BlockPos a, BlockPos b) {
            return Math.abs(a.getX() - b.getX()) <= 3 && Math.abs(a.getY() - b.getY()) <= 3 && Math.abs(a.getZ() - b.getZ()) <= 3;
        }

        private void stallStill(AltoClef mod, BlockPos stuck) {
            BlockPos feet = mod.getPlayer().blockPosition();
            int now = WorldHelper.getTicks();
            boolean still = _stallFeet != null && now - _stallFeetAt <= 1200 && sameSpot(feet, _stallFeet);
            _stallFeetAt = now;
            if (!still) {
                _stallFeet = feet;
                _stallStill = 1;
                return;
            }
            if (++_stallStill < 2) {
                return;
            }
            var dim = WorldHelper.getCurrentDimension();
            List<BlockPos> cells = NoPathScope.cells(stuck, mod.getBlockTracker().getKnownLocations(_blocks), NoPathScope.Verdict.EXHAUSTED, true);
            Set<Bans.Key> vein = new LinkedHashSet<>();
            for (BlockPos cell : cells) {
                vein.add(Bans.Key.block(dim, cell.getX(), cell.getY(), cell.getZ()));
            }
            BanPolicy.stallVeinStill(mod.getBans(), vein, stuck.getX(), stuck.getY(), stuck.getZ());
            Debug.logMessage("Got nowhere twice from one spot, skipping the vein near " + stuck.getX() + " " + stuck.getY() + " "
                    + stuck.getZ() + " for five minutes (" + cells.size() + " cells, stall_vein_still).");
            _stallFeet = null;
            _stallStill = 0;
        }

        // baritone's search for the block came back empty. the six second progress checker would get to the same ban, 6 s
        // (and a failed search or three) later, standing still the whole time. NONE when we aren't after a block, were away
        // from the wheel (the failures counted then were somebody else's asks), or can swing at it from here anyway
        private NoPathScope.Verdict noPathVerdict(AltoClef mod) {
            int now = WorldHelper.getTicks();
            boolean away = now - _lastTickAt > 2;
            _lastTickAt = now;
            // a block that is gone or already given up on is not what a search is for anymore (the wander that takes over from
            // a pursuit that ended would get blamed on it)
            if (_miningPos == null || mod.getBlockTracker().unreachable(_miningPos) || !mod.getBlockTracker().blockIsValid(_miningPos, _blocks)) {
                _noPath.disarm();
                return NoPathScope.Verdict.NONE;
            }
            var pathing = mod.getClientBaritone().getPathingBehavior();
            // failures first, then exhausted: the pathing thread writes them the other way round
            int failures = pathing.calcFailures();
            int exhausted = pathing.calcExhausted();
            boolean inReach = mod.getPlayer().getEyePosition().distanceToSqr(Vec3.atCenterOf(_miningPos)) <= HOLD_REACH_SQ
                    || mod.getControllerExtras().isBreakingBlock();
            if (away || inReach || !_noPath.armed()) {
                _noPath.arm(failures, exhausted);
                return NoPathScope.Verdict.NONE;
            }
            return _noPath.poll(failures, exhausted, pathing.isPathing());
        }

        // the block, and when the search looked at everything, the rest of its vein for a short while. a timed out search says
        // nothing about the neighbours, they may be a short walk from where it gave up
        private void giveUpNoPath(AltoClef mod, NoPathScope.Verdict verdict) {
            BlockPos stuck = _miningPos;
            var dim = WorldHelper.getCurrentDimension();
            mod.getClientBaritone().getPathingBehavior().forceCancel();
            if (_logsOnly && farLog(mod, stuck) && startClimb(mod, "no way to the log at " + stuck.toShortString()
                    + (verdict == NoPathScope.Verdict.EXHAUSTED ? " (searched it all)" : " (search timed out)"))) {
                // (log_far_surface) no ban and no strike, no dirt trip either: from up there the log is no worse than any other
                _miningPos = null;
                _progressChecker.newTarget();
                _noPath.disarm();
                return;
            }
            if (_logsOnly && askForDirt(mod, stuck)) {
                // no ban, no strike: with dirt in the bag baritone towers up beside the trunk. a second no path after the trip
                // (tripsOn) is the real one and lands below
                Debug.logMessage("No way to the log at " + stuck.getX() + " " + stuck.getY() + " " + stuck.getZ() + " yet, getting dirt to tower up to it.");
                _miningPos = null;
                _progressChecker.newTarget();
                _noPath.disarm();
                return;
            }
            // stone and logs have no veins to speak of (a hillside, a tree with its own rules)
            boolean veins = verdict == NoPathScope.Verdict.EXHAUSTED && !_stoneOnly && !_logsOnly;
            boolean cluster = clusterRepeat(stuck, verdict);
            boolean waterTop = waterTopRepeat(mod, stuck, verdict);
            List<BlockPos> cells = waterTop ? NoPathScope.underWater(stuck, mod.getBlockTracker().getKnownLocations(_blocks), pos -> underWater(mod, pos))
                    : cluster ? NoPathScope.clusterCells(stuck, mod.getBlockTracker().getKnownLocations(_blocks))
                    : NoPathScope.cells(stuck, veins ? mod.getBlockTracker().getKnownLocations(_blocks) : List.of(), verdict, veins);
            BanPolicy.noPathBlock(mod.getBans(), dim, stuck.getX(), stuck.getY(), stuck.getZ());
            Set<Bans.Key> vein = new LinkedHashSet<>();
            for (int i = 1; i < cells.size(); i++) {
                BlockPos cell = cells.get(i);
                vein.add(Bans.Key.block(dim, cell.getX(), cell.getY(), cell.getZ()));
            }
            if (!vein.isEmpty() && waterTop) {
                BanPolicy.noPathUnderWater(mod.getBans(), vein, stuck.getX(), stuck.getY(), stuck.getZ());
            } else if (!vein.isEmpty() && cluster) {
                BanPolicy.noPathCluster(mod.getBans(), vein, stuck.getX(), stuck.getY(), stuck.getZ());
            } else if (!vein.isEmpty()) {
                BanPolicy.noPathVein(mod.getBans(), vein, stuck.getX(), stuck.getY(), stuck.getZ());
            }
            // a strike either way, like the stall this replaces: a block that times out every time has to reach the long ban.
            // a timed out search to something far off gets the long ban at once: walking toward it resets the strike count
            // (the ban book counts a closer approach as a new try), so the same far block came back every couple of minutes
            mod.getBlockTracker().requestBlockUnreachable(stuck,
                    NoPathScope.strikesAllowed(verdict, mod.getPlayer().blockPosition().distSqr(stuck)), "no path to it");
            if (_logsOnly) {
                // the stall used to be what counted a tree's strikes, and the pick relies on them to leave a canopy
                giveUpTree(mod, stuck);
            }
            Debug.logMessage("No way to the block at " + stuck.getX() + " " + stuck.getY() + " " + stuck.getZ()
                    + (verdict == NoPathScope.Verdict.EXHAUSTED ? " (searched it all)" : " (search timed out)")
                    + (vein.isEmpty() ? "" : waterTop ? ", skipping what lies under water for five minutes (" + vein.size() + " cells, water_top_scope)"
                    : cluster ? ", skipping its patch for five minutes (" + vein.size() + " cells, nopath_cluster)"
                    : ", skipping its vein too") + ".");
            // (Tuning tunnel_no_fakes) a band whose picks end no path, BAND_NO_PATH in a row, is let go: a latch keeps the pit away
            // (StoneDigRank.pitWanted), and its band's stones won every pick over any other
            if (_stoneOnly && _tunnel.latched() && StoneDigRank.inBand(stuck.getY(), _tunnel.floor())) {
                _bandNoPath++;
                if (tunnelNoFakes() && StoneDigRank.bandStuck(_bandNoPath)) {
                    BlockPos feet = mod.getPlayer().blockPosition();
                    Debug.logInternal("stone tunnel at floor y " + _tunnel.floor() + " let go: " + _bandNoPath
                            + " picks in its band in a row ended no path, so the pick is priced from the feet again and the pit may start (tunnel_no_fakes)");
                    _deadBand.latch(_tunnel.floor(), feet.getX(), feet.getZ(), dim);
                    _tunnel.unlatch();
                    _bandNoPath = 0;
                    _localStale = true;
                }
            }
            _miningPos = null;
            _progressChecker.newTarget();
            _noPath.disarm();
        }

        // the per block ban is over in a minute and the same canopy came right back. the second stall on one tree gives up on
        // all of it for five minutes (it goes in the shared ban book, so any other task honours it too), and the anchor goes so
        // the next pick can't walk back into the tree it was just banned from
        private void giveUpTree(AltoClef mod, BlockPos stalled) {
            var dim = WorldHelper.getCurrentDimension();
            List<BlockPos> spots = STRIKES.strike(dim, stalled, WorldHelper.getTicks());
            if (spots.isEmpty()) {
                return;
            }
            // the spots that stalled go in themselves, the tracker may not know a log we were standing at
            Set<Bans.Key> logs = new LinkedHashSet<>();
            for (BlockPos spot : spots) {
                logs.add(Bans.Key.block(dim, spot.getX(), spot.getY(), spot.getZ()));
            }
            for (BlockPos log : mod.getBlockTracker().getKnownLocations(_blocks)) {
                for (BlockPos spot : spots) {
                    if (TreeStrikes.sameTree(spot, log)) {
                        logs.add(Bans.Key.block(dim, log.getX(), log.getY(), log.getZ()));
                        break;
                    }
                }
            }
            BanPolicy.treeGaveUp(mod.getBans(), logs, stalled.getX(), stalled.getY(), stalled.getZ());
            _anchor = null;
            _anchorAnnounced = false;
            Debug.logMessage("Giving up on the tree at " + stalled.getX() + " " + stalled.getY() + " " + stalled.getZ() + ", on to another one.");
            // (log_far_surface) three trees in a row with no log mined: out of reach from here, up to the surface
            int logsNow = mod.getItemStorage().getItemCount(ItemHelper.LOG);
            treesRow = adris.altoclef.util.helpers.LogReach.row(treesRow, rowLogs, logsNow);
            rowLogs = logsNow;
            if (adris.altoclef.util.helpers.LogReach.on() && adris.altoclef.util.helpers.LogReach.outOfReach(treesRow)
                    && startClimb(mod, "logs out of reach from here, " + treesRow + " trees given up in a row with no log mined")) {
                treesRow = 0;
            }
        }

        // ---- (Tuning log_far_surface, a fix of 14 Nov 2026, on) logs seen from deep under the ground (LogReach). static for the
        // same reason as the strikes: the parent rebuilds this task whenever it likes, and the climb has to outlive that
        private static long climbSince = Long.MIN_VALUE;
        private static int climbY;
        private static Task climbTask;
        private static long climbOffUntil = Long.MIN_VALUE;
        // (Tuning pickless_way_out) the climb under way is the walk back up the trail (TrailBackTask), not baritone's by hand
        private static boolean climbTrail;
        static final long TRAIL_CAP = adris.altoclef.tasks.movement.TrailBackTask.CAP;
        // trees given up in a row, and the bag's logs at the last one
        private static int treesRow;
        private static int rowLogs;

        // how far under the sky's height over the column the feet are
        private static int depthBelowSky(AltoClef mod, BlockPos feet) {
            return mod.getWorld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ())
                    - feet.getY();
        }

        // a log far over the feet of a buddy under a roof, in the overworld, with the key on
        private boolean farLog(AltoClef mod, BlockPos log) {
            if (log == null || !adris.altoclef.util.helpers.LogReach.on() || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD
                    || mod.getPlayer() == null) {
                return false;
            }
            BlockPos feet = mod.getPlayer().blockPosition();
            return adris.altoclef.util.helpers.LogReach.farFromHere(depthBelowSky(mod, feet), log.getY() - feet.getY());
        }

        // the climb begins (true), or not: one is under way, the last gave up less than five minutes ago, or there is no roof
        private static boolean startClimb(AltoClef mod, String why) {
            long now = mod.getWorld().getGameTime();
            if (climbSince != Long.MIN_VALUE || now < climbOffUntil || mod.getPlayer() == null
                    || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
                return climbSince != Long.MIN_VALUE;
            }
            BlockPos feet = mod.getPlayer().blockPosition();
            int depth = depthBelowSky(mod, feet);
            if (depth <= adris.altoclef.util.helpers.LogReach.ROOF) {
                return false;
            }
            climbSince = now;
            climbY = feet.getY() + depth;
            // (pickless_way_out) with no pickaxe above wood the rock is a wall to baritone: back up the way the buddy came down
            // first, the climb by hand only when that walk ends short
            java.util.List<int[]> way = adris.altoclef.util.helpers.DownTrail.wayOut(mod);
            if (way != null) {
                climbTrail = true;
                climbTask = new adris.altoclef.tasks.movement.TrailBackTask(way);
                int[] top = way.get(way.size() - 1);
                Debug.logMessage("Logs: " + why + ", " + depth + " blocks under the surface at y " + feet.getY() + " with no pickaxe above wood: back up the way down first, "
                        + way.size() + " cells to " + top[0] + " " + top[1] + " " + top[2] + " (pickless_way_out).");
                return true;
            }
            climbTrail = false;
            climbTask = new adris.altoclef.tasks.movement.GetToYTask(climbY);
            Debug.logMessage("Logs: " + why + ", " + depth + " blocks under the surface at y " + feet.getY() + ", going up to y " + climbY
                    + " first (log_far_surface).");
            return true;
        }

        // the climb under way, or null: over in the open, given up after its cap, a new height when the old one is met under a roof
        private Task logClimb(AltoClef mod) {
            if (!_logsOnly || climbSince == Long.MIN_VALUE || mod.getPlayer() == null) {
                return null;
            }
            long now = mod.getWorld().getGameTime();
            if (!adris.altoclef.util.helpers.LogReach.on() || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
                climbSince = Long.MIN_VALUE;
                climbTask = null;
                return null;
            }
            BlockPos feet = mod.getPlayer().blockPosition();
            int depth = depthBelowSky(mod, feet);
            // (pickless_way_out) the walk back up the trail: over in the open, else on until the trail ends or TRAIL_CAP, then the
            // climb by hand from there with a clock of its own
            if (climbTrail && depth > adris.altoclef.util.helpers.LogReach.ROOF) {
                boolean over = climbTask == null || adris.altoclef.tasks.movement.TrailBackTask.over(climbTask.isFinished(mod), climbSince, now);
                if (!over) {
                    setDebugState("Back up the way down, the logs are out of reach from here with no pickaxe", "Going up for logs");
                    return climbTask;
                }
                boolean failed = climbTask instanceof adris.altoclef.tasks.movement.TrailBackTask t && t.failed();
                Debug.logMessage("Logs: the way back up " + (failed ? "got stuck" : climbTask != null && climbTask.isFinished(mod) ? "ended"
                        : "took " + TRAIL_CAP / 1200 + " game minutes") + " at y " + feet.getY() + ", " + depth
                        + " blocks under the surface: the climb by hand from here (pickless_way_out).");
                climbTrail = false;
                climbSince = now;
                climbY = feet.getY() + depth;
                climbTask = new adris.altoclef.tasks.movement.GetToYTask(climbY);
            }
            switch (adris.altoclef.util.helpers.LogReach.step(feet.getY(), climbY, depth, climbSince, now)) {
                case ARRIVED -> {
                    Debug.logMessage("Logs: up at y " + feet.getY() + ", the trees from here (log_far_surface" + (climbTrail ? ", pickless_way_out" : "") + ").");
                    climbSince = Long.MIN_VALUE;
                    climbTask = null;
                    climbTrail = false;
                    treesRow = 0;
                    return null;
                }
                case GAVE_UP -> {
                    Debug.logMessage("Logs: no way up in three game minutes, the trees from down here (log_far_surface).");
                    climbSince = Long.MIN_VALUE;
                    climbTask = null;
                    climbTrail = false;
                    climbOffUntil = now + adris.altoclef.util.helpers.LogReach.OFF_AFTER;
                    return null;
                }
                case RETARGET -> {
                    climbY = feet.getY() + depth;
                    climbTask = new adris.altoclef.tasks.movement.GetToYTask(climbY);
                }
                default -> {
                }
            }
            setDebugState("Up to the surface first, the logs are out of reach from down here", "Going up for logs");
            return climbTask;
        }

        @Override
        protected Task getGoalTask(Object obj) {
            if (obj instanceof BlockPos newPos) {
                if (_miningPos == null || !_miningPos.equals(newPos)) {
                    _progressChecker.newTarget();
                    _noPath.disarm();
                }
                _miningPos = newPos;
                return new DestroyBlockTask(_miningPos);
            }
            if (obj instanceof ItemEntity drop) {
                _miningPos = null;
                BlockPos leaf = leafUnder(drop);
                return leaf != null ? new DestroyBlockTask(leaf) : pickupTask();
            }
            throw new UnsupportedOperationException("Shouldn't try to get the goal from object " + obj + " of type " + (obj != null ? obj.getClass().toString() : "(null object)"));
        }

        // a log drop that landed on the canopy. pathing up there is a climb through leaves that DropPatience gives up on,
        // the leaf under it is one swing and the drop comes down to us
        private BlockPos leafUnder(ItemEntity drop) {
            AltoClef mod = AltoClef.getInstance();
            if (!_logsOnly || mod == null || mod.getPlayer() == null) {
                return null;
            }
            BlockPos under = drop.blockPosition().below();
            boolean leaf = mod.getWorld().getBlockState(under).is(BlockTags.LEAVES);
            return TreeChop.cutLeafUnder(drop.getY() - mod.getPlayer().getY(), leaf) ? under : null;
        }

        @Override
        protected boolean isValid(AltoClef mod, Object obj) {
            if (obj instanceof BlockPos b) {
                // a block we gave up on is not valid anymore, or the "new target must be twice as close" rule would
                // keep us on it (it used to be swapped out for any other nearest block, which is how it got away with this)
                return !mod.getBlockTracker().unreachable(b) && !hangsInTheNether(mod, b) && !buriedLog(mod, b)
                        && !cityWool(mod, b) && !byWarden(mod, b)
                        && mod.getBlockTracker().blockIsValid(b, _blocks) && WorldHelper.canBreak(mod, b);
            }
            if (obj instanceof ItemEntity drop) {
                // picked up or despawned, don't keep chasing a ghost. one we gave up on or the pickup task banned stays dead
                if (!drop.isAlive() || !mod.getEntityTracker().isEntityReachable(drop)) return false;
                // never worth a swim, whatever the water setting says
                if (ItemPickupRules.lavaBlocksPickup(drop)) return false;
                // in the water the pickup task can't see it anymore and would wander until the patience ran out (save kelp at the
                // water's top, Tuning kelp_surface: KelpReach)
                if (!Baritone.settings().altoPickupItemsInWater.value && !ItemPickupRules.isPickupSafe(drop) && !KelpReach.pickup(drop)) return false;
                Item item = drop.getItem().getItem();
                ItemTarget[] wanted = dropTargets();
                if (wanted != null) {
                    for (ItemTarget target : wanted) {
                        if (target.matches(item)) return true;
                    }
                }
                return false;
            }
            return false;
        }

        @Override
        protected void onStart(AltoClef mod) {
            _progressChecker.newTarget();
            _noPath.disarm();
            _miningPos = null;
            _stick.clear();
            forgetFocus();
        }

        @Override
        protected void onStop(AltoClef mod, Task interruptTask) {
            _debrisHold.clear();
            debrisSaid();
            mod.getInputControls().releaseOwnedBy(_plugKeys);
            // (wart_fortress_search) the sweep's structure blocks are tracked only while the search may want them
            if (_wartSweepTracking) {
                ObtainSweep.track(mod, false);
                _wartSweepTracking = false;
            }
            // (forest_sweep) the same for the forest sweep's nylium
            if (_forestTracking != null) {
                ObtainSweep.trackForest(mod, _forestTracking, false);
                _forestTracking = null;
            }
        }

        // (wart_fortress_search) the old search, kept across wanders so it goes on round the same fortress, and whether the
        // sweep's blocks are tracked
        private Task _wartSearcher;
        private boolean _wartSweepTracking;

        static boolean wartFortressSearchOn() {
            return adris.altoclef.util.helpers.Tuning.get("wart_fortress_search", 0) > 0;
        }

        // (wart_fortress_search) as CollectBlazeRodsTask's search: the sweep while it walks (fortress_sweep), then the old search
        private Task wartFortressSearch(AltoClef mod) {
            if (adris.altoclef.util.helpers.Tuning.get("fortress_sweep", 0) > 0) {
                if (!_wartSweepTracking) {
                    ObtainSweep.track(mod, true);
                    _wartSweepTracking = true;
                }
                ObtainSweep sweep = ObtainSweep.of(mod);
                sweep.scan(mod);
                Task walk = sweep.step(mod);
                if (walk != null) {
                    setDebugState("Sweeping the nether's structure cells for a fortress, for its nether wart");
                    return walk;
                }
            }
            if (_wartSearcher == null) {
                _wartSearcher = adris.altoclef.tasks.movement.SearchChunkForBlockTask.exposed(net.minecraft.world.level.block.Blocks.NETHER_BRICKS);
                Debug.logInternal("wart: none in view, the fortress search (wart_fortress_search)");
            }
            setDebugState("Searching for a fortress/Traveling around the fortress, for its nether wart");
            return _wartSearcher;
        }

        // (forest_sweep) the forest whose nylium is tracked for the sweep (null: none), and the old wander's turn: once the buddy
        // stood at the forest the sweep saw, or the sweep gave up, the old wander goes on from there for this order
        private NetherSweepPlanner.Goal _forestTracking;
        private boolean _forestDone;
        // the hand-over is said once per order, not again after each interruption
        private boolean _forestSaid;

        static boolean forestSweepOn() {
            return adris.altoclef.util.helpers.Tuning.get("forest_sweep", 0) > 0;
        }

        // (forest_sweep) the forest sweep's step for the forest the blocks name, null for the old wander: no forest named, the
        // buddy at the forest the sweep saw, or the sweep gave up
        private Task forestSweep(AltoClef mod) {
            if (_forestDone) return null;
            List<String> paths = new ArrayList<>();
            for (Block b : _blocks) {
                paths.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath());
            }
            NetherSweepPlanner.Goal goal = ObtainSweep.forestFor(paths);
            if (goal == null) return null;
            if (_forestTracking != goal) {
                if (_forestTracking != null) ObtainSweep.trackForest(mod, _forestTracking, false);
                ObtainSweep.trackForest(mod, goal, true);
                _forestTracking = goal;
            }
            if (!_forestSaid) {
                _forestSaid = true;
                Debug.logInternal("forest sweep: none of " + String.join(", ", paths) + " in view, the " + goal.name().toLowerCase(java.util.Locale.ROOT)
                        + " forest sweep round the portal (forest_sweep)");
            }
            ObtainSweep sweep = ObtainSweep.forest(mod, goal);
            sweep.scan(mod);
            Task walk = sweep.forestStep(mod);
            if (walk != null) {
                setDebugState(walk instanceof adris.altoclef.tasks.movement.GetToXZTask
                        ? "Walking to the " + goal.name().toLowerCase(java.util.Locale.ROOT) + " forest the sweep saw"
                        : "Sweeping the nether's structure cells for a " + goal.name().toLowerCase(java.util.Locale.ROOT) + " forest");
                return walk;
            }
            _forestDone = true;
            ObtainSweep.trackForest(mod, goal, false);
            _forestTracking = null;
            RunState.Pos at = sweep.forestReached(mod);
            Debug.logInternal("forest sweep: " + (at != null ? "at the forest at " + at.x + " " + at.y + " " + at.z + " and none in view"
                    : sweep.failed() ? "gave up (" + sweep.failure() + ")" : "no walk") + ", the old wander from here (forest_sweep)");
            return null;
        }

        @Override
        protected boolean isEqual(Task other) {
            if (other instanceof MineOrCollectTask task) {
                return Arrays.equals(task._blocks, _blocks) && Arrays.equals(task._targets, _targets);
            }
            return false;
        }

        @Override
        protected String toDebugString() {
            return "Mining or Collecting";
        }

        @Override
        protected String toHudString() {
            return "Looking for " + HudText.some(_targets);
        }

        @Override
        protected boolean isHudPlumbing() {
            return true;
        }

        public boolean isMining() {
            return _miningPos != null;
        }

        public BlockPos miningPos() {
            return _miningPos;
        }
    }

}
