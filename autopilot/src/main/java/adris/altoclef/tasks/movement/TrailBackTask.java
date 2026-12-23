package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.Tuning;
import net.minecraft.core.BlockPos;

import java.util.List;

// (the buddy's fork, Tuning pickless_way_out, a fix of 14 Nov 2026, on) back up the way the buddy came down (DownTrail), a cell
// at a time, newest first: cells the feet stood in, open still where the buddy dug them, so baritone needs no pickaxe for most of
// the way. a later cell of the trail within reach of the feet is skipped to; a cell not reached in CELL_STUCK ticks is passed for
// the one before it, and MISSES of those in a row end the walk (failed): the caller climbs by hand from there
// (trail_near_clock, a fix of 20 Dec 2026, on) the clock runs from the last time the feet came a block nearer the cell than ever,
// CELL_CAP in all: the trail leaves out what was bridged over the lava sea, so the next cell may be 70 blocks on, more than
// CELL_STUCK of walking. in 55 of 98 misses of three days the buddy was still coming nearer, and three ways home went round by a new
// portal, 34 to 47 minutes for 4
public class TrailBackTask extends Task {
    static final long CELL_STUCK = 300;
    static final long CELL_CAP = 1800;
    static final double NEARER = 1;
    static final int MISSES = 3;
    static final double AT = 1.5;
    // a walk's game ticks at most (10 game minutes), then the climb by hand from where it got to
    public static final long CAP = 12000;

    private final List<int[]> _way;
    // what the walk is for, in its lines: the way back up a dig (pickless_way_out) or off a rim (rim_trail_back)
    private final String _tag;
    private int _next;
    private int _misses;
    private boolean _failed;
    private BlockPos _target;
    private long _since;
    // the nearest the feet have been to the cell, and when they last came NEARER than that
    private double _best;
    private long _nearAt;
    private Task _walk;

    // the way from DownTrail.wayBack: newest first, the open cell last
    public TrailBackTask(List<int[]> way) {
        this(way, "pickless_way_out");
    }

    // (rim_trail_back) the same walk along any way, its lines tagged
    public TrailBackTask(List<int[]> way, String tag) {
        _way = way;
        _tag = tag;
    }

    public boolean failed() {
        return _failed;
    }

    // the cells of the way still to go
    public int left() {
        return Math.max(0, _way.size() - _next);
    }

    @Override
    protected void onStart(AltoClef mod) {
        _target = null;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_failed || _next >= _way.size()) return null;
        long now = mod.getWorld().getGameTime();
        BlockPos feet = mod.getPlayer().blockPosition();
        // the farthest cell along the way the feet are at already
        for (int i = _way.size() - 1; i >= _next; i--) {
            if (at(feet, _way.get(i))) {
                _next = i + 1;
                _misses = 0;
                break;
            }
        }
        if (_next >= _way.size()) return null;
        int[] c = _way.get(_next);
        BlockPos cell = new BlockPos(c[0], c[1], c[2]);
        if (!cell.equals(_target)) {
            _target = cell;
            _since = _nearAt = now;
            _best = Math.sqrt(feet.distSqr(cell));
            _walk = new GetToBlockTask(cell);
        }
        double off = Math.sqrt(feet.distSqr(cell));
        if (off <= _best - NEARER) {
            _best = off;
            _nearAt = now;
        }
        if (missed(now, _since, _nearAt, Tuning.get("trail_near_clock", 1.0) >= 0.5)) {
            _misses++;
            Debug.logInternal("way back: the cell " + cell.toShortString() + " not reached in " + Math.max(0, now - _since) / 20 + " s, "
                    + Math.round(off) + " blocks off, "
                    + (_misses >= MISSES ? MISSES + " in a row, the way back given up" : "the one before it") + " (" + _tag + ")");
            _next = after(_way, _next);
            _target = null;
            if (_misses >= MISSES) _failed = true;
            return null;
        }
        setDebugState("Back the way came, " + left() + " cells to go");
        return _walk;
    }

    // the cell to try once cell i was not reached: the one before it, and for one over the sea (WayOut, way_out_bridge) the next on
    // firm ground: a hole in the own bridge took all the misses there were and the far bank was never tried
    static int after(List<int[]> way, int i) {
        int n = i + 1;
        if (adris.altoclef.util.helpers.WayOut.sea(way.get(i))) while (n < way.size() && adris.altoclef.util.helpers.WayOut.sea(way.get(n))) n++;
        return n;
    }

    // whether the walk to a cell, begun at since and last nearer it at nearAt, is given up at now (a clock gone back: yes)
    static boolean missed(long now, long since, long nearAt, boolean nearClock) {
        if (now < since) return true;
        return nearClock ? now - nearAt > CELL_STUCK || now - since > CELL_CAP : now - since > CELL_STUCK;
    }

    // the walk begun at since is over at now: done or failed (finished), or past CAP (a clock gone back counts as past it)
    public static boolean over(boolean finished, long since, long now) {
        return finished || now < since || now - since > CAP;
    }

    private static boolean at(BlockPos feet, int[] c) {
        double dx = feet.getX() - c[0], dy = feet.getY() - c[1], dz = feet.getZ() - c[2];
        return dx * dx + dy * dy + dz * dz <= AT * AT;
    }

    @Override
    public boolean isFinished(AltoClef mod) {
        return _failed || _next >= _way.size();
    }

    @Override
    protected void onStop(AltoClef mod, Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Back the way came (" + left() + " cells, " + _tag + ")";
    }
}
