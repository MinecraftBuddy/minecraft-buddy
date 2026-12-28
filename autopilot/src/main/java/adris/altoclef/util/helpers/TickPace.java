package adris.altoclef.util.helpers;

// (Tuning boat_board_pace, a fix of 28 Dec 2026, on) how long the client's last ticks took together. after a freeze the game catches up
// with ticks a few ms apart; once the freeze itself is out of the last fifty and the quick ones are not, those fifty took less
// than their 2.5 s. a server's timer check (Vulcan's Timer A) that measures fifty movement packets keeps that sample through a
// boat ride begun just then and flags it about twice a second to the landing: 18 of 5445 rides in a week, 811 flags, eleven
// times all other checks together. counted on every client tick, whatever the autopilot does: a freeze before the boat trip
// began was the one that did it in 12 of the 18
public final class TickPace {
    // the packets a sample holds, the ticks from the click on the boat to the first of the ride, and the least the sample's time
    // may be: 2.5 s is a player's, 2.38 s (105%) the check's limit
    static final int SAMPLE = 50, AHEAD = 6;
    static final long TICK_NANOS = 50_000_000L, LEAST_NANOS = 2_420_000_000L;

    private static final TickPace CLIENT = new TickPace();

    private final long[] _at = new long[SAMPLE - AHEAD + 1];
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
        if (_ticks < _at.length) return false;
        long last = _at[(int) ((_ticks - 1) % _at.length)], first = _at[(int) (_ticks % _at.length)];
        return last - first + AHEAD * TICK_NANOS < LEAST_NANOS;
    }
}
