package adris.altoclef.util.helpers;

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

    // how much higher than the feet one of them can stand and still reach: the ground of every column within RING. the perch looks one column round it, and
    // one on a ledge two over the feet and two columns off hit a buddy on its pillar (realfort-zuil2-proef r5)
    static final int RING = 2;

    public static double rise(WitherGapRules.Grid g, int x, int y, int z) {
        for (int up = MOST; up >= 1; up--) {
            for (int dx = -RING; dx <= RING; dx++) {
                for (int dz = -RING; dz <= RING; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    var ground = g.at(x + dx, y + up - 1, z + dz);
                    if ((WitherGapRules.full(ground) || ground == WitherGapRules.Cell.PARTIAL)
                            && g.at(x + dx, y + up, z + dz) == WitherGapRules.Cell.OPEN && g.at(x + dx, y + up + 1, z + dz) == WitherGapRules.Cell.OPEN) return up;
                }
            }
        }
        return 0;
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
