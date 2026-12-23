package adris.altoclef.util.helpers;

// (the buddy's fork, Tuning wet_run_swing, a fix of 23 Dec 2026, on) a run is all feet and no hands, and in the water a biter ahead
// of the swim undoes it: each blow throws the buddy back about as far as it swims in the second between two. nine blows in 7 s from
// a drowned with 4 hp left, the sword in hand and no swing (dag01mobs run 7, 23 Dec 2026). so in the water a mob in reach that bit
// gets one charged blow, the path paused for it, and the swim goes on while it drifts back. pure: MobDefenseChain asks
public final class WetSwing {
    // a bite counts this long
    public static final int BITE_TICKS = 60;
    // no swing with a creeper this near: the feet are worth more
    public static final double CREEPER = 7;
    // the pause begins this long before the sword is charged (the turn's time) and lasts this long at most
    public static final int EARLY = 4, PAUSE = 10;
    // no blow in it: the feet alone for this long
    public static final int REST = 20;

    private long since = NONE, restUntil = NONE;
    private double charge;
    private static final long NONE = Long.MIN_VALUE;
    private String said;

    public static boolean on() {
        return Tuning.get("wet_run_swing", 0) > 0;
    }

    // once a tick. wanted: such a mob in reach now; charge: the weapon's, 0 to 1; delay: the ticks a full charge takes. true while
    // the blow has the hands and the path waits
    public boolean tick(long now, boolean wanted, double charge, double delay) {
        said = null;
        if (since != NONE && now < since || restUntil != NONE && now < restUntil - REST) since = restUntil = NONE;
        double was = this.charge;
        this.charge = charge;
        if (since != NONE) {
            // the charge gone from full: the blow went out
            if (was >= 0.9 && charge < 0.5) {
                said = "a blow after " + (now - since) + " ticks";
                since = NONE;
                return false;
            }
            if (!wanted || now - since >= PAUSE) {
                said = (wanted ? "no blow in " : "out of reach after ") + (now - since) + " ticks";
                since = NONE;
                restUntil = now + REST;
                return false;
            }
            return true;
        }
        if (!wanted || restUntil != NONE && now < restUntil || (1 - charge) * delay > EARLY) return false;
        since = now;
        return true;
    }

    // how the pause that ended this tick went, null for none
    public String said() {
        return said;
    }
}
