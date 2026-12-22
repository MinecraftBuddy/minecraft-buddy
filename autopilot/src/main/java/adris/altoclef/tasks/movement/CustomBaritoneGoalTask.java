package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.util.baritone.SnapshotGoal;
import adris.altoclef.util.helpers.AnnoyingBlocks;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.ITaskRequiresGrounded;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.PortalExit;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.progresscheck.MovementProgressChecker;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.input.Input;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerBlock;

/**
 * Turns a baritone goal into a task.
 */
public abstract class CustomBaritoneGoalTask extends Task implements ITaskRequiresGrounded {
    private final Task _wanderTask = new TimeoutWanderTask(5, true);
    private final MovementProgressChecker stuckCheck = new MovementProgressChecker();
    private final boolean _wander;
    protected MovementProgressChecker _checker = new MovementProgressChecker();
    protected Goal _cachedGoal = null;
    private Task _unstuckTask = null;
    // (Tuning goal_shimmy_limit) the shimmy out of a block, UNSTUCK_SECONDS at most
    static final double UNSTUCK_SECONDS = 10;
    private final adris.altoclef.util.time.TimerGame _unstuckTimer = new adris.altoclef.util.time.TimerGame(UNSTUCK_SECONDS);
    // the step out of a fence's cell gets this many ticks in one cell, then the normal pathing (and its stuck and wander
    // checks) takes over: an open cell beside that the step can't reach would otherwise hold the forward key for ever
    private static final int OPEN_BESIDE_TICKS = 10;
    private BlockPos _openBesideFeet;
    private int _openBesideTicks;
    // box_no_wander (BoxGuard): the goal one cell off that a step by input walks to instead of the wander, and its ticks left
    private BlockPos _boxStep;
    private int _boxStepTicks;
    // (S137, the repair after smoke8; Tuning risk_goal_spot, on under risk_flee) a spot every goal fails from (PathingBehavior,
    // SpotFails) is left back the way the buddy came instead of the wander: to the newest block of its trail at least
    // BACK_MIN off, no older than BACK_AGE, for at most BACK_TICKS. smoke8 r3 failed 47 times from one patch of 4 blocks in 7
    // minutes, then wandered 108 times, each wander 5 blocks longer, the last 110. one walk back at a time, anywhere: inside it
    // the stall is the wander (capped, TimeoutWanderTask)
    static final double BACK_MIN = 8;
    static final long BACK_AGE = 6000;
    static final long BACK_TICKS = 400;
    private static long backingUntil = Long.MIN_VALUE / 2;
    private Task _backTask;
    private long _backUntil = Long.MIN_VALUE / 2;

    // This happens all the time in mineshafts and swamps/jungles

    public CustomBaritoneGoalTask(boolean wander) {
        _wander = wander;
    }

    public CustomBaritoneGoalTask() {
        this(true);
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

    // (the buddy's fork: an annoying block counts only when the body touches it: its collision shape, or for one without (vines,
    // cobwebs) its cell, meets the player's box. beside a fence is not stuck in it: on a fortress platform every walk past the
    // rim's fence counted as stuck, and the shimmy that followed broke the fence and walked off into the lava, or stood in the
    // blazes' fire, five deaths in the blaze drills of 4 Nov 2026)
    private boolean isAnnoying(AltoClef mod, BlockPos pos) {
        var level = mod.getWorld();
        var state = level.getBlockState(pos);
        if (!AnnoyingBlocks.isAnnoying(state.getBlock())) return false;
        net.minecraft.world.phys.AABB body = mod.getPlayer().getBoundingBox().inflate(0.05);
        var shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return body.intersects(new net.minecraft.world.phys.AABB(pos));
        for (net.minecraft.world.phys.AABB part : shape.toAabbs()) {
            if (body.intersects(part.move(pos))) return true;
        }
        return false;
    }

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

    // with our feet in a cell whose collision shape reaches above them (a fence, a wall, a pane), the nearest of the eight beside
    // it with room for the body, a floor and no fire or lava; null when the feet's cell is open or none is
    private static BlockPos openBeside(AltoClef mod) {
        var level = mod.getWorld();
        BlockPos feet = mod.getPlayer().blockPosition();
        var shape = level.getBlockState(feet).getCollisionShape(level, feet);
        if (shape.isEmpty() || !reachesAboveFeet(shape.max(net.minecraft.core.Direction.Axis.Y), feet.getY(), mod.getPlayer().getY())) return null;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos c = feet.offset(dx, 0, dz);
                var at = level.getBlockState(c);
                var head = level.getBlockState(c.above());
                var floor = level.getBlockState(c.below());
                if (!at.getCollisionShape(level, c).isEmpty() || !head.getCollisionShape(level, c.above()).isEmpty()) continue;
                if (at.getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock || !at.getFluidState().isEmpty()) continue;
                if (floor.getCollisionShape(level, c.below()).isEmpty() || !floor.getFluidState().isEmpty()) continue;
                double d = mod.getPlayer().position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(c));
                if (d < bestD) {
                    bestD = d;
                    best = c;
                }
            }
        }
        return best;
    }

    // a shape that only lifts the feet (a slab, stairs, soul sand, farmland, a carpet, a chest, a bed) is one we stand on, and
    // the pathfinder starts from it fine; only one that reaches above the feet holds the body in a cell it can't start from
    static boolean reachesAboveFeet(double shapeTop, int cellY, double feetY) {
        return cellY + shapeTop > feetY + 0.01;
    }

    private Task getFenceUnstuckTask() {
        return new SafeRandomShimmyTask();
    }

    @Override
    protected void onStart(AltoClef mod) {
        cancelPath(mod);
        _checker.reset();
        stuckCheck.reset();
        _openBesideFeet = null;
        _openBesideTicks = 0;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        // goals that snapshot entities get their once-a-tick refresh here, on the main thread
        if (_cachedGoal instanceof SnapshotGoal snapshot) {
            snapshot.refresh();
        }
        // (the buddy's fork: our feet in a cell that blocks, the edge of a fortress rim's fence: the pathfinder starts in that cell
        // and finds no way out of it, so first a step to the middle of the nearest open cell beside it. the blaze fight's run
        // stood so in the fire 59 ticks and more, twice in one drill block, corner19 runs 1 and 3, 4 Nov 2026)
        BlockPos feetNow = mod.getPlayer().blockPosition();
        if (!feetNow.equals(_openBesideFeet)) {
            _openBesideFeet = feetNow;
            _openBesideTicks = 0;
        }
        if (!mod.getClientBaritone().getPathingBehavior().isPathing() && _openBesideTicks < OPEN_BESIDE_TICKS) {
            BlockPos open = openBeside(mod);
            if (open != null) {
                _openBesideTicks++;
                setDebugState("Out of the fence's cell first");
                adris.altoclef.util.helpers.LookHelper.lookAt(mod, new net.minecraft.world.phys.Vec3(open.getX() + 0.5, mod.getPlayer().getEyeY(), open.getZ() + 0.5));
                mod.getInputControls().tryPress(Input.MOVE_FORWARD);
                return null;
            }
        }
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            _checker.reset();
        }
        if (WorldHelper.isInNetherPortal(mod)) {
            if (!mod.getClientBaritone().getPathingBehavior().isPathing()) {
                setDebugState("Getting out from nether portal");
                PortalExit.step(mod);
                return null;
            }
            mod.getInputControls().release(Input.SNEAK);
            mod.getInputControls().release(Input.MOVE_BACK);
            mod.getInputControls().release(Input.MOVE_FORWARD);
        }
        if (mod.getClientBaritone().getPathingBehavior().isPathing()) {
            mod.getInputControls().release(Input.SNEAK);
            mod.getInputControls().release(Input.MOVE_BACK);
            mod.getInputControls().release(Input.MOVE_FORWARD);
        }
        // (Tuning goal_shimmy_limit, a fix of 20 Nov 2026, on) the shimmy out of a block for UNSTUCK_SECONDS at most, as in
        // InteractWithBlockTask: it never finishes by itself, and held by a drop beside the feet it only turns the head. On the
        // way up to the portal (GetToYTask) short grass in the feet cell with no floor beside held it 10.8 minutes in the day,
        // till the night's bed build broke the grass by chance (heel-88-mc1 run 5). After it the path is asked again, and a
        // stall again starts it again
        if (_unstuckTask != null && _unstuckTimer.elapsed() && adris.altoclef.util.helpers.Tuning.get("goal_shimmy_limit", 0) > 0) {
            _unstuckTask = null;
            stuckCheck.reset();
            _checker.reset();
        }
        if (_unstuckTask != null && _unstuckTask.isActive() && !_unstuckTask.isFinished(mod) && stuckInBlock(mod) != null) {
            setDebugState("Getting unstuck from block.");
            stuckCheck.reset();
            // Stop other tasks, we are JUST shimmying
            mod.getClientBaritone().getCustomGoalProcess().onLostControl();
            mod.getClientBaritone().getExploreProcess().onLostControl();
            return _unstuckTask;
        }
        if (!_checker.check(mod) || !stuckCheck.check(mod)) {
            BlockPos blockStuck = stuckInBlock(mod);
            if (blockStuck != null) {
                _unstuckTask = getFenceUnstuckTask();
                _unstuckTimer.reset();
                return _unstuckTask;
            }
            stuckCheck.reset();
        }
        if (_cachedGoal == null) {
            _cachedGoal = makeGoal(mod);
        }
        // (camp_reentry: a walk back into the blaze camp is counted, CampReentry; false with the switch off)
        boolean campWalk = adris.altoclef.util.helpers.CampReentry.walking(mod, _cachedGoal);

        if (_wander) {
            if (isFinished(mod)) {
                // Don't wander if we've reached our goal.
                _checker.reset();
                _boxStepTicks = 0;
            } else {
                if (_boxStepTicks > 0) {
                    // (box_no_wander: the step to the goal one cell off, the forward key held while the feet are not in it)
                    _boxStepTicks--;
                    _checker.reset();
                    if (!mod.getPlayer().blockPosition().equals(_boxStep)) {
                        setDebugState("In the box: a step to the goal");
                        adris.altoclef.util.helpers.LookHelper.lookAt(mod, new net.minecraft.world.phys.Vec3(_boxStep.getX() + 0.5, mod.getPlayer().getEyeY(), _boxStep.getZ() + 0.5));
                        mod.getInputControls().tryPress(Input.MOVE_FORWARD);
                        return null;
                    }
                    _boxStepTicks = 0;
                }
                if (_wanderTask.isActive() && !_wanderTask.isFinished(mod)) {
                    setDebugState("Wandering...");
                    _checker.reset();
                    return _wanderTask;
                }
                if (_backTask != null) {
                    long now = mod.getWorld().getGameTime();
                    if (now >= _backUntil - BACK_TICKS && now < _backUntil && !_backTask.isFinished(mod)) {
                        setDebugState("Back the way the buddy came");
                        _checker.reset();
                        return _backTask;
                    }
                    _backTask = null;
                }
                // (home_climb_long) standing still for the long search is no stall
                if (mod.getClientBaritone().getPathingBehavior().longSearchUnderWay()) _checker.reset();
                boolean noProgress = !_checker.check(mod);
                // (S137, the repair after smoke7, Tuning risk_goal_once: the goal given up from where the buddy stands, a round
                // of search from here found no way: the stall now, not after the checks. smoke7 r2 stood 42 s on one block)
                if (!noProgress && mod.getClientBaritone().getPathingBehavior().givenUpHere(_cachedGoal)) {
                    _checker.reset();
                    noProgress = true;
                }
                if (noProgress && adris.altoclef.util.helpers.BoxGuard.holds(mod) != null) {
                    // (box_no_wander: in the blaze camp's box the wander took the buddy over the wall and locked it out, six
                    // of ten brew deaths before the second rod, 6 Nov 2026. a goal one cell off is stepped to by input; any
                    // other goal gets its path asked again)
                    _checker.reset();
                    BlockPos goal = _cachedGoal instanceof baritone.api.pathing.goals.GoalBlock g ? new BlockPos(g.x, g.y, g.z) : null;
                    if (goal != null && adris.altoclef.util.helpers.BoxGuard.stepTo(mod.getPlayer().position(), goal)) {
                        Debug.logInternal("box: no progress in the box, a step by input to " + goal.toShortString() + " instead of the wander");
                        _boxStep = goal;
                        _boxStepTicks = adris.altoclef.util.helpers.BoxGuard.STEP_TICKS;
                        // (baritone lets go of the keys for the step; the goal is handed back once it is done)
                        mod.getClientBaritone().getCustomGoalProcess().onLostControl();
                        mod.getClientBaritone().getPathingBehavior().forceCancel();
                    } else {
                        Debug.logInternal("box: no progress in the box, the path asked again instead of the wander" + (goal != null ? " (" + goal.toShortString() + ")" : ""));
                        mod.getClientBaritone().getPathingBehavior().forceCancel();
                    }
                    return null;
                }
                if (noProgress && (campWalk || adris.altoclef.util.helpers.CampReentry.noWander(mod))) {
                    // (camp_reentry: the wander from a walk back into the blaze camp took the buddy off into the blazes' fire,
                    // and the way back was never found; the path is asked again, and the rods task replaces a camp it stays
                    // shut out of)
                    _checker.reset();
                    adris.altoclef.util.helpers.CampReentry.sayNoWander(mod, _cachedGoal);
                    mod.getClientBaritone().getPathingBehavior().forceCancel();
                    return null;
                }
                if (noProgress) {
                    // (mine_leave_given_up) the subclass hears of each goal that gets nowhere, before the walk back or the wander
                    onNoProgress(mod);
                    Task back = backTheWayCame(mod);
                    if (back != null) return back;
                    Debug.logMessage("Failed to make progress on goal, wandering.");
                    onWander(mod);
                    return _wanderTask;
                }
            }
        }
        if (!mod.getClientBaritone().getCustomGoalProcess().isActive()
                && mod.getClientBaritone().getPathingBehavior().isSafeToCancel() && mayIssueGoal(mod)) {
            mod.getClientBaritone().getCustomGoalProcess().setGoalAndPath(_cachedGoal);
        }
        setDebugState("Completing goal.");
        return null;
    }

    // (the repair after smoke8, risk_goal_spot) the walk back the way the buddy came, or null for the wander
    private Task backTheWayCame(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (now >= backingUntil - BACK_TICKS && now < backingUntil) return null;
        var pathing = mod.getClientBaritone().getPathingBehavior();
        int goals = pathing.failedGoalsHere();
        if (!pathing.trappedHere()) return null;
        baritone.behavior.Trail.Point p = pathing.trailBack(BACK_MIN, BACK_AGE);
        if (p == null) {
            Debug.logInternal("search: " + goals + " goals failed from around " + mod.getPlayer().blockPosition().toShortString()
                    + " lately, no way the buddy came on record, wandering");
            return null;
        }
        BlockPos to = new BlockPos(p.x(), p.y(), p.z());
        // (the trail's clock is the pathing's own tick count, not the world's game time)
        Debug.logInternal(String.format(java.util.Locale.ROOT, "search: %d goals failed from around %s lately, back the way the buddy came to %s (%.0f blocks, %.0f s ago)",
                goals, mod.getPlayer().blockPosition().toShortString(), to.toShortString(),
                Math.sqrt(to.distSqr(mod.getPlayer().blockPosition())), (pathing.ticks() - p.at()) / 20.0));
        // (the repair after smoke9, risk_trap_back) and a way to this goal back into here is refused for a while
        pathing.leavingSpot(_cachedGoal);
        _checker.reset();
        _backTask = new GetToBlockTask(to, false);
        _backUntil = now + BACK_TICKS;
        backingUntil = _backUntil;
        return _backTask;
    }

    // asked on the ticks the goal is about to be handed to baritone again (it is not active: it was reached, or the search
    // came back empty and baritone dropped it). yes is the default, a task whose goal can be out of reach says no for a bit
    protected boolean mayIssueGoal(AltoClef mod) {
        return true;
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        if (_cachedGoal == null) {
            _cachedGoal = makeGoal(mod);
        }
        return _cachedGoal != null && _cachedGoal.isInGoal(mod.getPlayer().blockPosition());
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        cancelPath(mod);
    }

    // how the path gets dropped when this task starts and stops. another chain taking over (a fight, a fall, food) is a real
    // stop and the path is not ours to keep. anything else is a handover: if the next task walks to the same goal,
    // PathingBehavior keeps the path (keepPathOnSameGoal). CommittedRunTask overrides this to stay soft in the air
    protected void cancelPath(AltoClef mod) {
        if (isInterrupting()) {
            mod.getClientBaritone().getPathingBehavior().forceCancel();
        } else {
            mod.getClientBaritone().getPathingBehavior().handoverCancel();
        }
    }

    // fresh goals have never seen the world, so give them their first look right away
    private Goal makeGoal(AltoClef mod) {
        Goal goal = newGoal(mod);
        if (goal instanceof SnapshotGoal snapshot) {
            snapshot.refresh();
        }
        return goal;
    }

    protected abstract Goal newGoal(AltoClef mod);

    protected void onWander(AltoClef mod) {
    }

    // asked when the goal got nowhere (no progress, or a search from here found no way), before the walk back or the wander
    protected void onNoProgress(AltoClef mod) {
    }
}
