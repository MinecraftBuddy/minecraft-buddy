package adris.altoclef.util.helpers;

// (Tuning boat_board_pace, a fix of 28 Dec 2026, on) how long the client's last ticks took together. after a freeze the game catches up
// with ticks a few ms apart; once the freeze itself is out of the last fifty and the quick ones are not, those fifty took less
// than their 2.5 s. a server's timer check (Vulcan's Timer A) that measures fifty movement packets keeps that sample through a
// boat ride begun just then and flags it about twice a second to the landing: 18 of 5445 rides in a week, 811 flags, eleven
// times all other checks together. counted on every client tick, whatever the autopilot does: a freeze before the boat trip
// began was the one that did it in 12 of the 18. (31 Dec 2026) the ticks from the click to the ride's first are not always the
// same few: counted as six, two quick ticks just outside the window were in the server's sample at four (a ride flagged at
// 106.6% after its wait), so every number up to six has to be fine
public final class TickPace {
    // the packets a sample holds, the most ticks from the click on the boat to the first of the ride, and the least the sample's time
    // may be: 2.5 s is a player's, 2.38 s (105%) the check's limit
    static final int SAMPLE = 50, AHEAD = 6;
    static final long TICK_NANOS = 50_000_000L, LEAST_NANOS = 2_420_000_000L;

    private static final TickPace CLIENT = new TickPace();

    private final long[] _at = new long[SAMPLE + 1];
    private long _ticks;

    TickPace() {
    }

    public static boolean on() {
        return Tuning.get("boat_board_pace", 0) > 0;
    }

    // every client tick, once
    public static void clientTick() {
        CLIENT.tick(System.nanoTime());
    }

    // a boat boarded now would start its ride on quick ticks
    public static boolean tooQuick() {
        return CLIENT.quick();
    }

    void tick(long now) {
        _at[(int) (_ticks++ % _at.length)] = now;
    }

    // the last ticks and the next few, those counted at 50 ms, took less than LEAST_NANOS. false before there are enough
    boolean quick() {
        return least() < LEAST_NANOS;
    }

    // the least time a sample of fifty can hold with none to AHEAD of its ticks still to come. a player's before there are enough
    long least() {
        long least = SAMPLE * TICK_NANOS;
        if (_ticks < _at.length) return least;
        long last = _at[(int) ((_ticks - 1) % _at.length)];
        for (int ahead = 0; ahead <= AHEAD; ahead++) {
            long first = _at[(int) ((_ticks - 1 - (SAMPLE - ahead)) % _at.length)];
            least = Math.min(least, last - first + ahead * TICK_NANOS);
        }
        return least;
    }

    // for the log line of a boarding: a flagged ride then shows what was measured
    public static long leastMillis() {
        return CLIENT.least() / 1_000_000L;
    }
}
