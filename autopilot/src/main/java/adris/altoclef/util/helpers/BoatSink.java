package adris.altoclef.util.helpers;

import net.minecraft.world.phys.AABB;

/**
 * (Tuning boat_board_sink, a fix of 10 Dec 2026, on) a boarding that sinks the buddy, and the boat it leaves overhead, for
 * BoatTrip and WorldSurvivalChain. Pure, so that BoatSinkTest runs without the game. The board walked the buddy off the ice
 * into the water toward its boat, the wait for steady ticks after a client freeze held no key, and the buddy sank 14 s
 * without a swim up; the board then gave up and left the boat floating right over the buddy's head, every walk to air went
 * up its own column into the hull, and the buddy drowned at full health (a frozen ocean, 10 Dec 2026; the same lid in
 * attempt 233).
 */
public final class BoatSink {
    private BoatSink() {}

    /** What the board does about the water this tick. */
    public enum Board {
        /** out of the water (or the switch off): the board as it was */
        DRY,
        /** in the water with the head out: the jump held; the wait for steady ticks may still hold */
        SWIM,
        /** the eyes under water: the jump held and no wait for steady ticks, the click goes at once */
        SWIM_NOW,
        /** the eyes under water and half the air gone: the board ends, and the boat is taken back */
        ABORT
    }

    public static Board board(boolean on, boolean inWater, boolean underWater, int air, int maxAir) {
        if (!on || !inWater) return Board.DRY;
        if (!underWater) return Board.SWIM;
        return air * 2 < maxAir ? Board.ABORT : Board.SWIM_NOW;
    }

    /**
     * A boat breaks past 40 damage; a hit adds ten times its damage and the boat heals 1 a tick (VehicleEntity.hurtServer,
     * AbstractBoat.tick in 26.3), and the server checks no line of sight, so a hit from under the water counts. A bare hand
     * at full charge (every 5 ticks) breaks one in 8 hits, under 2 s; a sword in 1 or 2. So a hit only at full charge and at
     * least this many ticks after the last: at most 4 a second with a bare hand.
     */
    public static final int HIT_GAP = 4;

    public static boolean hitDue(float charge, long sinceLast) {
        return charge >= 1 && sinceLast >= HIT_GAP;
    }

    /** A boat's box grown sideways by this much, as the walk to air grows its lids. */
    public static final double LID_MARGIN = 0.3;

    /**
     * The boat's box lies over the columns the body stands in: across them sideways (grown by LID_MARGIN), its bottom over
     * the feet and at most {@code up} over the head. A swim up out of those columns ends against its hull.
     */
    public static boolean overFeet(AABB body, AABB boat, double up) {
        return boat.minX - LID_MARGIN < body.maxX && boat.maxX + LID_MARGIN > body.minX
                && boat.minZ - LID_MARGIN < body.maxZ && boat.maxZ + LID_MARGIN > body.minZ
                && boat.minY > body.minY && boat.minY <= body.maxY + up;
    }
}
