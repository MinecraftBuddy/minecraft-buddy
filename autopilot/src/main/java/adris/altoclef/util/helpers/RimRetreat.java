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

    // the walk back to firm ground, while we stand on a rim with no path; or null
    public Task next(AltoClef mod) {
        long now = mod.getWorld().getGameTime();
        if (_back != null) {
            if (!_back.isFinished(mod) && now >= _backSince && now - _backSince < _backTicks) return _back;
            _back = null;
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
            if (!trailBackOn()) return null;
            java.util.List<int[]> way = mod.getClientBaritone().getPathingBehavior().trailWayBackFit(NEAR + 1, TRAIL_AGE,
                    p -> !unsafe(cells, p.x(), p.y(), p.z()));
            if (way == null) return null;
            int[] end = way.get(way.size() - 1);
            _what = "On a rim with no way on and no firm ground in " + (int) RANGE + ": back the way came to " + end[0] + ", " + end[1]
                    + ", " + end[2] + " (" + way.size() + " cells, rim_trail_back)";
            _back = new adris.altoclef.tasks.movement.TrailBackTask(way, "rim_trail_back");
            _backTicks = TRAIL_WALK_TICKS;
            _backSince = now;
            return _back;
        }
        _what = "On a rim with no way on: back to firm ground at " + _firm.toShortString();
        _back = new GetToBlockTask(_firm);
        _backTicks = WALK_TICKS;
        _backSince = now;
        return _back;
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
