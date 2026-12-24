package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.baritone.GoalCommittedRun;
import adris.altoclef.util.baritone.SnapshotGoal;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.CombatRules;
import adris.altoclef.util.helpers.RunKeepAhead;
import adris.altoclef.util.helpers.RunShore;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasks.construction.PlaceStationTask;
import adris.altoclef.tasks.speedrun.gamer.tasks.SkelCoverTask;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.Dimension;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.movement.IMovement;
import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.Movement;
import baritone.pathing.movement.MovementHelper;
import baritone.utils.BlockStateInterface;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;

// the run CombatCommit asked for. it never finishes on its own: the commitment knows when 24 blocks and two quiet seconds
// have happened, a task that decides for itself is how a run ends early and the wheel goes back for a tick. stands still once it
// is at its goal (that is when eating is allowed) and walks again when something comes back within reach
public class CommittedRunTask extends CustomBaritoneGoalTask {

    // a bit more than the furthest line the commitment holds a run for (17 against a bow's 15), so a mob sitting right on it does
    // not make the goal flicker. any closer and we'd stand at the goal in bow range waiting for an end that isn't coming
    private static final double CROWD_CLEAR = CombatRules.SHOOTER_RANGE + 2;

    // how long the pathfinder is left alone after a goal was handed to it and it did not stick. a goal nothing can reach (a lava
    // lake in the way, the edge of the loaded world) was asked for again on the very next tick, a full search every tick
    // for as long as the run lasted. the commitment ends such a run by itself (CombatCommit.RUN_STUCK), this just stops the
    // pathfinder thread burning until then
    static final long REISSUE_GAP_TICKS = 40;

    private final double _originX;
    private final double _originZ;
    // how far from the origin the run has to get: RUN_DISTANCE, more for a run that goes on from the last (CombatCommit.RERUN_TICKS)
    private final double _distance;
    private final Supplier<List<Entity>> _crowd;
    // (run_break_line) the skeleton kinds under fire, nearest first, for the goal's search (GoalCommittedRun); null for none
    private final Supplier<? extends List<? extends Entity>> _shooters;
    // (run_keep_ahead) the melee chasers close, for the goal and its search (GoalCommittedRun, RunKeepAhead); null for none
    private final Supplier<RunKeepAhead.Chase> _chase;
    private long _lastIssue = Long.MIN_VALUE / 2;
    // the goal in hand is the swim to the bank, not the run (see pickGoal)
    private boolean _toShore;

    // the run's shape, one line when it ends, in both arms of run_break_line so the arms compare beyond lived or died.
    // shapeStart: the game time of the run's first start (an interrupt's restart goes on with it), NONE with no run under way;
    // arrows: hits by an arrow since (a hit is a new damage source, as CombatBrain.countShots reads them); clearAt: the first
    // tick no skeleton kind within SHAPE_RANGE had a line to the buddy's eye, -1 before; breakFirst: the first path to the
    // run's goal began with a block to break, null before a path was seen
    static final long NONE = Long.MIN_VALUE;
    static final double SHAPE_RANGE = 18;
    private long _shapeStart = NONE;
    // the newest run goal made (its search counts go on the 'run shape' line); null while only a bank or an inland point was asked
    private GoalCommittedRun _runGoal;
    private long _shapeLast;
    private int _shapeArrows;
    private long _shapeClearAt = -1;
    private Boolean _shapeBreak;
    private DamageSource _shapeSource;

    public CommittedRunTask(double originX, double originZ, Supplier<List<Entity>> crowd) {
        this(originX, originZ, CombatCommit.RUN_DISTANCE, crowd);
    }

    public CommittedRunTask(double originX, double originZ, double distance, Supplier<List<Entity>> crowd) {
        this(originX, originZ, distance, crowd, null);
    }

    public CommittedRunTask(double originX, double originZ, double distance, Supplier<List<Entity>> crowd,
            Supplier<? extends List<? extends Entity>> shooters) {
        this(originX, originZ, distance, crowd, shooters, null);
    }

    public CommittedRunTask(double originX, double originZ, double distance, Supplier<List<Entity>> crowd,
            Supplier<? extends List<? extends Entity>> shooters, Supplier<RunKeepAhead.Chase> chase) {
        // no wander: standing at the goal waiting out the quiet seconds is not "failed to make progress"
        super(false);
        _originX = originX;
        _originZ = originZ;
        _distance = distance;
        _crowd = crowd;
        _shooters = shooters;
        _chase = chase;
    }

    // the run the commitment asks for now is this one
    public boolean sameRun(double originX, double originZ, double distance) {
        return _originX == originX && _originZ == originZ && _distance == distance;
    }

    @Override
    protected Goal newGoal(AltoClef mod) {
        // run NOW, not after the user's path finishes its segment
        cancelPath(mod);
        return runGoal(mod);
    }

    protected Goal runGoal(AltoClef mod) {
        // (Tuning trident_run_inland, a fix of 19 Nov 2026, on) a run from a crowd that holds a drowned with a trident, under the
        // open sky: inland, along the ray with the most dry land (LandFinder.inlandPoint). the plain goal asks only distance from
        // the run's origin, and a rerun from the same origin on a shore took its 48 blocks back along the drowned's water: two
        // tridents of 7.7 and dead (heel-51, read of heel's zombie deaths; F3 of the early deaths' read)
        if (tridentRunInlandOn()) {
            LocalPlayer player = mod.getPlayer();
            if (player != null && mod.getWorld().canSeeSky(player.blockPosition().above()) && tridentIn(_crowd.get())) {
                BlockPos inland = adris.altoclef.util.helpers.LandFinder.inlandPoint(mod, player.blockPosition());
                if (inland != null) {
                    adris.altoclef.Debug.logInternal("combat: the run from a trident goes inland, to " + inland.getX() + " " + inland.getZ());
                    return new baritone.api.pathing.goals.GoalXZ(inland.getX(), inland.getZ());
                }
            }
        }
        // the goal is asked from the pathfinder thread, so it gets thread safe copies of the loaded chunks (remade by refresh)
        GoalCommittedRun run = new GoalCommittedRun(_originX, _originZ, _distance, CROWD_CLEAR, _crowd,
                () -> CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true)),
                WorldHelper.getCurrentDimension() == Dimension.NETHER, _shooters, _chase);
        _runGoal = run;
        return run;
    }

    // ...unless we're in the air. a hard cancel mid fall drops the MovementFall doing the bucket or the clutch, and the mlg
    // chain grabs the fall halfway down with worse odds. the soft one still stops the processes, the fall movement finishes
    // (it is not safe to cancel), and the goal goes in once it is (the goal task waits for isSafeToCancel anyway)
    @Override
    protected void cancelPath(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (mayCancelHard(player.onGround(), player.isInWater(), player.onClimbable())) {
            mod.getClientBaritone().getPathingBehavior().forceCancel();
        } else {
            mod.getClientBaritone().getPathingBehavior().cancelEverything();
        }
    }

    static boolean tridentRunInlandOn() {
        return adris.altoclef.util.helpers.Tuning.get("trident_run_inland", 0) > 0;
    }

    // a drowned with a trident in either hand among the crowd
    static boolean tridentIn(List<Entity> crowd) {
        if (crowd == null) return false;
        for (Entity e : crowd) {
            if (e instanceof net.minecraft.world.entity.monster.zombie.Drowned d && d.isAlive()
                    && (d.getMainHandItem().is(net.minecraft.world.item.Items.TRIDENT) || d.getOffhandItem().is(net.minecraft.world.item.Items.TRIDENT))) {
                return true;
            }
        }
        return false;
    }

    // in the water with nothing under us (wading on the bottom walks out on its own)
    static boolean afloat(boolean inWater, boolean onGround) {
        return inWater && !onGround;
    }

    // the swim to the shore is over once the feet stand on something: a blow that lifts a swimmer out of the water is not ashore (a
    // drowned's, 23 Dec 2026: the shore was given up for a goal inland for a second, two searches at 1 hp)
    static boolean ashore(boolean toShore, boolean onGround) {
        return toShore && onGround;
    }

    // standing on something, swimming or on a ladder: nothing to fall out of
    static boolean mayCancelHard(boolean onGround, boolean inWater, boolean onClimbable) {
        return onGround || inWater || onClimbable;
    }

    @Override
    protected void onStart(AltoClef mod) {
        super.onStart(mod);
        // an interrupt (a fall, a lava escape) restarts this same object and cancels baritone's path: the gap belongs to the
        // path that just got cancelled, so the first ask afterwards always goes through
        _lastIssue = Long.MIN_VALUE / 2;
        // (a swim to the bank cut short: the cached goal is that bank, drop it so the run goal comes back)
        if (_toShore) _cachedGoal = null;
        _toShore = false;
        if (_shapeStart == NONE) shapeBegins(mod);
    }

    @Override
    protected Task onTick(AltoClef mod) {
        shapeTick(mod);
        LocalPlayer self = mod.getPlayer();
        if (self != null && self.isInWater() && mod.getWorld() != null) adris.altoclef.util.helpers.RunWet.mark(mod.getWorld().getGameTime());
        if (self != null && mod.getWorld() != null && dash(mod, self)) return null;
        return super.onTick(mod);
    }

    private final adris.altoclef.util.helpers.ShoreDash _dash = new adris.altoclef.util.helpers.ShoreDash();
    private final adris.altoclef.tasks.entity.HandSwim _hands = new adris.altoclef.tasks.entity.HandSwim();

    // (run_sprint_swim) the way to the shore by the buddy's own hands, see ShoreDash. true while they have the body
    private boolean dash(AltoClef mod, LocalPlayer player) {
        if (!adris.altoclef.util.helpers.ShoreDash.on()) return false;
        BlockPos shore = _toShore && _cachedGoal instanceof GoalBlock g ? new BlockPos(g.x, g.y, g.z) : null;
        double dx = shore == null ? 0 : shore.getX() + 0.5 - player.getX(), dz = shore == null ? 0 : shore.getZ() + 0.5 - player.getZ();
        double off = Math.hypot(dx, dz);
        long now = mod.getWorld().getGameTime();
        // the water's top face over the buddy, the level the lane is looked at
        int top = shore == null ? 0 : waterTop(player);
        var was = _dash.doing();
        var to = _dash.tick(now, shore != null && !player.isPassenger(), player.isInWater(), player.onGround(), off,
                player.getFoodData().getFoodLevel(), player.getAirSupply(), () -> openLane(player, dx, dz, off, top));
        if (to != was) {
            adris.altoclef.Debug.logInternal("combat: run_sprint_swim: " + (to == adris.altoclef.util.helpers.ShoreDash.Do.NONE ? "over"
                    : to == adris.altoclef.util.helpers.ShoreDash.Do.SWIM ? "to the shore under water" : "up and out") + ", " + Math.round(off) + " off");
        }
        if (to == adris.altoclef.util.helpers.ShoreDash.Do.NONE) {
            if (was != to) {
                _hands.release(mod);
                _lastIssue = Long.MIN_VALUE / 2;
            }
            return false;
        }
        if (was == adris.altoclef.util.helpers.ShoreDash.Do.NONE) cancelPath(mod);
        adris.altoclef.util.helpers.RunWet.dash(now);
        setDebugState("Swimming to the shore");
        double ahead = Math.min(1, 6 / Math.max(off, 0.1));
        if (to == adris.altoclef.util.helpers.ShoreDash.Do.SWIM) {
            _hands.swim(mod, player, new net.minecraft.world.phys.Vec3(player.getX() + dx * ahead, top - 1.1, player.getZ() + dz * ahead));
        } else {
            _hands.swim(mod, player, new net.minecraft.world.phys.Vec3(player.getX() + dx * ahead, player.getEyeY() + 1, player.getZ() + dz * ahead));
            _hands.key(mod, baritone.api.utils.input.Input.SNEAK, false);
            _hands.key(mod, baritone.api.utils.input.Input.JUMP, true);
        }
        return true;
    }

    private static int waterTop(LocalPlayer player) {
        BlockPos.MutableBlockPos p = player.blockPosition().mutable();
        for (int i = 0; i < 6 && player.level().getFluidState(p.above()).is(net.minecraft.tags.FluidTags.WATER); i++) p.move(0, 1, 0);
        return player.level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) ? p.getY() + 1 : p.getY();
    }

    // open water two deep in the lane, half a block to either side as well, but for the last blocks before the shore
    private static boolean openLane(LocalPlayer player, double dx, double dz, double off, int top) {
        if (off < 0.1) return false;
        double ux = dx / off, uz = dz / off;
        for (double d = 0; d <= off - adris.altoclef.util.helpers.ShoreDash.SHORE; d += 0.7) {
            for (double side = -0.5; side <= 0.5; side += 0.5) {
                for (int y = top - 2; y < top; y++) {
                    BlockPos at = BlockPos.containing(player.getX() + ux * d - uz * side, y, player.getZ() + uz * d + ux * side);
                    var state = player.level().getBlockState(at);
                    if (!state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || !state.getCollisionShape(player.level(), at).isEmpty()
                            || state.is(net.minecraft.world.level.block.Blocks.BUBBLE_COLUMN)) return false;
                }
            }
        }
        return true;
    }

    // a real stop is the run's end (the commitment let go of it, or a death); an interrupt comes back through onStart
    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        super.onStop(mod, interruptTask);
        _dash.stop();
        _hands.release(mod);
        if (!isInterrupting()) shapeEnds(mod);
    }

    // stopped while an interrupt had it: the run ends there too
    @Override
    protected void onStopWhilePaused(AltoClef mod) {
        super.onStopWhilePaused(mod);
        shapeEnds(mod);
    }

    private void shapeBegins(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (player == null || mod.getWorld() == null) return;
        _shapeStart = mod.getWorld().getGameTime();
        _shapeLast = _shapeStart;
        _shapeArrows = 0;
        _shapeClearAt = -1;
        _shapeBreak = null;
        // (the hit that started the run is not one of its arrows)
        _shapeSource = player.getLastDamageSource();
    }

    // once a tick while the run has the wheel. the lines: one ray per skeleton kind within SHAPE_RANGE (SkelCoverTask.scan, the
    // mob's eye to ours as its bow goal asks it), only until the first tick with none. the path: read once, when the first
    // path to the run's goal is seen (its first move's blocks as they stand then)
    private void shapeTick(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (_shapeStart == NONE || player == null || mod.getWorld() == null) return;
        long now = mod.getWorld().getGameTime();
        _shapeLast = now;
        DamageSource source = player.getLastDamageSource();
        if (source != null && source != _shapeSource) {
            _shapeSource = source;
            if (source.is(DamageTypes.ARROW)) _shapeArrows++;
        }
        if (_shapeClearAt < 0 && SkelCoverTask.scan(mod, player, SHAPE_RANGE).lines().isEmpty()) _shapeClearAt = now;
        if (_shapeBreak == null) _shapeBreak = firstMoveBreaks(mod);
    }

    // the walked path's first move has a block to break, null while no path to this run's goal walks
    private Boolean firstMoveBreaks(AltoClef mod) {
        var current = mod.getClientBaritone().getPathingBehavior().getCurrent();
        if (current == null || _cachedGoal == null || current.getPath().getGoal() != _cachedGoal) return null;
        List<IMovement> moves = current.getPath().movements();
        if (moves.isEmpty() || !(moves.get(0) instanceof Movement move)) return false;
        BlockStateInterface bsi = new BlockStateInterface(mod.getClientBaritone().getPlayerContext());
        for (BlockPos p : move.toBreakAll()) {
            if (!MovementHelper.canWalkThrough(bsi, p.getX(), p.getY(), p.getZ())) return true;
        }
        return false;
    }

    private void shapeEnds(AltoClef mod) {
        if (_shapeStart == NONE) return;
        long end = mod.getWorld() != null ? mod.getWorld().getGameTime() : _shapeLast;
        adris.altoclef.Debug.logInternal(shapeLine(Math.max(0, end - _shapeStart), _shapeArrows,
                _shapeClearAt < 0 ? -1 : Math.max(0, _shapeClearAt - _shapeStart), _shapeBreak, GoalCommittedRun.lineOn())
                + " " + (_runGoal != null ? _runGoal.searchNote() : "searches -"));
        _shapeStart = NONE;
    }

    // "run shape: ticks 212 arrows 2 clear 64 break no line 1": the run's game ticks, the arrows that hit during it, the ticks
    // until no skeleton kind within SHAPE_RANGE had a line ("never": not before the end), whether the first path began with a
    // block to break ("none": no path was walked), and the run_break_line key at the end
    static String shapeLine(long ticks, int arrows, long clearTicks, Boolean breakFirst, boolean line) {
        return "run shape: ticks " + ticks + " arrows " + arrows + " clear " + (clearTicks < 0 ? "never" : String.valueOf(clearTicks))
                + " break " + (breakFirst == null ? "none" : breakFirst ? "yes" : "no") + " line " + (line ? 1 : 0);
    }

    @Override
    protected boolean mayIssueGoal(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (!mayReissue(now, _lastIssue, reissueGap())) return false;
        _lastIssue = now;
        pickGoal(mod);
        return true;
    }

    // the goal is cached for the whole task, so the bank is swapped in here, on the reissue ticks. afloat: 24 blocks of open ocean is
    // the same drowned a bit further off and they swim faster than we do, so the bank is the way out (they follow up the beach,
    // but then it is a mob on land and the usual rules are back). back on our feet the run goal comes back
    private void pickGoal(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (afloat(player.isInWater(), player.onGround())) {
            Goal clear = RunShore.on() ? clearShore(mod, player) : null;
            if (clear != null) {
                _cachedGoal = clear;
                _toShore = true;
                return;
            }
            java.util.Optional<BlockPos> shore = PlaceStationTask.shoreNear(mod);
            if (shore.isPresent()) {
                _cachedGoal = new GoalBlock(shore.get());
                _toShore = true;
            }
        } else if (ashore(_toShore, player.onGround())) {
            _awayFrom = NONE;
            _toShore = false;
            Goal run = runGoal(mod);
            if (run instanceof SnapshotGoal snapshot) snapshot.refresh();
            _cachedGoal = run;
        }
    }

    // (Tuning run_turn_ashore, a fault fix of 24 Dec 2026, on) a trident hit the run afloat (CombatBrain.noteTridentAshore): for a shore
    // now. pickGoal takes one only when a path is asked for, and a run that began on the bottom of shallow water kept its goal over
    // 26 blocks of open water, straight at a drowned: four tridents in six seconds (realfort-drietand2.B run 1). only a shore
    // clear of the crowd it runs from as well; without one the goal in hand stays
    private static final long TURN_GAP = 60;
    private long _turnAt = Long.MIN_VALUE / 2;

    public void turnAshore(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (adris.altoclef.util.helpers.Tuning.get("run_turn_ashore", 0) <= 0 || !RunShore.on() || player == null || _toShore || _cachedGoal == null) return;
        long now = mod.getWorld().getGameTime();
        if (!afloat(player.isInWater(), player.onGround()) || !mayReissue(now, _turnAt, TURN_GAP)) return;
        _turnAt = now;
        Goal clear = clearShore(mod, player, c -> crowdOk(player, c), (int) RunShore.TURN_REACH);
        if (!(clear instanceof GoalBlock)) {
            adris.altoclef.Debug.logInternal("combat: run_turn_ashore: no shore clear of the crowd within " + (int) RunShore.TURN_REACH + ", the run goes on");
            return;
        }
        adris.altoclef.Debug.logInternal("combat: run_turn_ashore: hit afloat, the run turns for the shore");
        _cachedGoal = clear;
        _toShore = true;
        _lastIssue = Long.MIN_VALUE / 2;
        cancelPath(mod);
    }

    private boolean crowdOk(LocalPlayer player, BlockPos land) {
        double x = land.getX() + 0.5, z = land.getZ() + 0.5;
        if (Math.hypot(x - player.getX(), z - player.getZ()) > RunShore.TURN_REACH) return false;
        List<Entity> crowd = _crowd.get();
        if (crowd == null) return true;
        for (Entity e : crowd) {
            // (a drowned with a trident is the shore's own test, landOk)
            if (!e.isAlive() || tridentIn(List.of(e))) continue;
            RunShore.Foe foe = new RunShore.Foe(RunShore.Kind.TRIDENT, e.getX(), e.getEyeY(), e.getZ());
            if (!RunShore.crowdOk(Math.hypot(x - e.getX(), z - e.getZ()), e instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton,
                    () -> seen(player, List.of(foe), land))) return false;
        }
        return true;
    }

    // (run_shore_clear) when the swim away from a witch began, NONE with none under way
    private long _awayFrom = NONE;
    private static final int LAND_REACH = 64;

    // (run_shore_clear) the way out of the water with a witch, a creeper or a drowned with a trident about: a shore clear of them
    // (RunShore), out of the throwers' line if there is one; without, straight away from a witch for a while. null: the nearest
    // shore, as with none of them about
    private Goal clearShore(AltoClef mod, LocalPlayer player) {
        return clearShore(mod, player, c -> true, LAND_REACH);
    }

    // also: what else the shore has to be; reach: how far the wide look for land goes
    private Goal clearShore(AltoClef mod, LocalPlayer player, java.util.function.Predicate<BlockPos> also, int reach) {
        List<RunShore.Foe> foes = foesAbout(player);
        if (foes.isEmpty()) {
            _awayFrom = NONE;
            return null;
        }
        long now = mod.getWorld().getGameTime();
        double px = player.getX(), pz = player.getZ();
        RunShore.Pick last = RunShore.last(now);
        if (last != null && RunShore.landOk(last.x() + 0.5, last.z() + 0.5, px, pz, foes, true) && also.test(new BlockPos(last.x(), last.y(), last.z()))) {
            RunShore.picked(last, now);
            return new GoalBlock(last.x(), last.y(), last.z());
        }
        java.util.function.Predicate<BlockPos> ok = c -> RunShore.low(c.getY(), player.getBlockY())
                && RunShore.landOk(c.getX() + 0.5, c.getZ() + 0.5, px, pz, foes, false) && also.test(c);
        // (trident_ashore) tridents alone: the nearest, in their line or not; the few throws on land weigh less than a longer swim
        java.util.Optional<BlockPos> shore = tridentsAlone(foes) ? java.util.Optional.empty()
                : PlaceStationTask.shoreNear(mod, c -> ok.test(c) && !seen(player, foes, c));
        if (shore.isEmpty()) shore = PlaceStationTask.shoreNear(mod, ok);
        if (shore.isEmpty()) shore = java.util.Optional.ofNullable(adris.altoclef.util.helpers.LandFinder.nearestLand(mod,
                player.blockPosition(), reach, false, ok, null));
        StringBuilder about = new StringBuilder();
        for (RunShore.Foe f : foes) {
            about.append(about.isEmpty() ? "" : ", ").append(f.kind().name().toLowerCase(java.util.Locale.ROOT)).append(' ')
                    .append(Math.round(Math.hypot(f.x() - px, f.z() - pz))).append(" off");
            shore.ifPresent(s -> about.append(" and ").append(Math.round(Math.hypot(f.x() - s.getX() - 0.5, f.z() - s.getZ() - 0.5))).append(" from it"));
        }
        if (shore.isPresent()) {
            BlockPos s = shore.get();
            RunShore.picked(new RunShore.Pick(s.getX(), s.getY(), s.getZ()), now);
            adris.altoclef.Debug.logInternal("combat: run_shore_clear: ashore at " + s.toShortString() + ", "
                    + Math.round(Math.hypot(s.getX() + 0.5 - px, s.getZ() + 0.5 - pz)) + " off (" + about + ")");
            return new GoalBlock(s);
        }
        if (_awayFrom == NONE) _awayFrom = now;
        if (!RunShore.swimsAway(foes, now - _awayFrom)) {
            adris.altoclef.Debug.logInternal("combat: run_shore_clear: no shore clear of them, the nearest (" + about + ")");
            return null;
        }
        double[] to = adris.altoclef.util.helpers.WitchShore.away(px, pz, foes.stream().filter(f -> f.kind() == RunShore.Kind.WITCH)
                .map(f -> new double[] {f.x(), f.eyeY(), f.z()}).toList());
        adris.altoclef.Debug.logInternal("combat: run_shore_clear: no shore clear of them, swimming away (" + about + ")");
        return new baritone.api.pathing.goals.GoalXZ((int) Math.floor(to[0]), (int) Math.floor(to[1]));
    }

    private static boolean tridentsAlone(List<RunShore.Foe> foes) {
        return adris.altoclef.util.helpers.TridentAshore.on() && foes.stream().allMatch(f -> f.kind() == RunShore.Kind.TRIDENT);
    }

    // (trident_ashore) how far across the nearest shore clear of the foes about is, infinite for none near: the one a run would take
    public static double clearShoreOff(AltoClef mod, LocalPlayer player) {
        List<RunShore.Foe> foes = foesAbout(player);
        double px = player.getX(), pz = player.getZ();
        return PlaceStationTask.shoreNear(mod, c -> RunShore.low(c.getY(), player.getBlockY())
                        && RunShore.landOk(c.getX() + 0.5, c.getZ() + 0.5, px, pz, foes, false))
                .map(s -> Math.hypot(s.getX() + 0.5 - px, s.getZ() + 0.5 - pz)).orElse(Double.POSITIVE_INFINITY);
    }

    // from the world and not from the crowd: that one holds who the run is from, and a creeper beside the shore counts too
    private static List<RunShore.Foe> foesAbout(LocalPlayer player) {
        List<RunShore.Foe> foes = new java.util.ArrayList<>();
        for (Entity e : ((net.minecraft.client.multiplayer.ClientLevel) player.level()).entitiesForRendering()) {
            RunShore.Kind kind = !e.isAlive() ? null : e instanceof net.minecraft.world.entity.monster.Witch ? RunShore.Kind.WITCH
                    : e instanceof net.minecraft.world.entity.monster.Creeper ? RunShore.Kind.CREEPER
                    : tridentIn(List.of(e)) ? RunShore.Kind.TRIDENT : null;
            if (kind != null && e.distanceTo(player) <= kind.about) foes.add(new RunShore.Foe(kind, e.getX(), e.getEyeY(), e.getZ()));
        }
        return foes;
    }

    // a thrower among them has a line to a head over this cell
    private static boolean seen(LocalPlayer player, List<RunShore.Foe> foes, BlockPos land) {
        net.minecraft.world.phys.Vec3 head = new net.minecraft.world.phys.Vec3(land.getX() + 0.5, land.getY() + 1.5, land.getZ() + 0.5);
        for (RunShore.Foe f : foes) {
            if (RunShore.shoots(f) && player.level().clip(new net.minecraft.world.level.ClipContext(
                    new net.minecraft.world.phys.Vec3(f.x(), f.eyeY(), f.z()), head, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) return true;
        }
        return false;
    }

    // the very first issue goes through (nothing was handed over yet), after that one per gap. a clock that went backwards
    // (a new world) counts as long enough ago
    static boolean mayReissue(long now, long lastIssue) {
        return mayReissue(now, lastIssue, REISSUE_GAP_TICKS);
    }

    static boolean mayReissue(long now, long lastIssue, long gap) {
        return now < lastIssue || now - lastIssue >= gap;
    }

    // the ticks between two goals handed to the pathfinder
    protected long reissueGap() {
        return REISSUE_GAP_TICKS;
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return false;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof CommittedRunTask task && task.sameRun(_originX, _originZ, _distance);
    }

    @Override
    protected String toHudString() {
        return "Running from monsters";
    }

    @Override
    protected String toDebugString() {
        return "Running " + (int) _distance + " blocks from " + Math.round(_originX) + ", " + Math.round(_originZ);
    }
}
