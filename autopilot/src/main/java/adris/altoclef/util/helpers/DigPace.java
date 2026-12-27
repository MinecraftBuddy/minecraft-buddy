package adris.altoclef.util.helpers;

// (Tuning dig_wall_pace, on; a fault fix of 16 Dec 2026, steering 243) a dig on the wall clock. Baritone's BlockBreakHelper paces
// a dig in client ticks; with the game drawing about ten frames a second the ticks run in pairs, and in bursts after a slow
// frame. A dig whose start went out late then caught up in a burst, and its finish reached the server 100 to 200 ms before the
// tool's time on the wall clock: Vulcan's Fast Break A, 21 flags in 15 runs since 10 Dec (tuff with a diamond pickaxe 131 to 148
// ms early, sand and dirt by hand up to 202), never under 125. Where Paper's own clock held the early finish for a delayed
// break, the block came back, the dig started again and the server broke it a few ms after that start (the same check, 500 to
// 875 ms early, on the rig and on a real client), and a jump into the head room just dug was snapped back to its take-off
// (Step C). So a damage tick of a dig waits while it would run more than SLACK_MS ahead of the wall clock since the dig's
// start: a dig that keeps pace (pairs of ticks at ten frames) never waits; one whose start was late waits up to a frame.
public final class DigPace {
    public static final String SWITCH = "dig_wall_pace";
    public static final long TICK_MS = 50;
    public static final long SLACK_MS = 75;

    // (27 Dec 2026, a fault fix) the second damage tick, which ends a dig of two (netherrack and nylium with a diamond pickaxe), waits till this
    // long after the start: with start and finish inside one server tick (50 ms) the server counts 0.67 of the 0.7 it wants, holds the break
    // and the client puts the block back into the jump begun into its cell: Step C, four times in six hours, breaks 27 to 32 ms after the start
    // (one up to 90). ticks in pairs have 100 ms there
    public static final long SECOND_MS = 60;

    private DigPace() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // whether damage tick number `tick` (1 for the first tick after the start) waits, `elapsedNanos` after the dig's start
    public static boolean early(long elapsedNanos, int tick) {
        if (tick == 2 && elapsedNanos < SECOND_MS * 1_000_000L) return true;
        return tick * TICK_MS * 1_000_000L - elapsedNanos > SLACK_MS * 1_000_000L;
    }
}
