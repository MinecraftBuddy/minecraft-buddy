package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.tasks.speedrun.gamer.tasks.CornerWallTask;
import adris.altoclef.util.baritone.GoalRunAwayFromEntities;
import adris.altoclef.util.helpers.CombatCommit;
import adris.altoclef.util.helpers.CombatLog;
import adris.altoclef.util.helpers.CreeperEscape;
import adris.altoclef.util.helpers.CreeperStep;
import adris.altoclef.util.helpers.CreeperTurn;
import adris.altoclef.util.helpers.EntityHelper;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.Rotation;
import baritone.api.utils.input.Input;
import baritone.behavior.look.CombatAimMath;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

// out of a creeper's blast: the hand sprint first, then eight blocks through baritone's own planner (so no walking off ledges
// or into lava) so it stops swelling. never finishes by itself: CreeperStep says when the step is over and the chain lets go.
// the fuse is 30 ticks and the first path can take a third of that to show up, so we sprint away ourselves first
public class CreeperStepTask extends CustomBaritoneGoalTask {

    // a goal we are already standing in comes back from baritone at once, asking again every tick is a search per tick
    // for nothing. same idea as CommittedRunTask.REISSUE_GAP_TICKS, just shorter, the whole step is 2.5 s
    static final long REISSUE_GAP_TICKS = 10;

    // blocks that hurt to stand on or in, or hold you there, and that have no collision to tell us so
    private static final Set<Block> DANGEROUS = Set.of(
            Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.CACTUS, Blocks.SWEET_BERRY_BUSH, Blocks.POWDER_SNOW,
            Blocks.MAGMA_BLOCK, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.COBWEB, Blocks.WITHER_ROSE);

    private final int _creeperId;
    private long _lastIssue = Long.MIN_VALUE / 2;
    private long _startTick;
    // the raw phase is over for good once we are clear or the ticks are up, it never comes back mid step
    private boolean _raw;
    private boolean _rawLogged;
    // (creeper_body_width) where the last tick of the hand sprint stood, how many ticks running its keys moved the buddy nowhere,
    // and until when it counts as stuck: the first step free would else make the old heading good again
    private net.minecraft.world.phys.Vec3 _rawAt;
    private int _still;
    private long _stuckUntil;
    private boolean _stuckLogged;
    private static final int STUCK_HOLD = 10;
    private boolean _turnLogged;
    private boolean _issued;
    private boolean _failLogged;
    // (Tuning creeper_no_heading_block, a fix of 13 Nov 2026, on) no safe heading: a block between the buddy and the creeper, else
    // one down where the buddy stands (CornerWallTask.creeper), instead of standing on the path baritone looks for. 3 or 4 of
    // the test heel's runs died standing there, to the blast or to a zombie that hit 9 times meanwhile; the chain's aura hits a
    // melee mob in reach while the buddy stands (MobDefenseChain, handsFree). a wall that fails hands back to the path
    private boolean _noHeading;
    private CornerWallTask _wall;
    private boolean _wallFailed;

    public CreeperStepTask(int creeperId) {
        // no wander: standing at the goal is the point
        super(false);
        _creeperId = creeperId;
    }

    @Override
    protected Goal newGoal(AltoClef mod) {
        // step NOW, not after the user's path finishes its segment
        cancelPath(mod);
        return new GoalAwayFromCreeper(mod, _creeperId);
    }

    // soft in the air, same as the run: a hard cancel mid fall drops the clutch or the bucket
    @Override
    protected void cancelPath(AltoClef mod) {
        LocalPlayer player = mod.getPlayer();
        if (CommittedRunTask.mayCancelHard(player.onGround(), player.isInWater(), player.onClimbable())) {
            mod.getClientBaritone().getPathingBehavior().forceCancel();
        } else {
            mod.getClientBaritone().getPathingBehavior().cancelEverything();
        }
    }

    @Override
    protected void onStart(AltoClef mod) {
        super.onStart(mod);
        _lastIssue = Long.MIN_VALUE / 2;
        _startTick = mod.getWorld().getGameTime();
        _raw = true;
        _rawLogged = false;
        _rawAt = null;
        _still = 0;
        _stuckUntil = Long.MIN_VALUE;
        _stuckLogged = false;
        _turnLogged = false;
        _issued = false;
        _failLogged = false;
        _noHeading = false;
        _wall = null;
        _wallFailed = false;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_wall != null) {
            if (_wall.state() != CombatCommit.WallState.FAILED) return _wall;
            _wall = null;
            _wallFailed = true;
        }
        // before the baritone bit, so the first tick already moves us
        if (sprintAway(mod)) {
            // the hand sprint owns the tick. no goal goes out meanwhile: a path starting from a standstill let go of the
            // forward key while it thought, and that is where the distance went
            return null;
        }
        if (_noHeading && !_wallFailed && adris.altoclef.util.helpers.Tuning.get("creeper_no_heading_block", 0) > 0
                && CornerWallTask.offered(mod, CornerWallTask.CREEPER_DEPTH)) {
            Debug.logInternal("combat: [" + WorldHelper.getCurrentDimension().name().toLowerCase(java.util.Locale.ROOT)
                    + "] creeper step: no safe heading, a block between or one down (creeper_no_heading_block)");
            cancelPath(mod);
            _wall = CornerWallTask.creeper(_creeperId);
            return _wall;
        }
        return super.onTick(mod);
    }

    // (creeper_no_heading_block) no heading, and no block going in and no dig under way: the aura may hit a melee mob in reach,
    // behind the wall or while baritone's path is looked for (with no wall to be had). false while the wall's clicks or its dig
    // run (the look is theirs) and while there is a heading (the hand sprint and the path have the feet)
    public boolean handsFree() {
        return _noHeading && (_wall == null || _wall.state() == CombatCommit.WallState.BUILT);
    }

    // the keys are ours until the ticks run out or we are clear. every tick looks at the ground again, so a ledge or a wall
    // that shows up mid sprint turns us or stops us. true = this tick was ours
    private boolean sprintAway(AltoClef mod) {
        if (!_raw) return false;
        Entity creeper = mod.getWorld().getEntity(_creeperId);
        if (creeper == null) {
            sprintOver(mod, "creeper gone", -1);
            endRaw(mod);
            return false;
        }
        double litDistance = nearestLit(mod, mod.getPlayer());
        if (!CreeperStep.rawGoing(mod.getWorld().getGameTime() - _startTick, mod.getPlayer().distanceTo(creeper), litDistance)) {
            sprintOver(mod, "clear or out of time", mod.getPlayer().distanceTo(creeper));
            endRaw(mod);
            return false;
        }
        // no safe heading: let go, standing still and waiting on the path is better than the wrong way
        if (steer(mod, creeper)) return true;
        sprintOver(mod, "lost the heading", mod.getPlayer().distanceTo(creeper));
        endRaw(mod);
        return false;
    }

    // why the hand sprint stopped. a step that hands over to the path while still inside the blast is the one we want to read
    // about later, food in there because under 7 hunger the sprint key does nothing
    private void sprintOver(AltoClef mod, String why, double distance) {
        Debug.logInternal(String.format(java.util.Locale.ROOT, "[combat] creeper sprint over: %s, %.1f from it, %d ticks in, hunger %d",
                why, distance, mod.getWorld().getGameTime() - _startTick, mod.getPlayer().getFoodData().getFoodLevel()));
    }

    // one tick of sprinting away by hand. false = no heading is safe (the keys are let go)
    private boolean steer(AltoClef mod, Entity creeper) {
        LocalPlayer player = mod.getPlayer();
        // airborne means the cells under us are not the ones we will land on, keep what we were doing
        if (!player.onGround() && !player.isInWater()) {
            mod.getInputControls().release(Input.JUMP);
            _rawAt = null;
            return true;
        }
        long tick = mod.getWorld().getGameTime();
        if (_rawAt != null) _still = CreeperEscape.still(_still, _rawAt.subtract(player.position()).horizontalDistance());
        _rawAt = player.position();
        if (CreeperEscape.stuck(_still)) {
            _stuckUntil = tick + STUCK_HOLD;
            if (!_stuckLogged) {
                _stuckLogged = true;
                Debug.logInternal("[combat] creeper sprint: the keys held and no step for " + _still + " ticks at "
                        + player.blockPosition().toShortString() + ", another way (" + CreeperEscape.BODY + ")");
            }
        }
        CreeperEscape.Heading heading = CreeperEscape.choose(player.getX(), player.getY(), player.getZ(), threats(mod, creeper),
                others(mod), cells(mod.getWorld()), tick < _stuckUntil);
        if (!_rawLogged) {
            _rawLogged = true;
            Debug.logInternal(heading == null
                    ? CombatLog.creeperNoHeading(WorldHelper.getCurrentDimension())
                    : CombatLog.creeperSprint(WorldHelper.getCurrentDimension(), heading.degrees()));
        }
        if (heading == null) {
            _noHeading = true;
            releaseRaw(mod);
            return false;
        }
        // the head turns toward the heading like a hand on a mouse (CreeperTurn), through the look helper so the look
        // behaviour has the head this tick and the combat aim does not pull it back; the keys carry the buddy the heading's
        // way from where the head points now (back while it turns round, forward with the sprint once it is about there)
        // (Tuning creeper_turn_smooth, on, a fix of 8 Dec 2026; 0 is the old one-tick turn with forward and the sprint)
        if (adris.altoclef.util.helpers.Tuning.get("creeper_turn_smooth", 1) <= 0) {
            mod.getInputControls().forceLook(heading.yaw(), player.getXRot());
            mod.getInputControls().hold(Input.MOVE_FORWARD);
            mod.getInputControls().hold(Input.SPRINT);
            key(mod, Input.JUMP, heading.jump());
            return true;
        }
        long last = mod.getControllerExtras().lastSwingTick();
        long sinceSwing = last == Long.MIN_VALUE ? Long.MAX_VALUE : mod.getWorld().getGameTime() - last;
        float yaw = CreeperTurn.step(player.getYRot(), heading.yaw(), CreeperTurn.cap(sinceSwing),
                CombatAimMath.mouseQuantum(Minecraft.getInstance().options.sensitivity().get()));
        if (!_turnLogged) {
            _turnLogged = true;
            Debug.logInternal(String.format(java.util.Locale.ROOT, "[combat] creeper turn: %.0f degrees to the heading, last swing %s",
                    Math.abs(CombatAimMath.wrap(heading.yaw() - player.getYRot())),
                    sinceSwing == Long.MAX_VALUE ? "none" : sinceSwing + " ticks ago"));
        }
        LookHelper.lookAt(mod, new Rotation(yaw, player.getXRot()));
        CreeperTurn.Keys keys = CreeperTurn.keys(yaw, heading.yaw());
        key(mod, Input.MOVE_FORWARD, keys.forward());
        key(mod, Input.MOVE_BACK, keys.back());
        key(mod, Input.MOVE_LEFT, keys.left());
        key(mod, Input.MOVE_RIGHT, keys.right());
        key(mod, Input.SPRINT, keys.sprint());
        key(mod, Input.JUMP, heading.jump());
        return true;
    }

    private static boolean lit(Creeper creeper) {
        return creeper.getSwellDir() > 0 || creeper.isIgnited();
    }

    // distance to the nearest lit creeper, infinity when none
    static double nearestLit(AltoClef mod, LocalPlayer player) {
        double best = Double.POSITIVE_INFINITY;
        try {
            for (Creeper creeper : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (creeper.isAlive() && lit(creeper)) best = Math.min(best, creeper.distanceTo(player));
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            // same weirdness as the chain's scan, a tick of not knowing just falls back to the held one
        }
        return best;
    }

    // every creeper the heading has to stay away from: the held one, the lit ones and the ones inside the step's trigger
    public static List<CreeperEscape.At> threats(AltoClef mod, Entity held) {
        LocalPlayer player = mod.getPlayer();
        List<CreeperEscape.At> out = new ArrayList<>();
        out.add(new CreeperEscape.At(held.getX(), held.getZ()));
        try {
            for (Creeper creeper : mod.getEntityTracker().getTrackedEntities(Creeper.class)) {
                if (!creeper.isAlive() || creeper == held) continue;
                if (lit(creeper) || creeper.distanceTo(player) <= CreeperStep.TRIGGER) {
                    out.add(new CreeperEscape.At(creeper.getX(), creeper.getZ()));
                }
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException e) {
            // see nearestLit
        }
        return out;
    }

    // everything else hostile the sprint should not run at: the zombie standing right where "away" points. creepers are threats()
    // business, an enderman only counts once it is angry (running at a calm one is how they get angry)
    public static List<CreeperEscape.At> others(AltoClef mod) {
        List<CreeperEscape.At> out = new ArrayList<>();
        try {
            for (Entity e : mod.getEntityTracker().getHostiles()) {
                if (e == null || !e.isAlive() || e instanceof Creeper) continue;
                if (e instanceof Enderman && !EntityHelper.isAngryAtPlayer(mod, e)) continue;
                out.add(new CreeperEscape.At(e.getX(), e.getZ()));
            }
        } catch (ConcurrentModificationException | ArrayIndexOutOfBoundsException | NullPointerException ex) {
            // see nearestLit
        }
        return out;
    }

    private void endRaw(AltoClef mod) {
        _raw = false;
        releaseRaw(mod);
    }

    private static void key(AltoClef mod, Input input, boolean down) {
        if (down) {
            mod.getInputControls().hold(input);
        } else {
            mod.getInputControls().release(input);
        }
    }

    private static void releaseRaw(AltoClef mod) {
        mod.getInputControls().release(Input.MOVE_FORWARD);
        mod.getInputControls().release(Input.MOVE_BACK);
        mod.getInputControls().release(Input.MOVE_LEFT);
        mod.getInputControls().release(Input.MOVE_RIGHT);
        mod.getInputControls().release(Input.SPRINT);
        mod.getInputControls().release(Input.JUMP);
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
        _raw = false;
        releaseRaw(mod);
        super.onStop(mod, interruptTask);
    }

    // what a cell is for the heading chooser. hazards go by block, they mostly have no collision to go by
    public static CreeperEscape.Cells cells(Level level) {
        return (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.getFluidState().is(FluidTags.LAVA) || DANGEROUS.contains(state.getBlock())) {
                return CreeperEscape.Kind.DANGER;
            }
            if (state.getFluidState().is(FluidTags.WATER)) return CreeperEscape.Kind.WATER;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) return CreeperEscape.Kind.OPEN;
            double top = shape.max(Direction.Axis.Y);
            // carpet and snow layers are walked over without a jump, fences are taller than one
            if (top <= 0.25) return CreeperEscape.Kind.OPEN;
            return top > 1.0 ? CreeperEscape.Kind.WALL : CreeperEscape.Kind.SOLID;
        };
    }

    @Override
    protected boolean mayIssueGoal(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (now >= _lastIssue && now - _lastIssue < REISSUE_GAP_TICKS) return false;
        _lastIssue = now;
        // asked again while not standing in the goal = baritone dropped it without getting there (an empty search, or ours
        // cancelled by the sprint, it can't tell us which). said once, it is a diagnosis and not a heartbeat
        if (!_issued) {
            _issued = true;
            Debug.logInternal(CombatLog.creeperPath(WorldHelper.getCurrentDimension(), false));
        } else if (!_failLogged && _cachedGoal != null && !_cachedGoal.isInGoal(mod.getPlayer().blockPosition())) {
            _failLogged = true;
            Debug.logInternal(CombatLog.creeperPath(WorldHelper.getCurrentDimension(), true));
        }
        return true;
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return false;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof CreeperStepTask task && task._creeperId == _creeperId;
    }

    @Override
    protected String toHudString() {
        return "Stepping out of a creeper blast";
    }

    @Override
    protected String toDebugString() {
        return "Step " + (int) CreeperStep.SAFE + " blocks from creeper " + _creeperId;
    }

    private static class GoalAwayFromCreeper extends GoalRunAwayFromEntities {
        private final int _id;

        GoalAwayFromCreeper(AltoClef mod, int id) {
            // 3d: a creeper on the ledge above is still a creeper next to us. the 10 is the penalty factor (how
            // hard the search sticks to straight away), not a distance
            super(mod, CreeperStep.SAFE, false, 10);
            _id = id;
        }

        @Override
        protected Optional<Entity> getEntities(AltoClef mod) {
            Entity e = mod.getWorld().getEntity(_id);
            return e instanceof Creeper ? Optional.of(e) : Optional.empty();
        }
    }
}
