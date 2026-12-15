package adris.altoclef.util.helpers;

// (Tuning slime_hunt_giveup, a fix of 7 Dec 2026, on; read by the buddy, Alto.slimeHuntGaveUp) the slime hunt's dry clock. A
// slime ball order has no end of its own: the hunt mines below y 40 and chases a slime that comes within reach, for as long
// as it takes. From a base, 13 of 14 slime ball orders mined 40 game minutes with no slime within reach until the rig stopped
// them (cascade, 7 Dec 2026 09:05-15:00), and 140 of 151 such stalls since 1 Dec never killed a slime. So the hunt counts its
// own time with no slime in reach and no slime ball gained; at DRY_TICKS the buddy gives a slime ball order up alive with that
// reason, as the creeper hunt's dry clock does for gunpowder. The clock runs only while the hunt's task ticks: a meal, a fight
// or the night's hole in between stops it, and a tick after a gap counts as at most GAP_TICKS.
public final class SlimeHunt {
    public static final String SWITCH = "slime_hunt_giveup";
    // twenty game minutes of the hunt with nothing: the stalls' forty halved, and far past the passes' first slime
    public static final long DRY_TICKS = 20L * 60 * 20;
    public static final long GAP_TICKS = 20;

    private SlimeHunt() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // the order's hunt, begun anew at every order's start (RunMemory.orderStart)
    public static final Order ORDER = new Order();

    public static void orderStart() {
        ORDER.reset();
    }

    // why the order gives up after `dry` ticks of the hunt with nothing, or null
    public static String giveUpWhy(long dry) {
        return dry >= DRY_TICKS ? DRY_TICKS / 1200 + " game minutes of the slime hunt with no slime in reach" : null;
    }

    public static final class Order {
        private long _dry;
        private long _last = Long.MIN_VALUE;
        private int _balls = -1;
        private boolean _said;

        public void reset() {
            _dry = 0;
            _last = Long.MIN_VALUE;
            _balls = -1;
            _said = false;
        }

        // a tick of the hunt at game time `now`: `inReach` a slime within the chase's range (the chase holds the wheel), `balls`
        // the slime balls in the bag. Either starts the clock again; otherwise the time since the hunt's last tick, at most
        // GAP_TICKS, is added. True once, on the tick the clock first reaches DRY_TICKS (for one log line)
        public boolean tick(long now, boolean inReach, int balls) {
            long step = _last == Long.MIN_VALUE ? 0 : Math.max(0, Math.min(GAP_TICKS, now - _last));
            _last = now;
            boolean gained = balls > _balls;
            if (gained) _balls = balls;
            if (inReach || gained) {
                _dry = 0;
                return false;
            }
            _dry += step;
            if (_dry >= DRY_TICKS && !_said) {
                _said = true;
                return true;
            }
            return false;
        }

        public long dry() {
            return _dry;
        }
    }
}
