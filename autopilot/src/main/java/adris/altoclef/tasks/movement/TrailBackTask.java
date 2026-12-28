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
    // (warden_trail) the walk was given up for a warden on the way: no plain walk after it, that may go the same way
    private boolean _warden;
    private BlockPos _target;
    private long _since;
    // the nearest the feet have been to the cell, and when they last came NEARER than that
    private double _best;
    private long _nearAt;
    private Task _walk;
    // (trail_hop, the way out of the nether only) the later point walked to in place of _next, -1 for none; not nearer it in HOP_STUCK
    // ticks and the walk goes on with _next, no miss, and that point is hopped to no more (HOP_STUCK: a hop is 32 steps at most)
    static final long HOP_STUCK = 200;
    private int _hop = -1;
    private int _hopFrom = -1;
    private int _hops;
    private int _hopSaves;
    private int _hopGain;
    private final java.util.Set<Integer> _hopNot = new java.util.HashSet<>();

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

    public boolean wardenAhead() {
        return _warden;
    }

    // the cells still to walk, newest first, count at most
    public List<int[]> ahead(int count) {
        int from = Math.min(Math.max(0, _next), _way.size());
        return _way.subList(from, Math.min(_way.size(), from + count));
    }

    // the cells of the way still to go
    public int left() {
        return Math.max(0, _way.size() - _next);
    }

    // (trail_hop) the hops reached and the blocks they saved, for the walk's last line
    public String hops() {
        return _hops + " hops, " + _hopSaves + " blocks saved, " + _hopNot.size() + " not reached";
    }

    // one look at a time: at a point due that no look was made for yet
    private void lookForHop(AltoClef mod, BlockPos feet) {
        if (_next == _hopFrom || !_tag.equals("way_out_trail") || !adris.altoclef.util.helpers.TrailHop.on() || !mod.getPlayer().onGround()) return;
        _hopFrom = _next;
        var cells = baritone.pathing.movement.CliffAvoidance.of(new baritone.utils.BlockStateInterface(mod.getClientBaritone().getPlayerContext(), true));
        var level = mod.getWorld();
        var hop = adris.altoclef.util.helpers.TrailHop.find(cells, (x, y, z) -> {
            BlockPos floor = new BlockPos(x, y, z);
            var state = level.getBlockState(floor);
            if (state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || state.getCollisionShape(level, floor).isEmpty()) {
                return adris.altoclef.util.helpers.TrailHop.Floor.NONE;
            }
            return baritone.pathing.movement.CliffAvoidance.onFortressBricks(state) ? adris.altoclef.util.helpers.TrailHop.Floor.BRICK
                    : adris.altoclef.util.helpers.TrailHop.Floor.FIRM;
        }, _way, _next, _hopNot, feet.getX(), feet.getY(), feet.getZ());
        if (hop == null) return;
        _hop = hop.to();
        _hopGain = hop.saves();
        Debug.logInternal("way back: a hop from " + feet.toShortString() + " over " + (_hop - _next) + " cells, " + _hopGain + " blocks shorter ("
                + _tag + ", trail_hop)");
    }

    @Override
    protected void onStart(AltoClef mod) {
        _target = null;
        _hop = -1;
        _hopFrom = -1;
    }

    @Override
    protected Task onTick(AltoClef mod) {
        if (_failed || _next >= _way.size()) return null;
        long now = mod.getWorld().getGameTime();
        BlockPos feet = mod.getPlayer().blockPosition();
        // the farthest cell along the way the feet are at already
        for (int i = _way.size() - 1; i >= _next; i--) {
            if (at(feet, _way.get(i))) {
                if (_hop >= 0 && i >= _hop) {
                    _hops++;
                    _hopSaves += _hopGain;
                }
                if (i >= _hop) _hop = -1;
                _next = i + 1;
                _misses = 0;
                break;
            }
        }
        if (_next >= _way.size()) return null;
        // (the ways home alone: the others are for a buddy with no pickaxe, that has no other way up)
        int[] there = _tag.startsWith("home_") ? adris.altoclef.util.helpers.WardenSpot.closes(_way, _next,
                adris.altoclef.util.helpers.WardenSpot.TRAIL_AHEAD, mod.getPlayer()) : null;
        if (there != null) {
            Debug.logInternal("way back: a warden was seen by the way at " + there[0] + ", " + there[1] + ", " + there[2] + ", from "
                    + feet.toShortString() + " the way back is given up, " + left() + " cells left (" + _tag + ", warden_trail)");
            _failed = _warden = true;
            return null;
        }
        if (_hop < 0) lookForHop(mod, feet);
        int[] c = _way.get(_hop >= 0 ? _hop : _next);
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
        if (_hop >= 0) {
            if (now >= _since && now - _nearAt <= HOP_STUCK) {
                setDebugState("Back the way came, a hop, " + left() + " cells to go");
                return _walk;
            }
            Debug.logInternal("way back: the hop to " + cell.toShortString() + " not reached, " + Math.round(off) + " blocks off: on with the cell due ("
                    + _tag + ", trail_hop)");
            _hopNot.add(_hop);
            _hop = -1;
            _target = null;
            return null;
        }
        if (missed(now, _since, _nearAt, Tuning.get("trail_near_clock", 1.0) >= 0.5)) {
            _misses++;
            Debug.logInternal("way back: the cell " + cell.toShortString() + " not reached in " + Math.max(0, now - _since) / 20 + " s, "
                    + Math.round(off) + " blocks off, "
                    + (_misses >= MISSES ? MISSES + " in a row, the way back given up" : "the one before it") + " (" + _tag + ")");
            _next = after(_way, _next);
            _target = null;
            // (the last cell itself not reached is no walk done: it said 'at the portal's end' 23 blocks off it)
            if (_misses >= MISSES || _next >= _way.size()) _failed = true;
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
