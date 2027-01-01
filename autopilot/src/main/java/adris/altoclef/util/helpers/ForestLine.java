package adris.altoclef.util.helpers;

// (Tuning forest_line, 1 Jan 2027, off until its trial) a search in the nether for a block of one of its forests: the rings for
// three minutes of wandering, then one way out, the same after every fight, shelter or meal. the rings began again round the
// buddy after each of those, so 38 minutes of walking ended 576 blocks from the portal (realfort-wide7 r103); on the saved chunks
// of fifteen bases a line with a turn sees a far forest after some 1,000 to 1,500 blocks, rings after 2,000 to 6,000
public final class ForestLine {

    public static final String SWITCH = "forest_line";
    static final long RINGS_TICKS = 3 * 1200;
    // the point the explore aims at, out of reach before the turn
    static final double AHEAD = 1024;
    static final double LEG = 900;
    // no closer along the line for this much wandering (a lava sea, a wall): the turn comes sooner
    static final long STUCK_TICKS = 3 * 1200;
    static final double GAIN = 16;
    // a start this near the portal says nothing about a way out
    static final double OUT = 48;
    // the mine task names its forest every tick it wanders
    static final long FRESH_TICKS = 20;

    public static final ForestLine ORDER = new ForestLine();

    private String _forest;
    private long _wantAt;
    private double _x0, _z0;
    private long _ticks, _last;
    private double _hx, _hz;
    private double _fromX, _fromZ;
    private double _best;
    private long _bestAt;
    private int[] _target;
    private String _log;

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    /** The mine task wanders for a block of this forest now. */
    public synchronized void want(String forest, long now, double x, double z) {
        if (!forest.equals(_forest)) {
            reset();
            _forest = forest;
            _x0 = x;
            _z0 = z;
            _last = now;
        }
        _wantAt = now;
    }

    /** One tick of the wander: the point to explore toward, or null for the rings. */
    public synchronized int[] tick(long now, double x, double z) {
        if (_forest == null || now < _wantAt || now - _wantAt > FRESH_TICKS) return null;
        // (only time spent wandering counts, over all its restarts)
        if (now > _last && now - _last <= FRESH_TICKS) _ticks += now - _last;
        _last = now;
        if (_target == null) {
            if (_ticks < RINGS_TICKS) return null;
            double dx = x - _x0, dz = z - _z0, d = Math.hypot(dx, dz);
            _hx = d < OUT ? 1 : dx / d;
            _hz = d < OUT ? 0 : dz / d;
            leg(x, z, "after " + _ticks / 1200 + " min of rings, " + (int) d + " blocks out");
            return _target;
        }
        double along = (x - _fromX) * _hx + (z - _fromZ) * _hz;
        if (along >= _best + GAIN) {
            _best = along;
            _bestAt = _ticks;
        }
        boolean far = along >= LEG;
        if (far || _ticks - _bestAt >= STUCK_TICKS) {
            double hx = _hx;
            _hx = -_hz;
            _hz = hx;
            leg(x, z, far ? "the leg walked" : "no further than " + (int) _best + " in " + STUCK_TICKS / 1200 + " min");
        }
        return _target;
    }

    private void leg(double x, double z, String why) {
        _fromX = x;
        _fromZ = z;
        _best = 0;
        _bestAt = _ticks;
        _target = new int[]{(int) Math.round(x + _hx * AHEAD), (int) Math.round(z + _hz * AHEAD)};
        _log = "forest line: for a " + _forest + " forest from " + (int) x + "," + (int) z + " toward " + _target[0] + "," + _target[1]
                + ", " + why + " (forest_line)";
    }

    /** What the last step has to say, once. */
    public synchronized String log() {
        String l = _log;
        _log = null;
        return l;
    }

    public synchronized void reset() {
        _forest = null;
        _ticks = 0;
        _target = null;
        _log = null;
    }

    public static void orderStart() {
        ORDER.reset();
    }
}
