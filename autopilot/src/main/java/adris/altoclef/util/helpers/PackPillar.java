package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// (Tuning zp_pack_pillar, off, for a trial of 27 Dec 2026) an angry pack of zombified piglins with no way out and no slot in the rock (PackNotch) is fought from
// a pillar under the feet, begun before they are here. the perch (PerchRules) knows only foes that struck, and by then there is no room to build it.
// a mob's blow is its own box widened sideways and not at all up or down (26.3 Mob.getAttackBoundingBox): one of 1.95 on the ground does not reach feet
// two over it, and the sword from up there reaches its head. only a spear does (it goes by the look), so none with a spear among them. pure
public final class PackPillar {

    public static final String KEY = "zp_pack_pillar";

    static final double TALL = 1.95;
    static final int MOST = 3;
    // seconds: the first jump, and a block of the pillar; how near they may be by then
    static final double BEGIN_S = 0.3;
    static final double BLOCK_S = 0.6;
    static final double SPARE = 1;
    public static final double GHAST = 40;

    private PackPillar() {
    }

    public static boolean on() {
        return Tuning.get(KEY, 0) > 0;
    }

    // how high, 0 for no pillar here. rise: how much higher than the feet the ground beside them is
    public static int height(double rise, int air, int blocks) {
        int h = Math.max(2, (int) Math.ceil(TALL + rise));
        return h > MOST || air < h + 2 || blocks < h || !PerchRules.reaches(h, TALL) ? 0 : h;
    }

    // how much higher than the feet one of them can come to stand and still reach: the ground within RING columns they get to, a step up of one at a time,
    // from the feet or from where they are now, looked for within WALK. one on a ledge two over the feet and two columns off hit a buddy on its pillar
    // (realfort-zuil2-proef r5); with every ledge counted, a wall three high they never get up refused the pillar in most runs (realfort-groep28)
    static final int RING = 2;
    static final int WALK = 6;
    static final int DROP = 3;

    public static double rise(WitherGapRules.Grid g, int x, int y, int z, List<int[]> pack) {
        ArrayDeque<int[]> open = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        add(open, seen, x, y, z, x, y, z);
        for (int[] at : pack) {
            // (in the air over its ground for a jump: the ground under it)
            for (int down = 0; down <= DROP; down++) {
                if (!stands(g, at[0], at[1] - down, at[2])) continue;
                add(open, seen, at[0], at[1] - down, at[2], x, y, z);
                break;
            }
        }
        int most = 0;
        while (!open.isEmpty()) {
            int[] c = open.poll();
            if (Math.abs(c[0] - x) <= RING && Math.abs(c[2] - z) <= RING) most = Math.max(most, c[1] - y);
            for (int[] side : SIDES) {
                for (int up = 1; up >= -DROP; up--) {
                    if (!stands(g, c[0] + side[0], c[1] + up, c[2] + side[1])) continue;
                    if (up < 1 || g.at(c[0], c[1] + 2, c[2]) == WitherGapRules.Cell.OPEN) add(open, seen, c[0] + side[0], c[1] + up, c[2] + side[1], x, y, z);
                    break;
                }
            }
        }
        return most;
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private static void add(ArrayDeque<int[]> open, Set<Long> seen, int cx, int cy, int cz, int x, int y, int z) {
        int dx = cx - x;
        int dy = cy - y;
        int dz = cz - z;
        if (Math.abs(dx) > WALK || Math.abs(dz) > WALK || Math.abs(dy) > WALK) return;
        if (seen.add((long) (dx + WALK) << 16 | (dy + WALK) << 8 | dz + WALK)) open.add(new int[]{cx, cy, cz});
    }

    private static boolean stands(WitherGapRules.Grid g, int x, int y, int z) {
        WitherGapRules.Cell ground = g.at(x, y - 1, z);
        return (WitherGapRules.full(ground) || ground == WitherGapRules.Cell.PARTIAL)
                && g.at(x, y, z) == WitherGapRules.Cell.OPEN && g.at(x, y + 1, z) == WitherGapRules.Cell.OPEN;
    }

    // how near one after the buddy keeps it up there: they are still on their way in the first ARRIVE ticks, and it came down and went up again for each
    // of three waves (r6)
    static final long ARRIVE = 300;

    public static double stay(long up) {
        return up < ARRIVE ? PackNotch.STAY : PerchRules.LEAVE_RANGE;
    }

    public static boolean lavaBy(WitherGapRules.Grid g, int x, int y, int z) {
        return WitherGapRules.lavaNear(g, x, y, z);
    }

    // null when one may begin, else why not (the pack itself: PackNotch.startNo). lava: by the feet (a drop is no harm up there, no blow means no knock)
    public static String startNo(int h, double nearest, boolean lava, boolean ghast, boolean spear) {
        if (h == 0) return "no room or blocks for a pillar";
        if (lava) return "lava by the feet";
        if (ghast) return "a ghast near";
        if (spear) return "a spear among them";
        return nearest - SPARE < (BEGIN_S + h * BLOCK_S) * PackNotch.THEIRS ? "no time for a pillar" : null;
    }
}
