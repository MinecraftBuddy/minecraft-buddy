package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.Map;

// (the buddy's fork, Tuning trident_ashore, a fault fix of 23 Dec 2026, on, as minecraft-critic changed it) afloat, a drowned whose
// trident hit is run from at any armour, to the shore. in diamond it was an ordinary foe out of reach: the order swam on for nine
// seconds in its line, five hits, and the run at 11 hp had the shore 17 off instead of 8 (nooit2 run 157); of 21 runs hit seven
// times or more since 18 Dec six died of it. on the ground the drowned is an ordinary foe again. pure: CombatBrain asks
public final class TridentAshore {
    // its hit counts this long; no other foe that bites within this; the shore within this, five throws at a swim's pace
    public static final long HIT_TICKS = 100;
    public static final double MELEE = 4, SHORE = 16;
    // past this CombatCommit takes nothing for a danger (BOOM_RANGE)
    public static final double RANGE = 15;
    // two such runs per drowned in this long, then the old rules: the order may walk back into the same water
    public static final int RUNS = 2;
    public static final long WINDOW = 6000;
    // begun again this soon after it ended for the same drowned it is the same run: the feet touched the bottom on the way
    // (realfort-drietand.B run 3: both runs gone within a second)
    public static final long SAME = 60;
    // the shore is looked for at most this often while there is none
    public static final long LOOK = 20;

    private static final int NONE = Integer.MIN_VALUE;

    private int from = NONE, was = NONE;
    private long lookAt = Long.MIN_VALUE / 2, endedAt = Long.MIN_VALUE / 2;
    private final Map<Integer, long[]> runs = new HashMap<>();
    private String said;

    public static boolean on() {
        return Tuning.get("trident_ashore", 0) > 0;
    }

    // whether this trident drowned asks for it. afloat: in the water, no floor, no boat
    public static boolean asks(boolean afloat, long sinceHit, double distance, boolean line, double nearestMelee) {
        return afloat && sinceHit >= 0 && sinceHit <= HIT_TICKS && distance <= RANGE && line && nearestMelee > MELEE;
    }

    // once a tick. id: the drowned that asks (asks), null for none; shore: how far the shore is a run would take, infinite for none,
    // asked only when it decides. true while the drowned from() is one to run from
    public boolean tick(long now, boolean afloat, Integer id, java.util.function.DoubleSupplier shore) {
        said = null;
        if (now < lookAt || now < endedAt) reset();
        if (from != NONE) {
            // over on the ground, or once it has not hit for a while
            if (afloat && id != null) return true;
            was = from;
            from = NONE;
            endedAt = now;
            return false;
        }
        if (!afloat || id == null || now - lookAt < LOOK) return false;
        lookAt = now;
        if (was == id && now - endedAt <= SAME && shore.getAsDouble() <= SHORE) {
            from = id;
            return true;
        }
        long[] last = runs.get(id);
        if (last != null && now - last[0] <= WINDOW && now >= last[0] && last[1] >= RUNS) return false;
        double off = shore.getAsDouble();
        if (off > SHORE) return false;
        runs.put(id, last != null && now >= last[0] && now - last[0] <= WINDOW ? new long[] {last[0], last[1] + 1} : new long[] {now, 1});
        from = id;
        said = "ashore from the drowned's trident, " + Math.round(off) + " off, run " + runs.get(id)[1] + " of " + RUNS
                + (now - endedAt <= 1200 ? ", afloat and hit again " + (now - endedAt) / 20 + " s after the last" : "");
        return true;
    }

    public int from() {
        return from;
    }

    // said when a run begins, null otherwise
    public String said() {
        return said;
    }

    public void reset() {
        from = was = NONE;
        lookAt = endedAt = Long.MIN_VALUE / 2;
        runs.clear();
    }
}
