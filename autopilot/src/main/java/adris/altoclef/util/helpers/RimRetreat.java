package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasksystem.Task;
import baritone.api.utils.Dimension;
import baritone.pathing.movement.CliffAvoidance;
import baritone.utils.BlockStateInterface;
import net.minecraft.core.BlockPos;

// the nether's usual death is a knock off a rim into the lava sea, most of all at the end of a bridge of our own with no way
// on: no path for three game minutes, the wander walked out to the stub's end again and again, and a ghast's fireball put
// the buddy thirty-four blocks down into the lava (the buddy's fork, attempt 174; 119, 135 and 147 the same). this keeps
// the last firm ground (no knock from any side ends in lava or a fall that hurts, SafeStand) and walks back to it from a rim
// with no path. the nether only: that is where the drops end in lava
public final class RimRetreat {
    // a second on the rim with no path before backing off: a path being worked out is no reason to leave
    static final int RIM_TICKS = 20;
    // further than this the way back is a trip of its own, and no safer than staying
    static final double RANGE = 64;
    // half a game minute for the walk back, then the wander has its turn again
    static final int WALK_TICKS = 600;
    private static final int LOOK_EVERY = 5;
    // a retreat that brought us back is followed by this long without one, and firm ground this close is no retreat
    static final int REST_TICKS = 200;
    static final int NEAR = 2;
    private long _restUntil = Long.MIN_VALUE;

    private static BlockPos _firm;
    private static long _lastLook = Long.MIN_VALUE;

    private long _rimSince = -1;
    private Task _back;
    private long _backSince;
    private long _backTicks = WALK_TICKS;
    private String _what = "";
    // (rim_trail_back) set by a caller that just gave up a goal from where it stands: the next look on a rim backs off at once
    private boolean _urged;

    // (Tuning rim_trail_back, a fix of 28 Nov 2026, on) two holes the nether's rim deaths went through. the brew errand gave up
    // ring point after ring point from the tip of a 75-block bridge of its own for three minutes (errand_nopath_skip), each
    // search and the wander between kept the pathing busy, so the second on the rim with no path never came; and the last
    // firm ground was 75 blocks back, past RANGE, so no retreat could begin anyway. a ghast's ball put the buddy 44 blocks down
    // into the lava sea (heel-260-mc2 r3, 28 Nov 2026). his rule 55: never stand where a hit can throw the buddy into lava.
    // with it on: a caller's urge (a goal given up from a rim) backs off at once, pathing or not; and with no firm ground in
    // RANGE the walk goes back along the way the buddy came (the pathing's trail, TRAIL_AGE ticks) to its newest firm block,
    // a cell at a time (TrailBackTask), capped at TRAIL_WALK_TICKS
    static final long TRAIL_AGE = 6000;
    static final int TRAIL_WALK_TICKS = 2400;

    public static boolean trailBackOn() {
        return Tuning.get("rim_trail_back", 0) > 0;
    }

    // a goal was just given up from where the buddy stands: on a rim, back off at the next look
    public void urge() {
        if (trailBackOn()) _urged = true;
    }

    // every tick from AltoClef: the last cell stood on in the nether with firm ground all round
    public static void note(AltoClef mod) {
        if (mod.getPlayer() == null || mod.getWorld() == null) return;
        if (WorldHelper.getCurrentDimension() != Dimension.NETHER) {
            _firm = null;
            return;
        }
        long now = mod.getWorld().getGameTime();
        if (!due(now, _lastLook)) return;
        _lastLook = now;
        if (!mod.getPlayer().onGround() || mod.getPlayer().isInLava()) return;
        BlockPos feet = mod.getPlayer().blockPosition();
        if (!(SafeStand.on() ? SafeStand.unsafe(cells(mod), feet.getX(), feet.getY(), feet.getZ())
                : CliffAvoidance.dropNear(cells(mod), feet.getX(), feet.getY(), feet.getZ()))) _firm = feet;
    }

    // a look every LOOK_EVERY ticks, the first at once, and again at once when the clock went back (a new world). the first
    // version subtracted from Long.MIN_VALUE, which overflowed, so no firm ground was ever kept and no retreat ever came
    // (attempt 176, the same knock off a stub as 174). pure
    static boolean due(long now, long last) {
        return last == Long.MIN_VALUE || now < last || now - last >= LOOK_EVERY;
    }

    // (Tuning rim_retreat_firm, RimFirm, a fix of 29 Nov 2026, on) a walk back whose goal has no path (RimFirm.noPath) gives way
    // on a stand a hit can throw the buddy off (SafeStand) to a step to the nearest firm cell within RimFirm.NEAR (NEAR_TICKS,
    // NEAR_TRIES cells at most), and with none, or no path to it either, to blocks on the drop side (RimGuardTask). with no
    // way back known at all, the same at once. the sea-stuck watch urged a walk back six times from a single cobblestone
    // block over the deltas' sea, each with no path, and the buddy stood there till a magma cube's hit put the buddy into the lava
    private enum Stage { WALK, NEAR, GUARD }

    static final int NEAR_TICKS = 200;
    static final int NEAR_TRIES = 2;
    static final int GUARD_TICKS = 600;
    private Stage _stage = Stage.WALK;
    private int _nearTries;
    private final java.util.Set<BlockPos> _nearTried = new java.util.HashSet<>();
    // since the path last walked: where the feet were, baritone's count of empty searches then, and the game tick
    private net.minecraft.world.phys.Vec3 _stillAt;
    private int _stillFails;
    private long _stillSince;
    // the stand the last guard gave up on: no guard again till the feet are elsewhere
    private BlockPos _guardGaveUp;

    // the walk back to firm ground, while we stand on a rim with no path; or null
    public Task next(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (_back != null) {
            if (RimFirm.on() && _stage != Stage.GUARD && !_back.isFinished(mod)) {
                Task instead = noPathInstead(mod, now);
                if (instead != null) return instead;
            }
            if (!_back.isFinished(mod) && now >= _backSince && now - _backSince < _backTicks) return _back;
            if (_back instanceof adris.altoclef.tasks.movement.RimGuardTask guard && guard.failed()) _guardGaveUp = guard.stand();
            _back = null;
            _stage = Stage.WALK;
            _nearTries = 0;
            _nearTried.clear();
            _rimSince = -1;
            _restUntil = now + REST_TICKS;
        }
        if (_restUntil != Long.MIN_VALUE && now < _restUntil && now >= _restUntil - REST_TICKS) return null;
        var player = mod.getPlayer();
        boolean urged = _urged && trailBackOn();
        if (WorldHelper.getCurrentDimension() != Dimension.NETHER || !player.onGround()
                || (!urged && mod.getClientBaritone().getPathingBehavior().isPathing())) {
            _rimSince = -1;
            return null;
        }
        _urged = false;
        BlockPos feet = player.blockPosition();
        CliffAvoidance.Cells cells = cells(mod);
        if (!unsafe(cells, feet.getX(), feet.getY(), feet.getZ())) {
            _rimSince = -1;
            return null;
        }
        if (_rimSince < 0 || now < _rimSince) _rimSince = now;
        if (!urged && now - _rimSince < RIM_TICKS) return null;
        // (firm ground a step or two off is no retreat: walked there and back to the rim in a second, twenty times a minute,
        // on a cliff's edge in the lavasea drill, 4 Nov 2026; urged, the caller stays put after, so the step is taken)
        boolean near = _firm != null && _firm.distSqr(feet) <= NEAR * NEAR;
        if (near && !urged) return null;
        if (_firm == null || !_firm.closerToCenterThan(player.position(), RANGE)) {
            if (!trailBackOn()) return noWayBack(mod, now, feet, cells);
            java.util.List<int[]> way = mod.getClientBaritone().getPathingBehavior().trailWayBackFit(NEAR + 1, TRAIL_AGE,
                    p -> !unsafe(cells, p.x(), p.y(), p.z()));
            if (way == null) return noWayBack(mod, now, feet, cells);
            int[] end = way.get(way.size() - 1);
            _what = "On a rim with no way on and no firm ground in " + (int) RANGE + ": back the way came to " + end[0] + ", " + end[1]
                    + ", " + end[2] + " (" + way.size() + " cells, rim_trail_back)";
            _back = new adris.altoclef.tasks.movement.TrailBackTask(way, "rim_trail_back");
            _backTicks = TRAIL_WALK_TICKS;
            _backSince = now;
            noteStill(mod, now);
            return _back;
        }
        _what = "On a rim with no way on: back to firm ground at " + _firm.toShortString();
        _back = new GetToBlockTask(_firm);
        _backTicks = WALK_TICKS;
        _backSince = now;
        noteStill(mod, now);
        return _back;
    }

    // (rim_retreat_firm) where the feet are and how many empty searches baritone counts, as of now: the walk's no-path clock
    // starts here
    private void noteStill(AltoClef mod, long now) {
        _stillAt = mod.getPlayer().position();
        _stillFails = mod.getClientBaritone().getPathingBehavior().calcFailures();
        _stillSince = now;
    }

    // (rim_retreat_firm) the walk or the step under way, while a path walks, goes on; once its searches find none
    // (RimFirm.noPath), the next stage. null: the walk goes on (or ends, with _backTicks 0)
    private Task noPathInstead(AltoClef mod, long now) {
        var player = mod.getPlayer();
        var pathing = mod.getClientBaritone().getPathingBehavior();
        if (_stillAt == null || pathing.isPathing()) {
            noteStill(mod, now);
            return null;
        }
        if (!player.onGround() || !RimFirm.noPath(pathing.calcFailures() - _stillFails, now - _stillSince, player.position().distanceTo(_stillAt))) {
            return null;
        }
        BlockPos feet = player.blockPosition();
        return firmStep(mod, now, feet, cells(mod), _stage == Stage.NEAR ? "no path to the firm cell either" : "no path back");
    }

    // (rim_retreat_firm) no walk back to be had: the same as one with no path
    private Task noWayBack(AltoClef mod, long now, BlockPos feet, CliffAvoidance.Cells cells) {
        if (!RimFirm.on()) return null;
        return firmStep(mod, now, feet, cells, "no way back known");
    }

    // (rim_retreat_firm) from a stand with no path off it: nothing while no hit from it ends in lava or a fall (SafeStand), else
    // a step to the nearest firm cell within RimFirm.NEAR, else blocks on the drop side; nothing either on the stand the last
    // guard gave up on. a walk under way that gets nothing ends
    private Task firmStep(AltoClef mod, long now, BlockPos feet, CliffAvoidance.Cells cells, String why) {
        BlockPos stand = standOn(mod.getPlayer(), feet);
        if (!stand.equals(feet)) {
            adris.altoclef.Debug.logInternal("rim stand: the block under the body at " + stand.below().toShortString()
                    + ", not the feet's open cell " + feet.toShortString() + " (rim_stand_support)");
            feet = stand;
        }
        if (!SafeStand.unsafe(cells, feet.getX(), feet.getY(), feet.getZ()) || feet.equals(_guardGaveUp)) {
            _backTicks = 0;
            return null;
        }
        if (_nearTries < NEAR_TRIES) {
            int[] c = RimFirm.nearest(cells, feet.getX(), feet.getY(), feet.getZ(), p -> _nearTried.contains(new BlockPos(p[0], p[1], p[2])));
            if (c != null) {
                BlockPos cell = new BlockPos(c[0], c[1], c[2]);
                _nearTries++;
                _nearTried.add(cell);
                _stage = Stage.NEAR;
                _what = "On a rim with " + why + ": a step to firm ground at " + cell.toShortString() + " (rim_retreat_firm)";
                adris.altoclef.Debug.logInternal(_what + ", from " + feet.toShortString());
                _back = new GetToBlockTask(cell);
                _backTicks = NEAR_TICKS;
                _backSince = now;
                noteStill(mod, now);
                return _back;
            }
        }
        _stage = Stage.GUARD;
        _what = "On a rim with " + why + " and no firm ground within " + RimFirm.NEAR + " to step to: blocks on the drop side (rim_retreat_firm)";
        adris.altoclef.Debug.logInternal(_what + ", at " + feet.toShortString());
        _back = new adris.altoclef.tasks.movement.RimGuardTask(feet);
        _backTicks = GUARD_TICKS;
        _backSince = now;
        return _back;
    }

    // (Tuning rim_stand_support, a fix of 4 Dec 2026, on) the cell the body stands in: the feet's cell when it has a floor,
    // else the cell over the block that carries the body. on an edge the centre hangs over air and blockPosition() is that
    // air cell; the guard built for it walked the body "back to the middle" of the air and off the last sliver of the block
    // (cascade, 4 Dec: 30 blocks down on a bridge stub at a fortress). only a full step down counts (a slab or a fence keeps
    // the feet's cell). off: the feet's cell, as before
    static BlockPos standOn(net.minecraft.world.entity.Entity player, BlockPos feet) {
        if (player == null || Tuning.get("rim_stand_support", 0) <= 0 || !player.onGround()) return feet;
        var level = player.level();
        BlockPos under = feet.below();
        if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty()) return feet;
        BlockPos on = player.getOnPos();
        if (on.getY() != under.getY() || on.equals(under)) return feet;
        if (level.getBlockState(on).getCollisionShape(level, on).isEmpty()) return feet;
        if (Math.abs(on.getX() - feet.getX()) > 1 || Math.abs(on.getZ() - feet.getZ()) > 1) return feet;
        return on.above();
    }

    // (gold_hold_off_rim) the feet stand where a knock ends in lava or a fall, in the nether (where the drops end in lava)
    public static boolean unsafeHere(AltoClef mod) {
        if (mod.getPlayer() == null || WorldHelper.getCurrentDimension() != Dimension.NETHER || !mod.getPlayer().onGround()) return false;
        BlockPos feet = mod.getPlayer().blockPosition();
        return unsafe(cells(mod), feet.getX(), feet.getY(), feet.getZ());
    }

    // a knock from some side of this cell ends in lava or a fall that hurts (SafeStand), or a drop is near (CliffAvoidance)
    private static boolean unsafe(CliffAvoidance.Cells cells, int x, int y, int z) {
        return SafeStand.on() ? SafeStand.unsafe(cells, x, y, z) : CliffAvoidance.dropNear(cells, x, y, z);
    }

    // for the debug state of whoever asked
    public String what() {
        return _what;
    }

    private static CliffAvoidance.Cells cells(AltoClef mod) {
        return CliffAvoidance.of(new BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
    }
}
