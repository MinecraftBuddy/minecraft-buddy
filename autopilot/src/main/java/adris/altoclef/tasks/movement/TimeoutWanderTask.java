package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.util.helpers.AnnoyingBlocks;
import adris.altoclef.Debug;
import adris.altoclef.trace.Trace;
import adris.altoclef.tasks.entity.KillEntitiesTask;
import adris.altoclef.tasksystem.ITaskRequiresGrounded;
import adris.altoclef.tasks.construction.PlaceStationTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.trackers.LandMemory;
import adris.altoclef.trackers.MiscBlockTracker;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.PortalExit;
import adris.altoclef.util.helpers.SurfaceWant;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import adris.altoclef.util.slots.Slot;
import adris.altoclef.util.time.TimerGame;
import baritone.api.utils.input.Input;
import baritone.process.ExploreProcess;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Call this when the place you're currently at is bad for some reason and you just wanna get away.
 */
public class TimeoutWanderTask extends Task implements ITaskRequiresGrounded {
    // same budget as PlaceStationTask's swim back, swimming is slow
    private static final double TURN_BACK_SECONDS = 90;

    private MovementProgressChecker stuckCheck;
    private final float _distanceToWander;
    private MovementProgressChecker _progressChecker;
    private final boolean _increaseRange;
    private Vec3 _origin;
    //private DistanceProgressChecker _distanceProgressChecker = new DistanceProgressChecker(10, 0.1f);
    private boolean _forceExplore;
    private final adris.altoclef.util.helpers.LandFinder.Steer _toLand = new adris.altoclef.util.helpers.LandFinder.Steer();
    private final adris.altoclef.util.helpers.RimRetreat _offRim = new adris.altoclef.util.helpers.RimRetreat();
    private final adris.altoclef.util.helpers.GhastCover _cover = new adris.altoclef.util.helpers.GhastCover();
    private boolean _reorigin;
    private Task _unstuckTask = null;
    private int _failCounter;
    private double _wanderDistanceExtension;

    // unlike _origin these survive onStart: the parent keeps this same instance across interrupts, and a fresh anchor
    // after every interrupt would make a wander that is going nowhere look like it just got somewhere
    private final WanderGiveUp.Excursion _excursion = new WanderGiveUp.Excursion();
    private boolean _failingLogged;

    private final TimerGame _seaCheck = new TimerGame(1);
    private final TimerGame _turnBackTimer = new TimerGame(TURN_BACK_SECONDS);
    private Task _turnBack;
    // where the rings go around. not _origin: that one is how far a finite wander has come, and landing somewhere after a
    // crossing shouldn't reset that
    private Vec3 _exploreFrom;
    private BlockPos _crossingLogged;
    // (Tuning biome_line, off) this tick's wander is for a biome-bound block and its rings have had their time: the explore
    // aims at the order's line (BiomeLine) instead of round _exploreFrom. _lineMoved: the line's point changed, the explore
    // starts again round the new one
    private boolean _onLine;
    private boolean _lineMoved;
    // (Tuning forest_line, off) the point of the nether forest's line, null for the rings (ForestLine)
    private int[] _forestAt;
    // (surface_wander's measurement) when the depth line was written last, by the game clock
    private long _depthLogAt = Long.MIN_VALUE;
    // (Tuning surface_wander, off) the climb out under way. static: the mine task makes a new wander each time it comes back
    // from a block it saw (realfort-nooit r14 began its wander 24 times in 30 minutes), and a climb begun afresh with each
    // would start its stuck clock afresh and never be given up (SurfaceWant.resumes)
    private static SurfaceClimbTask _climb;

    /** The climb out of a cave an order stopped half-way left behind (RunMemory.orderStart). */
    public static void forgetClimb() {
        _climb = null;
    }

    public TimeoutWanderTask(float distanceToWander, boolean increaseRange) {
        _distanceToWander = distanceToWander;
        _increaseRange = increaseRange;
        _forceExplore = false;
    }

    public TimeoutWanderTask(float distanceToWander) {
        this(distanceToWander, false);
    }

    public TimeoutWanderTask() {
        this(Float.POSITIVE_INFINITY, false);
    }

    public TimeoutWanderTask(boolean forceExplore) {
        this();
        _forceExplore = forceExplore;
    }

    private static BlockPos[] generateSides(BlockPos pos) {
        return new BlockPos[]{
                pos.offset(1, 0, 0),
                pos.offset(-1, 0, 0),
                pos.offset(0, 0, 1),
                pos.offset(0, 0, -1),
                pos.offset(1, 0, -1),
                pos.offset(1, 0, 1),
                pos.offset(-1, 0, -1),
                pos.offset(-1, 0, 1)
        };
    }

    private boolean isAnnoying(AltoClef mod, BlockPos pos) {
        return AnnoyingBlocks.isAnnoying(mod.getWorld().getBlockState(pos).getBlock());
    }

    public void resetWander() {
        _wanderDistanceExtension = 0;
    }

    // (the repair after smoke8, Tuning risk_wander_cap) the longest a growing wander gets, in blocks; 0 for no cap
    static double wanderCap() {
        return adris.altoclef.util.helpers.Tuning.get("risk_flee", 0) >= 1 ? adris.altoclef.util.helpers.Tuning.get("risk_wander_cap", 20) : 0;
    }

    // This happens all the time in mineshafts and swamps/jungles
    private BlockPos stuckInBlock(AltoClef mod) {
        BlockPos p = mod.getPlayer().blockPosition();
        if (isAnnoying(mod, p)) return p;
        if (isAnnoying(mod, p.above())) return p.above();
        BlockPos[] toCheck = generateSides(p);
        for (BlockPos check : toCheck) {
            if (isAnnoying(mod, check)) {
                return check;
            }
        }
        BlockPos[] toCheckHigh = generateSides(p.above());
        for (BlockPos check : toCheckHigh) {
            if (isAnnoying(mod, check)) {
                return check;
            }
        }
        return null;
    }

    private Task getFenceUnstuckTask() {
        return new SafeRandomShimmyTask();
    }

    // true once the wander has run a good while without ever getting out of its spot. it keeps wandering, this is
    // only for whoever asked for it to read
    static boolean shimmyDropSkip() {
        return adris.altoclef.util.helpers.Tuning.get("shimmy_drop_skip", 1) > 0;
    }

    public boolean failing() {
        return failing(timeOnTaskSeconds(), _excursion.max());
    }

    // numbers in so a test can ask without a world
    static boolean failing(double secondsOnTask, double maxExcursionBlocks) {
        return WanderGiveUp.decide(secondsOnTask, maxExcursionBlocks) == WanderGiveUp.Stage.FAILING;
    }

    void noteAt(double x, double y, double z) {
        _excursion.note(x, y, z);
    }

    // keeps us out of the ocean, null means carry on exploring. each turn back costs the frontier it swam at, so this ends on
    // land or in a crossing and never swims back and forth at the same beach
    private Task landStep(AltoClef mod) {
        LandMemory land = mod.getLandMemory();
        if (!land.active()) {
            return null;
        }
        ExploreProcess explore = mod.getClientBaritone().getExploreProcess();
        LocalPlayer player = mod.getPlayer();
        BlockPos me = player.blockPosition();
        if (_turnBack != null) {
            if (_turnBack.isFinished(mod)) {
                _turnBack = null;
                return null;
            }
            if (_turnBackTimer.elapsed()) {
                // 90 s and still not there, it's closer to go on than to keep at it. only written down here: the swim back
                // stopping on our way out cancels every process, a crossing started now wouldn't see the next tick
                _turnBack = null;
                land.startCrossing(me.getX(), me.getZ());
                return null;
            }
            return _turnBack;
        }
        if (land.crossing()) {
            crossingStep(mod, land, explore, player);
            return null;
        }
        if (!LandFrontier.turnsBack(_distanceToWander) || !_seaCheck.elapsed()) {
            return null;
        }
        _seaCheck.reset();
        Optional<BlockPos> dry = mod.getMiscBlockTracker().getLastDryLand(WorldHelper.getCurrentDimension());
        double distToDry = dry.map(p -> LandFrontier.distToDry(me.getX(), me.getY(), me.getZ(), p.getX(), p.getY(), p.getZ(),
                adris.altoclef.util.helpers.Tuning.get("wander_dry_flat", 1) > 0)).orElse(Double.POSITIVE_INFINITY);
        // the shore scan is thousands of block reads, so it only gets asked once everything else already says open water
        if (!LandFrontier.openWater(player.isInWater(), player.onGround(), distToDry, false) || PlaceStationTask.shoreNear(mod).isPresent()) {
            return null;
        }
        if (dry.isEmpty()) {
            // never stood on anything in this world, nothing to go back to
            land.startCrossing(me.getX(), me.getZ());
            return null;
        }
        List<ChunkPos> banned = LandFrontier.toBan(dry.get().getX(), dry.get().getZ(), me.getX(), me.getZ(), explore.lastFrontier());
        banned.forEach(land::ban);
        Debug.logInternal("wander: open water " + (int) distToDry + " blocks from dry land, heading back to " + dry.get().toShortString()
                + ", " + banned.size() + " frontier chunks off the list");
        explore.onLostControl();
        _turnBack = new GetToBlockTask(dry.get());
        _turnBackTimer.reset();
        return _turnBack;
    }

    private void crossingStep(AltoClef mod, LandMemory land, ExploreProcess explore, LocalPlayer player) {
        BlockPos me = player.blockPosition();
        if (!explore.isCrossing()) {
            // every interrupt cancels every process. a fight out at sea doesn't mean swimming back to the island we gave up on
            startExplore(mod);
            explore.crossFrom(me.getX(), me.getZ());
        }
        BlockPos start = land.crossingStart();
        if (!start.equals(_crossingLogged)) {
            _crossingLogged = start;
            Debug.logInternal("wander: no land frontier, crossing from " + me.toShortString() + " toward "
                    + explore.crossingTarget().getX() + "," + explore.crossingTarget().getZ());
        }
        // the plain rings stay around the target whatever we walk on, so this is what brings a crossing back
        if (_seaCheck.elapsed()) {
            _seaCheck.reset();
            boolean dry = MiscBlockTracker.isDryLand(player.onGround(), player.isInWater(), player.isPassenger());
            if (LandFrontier.reanchor(dry, dry && explore.landFrontierExists(me.getX(), me.getZ()))) {
                Debug.logInternal("wander: land after a crossing, " + (int) Math.hypot(me.getX() - start.getX(), me.getZ() - start.getZ())
                        + " blocks out, exploring from " + me.toShortString());
                // or the ring around the old origin pulls us straight back over the water
                land.endCrossing();
                _exploreFrom = player.position();
                startExplore(mod);
                return;
            }
        }
        BlockPos target = explore.crossingTarget();
        if (LandFrontier.crossingArrived(Math.hypot(me.getX() - target.getX(), me.getZ() - target.getZ()))) {
            // spiralling around one spot in the middle of an ocean finds nothing, keep the heading
            explore.crossFrom(me.getX(), me.getZ());
        }
    }

    private void startExplore(AltoClef mod) {
        LandMemory land = mod.getLandMemory();
        land.sweep();
        if (_forestAt != null) {
            mod.getClientBaritone().getExploreProcess().explore(_forestAt[0], _forestAt[1], land);
            return;
        }
        int[] line = _onLine ? adris.altoclef.util.helpers.BiomeLine.ORDER.target() : null;
        if (line != null) {
            mod.getClientBaritone().getExploreProcess().explore(line[0], line[1], land);
            return;
        }
        mod.getClientBaritone().getExploreProcess().explore((int) _exploreFrom.x(), (int) _exploreFrom.z(), land);
    }

    // (Tuning biome_line, off; the critic's change of 9 Dec 2026) an endless wander in the overworld while the mine task (or
    // the cocoa search) wanders for a block that grows in some biomes only (BiomeWant): the order's rings time counts, the
    // loaded chunks' biomes are sampled meanwhile, and once the rings have had their time the explore aims along the order's
    // line (BiomeLine). Off, or for any other wander, nothing here changes a thing. (Tuning fly_line, off) The rings' time
    // and the bands count for the buddy's flight along the line as well, with biome_line off too: the walk then keeps to
    // the rings (walk false) and only the flight takes the line
    private void lineTick(AltoClef mod) {
        boolean was = _onLine;
        _onLine = false;
        // (steering 235) with a place given with the order the walk heads for it too, biome_line or not
        boolean walk = adris.altoclef.util.helpers.BiomeLine.on() || adris.altoclef.util.helpers.BiomeLine.placeGiven();
        if (Float.isInfinite(_distanceToWander) && adris.altoclef.util.helpers.BiomeLine.ringsOn()
                && WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.OVERWORLD) {
            long now = mod.getWorld().getGameTime();
            adris.altoclef.util.helpers.BiomeWant.Where want = adris.altoclef.util.helpers.BiomeWant.current(now);
            if (want != null) {
                adris.altoclef.util.helpers.BiomeLine.Line line = adris.altoclef.util.helpers.BiomeLine.ORDER;
                Vec3 me = mod.getPlayer().position();
                adris.altoclef.util.helpers.BiomeLine.Step step = line.tick(want, now, me.x(), me.z(),
                        adris.altoclef.util.helpers.BaseGuard.box(), mod.getLandMemory().crossing());
                switch (step) {
                    case RINGS -> {
                        if (line.sampleDue(now)) {
                            try {
                                adris.altoclef.util.helpers.BiomeLine.sample(mod.getWorld(), mod.getChunkTracker().getLoadedChunks(), line);
                            } catch (java.util.ConcurrentModificationException e) {
                                // a chunk loaded during the copy: the next look takes it
                            }
                        }
                    }
                    case START -> {
                        Debug.logInternal(line.startLog(adris.altoclef.util.helpers.BiomeWant.currentFor()));
                        if (walk) _lineMoved = true;
                    }
                    case REAIM -> {
                        if (walk) {
                            Debug.logInternal(line.reaimLog());
                            _lineMoved = true;
                        }
                    }
                    case LINE -> {
                    }
                }
                _onLine = walk && step != adris.altoclef.util.helpers.BiomeLine.Step.RINGS;
            }
        }
        // off the line (the want went stale): the explore goes back round _exploreFrom
        if (was && !_onLine) _lineMoved = true;
    }

    // (Tuning forest_line, off) an endless wander in the nether for a forest's block: where the explore goes round
    private void forestTick(AltoClef mod) {
        int[] was = _forestAt;
        _forestAt = null;
        if (Float.isInfinite(_distanceToWander) && adris.altoclef.util.helpers.ForestLine.on()
                && WorldHelper.getCurrentDimension() == baritone.api.utils.Dimension.NETHER) {
            Vec3 me = mod.getPlayer().position();
            _forestAt = adris.altoclef.util.helpers.ForestLine.ORDER.tick(mod.getWorld().getGameTime(), me.x(), me.z());
            String said = adris.altoclef.util.helpers.ForestLine.ORDER.log();
            if (said != null) Debug.logInternal(said);
        }
        if (was != _forestAt) _lineMoved = true;
    }

    // (surface_wander's measurement, written with the switch off too: 18 Dec 2026) in the overworld, at the wander's start and
    // then once a game minute: the feet's height, the surface's over their column, the sky, and what the wander looks for when
    // that only grows on the surface (SurfaceWant). realfort-nooit r14's tulip wander spent its last 13 minutes in dripstone
    // caves, and nothing in the log said how deep a wander went
    private void depthLog(AltoClef mod, boolean start) {
        if (mod.getWorld() == null || mod.getPlayer() == null
                || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.OVERWORLD) {
            return;
        }
        long now = mod.getWorld().getGameTime();
        if (!start && _depthLogAt != Long.MIN_VALUE && now >= _depthLogAt && now - _depthLogAt < 1200) {
            return;
        }
        _depthLogAt = now;
        BlockPos feet = mod.getPlayer().blockPosition();
        int surface = mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        Debug.logInternal(SurfaceWant.depthLine(feet.getY(), surface, mod.getWorld().canSeeSky(feet.above()), SurfaceWant.what(now),
                SurfaceWant.on()));
    }

    // (Tuning surface_wander, off: 18 Dec 2026) an endless wander in the overworld for something only on the surface
    // (SurfaceWant) with the feet DEEP or more under the surface over their column, out of the water, and no sky in view:
    // up to the surface first (SurfaceClimbTask), then the explore on from there. realfort-idnaam5-proef r2 (stripped acacia)
    // was in a dripstone cave at y 3-60 when its biome flight came due ('line waits: no open sky') and came out too late in
    // the day for it. No new climb within GIVEN_UP_HOLD after one given up. null for no climb
    private Task surfaceClimb(AltoClef mod) {
        if (!Float.isInfinite(_distanceToWander) || WorldHelper.getCurrentDimension() != baritone.api.utils.Dimension.OVERWORLD) {
            return null;
        }
        long now = mod.getWorld().getGameTime();
        String what = SurfaceWant.what(now);
        if (what == null || !SurfaceWant.on()) {
            return null;
        }
        LocalPlayer player = mod.getPlayer();
        SurfaceClimbTask climb = _climb;
        if (climb != null && climb.isFinished(mod)) {
            SurfaceWant.ended(climb.lastTick());
            if (climb.end() == SurfaceClimbTask.End.GIVEN_UP) {
                Debug.logInternal("surface_wander: no climb for " + SurfaceWant.GIVEN_UP_HOLD / 1200 + " game minutes");
                SurfaceWant.givenUp(climb.lastTick());
            }
            _climb = climb = null;
        }
        if (climb != null && !SurfaceWant.resumes(climb.lastTick(), now, climb.across(player.getX(), player.getZ()))) {
            // one an earlier wander left long ago or far off: its heights and clock are of another place
            _climb = climb = null;
        }
        if (climb != null) {
            return climb;
        }
        if (SurfaceWant.climbHeld(now) || player.isInWater()) {
            return null;
        }
        BlockPos feet = player.blockPosition();
        // (warden_way) an open shaft by a warden is climbed out of too: the climb ends with the sky in view and no longer deep
        boolean sky = mod.getWorld().canSeeSky(feet.above());
        if (sky && !adris.altoclef.util.helpers.WardenSpot.climbsOut(player)) {
            return null;
        }
        int surface = mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
        if (!SurfaceWant.deep(feet.getY(), surface)) {
            return null;
        }
        Debug.logInternal("surface_wander: climb begins for " + what + ": feet y " + feet.getY() + ", surface y " + surface
                + (sky ? ", sky open, a warden near" : ", sky closed"));
        _climb = new SurfaceClimbTask(SurfaceWant.SWITCH, now, feet.getY());
        return _climb;
    }

    private boolean checkFailing(AltoClef mod) {
        Vec3 pos = mod.getPlayer().position();
        noteAt(pos.x(), pos.y(), pos.z());
        boolean failing = failing();
        if (failing && !_failingLogged) {
            _failingLogged = true;
            Debug.logWarning(String.format("wander failing: %.0f s on task, never more than %.1f blocks from where it started",
                    timeOnTaskSeconds(), _excursion.max()));
            // rate limited by its reason prefix, so a pile of stuck wanders is one dump
            Trace.dump("monitor:wander");
        }
        return failing;
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getClientBaritone().getPathingBehavior().cancelWhenSafe();
        _origin = mod.getPlayer().position();
        _exploreFrom = _origin;
        // a swim back from before an interrupt may have nothing to do with where the interrupt left us
        _turnBack = null;
        // built here and not in the field initializers because the checkers read the game clock, and a wander has to be
        // constructible without a game so a test can hang one in a task tree
        _progressChecker = new MovementProgressChecker();
        stuckCheck = new MovementProgressChecker();
        _failCounter = 0;
        ItemStack cursorStack = StorageHelper.getItemStackInCursorSlot();
        if (!cursorStack.isEmpty()) {
            Optional<Slot> moveTo = mod.getItemStorage().getSlotThatCanFitInPlayerInventory(cursorStack, false);
            moveTo.ifPresent(slot -> mod.getSlotHandler().clickSlot(slot, 0, ContainerInput.PICKUP));
            if (ItemHelper.canDropStack(mod, cursorStack)) {
                mod.getSlotHandler().clickSlot(Slot.UNDEFINED, 0, ContainerInput.PICKUP);
            }
            Optional<Slot> garbage = StorageHelper.getGarbageSlot(mod);
            // Try throwing away cursor slot if it's garbage
            garbage.ifPresent(slot -> mod.getSlotHandler().clickSlot(slot, 0, ContainerInput.PICKUP));
            mod.getSlotHandler().clickSlot(Slot.UNDEFINED, 0, ContainerInput.PICKUP);
        } else {
            StorageHelper.closeScreen();
        }
        depthLog(mod, true);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        boolean failing = checkFailing(mod);
        lineTick(mod);
        forestTick(mod);
        depthLog(mod, false);
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            _progressChecker.reset();
        }
        if (WorldHelper.isInNetherPortal(mod)) {
            if (!mod.getClientBaritone().getPathingBehavior().isPathing()) {
                setDebugState("Getting out from nether portal");
                PortalExit.step(mod);
                return null;
            } else {
                mod.getInputControls().release(Input.SNEAK);
                mod.getInputControls().release(Input.MOVE_BACK);
                mod.getInputControls().release(Input.MOVE_FORWARD);
            }
        } else {
            if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
                mod.getInputControls().release(Input.SNEAK);
                mod.getInputControls().release(Input.MOVE_BACK);
                mod.getInputControls().release(Input.MOVE_FORWARD);
            }
        }
        Task back = landStep(mod);
        if (back != null) {
            setDebugState("Swimming back to dry land.");
            return back;
        }
        // shimmy holds sneak+forward+click, in a meadow of tall grass it never runs out of grass to be stuck in. a
        // failing wander drops it and goes back to exploring
        // (Tuning shimmy_drop_skip, on, a fix) no shimmy beside a drop: it holds still there (no step, no click) and this branch
        // handed it back every tick with the stuck check reset, so the buddy stood on a rim for 5 minutes till the run stalled
        // (heel, 25 Nov 2026). without it the wander goes on: off the rim, inland, exploring
        boolean shimmyHeld = shimmyDropSkip() && SafeRandomShimmyTask.nearDrop(mod);
        if (!failing && !shimmyHeld && _unstuckTask != null && _unstuckTask.isActive() && !_unstuckTask.isFinished(mod) && stuckInBlock(mod) != null) {
            setDebugState("Getting unstuck from block.");
            stuckCheck.reset();
            // Stop other tasks, we are JUST shimmying
            mod.getClientBaritone().getCustomGoalProcess().onLostControl();
            mod.getClientBaritone().getExploreProcess().onLostControl();
            return _unstuckTask;
        }
        if (!_progressChecker.check(mod) || !stuckCheck.check(mod)) {
            Optional<Entity> mob = mod.getEntityTracker().getClosestEntity(Mob.class);
            if (mob.isPresent() && mob.get().position().closerThan(mod.getPlayer().position(), 1)) {
                setDebugState("Killing annoying entity.");
                Predicate<Entity> valid = entity -> entity == mob.get();
                return new KillEntitiesTask(valid, mob.get().getClass());
            }
            BlockPos blockStuck = stuckInBlock(mod);
            if (blockStuck != null && !failing && !shimmyHeld) {
                _failCounter++;
                _unstuckTask = getFenceUnstuckTask();
                return _unstuckTask;
            }
            stuckCheck.reset();
        }
        // the buddy's fork: out on open water for half a game minute it heads for land, where what it is looking for is.
        // a fresh world dropped it in the sea and the explore swam it about for three game days (the runner, 2 Nov 2026)
        // in the nether with no path in a ghast's sight: into cover first (GhastCover)
        Task cover = _cover.next(mod);
        if (cover != null) {
            setDebugState(_cover.what());
            mod.getClientBaritone().getExploreProcess().onLostControl();
            return cover;
        }
        // and in the nether, standing on a rim over the lava sea with no path, back to firm ground first (RimRetreat)
        Task offRim = _offRim.next(mod);
        if (offRim != null) {
            setDebugState(_offRim.what());
            mod.getClientBaritone().getExploreProcess().onLostControl();
            return offRim;
        }
        Task land = _toLand.next(mod);
        if (land == null) land = _toLand.inland(mod);
        if (land != null) {
            setDebugState(_toLand.what());
            mod.getClientBaritone().getExploreProcess().onLostControl();
            _reorigin = true;
            return land;
        }
        // (surface_wander) under the ground for something only on the surface: up first
        Task up = surfaceClimb(mod);
        if (up != null) {
            setDebugState("Up to the surface first (surface_wander)");
            mod.getClientBaritone().getExploreProcess().onLostControl();
            return up;
        }
        setDebugState("Exploring.");
        // after a walk inland the explore starts from here, or it heads back out over the sea it came from
        if (_reorigin) {
            _reorigin = false;
            _origin = mod.getPlayer().position();
            mod.getClientBaritone().getExploreProcess().onLostControl();
        }
        // (biome_line) the line began or aims further on: the explore starts again round its point (a crossing keeps its own
        // aim; the explore after it starts round the line's point anyway)
        if (_lineMoved && !mod.getLandMemory().crossing()) {
            _lineMoved = false;
            mod.getClientBaritone().getExploreProcess().onLostControl();
        }
        if (!mod.getClientBaritone().getExploreProcess().isActive()) {
            startExplore(mod);
        }
        if (!_progressChecker.check(mod)) {
            _progressChecker.reset();
            if (!_forceExplore) {
                _failCounter++;
                Debug.logMessage("Failed exploring.");
            }
        }
        return null;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        mod.getClientBaritone().getPathingBehavior().cancelWhenSafe();
        if (isFinished(mod)) {
            if (_increaseRange) {
                // (S137, the repair after smoke8; Tuning risk_wander_cap, 20 under risk_flee, 0 no cap) a wander grows no
                // longer than the cap: smoke8 r3's stall wanders grew from 5 to 110 blocks over 30 minutes
                double cap = wanderCap();
                if (cap <= 0 || _distanceToWander + _wanderDistanceExtension < cap) {
                    _wanderDistanceExtension += _distanceToWander;
                    if (cap > 0) _wanderDistanceExtension = Math.min(_wanderDistanceExtension, Math.max(0, cap - _distanceToWander));
                    Debug.logMessage("Increased wander range");
                }
            }
        }
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        // Why the heck did I add this in?
        //if (_origin == null) return true;

        if (Float.isInfinite(_distanceToWander)) return false;

        // If we fail 10 times or more, we may as well try the previous task again.
        if (_failCounter > 10) {
            return true;
        }

        if (mod.getPlayer() != null && mod.getPlayer().position() != null && (mod.getPlayer().onGround() ||
                mod.getPlayer().isInWater())) {
            double sqDist = mod.getPlayer().position().distanceToSqr(_origin);
            double toWander = _distanceToWander + _wanderDistanceExtension;
            return sqDist > toWander * toWander;
        } else {
            return false;
        }
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof TimeoutWanderTask task) {
            if (Float.isInfinite(task._distanceToWander) || Float.isInfinite(_distanceToWander)) {
                return Float.isInfinite(task._distanceToWander) == Float.isInfinite(_distanceToWander);
            }
            return Math.abs(task._distanceToWander - _distanceToWander) < 0.5f;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Wander for " + (_distanceToWander + _wanderDistanceExtension) + " blocks";
    }

    @Override
    protected String toHudString() {
        return "Exploring";
    }
}
