package adris.altoclef.util.helpers;

// (the buddy's fork, Tuning run_wet_clean, a fault fix of 23 Dec 2026, on) a run through water stops for nothing the order still had
// under way: no pause for an inventory move and no boat got out. with a drowned throwing every two seconds one run got its boat out,
// fell out of it within the second, and hung two blocks from the bank for eight seconds with a swap waiting for it to stand still:
// seven tridents and dead (herkans2 run 23). a boat it sits in already still rows. no minecraft in here: CommittedRunTask marks each
// tick of such a run, InventoryPauserProcess and BoatTrip.plan ask
public final class RunWet {
    // a mark this old (game ticks) still holds: the task ticks before or after who asks
    static final long HOLD = 3;

    private static volatile long _at = Long.MIN_VALUE / 2;

    private RunWet() {
    }

    public static void mark(long now) {
        _at = now;
    }

    private static volatile long _dashAt = Long.MIN_VALUE / 2;

    // (run_sprint_swim) the run swims by hand under water this tick: a shield up ends the sprint, and with it the swim
    public static void dash(long now) {
        _dashAt = now;
    }

    public static boolean dashing(long now) {
        return now >= _dashAt && now - _dashAt <= HOLD;
    }

    public static boolean under(long now) {
        return Tuning.get("run_wet_clean", 0) > 0 && now >= _at && now - _at <= HOLD;
    }
}
