package adris.altoclef.util.helpers;

import java.util.List;

// (Tuning camp_takeback_side, a fix of 19 Dec 2026, on) a blaze spawner dropped for the run with blocks enough in the bag, and the
// buddy later near it from another side. camp_takeback_bag takes back only one dropped with a short bag, so a bag kept full
// switched the rescue off: of two runs stuck on the same bridge tip 19 over the spawner (realfort-brug pair 2) the one with 4
// blocks got both spawners back at the fortress side and had its first rod three minutes later, the one with 149 walked past
// the same place with 400 and on to a spawner 300 blocks east. Since 17 Dec 189 runs stood near a dropped spawner again, AWAY
// or more from where it was dropped. Another side is AWAY on the flat from every place the dropped walks stood, not only from
// the last one: a tip stands straight over the spawner at times, and the bank behind it is the same side. Once a spawner a run,
// with no other spawner in hand, and a walk that ends on the old tip again is given up there. Pure: the numbers come in
public final class CampSide {
    // a place the walk stood is kept for every STEP blocks of it
    public static final double STEP = 8;
    public static final double AWAY = 48;
    public static final double REACH = 80;
    // standing this near the old walk's nearest place, no closer for OLD_TIP_S: the same end as before. the time keeps a walk
    // that only passes it on the way down
    public static final double OLD_TIP = 8;
    public static final double OLD_TIP_S = 10;

    // a place on the flat
    public record Spot(int x, int z) {
        double to(int ox, int oz) {
            return Math.hypot(x - ox, z - oz);
        }
    }

    private CampSide() {
    }

    public static boolean on() {
        return CampStallRules.takeBackOn() && Tuning.get("camp_takeback_side", 0) > 0;
    }

    // how far (x, z) is from the nearest of these places, infinity for none
    public static double away(List<Spot> walked, int x, int z) {
        double best = Double.POSITIVE_INFINITY;
        for (Spot s : walked) best = Math.min(best, s.to(x, z));
        return best;
    }

    // whether the walk's place now is one to keep
    public static boolean keep(List<Spot> walked, int x, int z) {
        return away(walked, x, z) >= STEP;
    }

    // whether a dropped spawner d blocks off is taken back here. firm: on the ground and not over the sea; inHand: another
    // spawner is picked or gives the rods; away: from every place the dropped walks stood; before: take-backs of it so far;
    // sideBefore: one of them by this rule
    public static boolean takeBack(boolean firm, boolean inHand, int bag, double d, double away, int before, boolean sideBefore) {
        return firm && !inHand && !sideBefore && before < CampStallRules.TAKEBACK_MAX && d <= REACH && away >= AWAY
                && bag >= CampStallRules.REFILLED_BAG;
    }

    // whether the walk of a spawner taken back by this rule has ended where the dropped one did: toTip from that place, the
    // walk no closer for stall ticks. best: the nearest this walk came to its camp; within CampStallRules.NEAR it arrived, and the
    // place the old walk came nearest is then the camp itself, no dead end (22 Dec 2026: a spawner that had just given three rods
    // was dropped so, the old end 2 blocks from the camp, and the run found no other in 20 minutes)
    public static boolean oldTip(boolean sideBefore, double toTip, long stall, Double best) {
        return sideBefore && best != null && best > CampStallRules.NEAR && toTip <= OLD_TIP && stall >= Math.round(OLD_TIP_S * 20);
    }
}
