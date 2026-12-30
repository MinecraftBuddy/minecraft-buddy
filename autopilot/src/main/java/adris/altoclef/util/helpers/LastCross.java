package adris.altoclef.util.helpers;

// (Tuning last_sea_cross, 27 Dec 2026, on; minecraft-critic: change, then go) stuck over the lava sea within WayOut.LAST_NEAR of the
// portal on the way out, with the blocks for the way left in the bag, the sea costs a plain edge until the buddy is across. A step of a
// bridge over the sea costs about 128, and a search cut off by its clock only gives a way whose every step gains 2.56 of the goal
// (COEFFICIENTS up to 50): straight along an axis one gains 3.56, at 45 degrees 2.52, so to a portal 16 east and 16 south no search
// ever gave a way, the way in was walked back, 4 minutes, and a second portal built (realfort-afsnijden-proef, t7).
// Over when the buddy is there, STILL ticks without a step nearer, or after CAP; one try a tip: then the walk back over the way in
public final class LastCross {
    static final int STILL = 400;
    public static final int STILL_S = STILL / 20;
    static final int CAP = 2400;
    static final double NEARER = 2;
    static final double THERE = 2;
    // a tip this near the one tried is the same
    static final double SAME_TIP = 3;
    public static final float MIN_HP = 14;

    public enum End { ON, THERE, STILL, CAP }

    // (Tuning portal_drop, 30 Dec 2026, on; minecraft-critic: change, then go) the portal DROP_LOW to DROP_HIGH below and at most
    // DROP_SIDE level: only air between, and no movement builds a step down in the open, so every search failed, the exit passed the
    // portal over and a second one was built 13 blocks above it (richel3101anker r5, 7.5 minutes; achtjananker r5). Such a crossing
    // may fall up to DROP_FALL blocks: 9 onto the frame's top, then 4 beside it. Kept for the crossing: the first fall costs hp
    static final int DROP_LOW = 4;
    static final int DROP_HIGH = 14;
    static final int DROP_SIDE = 6;
    static final int DROP_FALL = 10;
    static final float DROP_HP = 18;

    private static volatile boolean crossing;
    private static volatile boolean dropping;
    private static int[] portal;
    private static int[] tip;
    private static long since;
    private static long nearAt;
    private static double best;

    private LastCross() {
    }

    public static boolean on() {
        return Tuning.get("last_sea_cross", 0) > 0;
    }

    // whether the sea costs a plain edge now: asked once a search, on the tick thread
    public static boolean crossing() {
        return crossing;
    }

    // how far a fall that hurts may go now, 0 for none: asked once a search, on the tick thread
    public static int drop() {
        return crossing && dropping ? DROP_FALL : 0;
    }

    // pure: whether the portal at p lies below the feet for a fall
    static boolean below(int[] p, int x, int y, int z) {
        int down = y - p[1];
        double dx = p[0] - x, dz = p[2] - z;
        return down >= DROP_LOW && down <= DROP_HIGH && Math.sqrt(dx * dx + dz * dz) <= DROP_SIDE;
    }

    // whether the feet are above the portal's end of the way for a fall, with the rule on
    public static boolean above(int x, int y, int z) {
        int[] end = WayOut.first();
        return on() && Tuning.get("portal_drop", 0) > 0 && end != null && below(end, x, y, z);
    }

    // every tick while crossing; foe: one about the landing that would hit. true on the tick the fall is first allowed
    public static synchronized boolean askDrop(float hp, boolean foe, int x, int y, int z) {
        if (!crossing || dropping || foe || hp < DROP_HP || Tuning.get("portal_drop", 0) <= 0 || !below(portal, x, y, z)) return false;
        return dropping = true;
    }

    // begun from the feet when the way left is short, the bag covers it and this tip was not tried; end the portal's end of the way
    static synchronized boolean begin(int[] end, long now, int spare, int x, int y, int z) {
        if (crossing || !WayOut.coversLast(end, spare, x, y, z) || tip != null && off(tip, x, y, z) <= SAME_TIP) return false;
        portal = end.clone();
        tip = new int[]{x, y, z};
        since = nearAt = now;
        best = off(portal, x, y, z);
        crossing = true;
        dropping = false;
        return true;
    }

    public static boolean begin(long now, int spare, int x, int y, int z) {
        return on() && begin(WayOut.first(), now, spare, x, y, z);
    }

    // every tick while crossing
    public static synchronized End tick(long now, int x, int y, int z) {
        double d = off(portal, x, y, z);
        if (d <= best - NEARER) {
            best = d;
            nearAt = now;
        }
        End end = d <= THERE ? End.THERE : now < since || now - since > CAP ? End.CAP : now - nearAt > STILL ? End.STILL : End.ON;
        if (end != End.ON) crossing = dropping = false;
        return end;
    }

    // out of the nether, or a new run
    public static synchronized void forget() {
        crossing = dropping = false;
        portal = null;
        tip = null;
        since = nearAt = 0;
        best = 0;
    }

    public static synchronized int size() {
        return tip == null ? 0 : 1;
    }

    private static double off(int[] p, int x, int y, int z) {
        double dx = p[0] - x, dy = p[1] - y, dz = p[2] - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
