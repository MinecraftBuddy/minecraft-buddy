package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;

/**
 * (Tuning portal_passed_try, a fix of 11 Dec 2026, on) the way home's bounded try at a last used portal the rods' exit passed
 * over. Under portal_passed_skip (10 Dec) such a portal was no way home at all and a frame was built from the bag's obsidian:
 * the rule break "a portal built while the base's stood" followed 7 of 9 exit give-ups since, against 1 of 9 before, when the
 * walk to the last used portal got home in 3.5 and 7.5 game minutes from 93 to 98 blocks off (cascade realfort-t2a r78 and
 * r145; the builds: t2b r35 and both smokes of 11 Dec). Now the way home walks at that portal first and gives it up only
 * after STALL_S with no GAIN on its best distance, or MAX_S in all; then the frame is built. The rim stall portal_passed_skip
 * was written for (realfort-t1z r115: 18 game minutes 97 blocks short of the portal) ends after STALL_S, not eighteen
 * minutes. One try a portal a run (RunMemory passed_portal_try).
 */
public final class PassedPortalTry {

    // the try's seconds with no GAIN blocks on its best distance to the portal
    public static final double STALL_S = 120;
    public static final double GAIN = 4;
    // the try's seconds in all
    public static final double MAX_S = 600;
    // a gap between two ticks of the try longer than this (a fight, a meal, a flee or the way-out trail took the wheel)
    // starts the stall clock again from where the try goes on, and its best distance too: the gain is counted from the
    // place the walk resumes at. The try's whole time still counts. (12 Dec 2026: with the best kept, a2's sea rim set it
    // at 93 blocks over the lava; after the trail failed the walk resumed 170 off on the way round and came to 117 in two
    // minutes, still judged against 93, and a frame was built while the base's portal stood: realfort-a2-proef2 r4)
    public static final long GAP_TICKS = 200;

    // a gap the walk's own retreat from the sea rim made (sea_stuck_retreat) is no fresh start: the walk went back to the same
    // rim seven times in 210 s, each retreat 8 to 15 s to firm ground 115 to 131 off, and each return to the rim's 88 counted
    // as a gain from the reset best, so the stall clock never ran and only the cap ended the try (realfort-a2-proef3 r2, 12
    // Dec 2026). A gap in which the way-out trail began, or that a fight, a meal or a shelter took, still starts afresh
    private static long _retreatAt = -1;
    private static long _trailAt = -1;

    // the sea-stuck retreat began at game tick now (WorldSurvivalChain)
    public static synchronized void retreated(long now) {
        _retreatAt = now;
    }

    // the way-out trail began at game tick now (WorldSurvivalChain)
    public static synchronized void trailed(long now) {
        _trailAt = now;
    }

    // a gap from tick last to tick now starts the try's measure afresh: not when the walk's own retreat began in it and no
    // trail did. pure
    public static boolean freshAfterGap(long last, long now, long retreatAt, long trailAt) {
        if (now - last <= GAP_TICKS) return false;
        boolean retreat = retreatAt > last && retreatAt <= now;
        boolean trail = trailAt > last && trailAt <= now;
        return trail || !retreat;
    }

    private static BlockPos _for;
    private static long _startedAt = -1;
    private static long _lastTick = -1;
    private static double _best;
    private static long _bestAt;
    private static final java.util.Set<BlockPos> _givenUp = new java.util.HashSet<>();

    private PassedPortalTry() {
    }

    public static boolean on() {
        return Tuning.get("portal_passed_try", 0) > 0;
    }

    // whether the try goes on at game tick now: STALL_S not yet past since its best, MAX_S not yet past since it began. pure
    public static boolean goesOn(long startedAt, long bestAt, long now) {
        return now - bestAt < Math.round(STALL_S * 20) && now - startedAt < Math.round(MAX_S * 20);
    }

    // one tick of the way home at the passed-over portal, d blocks off at game tick now: true while the walk at it goes on,
    // false once the try gave it up (said once through `say`), and for every later tick of the run
    public static synchronized boolean walk(BlockPos portal, double d, long now, java.util.function.Consumer<String> say) {
        BlockPos p = portal.immutable();
        if (_givenUp.contains(p)) return false;
        if (!p.equals(_for) || _startedAt < 0 || now < _lastTick) {
            _for = p;
            _startedAt = now;
            _best = d;
            _bestAt = now;
            _lastTick = now;
            say.accept("portal: the last used portal at " + p.toShortString() + " was passed over by the exit; the way home walks at it first, "
                    + Math.round(d) + " blocks off (portal_passed_try)");
            return true;
        }
        if (freshAfterGap(_lastTick, now, _retreatAt, _trailAt)) {
            _best = d;
            _bestAt = now;
        }
        _lastTick = now;
        if (d <= _best - GAIN) {
            _best = d;
            _bestAt = now;
        }
        if (goesOn(_startedAt, _bestAt, now)) return true;
        _givenUp.add(p);
        say.accept("portal: the walk at the passed-over portal at " + p.toShortString() + " came no closer than " + Math.round(_best)
                + " blocks in " + Math.round((now - _bestAt) / 20.0) + " s (" + Math.round((now - _startedAt) / 20.0)
                + " s in all): not the way home, the frame from the bag (portal_passed_try)");
        return false;
    }

    // the try under way at game tick now: its last tick within GAP_TICKS, not given up
    public static synchronized boolean underWay(long now) {
        return _for != null && _startedAt >= 0 && !_givenUp.contains(_for) && now >= _lastTick && now - _lastTick <= GAP_TICKS;
    }

    public static synchronized int size() {
        return _givenUp.size() + (_for != null ? 1 : 0);
    }

    public static synchronized void forget() {
        _for = null;
        _startedAt = -1;
        _lastTick = -1;
        _retreatAt = -1;
        _trailAt = -1;
        _givenUp.clear();
    }
}
