package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.BiomeWant;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.MineAnchor;
import adris.altoclef.util.helpers.TreeChop;
import adris.altoclef.util.helpers.TreeStrikes;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.utils.Dimension;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class CollectStrippedLogTask extends ResourceTask {
    // package wide: the bamboo stripper (CollectStrippedBambooTask) strips with the same axes
    static final Item[] _axes = new Item[]{Items.WOODEN_AXE, Items.STONE_AXE, Items.GOLDEN_AXE, Items.IRON_AXE,
            Items.DIAMOND_AXE, Items.NETHERITE_AXE};
    private final Item[] _strippedLogs;
    private final Item[] _strippableLogs;
    private final int _targetCount;

    public CollectStrippedLogTask(Item[] strippedLogs, Item[] strippableLogs, int count) {
        super(new ItemTarget(strippedLogs, count));
        _strippedLogs = strippedLogs;
        _strippableLogs = strippableLogs;
        _targetCount = count;
    }

    public CollectStrippedLogTask(int count) {
        this(ItemHelper.STRIPPED_LOGS, ItemHelper.STRIPPABLE_LOGS, count);
    }

    public CollectStrippedLogTask(Item strippedLogs, Item strippableLogs, int count) {
        this(new Item[]{strippedLogs}, new Item[]{strippableLogs}, count);
    }

    public CollectStrippedLogTask(Item strippedLog, int count) {
        this(strippedLog, ItemHelper.strippedToLogs(strippedLog), count);
    }

    // the log we stripped last. a strip fires no place event, so the tracker only sees the stripped log on its next rescan
    // (seconds), and the old pick spent that time stripping every other log on the tree. this one we look at ourselves
    private BlockPos _lastStripped;

    // (18 Dec 2026) a log the strip never took on is given up: its click went out STRIP_CLICKS ticks and the bark stayed, or
    // the click task gave it up (no way there, a stalled walk, a click timeout) STRIP_GIVE_UPS times. the click task's own
    // blacklist wants four strikes and got three in 30 minutes, and on each wander's end the same log was clicked again
    // (warped hanging sign, lane t4). a log given up is banned and never picked again by this task
    static final int STRIP_CLICKS = 40;
    static final int STRIP_GIVE_UPS = 2;
    private final Set<BlockPos> _givenUp = new HashSet<>();
    private BlockPos _watched;
    private int _stripClicks;
    private int _stripGiveUps;
    private int _giveUpsSeen;

    static boolean logGivenUp(int clicks, int giveUps) {
        return clicks >= STRIP_CLICKS || giveUps >= STRIP_GIVE_UPS;
    }

    // (18 Dec 2026) the drops wait this long at most: the six stems of a column lay on the floor while the strip clicked one
    // it never took for 30 minutes, and despawned (items go at five minutes)
    static final int DROP_WAIT_TICKS = 60 * 20;

    static boolean dropsMayWait(int oldestAge) {
        return oldestAge < DROP_WAIT_TICKS;
    }

    // the drops wait while the tree still has bark on it, they fall to the floor anyway and walking down for each one is
    // the walk the strip-chop-strip order is here to save. once the tree is done (or the floor already covers it) they go
    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        if (_lastStripped == null) {
            return false;
        }
        if (enoughOnFloor(mod)) {
            return false;
        }
        if (!dropsMayWait(oldestDropAge(mod))) {
            return false;
        }
        boolean standing = isStripped(mod, _lastStripped) || isStrippable(mod, _lastStripped);
        return standing || nextInTree(mod, _lastStripped).isPresent();
    }

    // the age in ticks of the oldest stripped drop by the tree, 0 for none
    private int oldestDropAge(AltoClef mod) {
        ItemTarget stripped = new ItemTarget(_strippedLogs);
        int oldest = 0;
        for (ItemEntity drop : mod.getEntityTracker().getDroppedItems()) {
            if (stripped.matches(drop.getItem().getItem()) && TreeStrikes.sameTree(_lastStripped, drop.blockPosition())) {
                oldest = Math.max(oldest, drop.getAge());
            }
        }
        return oldest;
    }

    // the strip clicks on _lastStripped so far: the ticks a click went out, and the click task's give-ups on it
    private void watchStrip() {
        if (_lastStripped == null || !_lastStripped.equals(_watched)) {
            _watched = _lastStripped;
            _stripClicks = 0;
            _stripGiveUps = 0;
            _giveUpsSeen = InteractWithBlockTask.clicksGivenUp;
            return;
        }
        if (subTask() instanceof InteractWithBlockTask click && click.isActive() && _lastStripped.equals(click.target())
                && click.getClickStatus() == InteractWithBlockTask.ClickResponse.CLICK_ATTEMPTED) {
            _stripClicks++;
        }
        int giveUps = InteractWithBlockTask.clicksGivenUp;
        if (giveUps != _giveUpsSeen) {
            if (_lastStripped.equals(InteractWithBlockTask.givenUpAt)) {
                _stripGiveUps++;
            }
            _giveUpsSeen = giveUps;
        }
    }

    // (25 Dec 2026) logs in the bag come first: put down, stripped and broken where the buddy stands, as a player at home does. with
    // dark oak logs in the base's chest an order of dark oak hanging signs walked 20 minutes for a tree (realfort-verhout r7)
    private CollectStrippedBambooTask _carried;

    private Task stripCarried(AltoClef mod) {
        if (_carried == null && _lastStripped == null) {
            for (Item stripped : _strippedLogs) {
                Item log = ItemHelper.strippedToLogs(stripped);
                if (log != null && log != Items.AIR && mod.getItemStorage().getItemCountInventoryOnly(log) > 0) {
                    _carried = CollectStrippedBambooTask.carried(stripped, log, _targetCount);
                    break;
                }
            }
        }
        if (_carried == null) {
            return null;
        }
        if (_carried.spent(mod)) {
            _carried = null;
            return null;
        }
        return _carried;
    }

    private Task strip() {
        setDebugState("Stripping log");
        return new InteractWithBlockTask(new ItemTarget(_axes), _lastStripped).crouchReach();
    }

    // held plus the stripped drops lying around the tree already covers the count
    private boolean enoughOnFloor(AltoClef mod) {
        ItemTarget stripped = new ItemTarget(_strippedLogs);
        int lying = 0;
        for (ItemEntity drop : mod.getEntityTracker().getDroppedItems()) {
            boolean ours = stripped.matches(drop.getItem().getItem()) && TreeStrikes.sameTree(_lastStripped, drop.blockPosition());
            if (ours && TreeChop.countable(!mod.getEntityTracker().isEntityReachable(drop), drop.getAge())) {
                lying += drop.getItem().getCount();
            }
        }
        return TreeChop.enough(mod.getItemStorage().getItemCount(_strippedLogs), lying, _targetCount);
    }

    private boolean isStripped(AltoClef mod, BlockPos at) {
        return isOneOf(mod, at, ItemHelper.itemsToBlocks(_strippedLogs));
    }

    private boolean isStrippable(AltoClef mod, BlockPos at) {
        return isOneOf(mod, at, ItemHelper.itemsToBlocks(_strippableLogs));
    }

    private static boolean isOneOf(AltoClef mod, BlockPos at, Block[] blocks) {
        BlockState state = mod.getWorld().getBlockState(at);
        for (Block block : blocks) {
            if (state.is(block)) {
                return true;
            }
        }
        return false;
    }

    // the strippable log of the same tree nearest the one we just took (MineAnchor's box, so the trunk goes in order)
    private Optional<BlockPos> nextInTree(AltoClef mod, BlockPos last) {
        Block[] strippable = ItemHelper.itemsToBlocks(_strippableLogs);
        return MineAnchor.nearest(last, mod.getBlockTracker().getKnownLocations(strippable), true, last.getX() + 0.5, last.getY() + 0.5, last.getZ() + 0.5,
                check -> !_givenUp.contains(check) && !mod.getBlockTracker().unreachable(check) && mod.getBlockTracker().blockIsValid(check, strippable));
    }

    @Override
    protected void onResourceStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(ItemHelper.itemsToBlocks(_strippedLogs));
        mod.getBlockTracker().trackBlock(ItemHelper.itemsToBlocks(_strippableLogs));
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (!mod.getItemStorage().hasItem(_axes)) {
            setDebugState("Getting axe for stripping");
            return TaskCatalogue.getItemTask(Items.WOODEN_AXE, 1);
        }
        Task carried = stripCarried(mod);
        if (carried != null) {
            setDebugState("Stripping the logs in the bag");
            return carried;
        }
        // (18 Dec 2026) the nether's stems: with none of them nor their stripped kind in view in the wrong dimension, there first.
        // the catalogue's forced dimension is a flag each task reads itself, as CollectCropTask does; without this an order of
        // warped hanging signs wandered the overworld for 40 minutes (realfort-hangbord-proef, 3 runs of 4)
        if (isInWrongDimension(mod) && !mod.getBlockTracker().anyFound(ItemHelper.itemsToBlocks(_strippedLogs))
                && !mod.getBlockTracker().anyFound(ItemHelper.itemsToBlocks(_strippableLogs))) {
            setDebugState("To the dimension the stems grow in");
            return getToCorrectDimensionTask(mod);
        }
        // strip one, break it, strip the next one. the world says what the log is right now, the tracker would be seconds late
        if (_lastStripped != null && mod.getBlockTracker().unreachable(_lastStripped)) {
            _lastStripped = null;
        }
        watchStrip();
        if (_lastStripped != null && isStrippable(mod, _lastStripped) && logGivenUp(_stripClicks, _stripGiveUps)) {
            Debug.logInternal("strip: " + _lastStripped.toShortString() + " given up (" + _stripClicks + " clicks, " + _stripGiveUps
                    + " give-ups), banned");
            _givenUp.add(_lastStripped);
            mod.getBlockTracker().requestBlockUnreachable(_lastStripped, 0, "the strip never took");
            _lastStripped = null;
            watchStrip();
        }
        boolean haveLast = _lastStripped != null;
        switch (TreeChop.stripStep(haveLast, haveLast && isStripped(mod, _lastStripped), haveLast && isStrippable(mod, _lastStripped))) {
            case BREAK:
                setDebugState("Breaking the log we stripped");
                return new DestroyBlockTask(_lastStripped);
            case STRIP:
                return strip();
            default:
                break;
        }
        Optional<BlockPos> next = haveLast ? nextInTree(mod, _lastStripped) : Optional.empty();
        if (next.isEmpty()) {
            _lastStripped = null;
            // stripped logs that were already standing (ours from before, or somebody's) before any new stripping
            if (mod.getItemStorage().getItemCount(_strippedLogs) < _targetCount) {
                Optional<BlockPos> strippedLogBlockPos = mod.getBlockTracker().getNearestTracking(ItemHelper.itemsToBlocks(_strippedLogs));
                if (strippedLogBlockPos.isPresent()) {
                    setDebugState("Getting stripped log");
                    return new MineAndCollectTask(new ItemTarget(_strippedLogs), ItemHelper.itemsToBlocks(_strippedLogs), MiningRequirement.HAND);
                }
            }
            next = mod.getBlockTracker().getNearestTracking(p -> !_givenUp.contains(p), ItemHelper.itemsToBlocks(_strippableLogs));
        }
        if (next.isPresent()) {
            _lastStripped = next.get();
            watchStrip();
            return strip();
        }
        setDebugState("Searching log");
        if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD && mod.getWorld() != null) {
            sayWhatWeSearch(_strippableLogs, mod.getWorld().getGameTime());
        }
        return new TimeoutWanderTask();
    }

    // (18 Dec 2026) the search for logs to strip says what it wanders for, every tick it wanders, as the log order's own wander
    // does (MineAndCollectTask's getWanderTask): a cherry log is wanted in a cherry grove (BiomeWant), so the wander's rings
    // time out into the order's line (BiomeLine), the buddy may fly that line, and a flight that finds none gives the order up
    // ("no cherry log found"). without it an order of stripped cherry wood walked 9.3 km within a kilometre of the base for
    // its whole 40 minutes, the elytra and the rockets packed and never used (realfort-idnaam2-proef r1). a log that grows
    // anywhere (oak) is no want and changes nothing; the nether's stems are no want either, and they are searched in the
    // nether, where no want is said
    static void sayWhatWeSearch(Item[] strippableLogs, long gameTime) {
        BiomeWant.wander(ItemHelper.itemsToBlocks(strippableLogs), gameTime);
        // (surface_wander) an acacia log grows on the surface only (SurfaceWant): realfort-idnaam5-proef r2's search was in a
        // dripstone cave when its flight came due
        adris.altoclef.util.helpers.SurfaceWant.wander(ItemHelper.itemsToBlocks(strippableLogs), gameTime);
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {
        _lastStripped = null;
        mod.getBlockTracker().stopTracking(ItemHelper.itemsToBlocks(_strippedLogs));
        mod.getBlockTracker().stopTracking(ItemHelper.itemsToBlocks(_strippableLogs));
    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        if (other instanceof CollectStrippedLogTask task) {
            return task._targetCount == _targetCount;
        }
        return false;
    }

    @Override
    protected String toHudString() {
        return "Stripping logs";
    }

    @Override
    protected String toDebugStringName() {
        return "Collect Stripped Log";
    }
}
