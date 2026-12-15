package adris.altoclef.util.helpers;

// (Tuning camp_ceiling, off: a switched rule of 12 Dec 2026) a blaze camp walk that begins near its spawner's level keeps
// near that level: every node of its searches, land or sea, with the feet more than ABOVE over the spawner costs
// CliffAvoidance.CEILING_NODE_COST more. At the rig's fortress b4 the portal comes out at y 60, the spawner's own level, but
// the walk climbed onto the rock mass between them (y 90-96: land, so no sea price), bridged out one wide at y 81 and ended
// on a tip 18 above the spawner, where Baritone builds no way down (it falls at most 3); camp_stall gave the spawner up after
// 90 s on that tip in the ghasts' sight, and 5 of 14 losses were knocks off it. A level way runs along the shore and one
// gap of about 12 blocks onto the fortress's own bridge. camp_route_level priced only sea nodes, and only once the feet
// were 10 above, by when no level way was left. The walk's start and the spawner's level are logged with the switch off too
// (the caller), so both arms show where their walks began. pure: the caller hands in the heights and the clock
public final class CampCeiling {
    // nodes with the feet more than this above the spawner's y are dear: the fortress deck and its bridges, a block or two
    // over the spawner, stay plain
    public static final int ABOVE = 5;
    // the rule holds for a walk that begins at most this many blocks above the spawner's level, or anywhere below it; from
    // higher (a portal on a ridge) a ceiling would only block the way down. a walk begun below the level needs no climb over
    // it either: at b4 the first camp walk of a run began 11 under the spawner and climbed to the tip as before
    public static final int START_NEAR = 6;
    // the holder lapses this long after the walk's last tick (as CampRouteLevel's)
    public static final long HOLD_TICKS = CampRouteLevel.HOLD_TICKS;

    private record Hold(int ceiling, long at) {
    }

    private static volatile Hold hold;

    private CampCeiling() {
    }

    public static boolean on() {
        return Tuning.get("camp_ceiling", 0) > 0;
    }

    // whether a camp walk that began with the feet at startY keeps under the ceiling of a spawner at campY
    public static boolean applies(boolean on, int startY, int campY) {
        return on && startY - campY <= START_NEAR;
    }

    // the highest feet y that is not dear, for a spawner at campY
    public static int ceiling(int campY) {
        return campY + ABOVE;
    }

    // a tick of a camp walk under the ceiling: nodes above it are dear from now for HOLD_TICKS
    public static void walking(int ceiling, long now) {
        hold = new Hold(ceiling, now);
    }

    public static void clear() {
        hold = null;
    }

    // what a search starting at game tick now prices: the walk's ceiling while it holds, else Integer.MAX_VALUE (none)
    public static int ceilingAt(long now) {
        Hold h = hold;
        if (h == null || now < h.at() || now - h.at() > HOLD_TICKS) {
            return Integer.MAX_VALUE;
        }
        return h.ceiling();
    }
}
