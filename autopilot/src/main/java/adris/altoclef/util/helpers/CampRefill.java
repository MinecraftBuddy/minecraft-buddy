package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;

/**
 * (the buddy's fork, Tuning camp_refill, off: 17 Dec 2026) the walk to a blaze camp goes back for blocks before its bridge over
 * the lava sea ends in the air, in numbers; CampRefillStep does the walking. With the bag empty short of the fortress the walk
 * stood 90 s, both spawners were dropped for the run and the sweep walked off, its bag full again minutes later: 10 of 37 anchor
 * runs that ran dry over the lava sea stalled (two cells short of the deck in realfort-voorraad.B run 5).
 */
public final class CampRefill {
    public static final String SWITCH = "camp_refill";
    // on the bridge: back with this many left, while there is more than that to go
    public static final int LAST = 8;
    // after the sea-stuck walk back: for blocks with fewer than the way left and this
    public static final int SPARE = 8;
    // the bag filled to the way left and this, within the two ends. under 64 the pathing makes each block dearer (BridgeBudget)
    public static final int OVER = 32;
    public static final int LEAST = 64;
    public static final int MOST = 127;
    // the bridge's end this much over the spawner is too high, not too short: more blocks would only make it longer (site b4)
    public static final int TOO_HIGH = 6;
    // refills at one fortress (its spawners lie this near together), and fewer blocks gained than this is a dry dig
    public static final int MAX = 2;
    public static final double FORTRESS = 128;
    public static final int DRY = 24;
    // the dig is this far from the shore's edge at least where the walk came that way, in a band this wide
    public static final int INLAND = 8;
    // a dry dig there goes on once this far back from the shore's edge: an island of a few basalt gave 17 of 91 under a ghast, and
    // the fortress was dropped for it (realfort-bijvul-proef run 2, 17 Dec 2026)
    public static final int FURTHER = 24;
    public static final int BAND = 12;
    // the camp was reached once (this near its spawner, as left counts): the bridge to it stands, so no way back for blocks from
    // within NEAR of it. 3 blocks in the bag and 11 to go in a blaze fight at the camp sent the buddy off 50 blocks, and the dry
    // dig there dropped a spawner that was giving rods (realfort-bijvul5-proef run 3, 17 Dec 2026)
    public static final int REACHED = 8;
    public static final int NEAR = 24;
    // ticks of the walk back over the bridge, the buddy's own (a ghast's cover or a fight in between takes none)
    public static final long BACK_TICKS = 60 * 20;

    private CampRefill() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // the blocks the way to the spawner may take: a bridge goes square, and one a block up
    public static int left(int dx, int dy, int dz) {
        return Math.abs(dx) + Math.abs(dz) + Math.max(0, dy);
    }

    // (18 Dec 2026) the blocks a bridge from the feet (x0, y0, z0) to (x1, y1, z1) places, read off the ground: the columns on a
    // stepwise line between them (one step along x or z at a time, as a bridge goes) whose feet level, taken evenly from y0 to y1,
    // stands over the sea or a deep drop (SeaStuck.overSea), and the climb up. the path's own count saw only its current and next
    // segment, 2-9 blocks of a crossing (realfort-bijvul8-proef). pure
    public static int crossing(CliffAvoidance.Cells cells, int x0, int y0, int z0, int x1, int y1, int z1) {
        return columns((x, y, z) -> SeaStuck.overSea(cells, false, x, y, z, true), x0, y0, z0, x1, y1, z1) + Math.max(0, y1 - y0);
    }

    // the columns over the sea or a deep drop alone, on the way back to a place to dig, and whether they are a crossing. pure
    public static int sea(CliffAvoidance.Cells cells, int x0, int y0, int z0, int x1, int y1, int z1) {
        return columns((x, y, z) -> SeaStuck.overSea(cells, false, x, y, z, true), x0, y0, z0, x1, y1, z1);
    }

    public static boolean across(int sea) {
        return sea > LAST;
    }

    // a column of that way, the feet at y
    interface Column {
        boolean counts(int x, int y, int z);
    }

    // how many of the columns on the stepwise line count. pure
    static int columns(Column column, int x0, int y0, int z0, int x1, int y1, int z1) {
        int ax = Math.abs(x1 - x0), az = Math.abs(z1 - z0);
        int sx = Integer.signum(x1 - x0), sz = Integer.signum(z1 - z0);
        int n = ax + az;
        int x = x0, z = z0, doneX = 0, doneZ = 0, count = 0;
        for (int i = 1; i <= n; i++) {
            // the step that keeps the line nearest the straight one
            if (doneX < ax && ((long) doneX * az <= (long) doneZ * ax || doneZ >= az)) {
                x += sx;
                doneX++;
            } else {
                z += sz;
                doneZ++;
            }
            int y = y0 + (int) Math.round((double) (y1 - y0) * i / n);
            if (column.counts(x, y, z)) count++;
        }
        return count;
    }

    public static int want(int left) {
        return Math.max(LEAST, Math.min(MOST, left + OVER));
    }

    // where to dig: the last of these places at least apart from the last one (the shore's edge; distances of each from it, the last
    // is 0), -1 for none
    public static int inland(double[] fromLast, int apart) {
        for (int i = fromLast.length - 1; i >= 0; i--) if (fromLast[i] >= apart) return i;
        return -1;
    }

    // the same, but a place with room on all sides first (no drop near it, GhastCover.safeGround), at most ROOM_FAR off: the shore the
    // walk comes over is one long rim, and a dig on it went off the edge after a dropped block, 47 down into the lava
    // (realfort-bijvul3-proef run 1, 17 Dec 2026)
    public static final int ROOM_FAR = 80;

    public static int inland(double[] fromLast, boolean[] room, int apart) {
        for (int i = fromLast.length - 1; i >= 0; i--) if (room[i] && fromLast[i] >= apart && fromLast[i] <= ROOM_FAR) return i;
        return inland(fromLast, apart);
    }

    // back for blocks now: overSea on the bridge with the last ones, or stuck after the walk back from its end. tipOver: the
    // bridge's end over the spawner's level
    public static boolean due(boolean overSea, boolean stuck, int spare, int left, int tipOver, int refills) {
        return due(overSea, stuck, spare, left, tipOver, refills, false);
    }

    // reached: the camp was reached once since this fortress was picked
    public static boolean due(boolean overSea, boolean stuck, int spare, int left, int tipOver, int refills, boolean reached) {
        if (refills >= MAX || tipOver > TOO_HIGH || reached && left <= NEAR) return false;
        return overSea && spare <= LAST && left > LAST || stuck && spare < left + SPARE && spare < MOST - OVER;
    }

    // (Tuning camp_bank_gate, off: 18 Dec 2026) the check before the sea, once a fortress: the blocks the camp walk's path will
    // still place and SPARE against the bag, while the feet are on firm ground. The pathing counts no placements against the bag
    // (BridgeBudget only makes them dearer), so a bridge longer than the bag is begun and ends in the air: 5 of 30 runs of
    // realfort-voorraad's arm A stood 2 minutes or more at 3 or fewer blocks, 3 of them lost (look 217 the same, 22 Nov)
    public static final String GATE_SWITCH = "camp_bank_gate";

    public static boolean gateOn() {
        return on() && Tuning.get(GATE_SWITCH, 0) > 0;
    }

    // (no path under way) the check waits for one when the walk stands this high over the spawner
    public static boolean gateWaits(int over) {
        return over > TOO_HIGH;
    }

    // places: the path's placements ahead; tipOver: the last of them over the spawner's level, as for due (a bridge high over the
    // spawner is too high, not too short: site b4)
    public static boolean gate(boolean firm, int spare, int places, int tipOver, int refills, boolean gated, boolean reached) {
        if (!firm || gated || reached || refills >= MAX || tipOver > TOO_HIGH || places <= 0) return false;
        return places + SPARE > spare && spare < MOST - OVER;
    }
}
