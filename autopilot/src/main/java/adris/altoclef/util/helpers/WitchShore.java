package adris.altoclef.util.helpers;

import java.util.List;

// (the buddy's fork, Tuning heal_ashore_witch, a fault fix of 22 Dec 2026, on) where a hurt buddy afloat goes ashore with a witch
// about. a run for a creeper ended "clear" in the water, the heal stand went to the nearest land, that was 4 to 5 blocks from the
// witch, the cover could not be dug afloat and four splashes killed: twice on 22 Dec 2026, and 4 dead of 7 such walks in 2437
// December logs. no minecraft in here: CombatBrain.healStand asks
public final class WitchShore {
    private WitchShore() {
    }

    // witches looked at, as far as one still hunts (its follow range is 14 to 18) and some
    public static final double ABOUT = 24;
    // the shore is at least this far from each: it throws within 10 and comes after what it sees within 16
    public static final double CLEAR = 16;
    // a shore picked stays until a witch is this near it: the witch walks, and a pick given up for a step of it turned the swim round
    public static final double KEEP = 12;
    // no such shore: straight away from them for 15 s at most (an open swim meets drowned), a point this far off each time
    public static final long AWAY_TICKS = 300;
    public static final double AWAY_STEP = 24, AWAY_NEAR = 6;
    // not asked for this long: a new swim
    public static final long AGAIN = 100;

    public static boolean on() {
        return Tuning.get("heal_ashore_witch", 0) > 0;
    }

    // land at (x, z) for a buddy at (px, pz): clear of every witch {x, y, z} and, as a new pick, no nearer to one than the buddy is
    public static boolean landOk(double x, double z, double px, double pz, List<double[]> witches, boolean picked) {
        for (double[] w : witches) {
            double d = Math.hypot(x - w[0], z - w[2]);
            if (d < (picked ? KEEP : CLEAR)) return false;
            if (!picked && d < Math.hypot(px - w[0], pz - w[2])) return false;
        }
        return true;
    }

    // AWAY_STEP blocks on from (px, pz), away from the witches, the nearest weighing most; {x, z}
    public static double[] away(double px, double pz, List<double[]> witches) {
        double ax = 0, az = 0;
        for (double[] w : witches) {
            double dx = px - w[0], dz = pz - w[2], d = Math.max(0.5, Math.hypot(dx, dz));
            ax += dx / (d * d);
            az += dz / (d * d);
        }
        double l = Math.hypot(ax, az);
        if (l < 1e-6) {
            ax = 1;
            az = 0;
            l = 1;
        }
        return new double[] {px + ax / l * AWAY_STEP, pz + az / l * AWAY_STEP};
    }
}
