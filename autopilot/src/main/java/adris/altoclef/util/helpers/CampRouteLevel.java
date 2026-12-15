package adris.altoclef.util.helpers;

// (Tuning camp_route_level, a switched rule of 2 Dec 2026, off) the walk to a blaze camp far below takes the level route,
// not the short high gap over the lava sea. Three fortresses of the rig's set stand in the sea: the camp walk's path
// crossed the short gap from a rim (feet y 87-94) rather than the long level fortress bridge, since CliffAvoidance charged
// every sea node alike whatever its height. The path ended on a bridge tip high above the spawner with no way on, the
// sea-stuck walk back (SeaStuck) left the tip again and again, and camp_stall dropped the spawner only after two 90 s
// loops (13 of 28 runs there came home with 9 rods, against 98 of 105 at the other twelve). A blaze killed over the sea
// drops its rods into the lava: the fortress deck is the place to be. Now, once the feet stand DROP or more above the
// spawner on a camp walk, a sea node more than ABOVE above the spawner costs CliffAvoidance.HIGH_SEA_NODE_COST for that
// walk's searches (not banned: a path still exists where the high gap is the only way), and the first sea-stuck repeat
// (SeaStuckRepeat) of such a walk drops the spawner the way camp_stall does: no level route was found. pure but for the
// holder, which the blaze task sets at each tick of the walk and CalculationContext reads when a search starts
public final class CampRouteLevel {
    // the camp this far or more below the feet: the walk is one the high gap tempts (SeaStuck.DEEP, CampLevelFirst.DROP)
    public static final int DROP = SeaStuck.DEEP;
    // sea nodes with the feet more than this above the spawner's y are dear: a bridge or deck at about the spawner's level
    // stays at the plain sea price
    public static final int ABOVE = 6;
    // the holder lapses this long after the walk's last tick: a search started by another chain (the sea-stuck walk back,
    // a flee) while the walk waits gets the plain price within a second or two
    public static final long HOLD_TICKS = 40;

    // the y above which sea nodes are dear, and the game tick the walk last set it
    private record Hold(int dearAbove, long at) {
    }

    // one volatile reference: the search's context reads both numbers as one pair, written by the tick thread
    private static volatile Hold hold;

    private CampRouteLevel() {
    }

    public static boolean on() {
        return Tuning.get("camp_route_level", 0) > 0;
    }

    // whether the walk counts as one far above its camp: the switch on and the feet DROP or more above the spawner
    public static boolean high(boolean on, int feetY, int campY) {
        return on && feetY - campY >= DROP;
    }

    // the y above which a sea node is dear, for a spawner at campY
    public static int dearAbove(int campY) {
        return campY + ABOVE;
    }

    // whether a sea-stuck repeat drops the spawner: the switch on, the camp walk under way and far above its camp
    public static boolean dropOnRepeat(boolean on, boolean campWalking, boolean high) {
        return on && campWalking && high;
    }

    // a tick of a camp walk far above its camp: sea nodes above dearAbove are dear from now for HOLD_TICKS
    public static void walking(int dearAbove, long now) {
        hold = new Hold(dearAbove, now);
    }

    // the walk over (its spawner dropped, the task stopped)
    public static void clear() {
        hold = null;
    }

    // what a search starting at game tick now prices: the walk's dearAbove while it holds, else Integer.MAX_VALUE (no sea
    // node is dear). a clock gone back (a new world) lapses it
    public static int seaDearAbove(long now) {
        Hold h = hold;
        if (h == null || now < h.at() || now - h.at() > HOLD_TICKS) {
            return Integer.MAX_VALUE;
        }
        return h.dearAbove();
    }
}
