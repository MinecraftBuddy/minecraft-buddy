package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.Deque;

// (Tuning sea_stuck_drop_chunk, a fix of 30 Nov 2026, on) the sea-stuck walk back (SeaStuck) had no memory: the fortress
// search's partial path to one far chunk ended on the tip of the buddy's own one-block bridge every time, the searches found
// no way on from there, the walk back went to firm ground, and the search took the same chunk again: 52 walks back from the
// same tip in 21 minutes, alive and going nowhere (realfort-t1-1775-proef run 10 on fortress b6; the fortress lay 264 blocks
// the other way). so a walk back that starts within one block of where an earlier one started, within WINDOW_TICKS, is a
// repeat, and the chunk the search heads for is dropped (ChunkUnreachable), and with it the search it belongs to and that
// search's chunks (ChunkSearchTask.dropIfOutOfReach): the explore task counts the search exhausted and wanders on, as
// camp_stall drops a spawner. pure: the caller hands in the clock and the cell
public final class SeaStuckRepeat {
    // ten game minutes: the loop of the read came back every 24 seconds or so
    public static final long WINDOW_TICKS = 12000;
    // the cells kept: the last walks back
    public static final int KEEP = 8;

    private record Start(long at, int x, int y, int z) {
    }

    private final Deque<Start> _starts = new ArrayDeque<>();

    public static boolean on() {
        return Tuning.get("sea_stuck_drop_chunk", 0) > 0;
    }

    // a walk back starts at (x, y, z) at tick now: true when an earlier one within WINDOW_TICKS started within one block (x, z)
    // and one block of height. a clock gone back (a new world) forgets every start
    public boolean start(long now, int x, int y, int z) {
        if (!_starts.isEmpty() && now < _starts.peekLast().at()) _starts.clear();
        _starts.removeIf(s -> now - s.at() > WINDOW_TICKS);
        boolean repeat = false;
        for (Start s : _starts) {
            if (Math.abs(s.x() - x) <= 1 && Math.abs(s.z() - z) <= 1 && Math.abs(s.y() - y) <= 1) {
                repeat = true;
                break;
            }
        }
        _starts.addLast(new Start(now, x, y, z));
        while (_starts.size() > KEEP) _starts.removeFirst();
        return repeat;
    }

    public void forget() {
        _starts.clear();
    }
}
