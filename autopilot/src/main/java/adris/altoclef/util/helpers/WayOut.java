package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.List;

// (Tuning way_out_trail, 30 Nov 2026, off: the block omweg) the way the buddy walked in the nether since it came through a
// portal: a point every STEP blocks on firm ground (on the ground, not in lava, not over the lava sea), up to MAX, loops cut (a
// new point within LOOP of an older one drops every point after that one, so a hunt round a fortress leaves no detour in the
// way back). Cleared on leaving the nether. Walked back (TrailBackTask) when the way to the portal gets stuck over the sea:
// wartb6 runs 1 and 2 (box 1, 30 Nov) went round a lava sea to the fortress, and the way back bridged straight over it until
// the blocks ran out, then 87 rounds of sea_stuck_retreat in 40 minutes. A player retraces the way survived once
// (Tuning way_out_bridge, 23 Dec 2026, on) the points over the sea are kept too, marked as such (a fourth number, 1): that is the
// buddy's own bridge of the way in. Without them the trail jumped 83 blocks where the bridge lay, the walk back gave up beside its
// end and a second portal was built (realfort-dek-proef r2). A tip walked out to and back leaves nothing: loops are cut
public final class WayOut {
    static final double STEP = 6;
    static final double LOOP = 6;
    static final int MAX = 600;

    private static final List<int[]> POINTS = new ArrayList<>();
    private static boolean inNether;
    // whether the buddy is on the way to the overworld (WorldSurvivalChain says so each second)
    private static volatile boolean homeward;

    // (Tuning last_bridge_plain, a fix of 27 Dec 2026, on) on the way out this near the portal, with blocks for the way left (its
    // steps east, north and up together) and LAST_SPARE over, a placed block costs what it costs with a full bag. a bag under 64
    // doubles the price so the pathing goes round, but the way round was the whole way in: 13 blocks short of the portal with 38 in
    // the bag three searches of two seconds found nothing, and the trail walk took 7 minutes (realfort-dag25anker run 7; 12 of 150
    // exits at that fort)
    static final double LAST_NEAR = 24;
    static final int LAST_SPARE = 6;

    public static void homeward(boolean on) {
        homeward = on;
    }

    public static boolean lastBridge(int spare, int x, int y, int z) {
        if (LastCross.crossing()) return true;
        if (!homeward || Tuning.get("last_bridge_plain", 0) <= 0) return false;
        return coversLast(first(), spare, x, y, z);
    }

    // end: the portal's end of the way, null for none
    static boolean coversLast(int[] end, int spare, int x, int y, int z) {
        if (end == null) return false;
        int dx = Math.abs(end[0] - x), dy = Math.abs(end[1] - y), dz = Math.abs(end[2] - z);
        return Math.sqrt(dx * dx + dy * dy + dz * dz) <= LAST_NEAR && spare >= dx + dy + dz + LAST_SPARE;
    }

    private WayOut() {
    }

    public static boolean on() {
        return Tuning.get("way_out_trail", 0) > 0;
    }

    public static boolean bridgeOn() {
        return Tuning.get("way_out_bridge", 0) > 0;
    }

    // every tick: nether, whether the buddy is in the nether now; firm, whether the feet stand on ground there; sea, whether that
    // ground is over the lava sea or a deep drop. The first firm point after coming through is the portal's end of the way
    public static synchronized void tick(boolean nether, boolean firm, boolean sea, int x, int y, int z) {
        if (!nether) {
            if (inNether) {
                POINTS.clear();
                LastCross.forget();
            }
            inNether = false;
            homeward = false;
            return;
        }
        if (!inNether) {
            POINTS.clear();
            inNether = true;
        }
        if (firm && (!sea || bridgeOn())) note(POINTS, x, y, z, sea);
    }

    // pure, for the test: the point x y z onto the way pts (oldest first)
    static void note(List<int[]> pts, int x, int y, int z, boolean sea) {
        if (!pts.isEmpty()) {
            if (dist(pts.get(pts.size() - 1), x, y, z) < STEP) return;
            for (int i = 0; i < pts.size() - 1; i++) {
                if (dist(pts.get(i), x, y, z) < LOOP) {
                    pts.subList(i + 1, pts.size()).clear();
                    return;
                }
            }
        }
        pts.add(new int[]{x, y, z, sea ? 1 : 0});
        // (the first point stays: it is the portal's end)
        while (pts.size() > MAX) pts.remove(1);
    }

    // whether a point of a way is over the sea
    public static boolean sea(int[] point) {
        return point.length > 3 && point[3] != 0;
    }

    // the way back for TrailBackTask, newest point first and the portal's end last; null with fewer than two points
    public static synchronized List<int[]> wayBack() {
        if (POINTS.size() < 2) return null;
        List<int[]> out = new ArrayList<>(POINTS.size());
        for (int i = POINTS.size() - 1; i >= 0; i--) out.add(POINTS.get(i).clone());
        return out;
    }

    // the portal's end of the way, null for none
    public static synchronized int[] first() {
        return POINTS.isEmpty() ? null : POINTS.get(0).clone();
    }

    public static synchronized int size() {
        return POINTS.size();
    }

    public static synchronized void forget() {
        POINTS.clear();
        inNether = false;
        homeward = false;
    }

    private static double dist(int[] p, int x, int y, int z) {
        double dx = p[0] - x, dy = p[1] - y, dz = p[2] - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
