package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;

// (Tuning sea_stuck_retreat, a fix of 29 Nov 2026, on) a task that stands over the lava sea (with sea_stuck_deep: or over a
// drop of DEEP or more) with no way on: STUCK_TICKS with
// the feet over the sea the whole time and FAILS empty searches within the last STUCK_TICKS, whichever task asked for them.
// the blaze camp's walk to a spawner across the deltas' lava sea and then the fortress search bridged out to the tip of the
// buddy's own cobblestone bridge and found no way on: 38 "No path found" in four minutes, each one's wander walking a few
// blocks back and the next search out again; the wander's own walk back (RimRetreat, rim_trail_back) began and was cut off
// with the wander two seconds later, and a ghast's ball put the buddy 38 blocks down into the lava (realfort-t1-kamp-proef
// run 3; realfort-t1b run 48 the same spot). his rule 55: never stand where a hit can throw the buddy into lava. with it on
// the survival chain urges the walk back to firm ground (RimRetreat) over whatever task holds the path. pure: the caller
// hands in the clock, whether the feet are over the sea, and baritone's count of empty searches
public final class SeaStuck {
    // ten seconds over the sea, and that many empty searches in the last ten seconds
    public static final int STUCK_TICKS = 200;
    public static final int FAILS = 3;

    private long _overSince = -1;
    private int _lastFailures = Integer.MIN_VALUE;
    // the game ticks of the last FAILS empty searches, a ring; _failCount counts all since the last start over
    private final long[] _failTimes = new long[FAILS];
    private int _failCount;

    public static boolean on() {
        return Tuning.get("sea_stuck_retreat", 0) > 0;
    }

    // (Tuning sea_stuck_deep, a fix of 29 Nov 2026, on) a stand over a drop of DEEP or more counts as one over the sea. the tip
    // of the buddy's own bridge stood 29 blocks over an island in the nether, not over lava, so the watch never fired: every
    // search failed there for minutes and a ghast's ball knocked the buddy off, and the fall killed (fortress a3). the same
    // drop as the ghast shelter's (ghast_deep_drop): a fall of more than 10 blocks takes 7 hp or more
    public static final int DEEP = 10;

    public static boolean deepOn() {
        return Tuning.get("sea_stuck_deep", 0) > 0;
    }

    // the feet (x, y, z) over the lava sea: open cells under the floor down to lava (CliffAvoidance.overSea), or so from a block
    // set on top of the floor (a step on the buddy's own bridge); with sea_stuck_deep a drop of DEEP or more under the floor
    // too (CliffAvoidance.deepUnder). fortress brick is the floor the sea is crossed on: never
    public static boolean overSea(CliffAvoidance.Cells cells, boolean fortressFloor, int x, int y, int z) {
        return overSea(cells, fortressFloor, x, y, z, deepOn());
    }

    // the same with the switch handed in. pure
    public static boolean overSea(CliffAvoidance.Cells cells, boolean fortressFloor, int x, int y, int z, boolean deep) {
        if (fortressFloor) return false;
        if (CliffAvoidance.overSea(cells, x, y, z) || CliffAvoidance.overSea(cells, x, y - 1, z)) return true;
        return deep && (CliffAvoidance.deepUnder(cells, x, y, z, DEEP) || CliffAvoidance.deepUnder(cells, x, y - 1, z, DEEP));
    }

    // once a tick: true when the buddy has stood over the sea for STUCK_TICKS and the last FAILS empty searches all came
    // within the last STUCK_TICKS and after the feet came over the sea; the watch starts over then, when the feet leave the sea,
    // and when the clock goes back (a new world)
    public boolean tick(long now, boolean overSea, int failures) {
        if (_overSince >= 0 && now < _overSince) startOver();
        if (_lastFailures != Integer.MIN_VALUE && failures > _lastFailures) {
            for (int i = 0; i < Math.min(FAILS, failures - _lastFailures); i++) {
                _failTimes[_failCount % FAILS] = now;
                _failCount++;
            }
        }
        _lastFailures = failures;
        if (!overSea) {
            startOver();
            return false;
        }
        if (_overSince < 0) _overSince = now;
        if (now - _overSince < STUCK_TICKS || _failCount < FAILS) return false;
        // the oldest of the last FAILS is the next one the ring overwrites
        long oldest = _failTimes[_failCount % FAILS];
        if (oldest < _overSince || now - oldest > STUCK_TICKS) return false;
        startOver();
        return true;
    }

    // the empty searches so far no longer count, nor the time over the sea
    public void startOver() {
        _overSince = -1;
        _failCount = 0;
    }
}
