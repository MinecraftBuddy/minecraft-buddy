package adris.altoclef.util.helpers;

// (Tuning debris_tunnel, on since 2 Jan 2027: 12 of 12 orders home against 7 without) ancient debris is dug for: a stair down to y 15 and a straight tunnel
// there. debris never generates touching air, so a walk over the nether's ground finds only what lies against lava
// (realfort-wide7 r115: 36 of 40 minutes walked, never under y 37). the debris the tunnel opens touches air and is the mine
// task's target like any other ore. the line is the order's, not the task's: each ore, fight or meal ends the wander, and a new
// one goes on with this tunnel instead of a stair of its own
public final class DebrisLine {

    public static final String SWITCH = "debris_tunnel";
    // the feet's height: debris peaks at 16, and a tunnel at 15 or 16 opens the most of it
    public static final int Y = 15;
    // the tunnel is left this far off its height (a way round through a cave, a fall): back to it by a stair
    static final int OFF = 3;
    static final int STAIR = 8;
    static final int LEG = 24;
    static final int SIDE = 3;
    // no nearer to the leg's end for this long: shut
    static final long STUCK_TICKS = 200;
    // no way at all from here: the wander for a while, then again from where that led
    static final long REST_TICKS = 600;
    static final long FRESH_TICKS = 20;
    // further than this from the leg (a fight's run): a new leg from here, the heading kept
    static final int AWAY = 40;
    static final int SHUT_KEPT = 32;
    // what an old tunnel's stretch of four weighs against a heading, beside lava over the tunnel (1) and at its height (4)
    static final int OLD_TUNNEL = 4;
    // an opened face can show a hidden block's fake until the server puts it right
    public static final long REVEAL_TICKS = 5;

    public enum Cell { SOLID, OPEN, LAVA, UNKNOWN }

    public interface Cells {
        Cell at(int x, int y, int z);
    }

    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DZ = {0, 1, 0, -1};

    public static final DebrisLine ORDER = new DebrisLine();

    private int _h = -1;
    private int[] _target;
    private int _way;
    private double _best;
    private long _ticks, _bestAt, _restUntil;
    private long _last = Long.MIN_VALUE;
    private int _legs;
    private String _log;
    // the ends that were not reached
    private final java.util.List<int[]> _shut = new java.util.ArrayList<>();
    // (Tuning debris_fresh_line, 2 Jan 2027, on) where this order's tunnel has been, in columns of four. two quarter turns the same way led
    // back beside it, the path took the old tunnel itself and 350 blocks went by with no new rock (realfort-steen23-puin-proef r1):
    // a leg along it comes after every other way
    private final java.util.Set<Long> _been = new java.util.HashSet<>();
    private final java.util.Map<Long, Long> _seen = new java.util.HashMap<>();

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    /** One tick of the wander with the feet at x, y, z: the cell to dig to, or null for the plain wander. */
    public int[] tick(long now, int x, int y, int z, Cells cells) {
        // (only time spent at it counts, over all its restarts)
        if (_last != Long.MIN_VALUE && now > _last && now - _last <= FRESH_TICKS) _ticks += now - _last;
        _last = now;
        if (_target == null) {
            if (_ticks < _restUntil) return null;
            if (_h < 0) _h = drySide(x, z, cells);
            return leg(x, y, z, 0, cells, "begun");
        }
        if (Math.abs(y - Y) <= OFF) _been.add(column(x >> 2, z >> 2));
        double left = Math.abs(_target[0] - x) + Math.abs(_target[1] - y) + Math.abs(_target[2] - z);
        if (left <= 1) return leg(x, y, z, 0, cells, "dug");
        // (the way round a shut leg led up and off it, and the stair back down ended before the same leg, ten times over in two
        // minutes: realfort-puin-proef r2)
        if (left > AWAY) {
            shut();
            return leg(x, y, z, 0, cells, "far off the last one");
        }
        if (left < _best) {
            _best = left;
            _bestAt = _ticks;
        }
        if (_ticks - _bestAt >= STUCK_TICKS) {
            shut();
            return leg(x, y, z, _way + 1, cells, "the last one shut with " + (int) left + " to go");
        }
        return _target;
    }

    private void shut() {
        _shut.add(new int[]{_target[0], _target[2]});
        if (_shut.size() > SHUT_KEPT) _shut.remove(0);
    }

    // an end that was shut, or one beside it
    private boolean wasShut(int[] t) {
        for (int[] s : _shut) {
            if (Math.abs(s[0] - t[0]) < SIDE && Math.abs(s[1] - t[2]) < SIDE) return true;
        }
        return false;
    }

    // the ways a leg is tried: straight on, a step aside to either hand and on, a quarter turn to either hand; never back
    private int[] leg(int x, int y, int z, int way, Cells cells, String why) {
        boolean fresh = Tuning.get("debris_fresh_line", 0) > 0;
        boolean old = false;
        for (int i = way; i < (fresh ? 10 : 5); i++) {
            int w = i % 5;
            // the second round: one along the old tunnel, for want of another
            if (i >= 5 && (!old || w < way)) continue;
            int h = w == 3 ? _h + 1 & 3 : w == 4 ? _h + 3 & 3 : _h;
            int side = w == 1 ? SIDE : w == 2 ? -SIDE : 0;
            int[] t = end(x, y, z, h, side, cells);
            if (t == null || wasShut(t)) continue;
            if (fresh && i < 5 && along(x - DZ[h] * side, z + DX[h] * side, h)) {
                old = true;
                continue;
            }
            _h = h;
            _way = w < 3 ? w : 0;
            _target = t;
            _best = Double.MAX_VALUE;
            _bestAt = _ticks;
            _legs++;
            _log = "debris tunnel: leg " + _legs + " from " + x + "," + y + "," + z + " to " + t[0] + "," + t[1] + "," + t[2] + ", " + why
                    + (w == 0 ? "" : w < 3 ? ", a step aside" : ", a quarter turn")
                    + (old ? i < 5 ? ", off the old tunnel" : ", along the old tunnel" : "") + " (debris_tunnel)";
            return t;
        }
        _target = null;
        _h = -1;
        _restUntil = _ticks + REST_TICKS;
        _shut.clear();
        _log = "debris tunnel: no leg from " + x + "," + y + "," + z + ", " + why + ": the wander for " + REST_TICKS / 20 + " s (debris_tunnel)";
        return null;
    }

    private static long column(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xffffffffL);
    }

    // most of the way from 12 to 40 blocks on lies within about ten of where the tunnel has been. one it only crosses is not
    private boolean along(int x, int z, int h) {
        int near = 0;
        for (int d = 12; d <= 40; d += 4) {
            int cx = x + DX[h] * d >> 2, cz = z + DZ[h] * d >> 2;
            boolean hit = false;
            for (int i = -2; i <= 2 && !hit; i++) {
                for (int j = -2; j <= 2 && !hit; j++) hit = _been.contains(column(cx + i, cz + j));
            }
            if (hit) near++;
        }
        return near >= 6;
    }

    // where a leg this way ends, or null: eight on and eight down above the tunnel's height, else the longest of 24 to 8 on at it
    private static int[] end(int x, int y, int z, int h, int side, Cells cells) {
        int sx = -DZ[h] * side, sz = DX[h] * side;
        if (Math.abs(y - Y) > OFF) {
            int tx = x + DX[h] * STAIR + sx, tz = z + DZ[h] * STAIR + sz;
            int ty = y > Y ? Math.max(Y, y - STAIR) : Math.min(Y, y + STAIR);
            // over a cave: its floor
            while (ty > Y && cells.at(tx, ty, tz) == Cell.OPEN && cells.at(tx, ty - 1, tz) == Cell.OPEN) ty--;
            return dry(tx, ty, tz, cells) ? new int[]{tx, ty, tz} : null;
        }
        for (int l = LEG; l >= STAIR; l -= 4) {
            int tx = x + DX[h] * l + sx, tz = z + DZ[h] * l + sz;
            if (dry(tx, Y, tz, cells)) return new int[]{tx, Y, tz};
        }
        return null;
    }

    // feet and head, and every cell round the two, known and no lava; something under the feet
    private static boolean dry(int x, int y, int z, Cells cells) {
        for (int dy = -1; dy <= 2; dy++) {
            if (bad(cells.at(x, y + dy, z))) return false;
        }
        for (int i = 0; i < 4; i++) {
            if (bad(cells.at(x + DX[i], y, z + DZ[i])) || bad(cells.at(x + DX[i], y + 1, z + DZ[i]))) return false;
        }
        return cells.at(x, y - 1, z) == Cell.SOLID;
    }

    private static boolean bad(Cell c) {
        return c == Cell.LAVA || c == Cell.UNKNOWN;
    }

    // the heading with the least lava at the tunnel's height and over it, 48 blocks out: under land, not under the sea's deeps. and
    // not along a tunnel of an order before, whose walls are emptied
    private static int drySide(int x, int z, Cells cells) {
        int best = 0, least = Integer.MAX_VALUE;
        for (int h = 0; h < 4; h++) {
            int lava = 0;
            for (int d = 4; d <= 48; d += 4) {
                if (dug(x + DX[h] * d, z + DZ[h] * d, h, cells)) lava += OLD_TUNNEL;
                for (int y = Y - 1; y <= Y + 21; y += 2) {
                    Cell c = cells.at(x + DX[h] * d, y, z + DZ[h] * d);
                    if (c == Cell.LAVA) lava += y <= Y + 5 ? 4 : 1;
                    else if (c == Cell.UNKNOWN) lava++;
                }
            }
            if (lava < least) {
                least = lava;
                best = h;
            }
        }
        return best;
    }

    // open at the tunnel's height within three to either side, under a roof two up
    private static boolean dug(int x, int z, int h, Cells cells) {
        for (int s = -3; s <= 3; s++) {
            int cx = x - DZ[h] * s, cz = z + DX[h] * s;
            if (cells.at(cx, Y, cz) == Cell.OPEN && cells.at(cx, Y + 1, cz) == Cell.OPEN && cells.at(cx, Y + 2, cz) == Cell.SOLID) return true;
        }
        return false;
    }

    /** A debris with an open face, seen now: true once it has been seen that long that it is no fake about to go. */
    public boolean settled(long pos, long now) {
        if (_seen.size() > 512) _seen.clear();
        Long since = _seen.putIfAbsent(pos, now);
        return since != null && now - since >= REVEAL_TICKS;
    }

    /** What the last step has to say, once. */
    public String log() {
        String l = _log;
        _log = null;
        return l;
    }

    public void reset() {
        _h = -1;
        _target = null;
        _way = 0;
        _ticks = 0;
        _bestAt = 0;
        _restUntil = 0;
        _last = Long.MIN_VALUE;
        _legs = 0;
        _shut.clear();
        _been.clear();
        _log = null;
        _seen.clear();
    }

    public static void orderStart() {
        ORDER.reset();
    }
}
