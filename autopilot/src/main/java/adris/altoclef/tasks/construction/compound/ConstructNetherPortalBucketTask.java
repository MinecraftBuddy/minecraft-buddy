package adris.altoclef.tasks.construction.compound;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.TaskCatalogue;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasks.construction.ClearLiquidTask;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.construction.CastLava;
import adris.altoclef.tasks.construction.PlaceBlockTask;
import adris.altoclef.tasks.construction.PlaceObsidianBucketTask;
import adris.altoclef.tasks.resources.CollectBucketLiquidTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.PickupDroppedItemTask;
import adris.altoclef.tasks.movement.TimeoutWanderTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.BreakRules;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import adris.altoclef.util.time.TimerGame;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Build a nether portal by casting each piece with water + lava.
 * <p>
 * Currently the most reliable portal building method.
 */
public class ConstructNetherPortalBucketTask extends Task {

    // Order here matters
    private static final Vec3i[] PORTAL_FRAME = new Vec3i[]{
            // Left side
            new Vec3i(0, 0, -1),
            new Vec3i(0, 1, -1),
            new Vec3i(0, 2, -1),
            // Right side
            new Vec3i(0, 0, 2),
            new Vec3i(0, 1, 2),
            new Vec3i(0, 2, 2),
            // Top
            new Vec3i(0, 3, 0),
            new Vec3i(0, 3, 1),
            // Bottom
            new Vec3i(0, -1, 0),
            new Vec3i(0, -1, 1)
    };

    private static final Vec3i[] PORTAL_INTERIOR = new Vec3i[]{
            //Inside
            new Vec3i(0, 0, 0),
            new Vec3i(0, 1, 0),
            new Vec3i(0, 2, 0),
            new Vec3i(0, 0, 1),
            new Vec3i(0, 1, 1),
            new Vec3i(0, 2, 1),
            //Outside 1
            new Vec3i(1, 0, 0),
            new Vec3i(1, 1, 0),
            new Vec3i(1, 2, 0),
            new Vec3i(1, 0, 1),
            new Vec3i(1, 1, 1),
            new Vec3i(1, 2, 1),
            //Outside 2
            new Vec3i(-1, 0, 0),
            new Vec3i(-1, 1, 0),
            new Vec3i(-1, 2, 0),
            new Vec3i(-1, 0, 1),
            new Vec3i(-1, 1, 1),
            new Vec3i(-1, 2, 1)
    };

    // the first six of those are the cells in the portal's plane
    private static final int PORTAL_IN_PLANE = 6;

    // The "portalable" region includes the portal (1 x 6 x 4 structure) and an outer buffer for its construction and water bullshit.
    // The "portal origin relative to region" corresponds to the portal origin with respect to the "portalable" region (see _portalOrigin).
    // This can only really be explained visually, sorry!
    private static final Vec3i PORTALABLE_REGION_SIZE = new Vec3i(4, 6, 6);
    private static final Vec3i PORTAL_ORIGIN_RELATIVE_TO_REGION = new Vec3i(1, 0, 2);
    private final TimerGame _lavaSearchTimer = new TimerGame(5);
    private final MovementProgressChecker _progressChecker = new MovementProgressChecker();
    private final TimeoutWanderTask wanderTask = new TimeoutWanderTask(5);
    // Stored here to cache lava blacklist
    // the cast's own cells are off the menu, the pour we just made is not a lake
    private final CollectBucketLiquidTask _collectLavaTask = new CollectBucketLiquidTask.CollectLavaBucketTask(1)
            .leaveAlone(cell -> this._cast != null && (this._cast.scoopOff(cell) || this._cast.offBand(cell)));
    // no lake in reach (the search came back empty), for the portal phase's no lava clock
    private boolean _noLake;
    private final TimerGame _refreshTimer = new TimerGame(11);
    private BlockPos _portalOrigin = null;
    // the cast for the frame cell we're on, handed back every tick so it's the one that's actually running
    private PlaceObsidianBucketTask _cast;
    private BlockPos _castOrigin;

    //private BlockPos _currentLavaTarget = null;
    private BlockPos _currentDestroyTarget = null;
    // ticks the interior cell we're on has gone without a ray, see InteriorPick
    private int _noReachTicks;
    private int _reachSwitches;
    // the frame whose outside cells have all been seen air once, see InteriorPick.preemptCount, and which of them we have seen
    private BlockPos _ringClearFor;
    private BlockPos _ringSeenFor;
    private final java.util.Set<BlockPos> _ringSeen = new java.util.HashSet<>();
    private boolean _firstSearch = false;
    private static final int LAKE_Y_BAND = 16;
    private static final float WANDER_LEG = 64;

    // where the frame is going, null while we're still looking for a spot. PortalPhase reads this with castCellsDone to
    // tell a slow cast from a stuck one
    public BlockPos portalOrigin() {
        return _portalOrigin;
    }

    // (Tuning base_portal_cast) the cast at home (HomePortalTask): the frame goes at a site given, not by a lava lake. when the
    // site is dropped (a ruined cast, a frame cell banned, no progress) the next comes from sites, never a lake; with none left
    // the cast stops (noSite). the lava comes from the bag's buckets, and only a cast short of them fetches lava in the world
    private java.util.function.Function<AltoClef, BlockPos> _sites;
    private boolean _noSite;
    // the bag's obsidian into the frame's sides first (HomePortal.SIDES): the side cell being placed and since when, and the
    // ones whose place did not come in PLACE_TICKS (cast instead)
    private BlockPos _placeCell;
    private long _placeSince;
    private final Set<BlockPos> _placeGivenUp = new HashSet<>();
    static final long PLACE_TICKS = 30 * 20;

    public ConstructNetherPortalBucketTask at(BlockPos site, java.util.function.Function<AltoClef, BlockPos> sites) {
        _portalOrigin = site;
        _sites = sites;
        return this;
    }

    // the cast at home has no site left
    public boolean noSite() {
        return _noSite;
    }

    // the cell of the frame at this index is a side cell (the first six of PORTAL_FRAME, each column bottom up), where the
    // cast at home puts the bag's obsidian
    static boolean sideCell(int index) {
        return index < adris.altoclef.util.helpers.HomePortal.SIDES;
    }

    // the two bottom cells (the last two of PORTAL_FRAME), in the floor: the cast at home digs one out and puts the bag's
    // obsidian left after the sides there, so obsidian mined from a site given up counts in full (only the top two are always cast)
    static boolean bottomCell(int index) {
        return index >= PORTAL_FRAME.length - 2;
    }

    // (base_portal_cast) the cast at home keeps its site. a frame cell banned as out of reach (the cast's own move checker,
    // "couldn't reach it") is worked from another stand: the ban lifted, the stand it failed from never stood in again. the
    // buddy stood in the cell being cast, the mould block beside it had nothing to click on from there, and the ban dropped a
    // site with five cells cast; the next was 70 blocks of lava fetches away (smoke of 29 Nov 2026, lane t7). SPOT_TRIES such
    // failures, a ban for anything else (a ruined cast) or a step out of the portal's space that does not come give the site
    // up, its cast obsidian mined with the bag's pickaxe and taken along to the next site, where it goes in first
    static final int SPOT_TRIES = 3;
    private int _spotFails;
    private final Set<BlockPos> _badStands = new HashSet<>();
    // the cells no stand may be in now (keepOut), read by the pather from its own thread
    private volatile Set<BlockPos> _keepOut = Set.of();
    // the step out of those cells under way, since when (game ticks), MIN_VALUE for none
    private long _stepOutSince = Long.MIN_VALUE;
    static final long STEP_OUT_TICKS = 20 * 20;
    // the site given up: its obsidian still to mine, the bag's obsidian the pick up waits for (0: none), and since when it waits
    private final List<BlockPos> _salvage = new ArrayList<>();
    private int _salvageWant;
    private long _salvageSince = Long.MIN_VALUE;
    static final long SALVAGE_PICKUP_TICKS = 30 * 20;
    // (Tuning salvage_cell_cap, a fix of 1 Dec 2026, on) the cell being mined and since when (game ticks): one that is still
    // obsidian after SALVAGE_CELL_TICKS is left. its DestroyBlockTask had given the cell up ("tool swap given up", the cell
    // banned) and the step handed it out again every tick with the progress checker reset, so the buddy stood 13 minutes
    // with the sword in hand by one block (realfort-portallava-mc2 run 15, 1 Dec 2026). obsidian takes 9.4 s with a diamond
    // pickaxe, the walk to it a few more
    private BlockPos _salvageCell;
    private long _salvageCellSince = Long.MIN_VALUE;
    static final long SALVAGE_CELL_TICKS = 30 * 20;

    // the cast's own stand for a frame cell: on the ledge over its west neighbour (PlaceObsidianBucketTask's pour and water)
    static BlockPos castStand(BlockPos cell) {
        return cell.offset(-1, 1, 0);
    }

    // (base_portal_cast) the cells the buddy never stands in at home while the frame goes up, the frame build's rule for its
    // stands (ConstructNetherPortalObsidianTask.standCells, never in the portal's space): every frame cell not obsidian yet
    // (the lava goes there, the cell being cast among them), the water cell over the cell being cast, the portal's inner space
    // (air to light, and the cast's mould round a cell is clicked from outside it), and the stands a cell failed from before.
    // a cast's own stand is never among them
    static Set<BlockPos> keepOut(BlockPos origin, BlockPos casting, Predicate<BlockPos> obsidian, Set<BlockPos> badStands) {
        Set<BlockPos> out = new HashSet<>();
        for (Vec3i f : PORTAL_FRAME) {
            BlockPos c = origin.offset(f);
            if (!obsidian.test(c)) out.add(c);
        }
        if (casting != null) out.add(casting.above());
        for (int i = 0; i < PORTAL_IN_PLANE; i++) out.add(origin.offset(PORTAL_INTERIOR[i]));
        out.addAll(badStands);
        return Set.copyOf(out);
    }

    // the body (feet or head) in a cell no stand may be in
    static boolean bodyIn(BlockPos feet, Set<BlockPos> keepOut) {
        return keepOut.contains(feet) || keepOut.contains(feet.above());
    }

    // the site is kept after this many stands failed
    static boolean siteKept(int spotFails) {
        return spotFails < SPOT_TRIES;
    }

    // the stand a cell failed from is left out from then on, but for the cast's own stand: the pour goes from there alone
    static boolean leaveStandOut(BlockPos feet, BlockPos cell) {
        return !feet.equals(castStand(cell));
    }

    // the frame cells of a site that hold obsidian: what a site given up leaves to mine and take along
    static List<BlockPos> castObsidian(BlockPos origin, Predicate<BlockPos> obsidian) {
        List<BlockPos> out = new ArrayList<>();
        for (Vec3i f : PORTAL_FRAME) {
            BlockPos c = origin.offset(f);
            if (obsidian.test(c)) out.add(c);
        }
        return out;
    }

    // nothing to fetch lava from: no lake in reach, or the fetch finds no source it can use. PortalPhase counts that as no lava
    public boolean lavaDrought() {
        return _noLake || _collectLavaTask.noSource();
    }

    public int castCellsDone(AltoClef mod) {
        return castCellsDone(_portalOrigin, cell -> mod.getWorld().getBlockState(cell).getBlock() == Blocks.OBSIDIAN);
    }

    // how many of the ten frame cells are obsidian already
    static int castCellsDone(BlockPos origin, Predicate<BlockPos> isObsidian) {
        if (origin == null) {
            return 0;
        }
        int done = 0;
        for (Vec3i frame : PORTAL_FRAME) {
            if (isObsidian.test(origin.offset(frame))) {
                done++;
            }
        }
        return done;
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(Blocks.LAVA);

        _currentDestroyTarget = null;
        _ringClearFor = null;
        _ringSeenFor = null;
        _reachSwitches = 0;
        _noReachTicks = 0;

        mod.getBehaviour().push();

        // Avoid breaking portal frame if we're obsidian.
        // Also avoid placing on the lava + water
        // Also avoid breaking the cast frame
        mod.getBehaviour().avoidBlockBreaking(block -> {
            if (_portalOrigin != null) {
                // Don't break frame
                for (Vec3i framePosRelative : PORTAL_FRAME) {
                    BlockPos framePos = _portalOrigin.offset(framePosRelative);
                    if (block.equals(framePos)) {
                        return mod.getWorld().getBlockState(framePos).getBlock() == Blocks.OBSIDIAN;
                    }
                }
            }
            return false;
        });

        // Protect some used items
        mod.getBehaviour().addProtectedItems(Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.FLINT_AND_STEEL, Items.FIRE_CHARGE);

        // (base_portal_cast) at home no path puts the body in a cell no stand may be in (keepOut)
        if (_sites != null) {
            mod.getBehaviour().avoidWalkingThrough(cell -> _keepOut.contains(cell));
        }
        _stepOutSince = Long.MIN_VALUE;

        _progressChecker.reset();
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_portalOrigin != null) {
            if (mod.getWorld().getBlockState(_portalOrigin.above()).getBlock() == Blocks.NETHER_PORTAL) {
                setDebugState("Done constructing nether portal.");
                // every lit cell, same as the obsidian variant: the enter task wants a bottom cell and the tracker's own
                // scan won't hear about this portal for a while
                for (Vec3i inside : PORTAL_INTERIOR) {
                    BlockPos cell = _portalOrigin.offset(inside);
                    if (mod.getWorld().getBlockState(cell).getBlock() == Blocks.NETHER_PORTAL) {
                        mod.getBlockTracker().addBlock(Blocks.NETHER_PORTAL, cell);
                    }
                }
                return null;
            }
        }
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            _progressChecker.reset();
        }
        if (wanderTask.isActive() && !wanderTask.isFinished(mod)) {
            setDebugState("Trying again.");
            _progressChecker.reset();
            return wanderTask;
        }

        if (!_progressChecker.check(mod)) {
            mod.getClientBaritone().getPathingBehavior().forceCancel();
            // a checker that failed stays failed until somebody resets it, and with nothing moving nobody does. without this
            // the cancel above runs every tick and kills every search the child starts (it never gets to finish or fail)
            _progressChecker.reset();
            if (_portalOrigin != null && _currentDestroyTarget != null) {
                mod.getBlockTracker().requestBlockUnreachable(_portalOrigin);
                mod.getBlockTracker().requestBlockUnreachable(_currentDestroyTarget);
                if (mod.getBlockTracker().unreachable(_portalOrigin) && mod.getBlockTracker().unreachable(_currentDestroyTarget)) {
                    if (_sites != null) {
                        // (base_portal_cast) at home the inside cell is worked from another stand, the site kept
                        BlockPos target = _currentDestroyTarget;
                        liftReach(mod, _portalOrigin, target);
                        if (spotFailed(mod, target, "the inside cell out of reach")) _currentDestroyTarget = null;
                    } else {
                        _portalOrigin = null;
                        _currentDestroyTarget = null;
                    }
                }
                return wanderTask;
            }
        }
        if (_refreshTimer.elapsed()) {
            Debug.logMessage("Duct tape: Refreshing inventory again just in case");
            _refreshTimer.reset();
            mod.getSlotHandler().refreshInventory();
        }

        //If too far, reset.
        if (_portalOrigin != null && !_portalOrigin.closerToCenterThan(mod.getPlayer().position(), 2000)) {
            _portalOrigin = null;
            _currentDestroyTarget = null;
        }

        if (_currentDestroyTarget != null) {
            // same test the picker below uses, or a fluid/fire/plant in the interior gets picked and dropped every tick
            BlockState targetState = mod.getWorld().getBlockState(_currentDestroyTarget);
            if (targetState.isAir() || (_portalOrigin != null && ringCellDone(mod, _currentDestroyTarget))) {
                _currentDestroyTarget = null;
            } else if (!isLiquid(targetState) && WorldHelper.tooSlowToBreak(mod, _currentDestroyTarget)) {
                moveFrame(mod, _currentDestroyTarget, "portal interior");
                return null;
            } else if (_portalOrigin != null && switchedInteriorCell(mod)) {
                // a cell we can actually hit beats one we've been staring past. next tick takes it from the top
                return null;
            } else {
                return clearInteriorCell(targetState, _currentDestroyTarget);
            }
        }
        // Get flint & steel if we don't have one
        if (!mod.getItemStorage().hasItem(Items.FLINT_AND_STEEL) && !mod.getItemStorage().hasItem(Items.FIRE_CHARGE)) {
            setDebugState("Getting flint & steel");
            _progressChecker.reset();
            return TaskCatalogue.getItemTask(Items.FLINT_AND_STEEL, 1);
        }
        // Get bucket if we don't have one.
        int bucketCount = mod.getItemStorage().getItemCount(Items.BUCKET, Items.LAVA_BUCKET, Items.WATER_BUCKET);
        if (bucketCount < 2) {
            setDebugState("Getting buckets");
            _progressChecker.reset();
            // If we have lava/water, get the inverse. Otherwise we dropped a bucket, just get a bucket.
            if (mod.getItemStorage().hasItem(Items.LAVA_BUCKET)) {
                return TaskCatalogue.getItemTask(Items.WATER_BUCKET, 1);
            } else if (mod.getItemStorage().hasItem(Items.WATER_BUCKET)) {
                return TaskCatalogue.getItemTask(Items.LAVA_BUCKET, 1);
            }
            if (mod.getEntityTracker().itemDropped(Items.WATER_BUCKET, Items.LAVA_BUCKET)) {
                return new PickupDroppedItemTask(new ItemTarget(new Item[]{Items.WATER_BUCKET, Items.LAVA_BUCKET}, 1), true);
            }
            return TaskCatalogue.getItemTask(Items.BUCKET, 2);
        }

        // (base_portal_cast) a site given up at home: its cast obsidian mined and picked up before the next site
        if (_sites != null && _portalOrigin == null) {
            Task salvage = salvageTick(mod);
            if (salvage != null) return salvage;
        }

        boolean needsToLookForPortal = _portalOrigin == null;
        // (base_portal_cast) the cast at home: the next site near the base, never a lake
        if (needsToLookForPortal && _sites != null) {
            _portalOrigin = _sites.apply(mod);
            _cast = null;
            if (_portalOrigin == null) {
                _noSite = true;
                setDebugState("No site left for the portal at the base");
                return null;
            }
            needsToLookForPortal = false;
        }
        if (needsToLookForPortal) {
            _progressChecker.reset();
            // Get water before searching, just for convenience.
            if (!mod.getItemStorage().hasItem(Items.WATER_BUCKET)) {
                setDebugState("Getting water");
                _progressChecker.reset();
                return TaskCatalogue.getItemTask(Items.WATER_BUCKET, 1);
            }

            boolean foundSpot = false;

            if (_firstSearch || _lavaSearchTimer.elapsed()) {
                _firstSearch = false;
                _lavaSearchTimer.reset();
                Debug.logMessage("(Searching for lava lake with portalable spot nearby...)");
                List<BlockPos> lakes = findLavaLakes(mod, mod.getPlayer().blockPosition());
                _noLake = lakes.isEmpty();
                if (!lakes.isEmpty()) {
                    // nearest lake first, but a lake whose every site is wet, too slow to clear or banned by a ruined cast
                    // used to mean sitting out the whole give up timer next to it. the next lake over is right there
                    for (BlockPos lavaPos : lakes) {
                        BlockPos foundPortalRegion = getPortalableRegion(mod, lavaPos, mod.getPlayer().blockPosition(), new Vec3i(-1, 0, 0), PORTALABLE_REGION_SIZE, 20);
                        if (foundPortalRegion != null) {
                            _portalOrigin = foundPortalRegion.offset(PORTAL_ORIGIN_RELATIVE_TO_REGION);
                            foundSpot = true;
                            break;
                        }
                    }
                    if (!foundSpot) {
                        Debug.logWarning("Failed to find portalable region nearby. Consider increasing the search timeout range");
                    }
                } else {
                    Debug.logMessage("(lava lake not found)");
                }
            }

            if (!foundSpot) {
                setDebugState("(timeout: Looking for lava lake)");
                // same leg at a time as the fetch: a finished one is dropped so the next starts from where we stand
                if (subTask() instanceof TimeoutWanderTask leg && leg.isFinished(mod)) dropChild(mod);
                return new TimeoutWanderTask(WANDER_LEG);
            }
        }

        // We have a portal, now build it.
        for (int i = 0; i < PORTAL_FRAME.length; i++) {
            Vec3i framePosRelative = PORTAL_FRAME[i];
            BlockPos framePos = _portalOrigin.offset(framePosRelative);
            Block frameBlock = mod.getWorld().getBlockState(framePos).getBlock();
            if (frameBlock == Blocks.OBSIDIAN) {
                // Already satisfied, clear water above if need be.
                BlockPos waterCheck = framePos.above();
                if (mod.getWorld().getBlockState(waterCheck).getBlock() == Blocks.WATER && WorldHelper.isSourceBlock(mod, waterCheck, true)) {
                    setDebugState("Clearing water from cast");
                    return new ClearLiquidTask(waterCheck);
                }
                continue;
            }

            // a banned frame cell (a ruined cast, or our lava loose round it) moves the frame before anything else. going
            // for lava first would fetch a bucket for a spot we're about to leave
            if (mod.getBlockTracker().unreachable(framePos)) {
                // (base_portal_cast) at home a cell out of reach moves the stand, not the site; a ban for anything else (a
                // ruined cast) gives the site up with its obsidian taken along
                if (_sites != null) {
                    if (liftReach(mod, framePos) > 0 && !mod.getBlockTracker().unreachable(framePos)) {
                        spotFailed(mod, framePos, "the cast's cell out of reach");
                    } else {
                        giveUpSite(mod, "the frame cell at " + framePos.toShortString() + " banned");
                    }
                    return null;
                }
                _portalOrigin = null;
                _cast = null;
                return null;
            }

            // (base_portal_cast) at home the stand rule while the frame goes up: the body out of the cells no stand may be in
            // first, and no path into them
            if (_sites != null) {
                _keepOut = keepOut(_portalOrigin, framePos, c -> mod.getWorld().getBlockState(c).is(Blocks.OBSIDIAN), _badStands);
                Task out = stepOut(mod, framePos);
                if (out != null) return out;
                if (_portalOrigin == null) return null;
            }

            // (base_portal_cast) at home the bag's obsidian goes into the frame's sides first, each block on the one under it,
            // and what is left into the two bottom cells, each dug out of the floor first; a cell with a block in it (a side),
            // or whose place has not come in PLACE_TICKS, is cast like the rest
            if (_sites != null && (sideCell(i) || bottomCell(i)) && mod.getItemStorage().hasItem(Items.OBSIDIAN) && !_placeGivenUp.contains(framePos)) {
                BlockState inCell = mod.getWorld().getBlockState(framePos);
                boolean open = inCell.canBeReplaced() && inCell.getFluidState().isEmpty();
                boolean dig = bottomCell(i) && !open && inCell.getFluidState().isEmpty() && !WorldHelper.tooSlowToBreak(mod, framePos);
                if (open || dig) {
                    long now = mod.getWorld().getGameTime();
                    if (!framePos.equals(_placeCell)) {
                        _placeCell = framePos;
                        _placeSince = now;
                    }
                    if (now >= _placeSince && now - _placeSince <= PLACE_TICKS) {
                        _progressChecker.reset();
                        if (dig) {
                            setDebugState("Digging the frame's bottom cell out for the bag's obsidian");
                            return new DestroyBlockTask(framePos);
                        }
                        setDebugState("Placing the bag's obsidian in the frame");
                        return new PlaceBlockTask(framePos, new Block[]{Blocks.OBSIDIAN}, false, false);
                    }
                    _placeGivenUp.add(framePos);
                    Debug.logInternal("base portal: the obsidian did not go in at " + framePos.toShortString() + " in " + PLACE_TICKS / 20
                            + " s, that cell is cast (base_portal_cast)");
                }
            }

            // We need to place obsidian here.
            // the cells before this one may still have their cast water on top, that is our water bucket. the same task
            // comes back each tick so we can ask it about its lava, a fresh one each tick never ticks
            // the origin can move under us in a few places, and a new one can share a frame cell with the old one
            if (_cast == null || !_cast.getPos().equals(framePos) || !_portalOrigin.equals(_castOrigin)) {
                _cast = new PlaceObsidianBucketTask(framePos, frameCells(), strayCells(_portalOrigin), aroundCells(_portalOrigin));
                _castOrigin = _portalOrigin;
            }

            // Get lava early so placing it is faster. not while the cast has lava of its own out: the pour that just went
            // has no bucket to show for it yet, and a spill is the cast's to scoop before anyone walks off
            if (!mod.getItemStorage().hasItem(Items.LAVA_BUCKET) && frameBlock != Blocks.LAVA && !_cast.ownsTheLava(mod)) {
                setDebugState("Collecting lava");
                _progressChecker.reset();
                _cast.startBandClock(mod);
                return _collectLavaTask;
            }
            return _cast;
        }

        // (base_portal_cast) the frame stands: inside and for the light only the stands that failed stay out
        if (_sites != null) _keepOut = Set.copyOf(_badStands);

        // Now, clear the inside.
        BlockPos p = InteriorPick.pick(mod, _portalOrigin, PORTAL_INTERIOR, interiorCount(mod), cell -> mod.getWorld().getBlockState(cell).isAir(), null, 0, _reachSwitches);
        if (p != null) {
            if (!isLiquid(mod.getWorld().getBlockState(p)) && WorldHelper.tooSlowToBreak(mod, p)) {
                moveFrame(mod, p, "portal interior");
                return null;
            }
            setDebugState("Clearing inside of portal");
            _currentDestroyTarget = p;
            _noReachTicks = 0;
            return null;
        }

        setDebugState("Flinting and Steeling");
        // Flint and steel it baby
        return new InteractWithBlockTask(new ItemTarget(new Item[]{Items.FLINT_AND_STEEL, Items.FIRE_CHARGE}, 1), Direction.UP, _portalOrigin.below(), true);
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getBlockTracker().stopTracking(Blocks.LAVA);
        mod.getBehaviour().pop();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof ConstructNetherPortalBucketTask;
    }

    @Override
    protected String toHudString() {
        return "Building a Nether portal";
    }

    @Override
    protected String toDebugString() {
        return "Construct Nether Portal";
    }

    // how many of PORTAL_INTERIOR may stop the flint right now: the six in the portal's plane come first in the list, the
    // twelve outside ones only until they have all been air once
    private int interiorCount(AltoClef mod) {
        if (_portalOrigin == null) {
            return PORTAL_INTERIOR.length;
        }
        if (!_portalOrigin.equals(_ringSeenFor)) {
            _ringSeen.clear();
            _ringSeenFor = _portalOrigin;
            _ringClearFor = null;
        }
        if (_ringClearFor == null) {
            List<BlockPos> cells = new ArrayList<>(PORTAL_INTERIOR.length);
            for (Vec3i offs : PORTAL_INTERIOR) {
                cells.add(_portalOrigin.offset(offs));
            }
            _ringClearFor = InteriorPick.ringSeenClear(cells, PORTAL_IN_PLANE, _ringSeen, cell -> mod.getWorld().getBlockState(cell).isAir()) ? _portalOrigin : null;
        }
        return InteriorPick.preemptCount(PORTAL_INTERIOR.length, PORTAL_IN_PLANE, _ringClearFor != null);
    }

    // a ring cell that refilled after the whole ring was clear once: not ours to chase any more
    private boolean ringCellDone(AltoClef mod, BlockPos cell) {
        if (interiorCount(mod) >= PORTAL_INTERIOR.length) {
            return false;
        }
        for (int i = PORTAL_IN_PLANE; i < PORTAL_INTERIOR.length; i++) {
            if (cell.equals(_portalOrigin.offset(PORTAL_INTERIOR[i]))) {
                return true;
            }
        }
        return false;
    }

    // count the cell we're on going without a ray and move to a better one when InteriorPick says so
    private boolean switchedInteriorCell(AltoClef mod) {
        _noReachTicks = InteriorPick.reachNow(mod, _currentDestroyTarget) ? 0 : _noReachTicks + 1;
        BlockPos next = InteriorPick.pick(mod, _portalOrigin, PORTAL_INTERIOR, interiorCount(mod), cell -> mod.getWorld().getBlockState(cell).isAir(), _currentDestroyTarget, _noReachTicks, _reachSwitches);
        if (next == null || next.equals(_currentDestroyTarget)) {
            return false;
        }
        if (!mod.getBlockTracker().unreachable(_currentDestroyTarget)) {
            _reachSwitches++;
        }
        _currentDestroyTarget = next;
        _noReachTicks = 0;
        return true;
    }

    // fluids come out with a bucket, everything else gets broken. the obsidian variant asks too
    static boolean isLiquid(BlockState state) {
        return state.getBlock() instanceof LiquidBlock;
    }

    static Task clearInteriorCell(BlockState state, BlockPos pos) {
        return isLiquid(state) ? new ClearLiquidTask(pos) : new DestroyBlockTask(pos);
    }

    // a cell the build actually has to clear: the frame cells (the cast breaks what is in them), the air over each (lava and
    // water cells get two cleared above), and the interior. the buffer round the box and the mould blocks are never broken
    static boolean clearedCell(BlockPos origin, BlockPos cell) {
        for (Vec3i frame : PORTAL_FRAME) {
            BlockPos f = origin.offset(frame);
            if (cell.equals(f) || cell.equals(f.above()) || cell.equals(f.above(2))) {
                return true;
            }
        }
        for (Vec3i inside : PORTAL_INTERIOR) {
            if (cell.equals(origin.offset(inside))) {
                return true;
            }
        }
        return false;
    }

    // a block in a cell the build clears that takes too long to break, and is not one of our own finished frame cells
    // (those are obsidian by design, the frame loop skips them)
    static boolean strayBlock(BlockPos origin, BlockPos cell, boolean tooSlow, boolean obsidian) {
        if (!tooSlow || !clearedCell(origin, cell)) {
            return false;
        }
        if (obsidian) {
            for (Vec3i frame : PORTAL_FRAME) {
                if (cell.equals(origin.offset(frame))) {
                    return false;
                }
            }
        }
        return true;
    }

    // the inside of the box and the buffer the casts stand in: every frame cell's ledge and the head room over it. never
    // frame cells, those end up obsidian by design. the origin search only picks a spot with no lava anywhere near these,
    // so lava in one later is ours, and obsidian in one is a cast that went wrong
    static List<BlockPos> aroundCells(BlockPos origin) {
        LinkedHashSet<BlockPos> out = new LinkedHashSet<>();
        for (Vec3i inside : PORTAL_INTERIOR) {
            out.add(origin.offset(inside));
        }
        for (Vec3i frame : PORTAL_FRAME) {
            BlockPos ledge = origin.offset(frame).offset(-1, 1, 0);
            out.add(ledge);
            out.add(ledge.above());
        }
        for (Vec3i frame : PORTAL_FRAME) {
            out.remove(origin.offset(frame));
        }
        return new ArrayList<>(out);
    }

    // where none of our lava belongs: the frame (the cast takes its own cell back out) plus everything round it
    static List<BlockPos> strayCells(BlockPos origin) {
        LinkedHashSet<BlockPos> out = new LinkedHashSet<>();
        for (Vec3i frame : PORTAL_FRAME) {
            out.add(origin.offset(frame));
        }
        out.addAll(aroundCells(origin));
        return new ArrayList<>(out);
    }

    static boolean anyBanned(BlockPos origin, Predicate<BlockPos> banned) {
        for (Vec3i frame : PORTAL_FRAME) {
            if (banned.test(origin.offset(frame))) {
                return true;
            }
        }
        return false;
    }

    // the frame moves: nothing here is worth another look
    private void moveFrame(AltoClef mod, BlockPos stray, String role) {
        Debug.logMessage("cast ruined: " + BuiltInRegistries.BLOCK.getKey(mod.getWorld().getBlockState(stray).getBlock()).getPath()
                + " at " + stray.toShortString() + " where the " + role + " cell goes, moving the frame");
        mod.getClientBaritone().getPathingBehavior().forceCancel();
        // (base_portal_cast) at home the site's cast obsidian goes along to the next site
        if (_sites != null) {
            giveUpSite(mod, "cast ruined in the " + role + " cell at " + stray.toShortString());
            return;
        }
        _portalOrigin = null;
        _currentDestroyTarget = null;
    }

    // (base_portal_cast) the "couldn't reach it" bans on these cells lifted (the move checkers' strikes); how many
    private static int liftReach(AltoClef mod, BlockPos... cells) {
        baritone.api.utils.Dimension dim = WorldHelper.getCurrentDimension();
        return mod.getBans().lift("couldn't reach it", k -> {
            if (k.kind() != adris.altoclef.trackers.Bans.Kind.BLOCK || k.dim() != dim) return false;
            for (BlockPos c : cells) {
                if (c != null && k.x() == c.getX() && k.y() == c.getY() && k.z() == c.getZ()) return true;
            }
            return false;
        });
    }

    // (base_portal_cast) a stand failed at home for this cell: left out from then on (but the cast's own), and the site given
    // up at SPOT_TRIES; true while the site is kept
    private boolean spotFailed(AltoClef mod, BlockPos cell, String why) {
        BlockPos feet = mod.getPlayer().blockPosition().immutable();
        _spotFails++;
        if (leaveStandOut(feet, cell)) _badStands.add(feet);
        mod.getClientBaritone().getPathingBehavior().forceCancel();
        _cast = null;
        _stepOutSince = Long.MIN_VALUE;
        if (!siteKept(_spotFails)) {
            giveUpSite(mod, why + ", " + _spotFails + " stands failed");
            return false;
        }
        Debug.logInternal("base portal: " + why + " at " + cell.toShortString() + " from the stand at " + feet.toShortString() + ", "
                + _spotFails + " of " + SPOT_TRIES + " stands failed; the site kept, the cell worked from another stand (base_portal_cast)");
        return true;
    }

    // (base_portal_cast) the site at home given up: its cast obsidian mined with the bag's pickaxe and taken along (salvageTick),
    // then the next site handed out
    private void giveUpSite(AltoClef mod, String why) {
        BlockPos was = _portalOrigin;
        _salvage.clear();
        _salvageWant = 0;
        _salvageSince = Long.MIN_VALUE;
        _salvageCell = null;
        int n = 0;
        if (was != null) {
            List<BlockPos> cast = castObsidian(was, c -> mod.getWorld().getBlockState(c).is(Blocks.OBSIDIAN));
            n = cast.size();
            _salvage.addAll(cast);
            if (n > 0) _salvageWant = mod.getItemStorage().getItemCount(Items.OBSIDIAN) + n;
            // the reach bans on the old frame's blocks lifted, so its obsidian can be mined
            baritone.api.utils.Dimension dim = WorldHelper.getCurrentDimension();
            mod.getBans().lift("couldn't reach it", k -> k.kind() == adris.altoclef.trackers.Bans.Kind.BLOCK && k.dim() == dim
                    && Math.abs(k.x() - was.getX()) <= 2 && k.y() >= was.getY() - 2 && k.y() <= was.getY() + 5
                    && k.z() >= was.getZ() - 3 && k.z() <= was.getZ() + 4);
        }
        Debug.logInternal("base portal: the cast at " + (was == null ? "no site" : was.toShortString()) + " given up (" + why + "), "
                + n + " of " + PORTAL_FRAME.length + " cells cast" + (n > 0 ? ": that obsidian mined with the bag's pickaxe and taken along to the next site" : "")
                + " (base_portal_cast)");
        mod.getClientBaritone().getPathingBehavior().forceCancel();
        _portalOrigin = null;
        _cast = null;
        _currentDestroyTarget = null;
        _spotFails = 0;
        _badStands.clear();
        _keepOut = Set.of();
        _stepOutSince = Long.MIN_VALUE;
    }

    // (base_portal_cast) the body in a cell no stand may be in: out to the cast's own stand for the cell first. a step out that
    // has not come in STEP_OUT_TICKS counts as a stand failed
    private Task stepOut(AltoClef mod, BlockPos cell) {
        BlockPos feet = mod.getPlayer().blockPosition();
        if (!bodyIn(feet, _keepOut)) {
            _stepOutSince = Long.MIN_VALUE;
            return null;
        }
        long now = mod.getWorld().getGameTime();
        if (_stepOutSince == Long.MIN_VALUE) {
            _stepOutSince = now;
            Debug.logInternal("base portal: the buddy stands in the frame or the portal's space at " + feet.toShortString()
                    + ", out to the cast's stand at " + castStand(cell).toShortString() + " first (base_portal_cast)");
        }
        if (now < _stepOutSince || now - _stepOutSince > STEP_OUT_TICKS) {
            spotFailed(mod, cell, "no step out of the portal's space in " + STEP_OUT_TICKS / 20 + " s");
            return null;
        }
        _progressChecker.reset();
        setDebugState("Out of the portal's space to the cast's stand first");
        return new GetToBlockTask(castStand(cell), false);
    }

    // (base_portal_cast) the obsidian of a site given up at home: mined one cell at a time with the bag's pickaxe, then the drops
    // picked up for SALVAGE_PICKUP_TICKS at most; null once there is nothing more to do (the next site then)
    private Task salvageTick(AltoClef mod) {
        _salvage.removeIf(c -> !mod.getWorld().getBlockState(c).is(Blocks.OBSIDIAN));
        if (!_salvage.isEmpty()) {
            BlockPos c = _salvage.get(0);
            if (WorldHelper.tooSlowToBreak(mod, c)) {
                Debug.logInternal("base portal: no pickaxe in the bag for the obsidian at " + c.toShortString() + ", " + _salvage.size()
                        + " cells of it left at the site given up (base_portal_cast)");
                _salvage.clear();
                _salvageWant = 0;
                return null;
            }
            long t = mod.getWorld().getGameTime();
            if (!c.equals(_salvageCell) || t < _salvageCellSince) {
                _salvageCell = c;
                _salvageCellSince = t;
            } else if (salvageCellStuck(adris.altoclef.util.helpers.Tuning.get("salvage_cell_cap", 0) > 0, t - _salvageCellSince)) {
                Debug.logInternal("base portal: the obsidian at " + c.toShortString() + " still not mined after " + SALVAGE_CELL_TICKS / 20
                        + " s, left; " + (_salvage.size() - 1) + " cells of it left at the site given up (base_portal_cast)");
                _salvage.remove(0);
                _salvageCell = null;
                // the next cell, or the pick up (the list shrinks each time, so this ends)
                return salvageTick(mod);
            }
            _progressChecker.reset();
            setDebugState("Mining the given up site's obsidian to take along");
            return new DestroyBlockTask(c);
        }
        if (_salvageWant <= 0) return null;
        int have = mod.getItemStorage().getItemCount(Items.OBSIDIAN);
        long now = mod.getWorld().getGameTime();
        if (_salvageSince == Long.MIN_VALUE) _salvageSince = now;
        if (have < _salvageWant && now >= _salvageSince && now - _salvageSince < SALVAGE_PICKUP_TICKS && mod.getEntityTracker().itemDropped(Items.OBSIDIAN)) {
            _progressChecker.reset();
            setDebugState("Picking up the given up site's obsidian");
            return new PickupDroppedItemTask(new ItemTarget(Items.OBSIDIAN, _salvageWant), true);
        }
        Debug.logInternal("base portal: " + have + " obsidian in the bag for the next site, taken along from the one given up (base_portal_cast)");
        _salvageWant = 0;
        return null;
    }

    // (salvage_cell_cap) one cell of the site given up has been mined at for `took` ticks: leave it once the cap is reached. pure
    static boolean salvageCellStuck(boolean on, long took) {
        return on && took >= SALVAGE_CELL_TICKS;
    }

    private List<BlockPos> frameCells() {
        List<BlockPos> out = new ArrayList<>();
        for (Vec3i framePosRelative : PORTAL_FRAME) {
            out.add(_portalOrigin.offset(framePosRelative));
        }
        return out;
    }

    // every lake big enough, one spot each, nearest first. walking the sources nearest first means the first source of a
    // lake we flood from is that lake's closest one, so the list comes out sorted for free
    private List<BlockPos> findLavaLakes(AltoClef mod, BlockPos playerPos) {
        HashSet<BlockPos> alreadyExplored = new HashSet<>();
        List<BlockPos> lakes = new ArrayList<>();
        List<BlockPos> lavas = new ArrayList<>(mod.getBlockTracker().getKnownLocations(Blocks.LAVA));
        lavas.sort(Comparator.comparingDouble(playerPos::distSqr));
        for (BlockPos pos : lavas) {
            if (alreadyExplored.contains(pos)) continue;
            // a lake 60 blocks down is a lake we would dig to, not one we cast at
            if (!inYBand(pos.getY(), playerPos.getY())) continue;
            int depth = getNumberOfBlocksAdjacent(alreadyExplored, pos);
            // every lone source gets flooded now, only the real lakes are worth a chat line
            if (depth >= LAKE_MIN_SOURCES) {
                Debug.logMessage("Found with depth " + depth);
                lakes.add(pos);
            }
        }
        return lakes;
    }

    // the flood the cast wants before it calls a pool a lake (LPortalTask walks to one the pool could not build on)
    public static final int LAKE_MIN_SOURCES = 12;

    static boolean inYBand(int lakeY, int playerY) {
        return Math.abs(lakeY - playerY) <= LAKE_Y_BAND;
    }

    // Used to flood-scan for blocks of lava.
    private int getNumberOfBlocksAdjacent(HashSet<BlockPos> alreadyExplored, BlockPos origin) {
        assert Minecraft.getInstance().level != null;
        return lakeSize(origin, ConstructNetherPortalBucketTask::isFullLavaSource, alreadyExplored);
    }

    public static boolean isFullLavaSource(BlockPos pos) {
        BlockState s = Minecraft.getInstance().level.getBlockState(pos);
        return s.getBlock() == Blocks.LAVA && s.getFluidState().isSource() && s.getFluidState().getAmount() == 8;
    }

    // full sources touching start, 6 ways. every cell looked at goes in explored, source or not, so findLavaLakes skips
    // the rest of a lake it already counted. this used to recurse one frame per source and a deep lava lake is a lot of
    // sources, so now it's a stack we own instead of the jvm's
    public static int lakeSize(BlockPos start, Predicate<BlockPos> isFullSource, Set<BlockPos> explored) {
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.push(start);
        int count = 0;
        while (!todo.isEmpty()) {
            BlockPos pos = todo.pop();
            // add() says no when it was already there, same as the old "explored? return 0"
            if (!explored.add(pos) || !isFullSource.test(pos)) continue;
            count++;
            for (BlockPos n : new BlockPos[]{pos.north(), pos.south(), pos.east(), pos.west(), pos.above(), pos.below()}) {
                // seen ones would just pop and die, don't let them pile up
                if (!explored.contains(n)) todo.push(n);
            }
        }
        return count;
    }

    // Get a region that a portal can fit into
    private BlockPos getPortalableRegion(AltoClef mod, BlockPos lava, BlockPos playerPos, Vec3i sizeOffset, Vec3i sizeAllocation, int timeoutRange) {
        Vec3i[] directions = new Vec3i[]{new Vec3i(1, 0, 0), new Vec3i(-1, 0, 0), new Vec3i(0, 0, 1), new Vec3i(0, 0, -1)};

        double minDistanceToPlayer = Double.POSITIVE_INFINITY;
        BlockPos bestPos = null;
        List<ItemStack> bag = WorldHelper.bagOf(mod);

        for (Vec3i direction : directions) {

            // Inch along
            for (int offs = 1; offs < timeoutRange; ++offs) {

                Vec3i offset = new Vec3i(direction.getX() * offs, direction.getY() * offs, direction.getZ() * offs);

                boolean found = true;
                boolean solidFound = false;
                BlockPos origin = lava.offset(offset).offset(sizeOffset).offset(PORTAL_ORIGIN_RELATIVE_TO_REGION);
                // the cast gives a spot up on sight for obsidian or a slow block on a ledge it stands on, so don't pick one
                HashSet<BlockPos> ledges = new HashSet<>(aroundCells(origin));
                // check for collision with lava in box
                // We have an extra buffer to make sure we never break a block NEXT to lava.
                moveAlongLine:
                for (int dx = -1; dx < sizeAllocation.getX() + 1; ++dx) {
                    for (int dz = -1; dz < sizeAllocation.getZ() + 1; ++dz) {
                        for (int dy = -1; dy < sizeAllocation.getY(); ++dy) {
                            BlockPos toCheck = lava.offset(offset).offset(sizeOffset).offset(dx, dy, dz);
                            assert Minecraft.getInstance().level != null;
                            BlockState state = Minecraft.getInstance().level.getBlockState(toCheck);
                            if (state.getBlock() == Blocks.LAVA || state.getBlock() == Blocks.WATER || state.getBlock() == Blocks.BEDROCK) {
                                found = false;
                                break moveAlongLine;
                            }
                            // a block we could never get out of the way in time (obsidian from some old lava and water) ruins
                            // the spot: the cast has to clear it, and the frame would just move again once it found out
                            boolean tooSlow = BreakRules.tooSlow(bag, state);
                            if (strayBlock(origin, toCheck, tooSlow, state.is(Blocks.OBSIDIAN))
                                    || ledges.contains(toCheck) && (tooSlow || state.is(Blocks.OBSIDIAN))) {
                                found = false;
                                break moveAlongLine;
                            }
                            // Also check for at least 1 solid block for us to place on...
                            if (dy <= 1 && !solidFound && WorldHelper.isSolid(mod, toCheck)) {
                                solidFound = true;
                            }
                        }
                    }
                }
                // Check for solid ground at least somewhere
                if (!solidFound) {
                    break;
                }

                // a frame cell we were already told is a lost cause (the cast bans it when something in it is too slow to break)
                if (found && anyBanned(origin, mod.getBlockTracker()::unreachable)) {
                    found = false;
                }

                if (found) {
                    BlockPos foundBoxCorner = lava.offset(offset).offset(sizeOffset);
                    double sqDistance = foundBoxCorner.distSqr(playerPos);
                    if (sqDistance < minDistanceToPlayer) {
                        minDistanceToPlayer = sqDistance;
                        bestPos = foundBoxCorner;
                    }
                    break;
                }
            }

        }

        return bestPos;
    }
}
