package adris.altoclef.util.helpers;

// canReach's ocean rule leaves the blocks under the sea alone while we're up at the surface, so a search from a beach
// or a boat doesn't send us down through the water. "are we up at the surface" used to be y > 47 at every call, and a
// line asked every tick flips with every step across it: a path to lava under an ocean set off at 47, its first move
// took us to 48 where the lava was out and the wander took over, which took us back to 47 where it was in again. ten
// game minutes of that. so the answer only changes once we're clearly past the line, BAND blocks either side of it
public final class OceanRule {

    // "45 is roughly the ocean floor", the old comment said, and two over it
    public static final double LINE = 47;
    public static final double BAND = 2;

    // the one canReach asks, for our own feet
    public static final Latch PLAYER = new Latch();

    private OceanRule() {
    }

    // the surface answer for feet at y, given the last one (null: none yet, the plain line decides)
    public static boolean atSurface(Boolean last, double y) {
        if (last == null) return y > LINE;
        if (y > LINE + BAND) return true;
        if (y <= LINE - BAND) return false;
        return last;
    }

    // (Tuning ocean_rule_keep, a fix of 19 Nov 2026, on) the blocks the rule turned down while their chunk was loaded, kept
    // turned down KEEP_TICKS though the chunk drops out of view: the rule asks a loaded chunk only, so on a speck of sand in the
    // open sea a log under the water 147 blocks off was out with its chunk in view and in with it out, one step either way
    // over a chunk border, and the miner and the wander's crossing took turns 334 times in nine minutes (look 151)
    public static final long KEEP_TICKS = 6000;
    static final int KEEP_MAX = 4096;
    public static final Kept KEPT = new Kept();

    public static boolean keepOn() {
        return Tuning.get("ocean_rule_keep", 0) > 0;
    }

    // (Tuning ocean_rule_top, a fix of 21 Nov 2026, on) a block under the sea is out only while the feet are at or above the top of
    // the water in its column: a buddy below that water's level (a cave under the sea's level) is not up at the surface
    public static boolean topOn() {
        return Tuning.get("ocean_rule_top", 0) > 0;
    }

    // (Tuning ocean_top_band, a fix of 26 Dec 2026, on) the water's top is a line that flips too: on an iceberg the feet went from 62
    // to 61 and back, one andesite under the sea came in and went out with each step, and the miner changed blocks some 500 times
    // in ten minutes (realfort-wide5 run 92). up at the surface once at the top, and down only BAND under it. a state per top
    public static final TopLatch TOPS = new TopLatch();

    public static boolean topBandOn() {
        return Tuning.get("ocean_top_band", 0) > 0;
    }

    // last: the answer before for this top, null: none yet, the plain line decides
    public static boolean overTop(Boolean last, double y, int top) {
        if (y >= top) return true;
        return last != null && last && y >= top - BAND;
    }

    // (Tuning ocean_top_hold, a fix of 27 Dec 2026, on) a swing wider than the band flips all the same: the mine went down to 59, an
    // ore under the sea came in, its path led up over the surface and at 62 it was out again, eight ores banned one by one in four
    // minutes (realfort-ijszee3 run 4). RISES times up over the top within RISE_TICKS: over it stays for HOLD_TICKS, or until the
    // feet are HOLD_UNDER below the top, where the mine is well under way
    public static final int RISES = 3;
    public static final long RISE_TICKS = 3600;
    public static final long HOLD_TICKS = 6000;
    public static final double HOLD_UNDER = 16;

    public static boolean topHoldOn() {
        return Tuning.get("ocean_top_hold", 0) > 0;
    }

    public static final class TopLatch {
        private static final class State {
            Boolean over;
            long since = Long.MIN_VALUE;
            long held = Long.MIN_VALUE;
            int rises;
        }

        private final java.util.concurrent.ConcurrentHashMap<Integer, State> last = new java.util.concurrent.ConcurrentHashMap<>();

        public boolean over(double y, int top) {
            return over(y, top, 0, false);
        }

        public synchronized boolean over(double y, int top, long now, boolean hold) {
            State s = last.computeIfAbsent(top, k -> new State());
            // (a clock that went back: another world)
            if (s.since != Long.MIN_VALUE && now < s.since || s.held != Long.MIN_VALUE && now < s.held) {
                s.since = Long.MIN_VALUE;
                s.held = Long.MIN_VALUE;
                s.rises = 0;
            }
            if (hold && s.held != Long.MIN_VALUE) {
                if (now - s.held < HOLD_TICKS && y > top - HOLD_UNDER) return true;
                s.held = Long.MIN_VALUE;
            }
            boolean is = overTop(s.over, y, top);
            if (hold && is && Boolean.FALSE.equals(s.over)) {
                if (s.since == Long.MIN_VALUE || now - s.since > RISE_TICKS) {
                    s.since = now;
                    s.rises = 0;
                }
                if (++s.rises >= RISES) {
                    s.held = now;
                    s.since = Long.MIN_VALUE;
                    s.rises = 0;
                    adris.altoclef.Debug.logInternal("ocean rule: up over the water's top at " + top + " " + RISES
                            + " times in a row, what lies under the sea is left until the feet are " + (int) HOLD_UNDER + " under it (ocean_top_hold)");
                }
            }
            s.over = is;
            return is;
        }
    }

    public static final class Kept {
        private final java.util.concurrent.ConcurrentHashMap<Long, Long> at = new java.util.concurrent.ConcurrentHashMap<>();
        private volatile Object world;

        // the rule turned this block down now, its chunk loaded
        public void note(Object level, long pos, long now) {
            same(level);
            if (at.size() >= KEEP_MAX) at.clear();
            at.put(pos, now);
        }

        // turned down within KEEP_TICKS in this world
        public boolean recent(Object level, long pos, long now) {
            same(level);
            Long t = at.get(pos);
            return t != null && now >= t && now - t <= KEEP_TICKS;
        }

        private void same(Object level) {
            if (level != world) {
                at.clear();
                world = level;
            }
        }
    }

    public static final class Latch {
        private Boolean last;

        public boolean atSurface(double y) {
            last = OceanRule.atSurface(last, y);
            return last;
        }
    }
}
