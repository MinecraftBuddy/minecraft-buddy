package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.Map;

// (Tuning edge_wait_ban, a fault fix of 26 Dec 2026, on) the stand on an edge or over lava for a foe that never comes. the three
// seconds of "On an edge, letting it come" end in a walk to the foe, which lava under the buddy's feet stops a tick later, and so
// on: 16 minutes on one cell for a magma cube below (realfort-afschudden.B run 55, a stall). the ticks of such a stand are counted
// per foe, whatever the plan says; at CAP the foe is let go (BanPolicy.edgeWait) until it hits us. pure, the caller asks the world
public final class EdgeWait {
    // thirty seconds
    public static final int CAP = 600;
    // a step this far from where the stand began is a walk, and the count starts over
    static final int STAND = 3;
    // out of the count for this long: a new stand
    static final int GAP = 200;

    // per foe {ticks, last seen, x, z}
    private final Map<Integer, long[]> stands = new HashMap<>();

    public static boolean on() {
        return Tuning.get("edge_wait_ban", 0) > 0;
    }

    // a tick at (x, z) with the foe out of reach; true once, on the tick it is to be let go
    public boolean waits(int id, int x, int z, long now) {
        if (stands.size() > 64) stands.clear();
        long[] s = stands.computeIfAbsent(id, k -> new long[]{0, now, x, z});
        if (now < s[1] || now - s[1] > GAP || Math.max(Math.abs(x - s[2]), Math.abs(z - s[3])) >= STAND) {
            s[0] = 0;
            s[2] = x;
            s[3] = z;
        }
        s[1] = now;
        if (++s[0] < CAP) return false;
        stands.remove(id);
        return true;
    }

    // in reach, or a blow of its own: it does come
    public void came(int id) {
        stands.remove(id);
    }

    public int size() {
        return stands.size();
    }

    public void clear() {
        stands.clear();
    }
}
