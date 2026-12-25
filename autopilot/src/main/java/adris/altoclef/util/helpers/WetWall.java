package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.Map;

// (Tuning wet_wall_ban, a fault fix of 25 Dec 2026, on) a foe behind a block the buddy does not dig because water lies by it: the walk to
// it succeeds (its goal is met through the wall), the dig is refused, and no clock saw it, since each small step along the wall
// started them over. the buddy walked up and down its own tunnel for 20 minutes after three skeletons in an underground lake. the
// ticks with such a wall in the way are counted per foe, small steps or not; at CAP the foe is let go (BanPolicy.wetWall) and the
// hunt takes another or searches on. pure, the caller asks the world
public final class WetWall {
    // ten seconds in reach with that wall between
    public static final int CAP = 200;
    // not seen behind its wall for this long: a different chase
    static final int GAP = 1200;

    // per foe {ticks, last seen}: the hunt goes from one foe to the next and back, and the task is built anew each time
    private final Map<Integer, long[]> waits = new HashMap<>();

    public static boolean on() {
        return Tuning.get("wet_wall_ban", 0) > 0;
    }

    // a tick with the wall in the way; true once, on the tick the foe is to be let go
    public boolean behind(int id, long now) {
        if (waits.size() > 64) waits.clear();
        long[] w = waits.computeIfAbsent(id, k -> new long[]{0, now});
        if (now < w[1] || now - w[1] > GAP) w[0] = 0;
        w[1] = now;
        if (++w[0] < CAP) return false;
        waits.remove(id);
        return true;
    }

    // a clear line to it within reach: it can be hit after all
    public void open(int id) {
        waits.remove(id);
    }

    public int size() {
        return waits.size();
    }

    public void clear() {
        waits.clear();
    }
}
