package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

// (Tuning rim_chain_let_go, a fault fix of 1 Jan 2027, on) a row of fights on a rim with magma cubes that hang out of reach below the
// edge. each cube has its own limit, and the next one was taken the same second: ten fights and four minutes on one spot with no blow
// either way. two such fights in a row with no blow let go of every cube down there at once, and the route walks on. whether a cube could
// reach us is no part of it: a size 2 one can from three below, so the evidence is the time without a blow. pure
public final class RimChain {

    // fights that end as a stall this near the first one's spot, each begun this soon after the last, are one row
    static final double FLAT = 3;
    static final double HIGH = 2;
    static final long NEXT = 100;
    static final int STALLS = 2;
    // let go: a magma cube this near and this much lower; taken up again once it has been up with us for this long
    static final double NEAR = 6;
    static final double LOWER = 1.5;
    static final double UP = 1;
    static final long UP_TICKS = 20;

    private int stalls;
    private double x, y, z;
    private long since;
    private long endedAt;
    private final Map<Integer, Long> let = new HashMap<>();

    public static boolean on() {
        return Tuning.get("rim_chain_let_go", 0) > 0;
    }

    public void reset() {
        stalls = 0;
        let.clear();
    }

    // a blow given, taken or blocked, or a cube killed: the fights get somewhere
    public void blow() {
        stalls = 0;
    }

    // a rim fight begun at began ended as a stall here: true once the row is long enough
    public boolean stalled(long began, long now, double px, double py, double pz) {
        if (stalls > 0 && (Math.hypot(px - x, pz - z) > FLAT || Math.abs(py - y) > HIGH || began - endedAt > NEXT || now < endedAt)) stalls = 0;
        if (stalls == 0) {
            x = px;
            y = py;
            z = pz;
            since = began;
        }
        stalls++;
        endedAt = now;
        return stalls >= STALLS;
    }

    public int stalls() {
        return stalls;
    }

    // ticks the row lasts so far
    public long lasted(long now) {
        return now - since;
    }

    // a cube flat blocks beside us and lower blocks below our feet, its last blow sinceHit ticks ago, goes with the row
    public boolean goes(double flat, double lower, long sinceHit, long now) {
        return flat <= NEAR && lower >= LOWER && sinceHit > now - since;
    }

    public void letGo(int id) {
        let.put(id, -1L);
    }

    // this tick's height of a cube let go: true once it has been up with us long enough, and then it counts again
    public boolean climbedUp(int id, double lower, long now) {
        Long at = let.get(id);
        if (at == null) return false;
        if (lower >= UP) {
            if (at >= 0) let.put(id, -1L);
            return false;
        }
        if (at < 0 || at > now) {
            let.put(id, now);
            return false;
        }
        if (now - at < UP_TICKS) return false;
        let.remove(id);
        return true;
    }

    public boolean holdsAny() {
        return !let.isEmpty();
    }

    // those no longer written off anywhere are forgotten
    public void keep(java.util.Set<Integer> ids) {
        for (Iterator<Integer> i = let.keySet().iterator(); i.hasNext(); ) if (!ids.contains(i.next())) i.remove();
    }
}
