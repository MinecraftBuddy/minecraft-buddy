package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.DoToClosestBlockTask;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalBucketTask;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask;
import adris.altoclef.tasksystem.Task;
import baritone.altoclef.SettingsOverrides;
import baritone.api.utils.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import baritone.api.utils.input.Input;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public class EnterNetherPortalTask extends Task {
    private static final double FRAME_STUCK_SECONDS = 3;
    // a drop of 4 is 1 damage, and it is the drop off a standard frame top (3 tall interior + the obsidian above it)
    private static final int FRAME_DROP_FALL_HEIGHT = 5;
    // the tallest interior the game lights is 21, so a walk down further than that is walking down something else
    private static final int MAX_PORTAL_HEIGHT = 21;
    // what the constructors without a goodPortal use. public so PortalPhase can ask usablePortal the same question its enter task does
    public static final Predicate<BlockPos> ANY_PORTAL = blockPos -> true;

    private final Task _getPortalTask;
    private final Dimension _targetDimension;

    private final TimerGame _portalTimeout = new TimerGame(10);
    private final TimeoutWanderTask _wanderTask = new TimeoutWanderTask(5);

    private final Predicate<BlockPos> _goodPortal;

    private boolean _leftPortal;
    // the bottom cell we are walking to when the tracker only knows cells higher up. kept between ticks so the two bottom
    // cells don't take turns being nearest and restart the path every tick
    private BlockPos _feetTarget;

    // how long we have been standing up on the frame. see onTopOfFrame
    private final TimerGame _onFrameTimer = new TimerGame(FRAME_STUCK_SECONDS);
    // what the user had for maxFallHeightNoWater while we hold it higher, null when we are not holding it
    private Integer _userFallHeight;

    public EnterNetherPortalTask(Task getPortalTask, Dimension targetDimension, Predicate<BlockPos> goodPortal) {
        if (targetDimension == Dimension.END)
            throw new IllegalArgumentException("Can't build a nether portal to the end.");
        _getPortalTask = getPortalTask;
        _targetDimension = targetDimension;
        _goodPortal = goodPortal;
    }

    public EnterNetherPortalTask(Dimension targetDimension, Predicate<BlockPos> goodPortal) {
        this(null, targetDimension, goodPortal);
    }

    public EnterNetherPortalTask(Task getPortalTask, Dimension targetDimension) {
        this(getPortalTask, targetDimension, ANY_PORTAL);
    }

    public EnterNetherPortalTask(Dimension targetDimension) {
        this(null, targetDimension);
    }

    // a portal interior is at least three cells tall and feet only ever fit in the bottom one. aiming a GoalBlock at a
    // higher cell is impossible, so baritone settled for the closest node it could reach, and the top of the frame
    // can be that node. the bot then stood on the obsidian and looked at the portal like it owed it money
    public static boolean isFeetCell(BlockPos cell, Predicate<BlockPos> isPortal) {
        return !isPortal.test(cell.below());
    }

    // the bottom of the portal column a cell is in, a lone cell is its own bottom. the builders used to tell the tracker
    // about the middle cell only, and the tracker's own scan takes its time to learn the rest
    public static BlockPos feetCell(BlockPos cell, Predicate<BlockPos> isPortal) {
        BlockPos at = cell;
        for (int i = 0; i < MAX_PORTAL_HEIGHT && isPortal.test(at.below()); i++) {
            at = at.below();
        }
        return at;
    }

    public static Predicate<BlockPos> portalAt(AltoClef mod) {
        return blockPos -> mod.getWorld().getBlockState(blockPos).getBlock() == Blocks.NETHER_PORTAL;
    }

    // a tracked cell we'd walk to as it is
    public static Predicate<BlockPos> standablePortal(AltoClef mod, Predicate<BlockPos> goodPortal) {
        Predicate<BlockPos> portalAt = portalAt(mod);
        boolean every = goodEveryCell();
        return blockPos -> {
            boolean live = portalAt.test(blockPos);
            boolean loaded = live || mod.getChunkTracker().isChunkLoaded(blockPos);
            // REQUIRE that there be solid ground beneath us, not more portal (asked of a stale cell in a loaded chunk only)
            BlockPos below = blockPos.below();
            boolean canStand = !live && loaded && WorldHelper.isSolid(mod, below) && !mod.getBlockTracker().blockIsValid(below, Blocks.NETHER_PORTAL);
            return standableCell(live, live && isFeetCell(blockPos, portalAt), loaded, canStand, goodPortal, blockPos, every);
        };
    }

    // (the buddy's fork, Tuning exit_own_portal, a fix of 14 Nov 2026, on) goodPortal is asked of every tracked cell: a live portal's
    // and one in an unloaded chunk too. it was asked only of a stale cell on loaded ground, so a caller's "not that frame" never
    // kept a live portal out: the route's exit passed a frame over at 81 blocks off with no way into it and picked it again in
    // the same tick, twice in phase 7, the buddy's own portal never tried (cascade t7, heel-15 run 4). off: the old rule
    public static boolean goodEveryCell() {
        return adris.altoclef.util.helpers.Tuning.get("exit_own_portal", 0) > 0;
    }

    // the rule standablePortal applies, without the game: a live portal cell is one when it is the bottom of its column, a cell in
    // an unloaded chunk is trusted, a stale one on loaded ground needs solid ground under it; goodPortal on the last always, and
    // (every) on the other two as well
    static <P> boolean standableCell(boolean live, boolean feetCell, boolean loaded, boolean canStand, Predicate<P> goodPortal, P cell, boolean every) {
        if (live) {
            return feetCell && (!every || goodPortal.test(cell));
        }
        if (!loaded) {
            // Eh just assume it's good for now
            return !every || goodPortal.test(cell);
        }
        return canStand && goodPortal.test(cell);
    }

    // the cell this task would walk to, nearest to `from`: a tracked cell that is standable as it is, or the bottom of the
    // live portal column a tracked cell sits in. empty means this task would go build a portal. PortalPhase asks this too,
    // so "a portal exists" there is never a portal we can't get our feet into here. no bans on this one: a portal whose
    // bottom we gave up on still means "hand out the enter task", and that's the one that skips it and builds a new one.
    // the callers handing out a builder instead got a builder that's already done and stood there till the watchdog
    public static Optional<BlockPos> usablePortal(AltoClef mod, Predicate<BlockPos> goodPortal, Vec3 from) {
        return usablePortal(mod, goodPortal, from, p -> false);
    }

    // the same pick among cells the caller found itself (HomePortal.standingNear: the loaded chunks round the base's bed)
    public static Optional<BlockPos> usableAmong(AltoClef mod, List<BlockPos> cells, Vec3 from) {
        return pickUsable(cells, portalAt(mod), standablePortal(mod, ANY_PORTAL), p -> false, from);
    }

    private static Optional<BlockPos> usablePortal(AltoClef mod, Predicate<BlockPos> goodPortal, Vec3 from, Predicate<BlockPos> banned) {
        if (!mod.getBlockTracker().isTracking(Blocks.NETHER_PORTAL)) {
            return Optional.empty();
        }
        List<BlockPos> known = mod.getBlockTracker().getKnownLocations(Blocks.NETHER_PORTAL);
        if (passedOn() && passClearOn() && !PASSED_CELLS.isEmpty()) {
            Predicate<BlockPos> live = portalAt(mod);
            clearPassedNear(from, known.stream().filter(live)::iterator);
        }
        Predicate<BlockPos> skip = passedOn() ? banned.or(EnterNetherPortalTask::passedOver) : banned;
        return pickUsable(known, portalAt(mod), standablePortal(mod, goodPortal), skip, from);
    }

    // (Tuning portal_passed_skip, a fix of 30 Nov 2026, on) a portal the blaze rods' way out passed over (no way to it, the
    // exit's give-up) counts for no pick this run: the way home after the order took the same portal again, 24 blocks below a
    // fortress bridge with only air between, and the walk at it went round for minutes until a ghast knocked the buddy into the
    // lava sea (cascade, look 247). with it skipped, the pick finds another portal or the bag's obsidian builds one. a cell within
    // PASSED_R of a passed one is the same portal; cleared at a fresh run (RunMemory)
    static final int PASSED_R = 4;
    private static final java.util.Set<String> PASSED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.List<BlockPos> PASSED_CELLS = new java.util.concurrent.CopyOnWriteArrayList<>();

    static boolean passedOn() {
        return adris.altoclef.util.helpers.Tuning.get("portal_passed_skip", 0) > 0;
    }

    public static void passOver(BlockPos portal) {
        if (PASSED.add(WorldHelper.getCurrentDimension() + " " + portal.toShortString())) PASSED_CELLS.add(portal.immutable());
    }

    // passOver without the game's dimension, for a test
    static void passedOverForTest(BlockPos portal) {
        if (PASSED.add("test " + portal.toShortString())) PASSED_CELLS.add(portal.immutable());
    }

    public static boolean passedOver(BlockPos cell) {
        for (BlockPos p : PASSED_CELLS) {
            if (Math.abs(p.getX() - cell.getX()) <= PASSED_R && Math.abs(p.getY() - cell.getY()) <= PASSED_R
                    && Math.abs(p.getZ() - cell.getZ()) <= PASSED_R) return true;
        }
        return false;
    }

    public static int passedCount() {
        return PASSED_CELLS.size();
    }

    // (portal_passed_skip, widened 10 Dec 2026) the last used portal is no way home once the exit passed it over: the way home
    // after the order walked at it again (DefaultGoToDimensionTask's last used portal is no pick of usablePortal), stood 18 game
    // minutes on a rim of the lava sea 97 blocks short of it with 9 rods, and never built from the bag's obsidian (cascade,
    // realfort-t1z run 115, fort b6, the way back of row E1202-0305.7)
    public static boolean lastUsedTaken(BlockPos cell) {
        return !(passedOn() && passedOver(cell));
    }

    // (Tuning portal_pass_clear, a fix of 15 Dec 2026, on) a passed portal is free again once the feet stand at one of its live
    // cells: the way out's trail brought the buddy back to the portal it had passed over, 2 blocks from it, and the pick
    // skipped it for 11 minutes while a new frame was built on top of it, till the run stalled with 9 rods (cascade,
    // realfort-t2f run 64, look 270). PASS_CLEAR_R from the feet to a live cell
    static final double PASS_CLEAR_R = 3;

    static boolean passClearOn() {
        return adris.altoclef.util.helpers.Tuning.get("portal_pass_clear", 0) > 0;
    }

    // the pass marks of a portal with a live cell within PASS_CLEAR_R of the feet, removed; true when one was
    static boolean clearPassedNear(Vec3 feet, Iterable<BlockPos> liveCells) {
        if (feet == null || PASSED_CELLS.isEmpty()) return false;
        boolean cleared = false;
        for (BlockPos c : liveCells) {
            if (c.distToCenterSqr(feet) > PASS_CLEAR_R * PASS_CLEAR_R || !passedOver(c)) continue;
            for (BlockPos p : PASSED_CELLS) {
                if (Math.abs(p.getX() - c.getX()) <= PASSED_R && Math.abs(p.getY() - c.getY()) <= PASSED_R
                        && Math.abs(p.getZ() - c.getZ()) <= PASSED_R) {
                    PASSED_CELLS.remove(p);
                    String k = " " + p.toShortString();
                    PASSED.removeIf(s -> s.endsWith(k));
                    cleared = true;
                    Debug.logMessage("portal at " + p.toShortString() + ": no longer passed over, the feet are at it");
                }
            }
        }
        return cleared;
    }

    public static void forgetPassed() {
        PASSED.clear();
        PASSED_CELLS.clear();
    }

    // usablePortal without the game. a bottom cell GetToBlockTask gave up on is banned, and skipping it here is what
    // lets this task go build a portal instead of walking at the same wall forever (the tracker's getNearest skips them too)
    static Optional<BlockPos> pickUsable(List<BlockPos> cells, Predicate<BlockPos> portalAt, Predicate<BlockPos> standable,
                                         Predicate<BlockPos> banned, Vec3 from) {
        BlockPos best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (BlockPos cell : cells) {
            BlockPos feet = cell;
            if (!standable.test(cell)) {
                // only a live portal has a bottom worth walking down to, a stale entry is just stale
                if (!portalAt.test(cell)) {
                    continue;
                }
                feet = feetCell(cell, portalAt);
                if (!standable.test(feet)) {
                    continue;
                }
            }
            if (banned.test(feet)) {
                continue;
            }
            double d = feet.distToCenterSqr(from);
            if (d < bestDist) {
                bestDist = d;
                best = feet;
            }
        }
        return Optional.ofNullable(best);
    }

    // feet up on the frame: standing on the obsidian above a 3 tall interior, and close enough to the portal that this is the frame and not
    // a hill. the frame top is 4 above the ground next to it and baritone refuses a drop that big, so a bot that got up
    // there can be unable to path back down (the pick is fine, the goal is simply unreachable from up here)
    // (a fix of 30 Nov 2026) at most FRAME_TOP_MAX above: 24 blocks up on a fortress bridge straight above the portal read as "on
    // the frame" and raised the drop limit for nothing (cascade, look 247)
    static final double FRAME_TOP_MAX = 6;

    public static boolean onTopOfFrame(Vec3 feet, BlockPos feetCell) {
        double dx = feet.x - (feetCell.getX() + 0.5);
        double dz = feet.z - (feetCell.getZ() + 0.5);
        return feet.y >= feetCell.getY() + 4 && feet.y <= feetCell.getY() + FRAME_TOP_MAX && dx * dx + dz * dz <= 3.5 * 3.5;
    }

    static boolean portalWaitTouchOn() {
        return adris.altoclef.util.helpers.Tuning.get("portal_wait_touch", 0) > 0;
    }

    // a portal cell at the feet's height on one of the four sides, or null
    private static BlockPos portalBeside(AltoClef mod) {
        BlockPos feet = mod.getPlayer().blockPosition();
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos p = feet.relative(d);
            if (mod.getWorld().getBlockState(p).is(Blocks.NETHER_PORTAL)) return p;
        }
        return null;
    }

    @Override
    protected void onStart(AltoClef mod) {
        mod.getBlockTracker().trackBlock(Blocks.NETHER_PORTAL);
        _leftPortal = false;
        _feetTarget = null;
        _onFrameTimer.reset();
        _portalTimeout.reset();
        _wanderTask.resetWander();
    }

    @Override
    protected Task onTick(AltoClef mod) {

        if (_wanderTask.isActive() && !_wanderTask.isFinished(mod)) {
            setDebugState("Exiting portal for a bit.");
            _portalTimeout.reset();
            _leftPortal = true;
            return _wanderTask;
        }

        // (Tuning portal_wait_touch, a fix of 22 Nov 2026, on) the wait holds while the body is in the portal at all (the game's
        // flag, the feet's cell or the one above), not the feet's cell alone: bobbing in water beside the portal's bottom cell, the
        // feet left the cell every second, this task handed the tick to the walk back in, and that walk's first step is getting
        // out of a portal (CustomBaritoneGoalTask), so the buddy stood about a second at a time in its own lit portal, never the
        // four the crossing takes: 874 spells in 40 minutes, the run stalled there (look 212, heel-182 r1)
        boolean feetIn = mod.getWorld().getBlockState(mod.getPlayer().blockPosition()).getBlock() == Blocks.NETHER_PORTAL;
        boolean touching = !feetIn && portalWaitTouchOn() && WorldHelper.isStandingInPortal(mod);
        if (feetIn || touching) {

            if (_portalTimeout.elapsed() && !_leftPortal) {
                return _wanderTask;
            }
            setDebugState("Waiting inside portal", "Standing in the portal");
            releaseFallHeight(mod);
            mod.getClientBaritone().getExploreProcess().onLostControl();
            mod.getClientBaritone().getCustomGoalProcess().onLostControl();
            mod.getClientBaritone().getMineProcess().onLostControl();
            mod.getClientBaritone().getFarmProcess().onLostControl();
            mod.getClientBaritone().getGetToBlockProcess();
            mod.getClientBaritone().getBuilderProcess();
            mod.getClientBaritone().getFollowProcess();
            mod.getInputControls().release(Input.SNEAK);
            mod.getInputControls().release(Input.MOVE_BACK);
            mod.getInputControls().release(Input.MOVE_FORWARD);
            // (portal_wait_touch) half in: a step on into the portal's cell beside the feet, so the body stays in it
            BlockPos cell = touching ? portalBeside(mod) : null;
            if (cell != null) {
                adris.altoclef.util.helpers.LookHelper.lookAt(mod, new Vec3(cell.getX() + 0.5, mod.getPlayer().getEyeY(), cell.getZ() + 0.5));
                mod.getInputControls().tryPress(Input.MOVE_FORWARD);
            }
            return null;
        } else {
            _portalTimeout.reset();
        }

        Predicate<BlockPos> portalAt = portalAt(mod);
        // a banned cell stays in the tracker's list, and DoToClosestBlockTask's pick skips it, so without the ban check a
        // walled off bottom cell had us wandering after nothing instead of falling through to the build
        Predicate<BlockPos> standableAsIs = standablePortal(mod, _goodPortal);
        Predicate<BlockPos> standablePortal = p -> standableAsIs.test(p) && !mod.getBlockTracker().unreachable(p);
        Vec3 feet = mod.getPlayer().position();
        boolean trackedStandable = mod.getBlockTracker().anyFound(standablePortal, Blocks.NETHER_PORTAL);

        // the tracker knows portal but only cells up in the air: walk to the bottom of that column instead of building
        // a second portal next to the first one. same pick usablePortal makes, that's the one PortalPhase trusts
        BlockPos feetTarget = null;
        if (!trackedStandable) {
            if (_feetTarget != null && portalAt.test(_feetTarget) && standablePortal.test(_feetTarget)) {
                feetTarget = _feetTarget;
            } else {
                feetTarget = usablePortal(mod, _goodPortal, feet, mod.getBlockTracker()::unreachable).orElse(null);
            }
        }
        _feetTarget = feetTarget;

        Optional<BlockPos> frameCell = trackedStandable
                ? mod.getBlockTracker().getNearestTracking(feet, standablePortal, Blocks.NETHER_PORTAL)
                : Optional.ofNullable(feetTarget);
        watchFrame(mod, frameCell);

        if (trackedStandable) {
            setDebugState("Going to found portal");
            return new DoToClosestBlockTask(blockPos -> new GetToBlockTask(blockPos, false), standablePortal, Blocks.NETHER_PORTAL);
        }
        if (feetTarget != null) {
            setDebugState("Going to the bottom of a known portal");
            return new GetToBlockTask(feetTarget, false);
        }
        setDebugState("Making new nether portal.");
        if (WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            return new ConstructNetherPortalBucketTask();
        }
        return _getPortalTask != null ? _getPortalTask : new ConstructNetherPortalObsidianTask();
    }

    // the bot can end up on the frame top and baritone will not drop 4 blocks on its own. after a few seconds up there the
    // limit goes up to 5 for as long as we are up there (1 damage), so the path back down to the bottom cell exists
    private void watchFrame(AltoClef mod, Optional<BlockPos> cell) {
        Vec3 feet = mod.getPlayer().position();
        if (!mod.getPlayer().onGround()) {
            // mid drop is no time to take the limit away from the path that is doing the dropping
            return;
        }
        if (cell.isEmpty() || !onTopOfFrame(feet, cell.get())) {
            _onFrameTimer.reset();
            releaseFallHeight(mod);
            return;
        }
        var fall = mod.getClientBaritoneSettings().maxFallHeightNoWater;
        if (_onFrameTimer.elapsed() && _userFallHeight == null && fall.value < FRAME_DROP_FALL_HEIGHT) {
            _userFallHeight = fall.value;
            SettingsOverrides.put(fall, FRAME_DROP_FALL_HEIGHT);
            // the debug state would be overwritten by the pick further down this same tick
            Debug.logMessage("Stuck on the portal frame, allowing a bigger drop.");
        }
    }

    // only hands it back if the hold is still ours, same idea as PortalPhase does with async smelting
    private void releaseFallHeight(AltoClef mod) {
        if (_userFallHeight == null) {
            return;
        }
        var fall = mod.getClientBaritoneSettings().maxFallHeightNoWater;
        if (SettingsOverrides.isHeld(fall) && fall.value == FRAME_DROP_FALL_HEIGHT) {
            SettingsOverrides.put(fall, _userFallHeight);
        }
        _userFallHeight = null;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        releaseFallHeight(mod);
        mod.getBlockTracker().stopTracking(Blocks.NETHER_PORTAL);
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return WorldHelper.getCurrentDimension() == _targetDimension;
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof EnterNetherPortalTask task) {
            return (Objects.equals(task._getPortalTask, _getPortalTask) && Objects.equals(task._targetDimension, _targetDimension));
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Entering nether portal";
    }

    @Override
    protected String toHudString() {
        return "Going through a Nether portal";
    }
}
