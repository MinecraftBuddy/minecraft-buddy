package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.resources.SurfaceFoodTask;
import adris.altoclef.tasksystem.Task;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;

/**
 * (Tuning surface_wander, off: 18 Dec 2026) Up to the open sky from under the ground, SurfaceFoodTask's climb for a caller
 * that is not the food run (the wander for something only on the surface, TimeoutWanderTask), with that climb's rules
 * (SurfaceFoodTask's climbTo, pausedOn, climbStuck) and its fixes always on:
 * <ul>
 * <li>with no pickaxe above wood, first back up the way the buddy came down (DownTrail, TrailBackTask; food_climb_trail);</li>
 * <li>then a staircase to the surface's height over the column, read again where the climb arrives with no sky in view
 * (food_climb_again);</li>
 * <li>given up once the feet got no higher in CLIMB_STUCK of the climb's own ticks, a pause past PAUSE_GAP (a fight, a
 * cover) not counted (food_climb_stuck, food_climb_pause).</li>
 * </ul>
 * Finished with the sky in view, at the surface's height, or given up; the caller reads which (end()). Its lines begin with
 * the caller's tag. SurfaceFoodTask keeps its own climb, lines and switches.
 */
public class SurfaceClimbTask extends Task {

    public enum End { SKY, SURFACE, GIVEN_UP }

    private final String _tag;
    private final long _began;
    private final int _beganY;
    // feet lower than this stand in a pit: the sky in view there does not end the climb (HomeClimb.skyFrom)
    private final int _skyFrom;
    private boolean _pitSaid;
    private Integer _topY;
    // the walk back up the trail, when it began, and whether it is over (or was never on). kept through onStart: a walk an
    // interruption broke goes on where it was, on the same clock
    private TrailBackTask _trail;
    private long _trailSince;
    private boolean _trailDone;
    // the climb's highest feet and when they were reached, and the climb's last tick (the pause rule). kept through onStart: a
    // fight that cut in does not start the climb's clock again
    private int _bestY = Integer.MIN_VALUE;
    private long _bestAt;
    private long _climbTickAt = Long.MIN_VALUE;
    // any tick of the task and where the feet were then (a wander made anew takes over a climb that ticked recently, near)
    private long _tickAt = Long.MIN_VALUE;
    private double _tickX, _tickZ;
    private End _end;

    public SurfaceClimbTask(String tag, long now, int feetY) {
        this(tag, now, feetY, Integer.MIN_VALUE);
    }

    public SurfaceClimbTask(String tag, long now, int feetY, int skyFrom) {
        _skyFrom = skyFrom;
        _tag = tag;
        _began = now;
        _beganY = feetY;
    }

    public End end() {
        return _end;
    }

    public long lastTick() {
        return _tickAt;
    }

    /** Blocks across from where the feet were at the climb's last tick. */
    public double across(double x, double z) {
        return Math.hypot(x - _tickX, z - _tickZ);
    }

    private static int surface(AltoClef mod, BlockPos feet) {
        return mod.getWorld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, feet.getX(), feet.getZ());
    }

    @Override
    protected void onStart(AltoClef mod) {
        // the column is read again after an interruption: the fight may have moved the feet
        _topY = null;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_end != null) return null;
        long now = mod.getWorld().getGameTime();
        BlockPos feet = mod.getPlayer().blockPosition();
        _tickAt = now;
        _tickX = mod.getPlayer().getX();
        _tickZ = mod.getPlayer().getZ();
        // (the sky as the climb's start saw it: sky light 15 over the head and no longer deep under the heightmap's surface. sky
        // light alone flipped from one tick to the next 12 under that surface, and the climb ended as it began, 1456 times in
        // 30 minutes: realfort-oppervlak-proef run 1)
        if (mod.getWorld().canSeeSky(feet.above()) && !adris.altoclef.util.helpers.SurfaceWant.deep(feet.getY(), surface(mod, feet))) {
            if (feet.getY() >= _skyFrom) {
                return finish(End.SKY, now, feet, "sky in view at y " + feet.getY());
            }
            if (!_pitSaid) {
                _pitSaid = true;
                Debug.logInternal(_tag + ": sky in view at y " + feet.getY() + ", in a pit: on up, to y " + _skyFrom + " at least");
            }
        }
        Task back = trailBack(mod, feet, now);
        if (back != null) {
            return back;
        }
        if (_topY == null) {
            _topY = SurfaceFoodTask.climbTo(surface(mod, feet), mod.getWorld().getSeaLevel());
        }
        // reached with no sky in view: the climb's path moved on to other columns, the height is read again here
        if (feet.getY() >= _topY) {
            int top = SurfaceFoodTask.climbTo(surface(mod, feet), mod.getWorld().getSeaLevel());
            if (top > feet.getY()) {
                Debug.logInternal(_tag + ": no sky at y " + feet.getY() + ", the surface here is higher: on up to y " + top);
                _topY = top;
            } else {
                return finish(End.SURFACE, now, feet, "at the surface's height (y " + feet.getY() + ") with no sky in view");
            }
        }
        _bestAt = SurfaceFoodTask.pausedOn(_bestAt, _climbTickAt, now);
        _climbTickAt = now;
        if (_bestY == Integer.MIN_VALUE || feet.getY() > _bestY || now < _bestAt) {
            _bestY = feet.getY();
            _bestAt = now;
        } else if (SurfaceFoodTask.climbStuck(_bestAt, now)) {
            return finish(End.GIVEN_UP, now, feet, "no higher than y " + _bestY + " in " + SurfaceFoodTask.CLIMB_STUCK / 1200
                    + " game minutes (now y " + feet.getY() + ")");
        }
        setDebugState("Up to the surface, to y " + _topY);
        return new GetToYTask(_topY);
    }

    private Task finish(End end, long now, BlockPos feet, String why) {
        _end = end;
        long secs = Math.max(0, now - _began) / 20;
        Debug.logInternal(_tag + ": climb " + (end == End.GIVEN_UP ? "given up" : "ends") + ", " + why + ", " + secs
                + " game seconds after it began at y " + _beganY);
        setDebugState(end == End.GIVEN_UP ? "The climb to the surface got no higher: given up" : "At the surface");
        return null;
    }

    // the walk back up the way down, null once it is over or when there is none: pickless_way_out off, a pickaxe above wood in
    // the bag, no trail from the open (SurfaceFoodTask.trailBack's rule)
    private Task trailBack(AltoClef mod, BlockPos feet, long now) {
        if (_trailDone) {
            return null;
        }
        if (_trail == null) {
            List<int[]> way = adris.altoclef.util.helpers.DownTrail.wayOut(mod);
            if (way == null) {
                _trailDone = true;
                return null;
            }
            _trail = new TrailBackTask(way, _tag);
            _trailSince = now;
            int[] top = way.get(way.size() - 1);
            Debug.logInternal(_tag + ": no pickaxe above wood at y " + feet.getY() + ": back up the way down first, " + way.size()
                    + " cells to " + top[0] + " " + top[1] + " " + top[2]);
        }
        if (!TrailBackTask.over(_trail.isFinished(mod), _trailSince, now)) {
            setDebugState("Back up the way down to the surface, no pickaxe above wood");
            return _trail;
        }
        Debug.logInternal(_tag + ": the way back up " + (_trail.failed() ? "got stuck" : _trail.isFinished(mod) ? "ended"
                : "took " + TrailBackTask.CAP / 1200 + " game minutes") + " at y " + feet.getY()
                + " with no sky in view: the climb by hand from here");
        _trailDone = true;
        // the surface's height read again over the column the walk ended at
        _topY = null;
        return null;
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _end != null;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Climb to the surface (" + _tag + ")";
    }

    @Override
    protected String toHudString() {
        return "Up to the surface";
    }
}
