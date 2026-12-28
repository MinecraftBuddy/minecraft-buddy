package adris.altoclef.util.helpers;

import java.util.List;

// (Tuning zp_pack_away, a fix of 27 Dec 2026, on) with an angry pack of zombified piglins after the buddy and no blow yet, the task under
// way does not walk nearer to them. they are no foes before their first blow (PiglinPack), so the blaze chase and the pickup kept the wheel:
// a buddy with 8 rods and 20 hp saw them at 12 blocks from a walkway 15 above, climbed down after a rod and died among 22 of them.
// in 16 of 39 packs the feet went down three blocks or more before the first blow, 18.6 hp lost in the middle one against 8.0.
//
// WALK: back over the buddy's own trail to a cell FAR from them all and out of their sight (they forget what they do not see in 23 to 55 s,
// and never while they see it), then still till none has been after the buddy for CALM ticks.
// LEDGE: no such way, and all of them below: the feet stay up there, LEDGE_CAP ticks at most, as they climb a block at a time and may find a way round.
// a fight and a run outrank it. pure: the caller has the world
public final class PackAway {

    public static final String KEY = "zp_pack_away";
    // the cells of the path looked at, and how much nearer to one of them they may come
    static final int AHEAD = 16;
    static final double NEARER = 2;
    // closer than this the fight's rules have it
    static final double CONTACT = 4;
    public static final double FAR = 24;
    // with no cell of the trail that far (just out of the portal), one this far off will do, in sight or not: a walk does 4.3 blocks a second and they 3.45
    public static final double FAIR = 16;
    // past their follow range (35) they need not be out of sight
    public static final double LOST = 36;
    // the first cells of the way back may come this much nearer to them, no more
    static final int WAY_AHEAD = 12;
    static final double WAY_NEARER = 2;
    static final double BELOW = 2;
    // game ticks a cell of the trail may be old
    public static final long TRAIL_AGE = 6000;
    static final long CALM = 900;
    static final long CAP = 1800;
    static final long LEDGE_CAP = 600;
    // after one that ran into its cap the task has its turn; after one that ended calm the next pack is walked away from at once
    // (a second group killed a buddy 50 s after the first was shaken off, realfort-wegblijven-proef r7)
    static final long REST = 1200;
    // after a wait on a ledge cut short: only this long. one of the pack came up at once, and the full rest had the buddy walk down into twelve of
    // them ten seconds on, 39.8 hp lost (realfort-wegblijven2-proef r9)
    static final long REST_SHORT = 100;

    public enum Mode { NONE, WALK, LEDGE }

    private Mode mode = Mode.NONE;
    private long since;
    private long packAt;
    private long restUntil = Long.MIN_VALUE;
    // walks that ran into their cap or waited in vain since the last pack was shaken off: after WALKS of them the full rest
    static final int WALKS = 3;
    static final long FORGET = 2400;
    private int capped;

    public static boolean on() {
        return Tuning.get(KEY, 0) > 0;
    }

    public static double nearest(List<double[]> pack, double x, double y, double z) {
        double best = Double.POSITIVE_INFINITY;
        for (double[] p : pack) {
            double dx = p[0] - x, dy = p[1] - y, dz = p[2] - z;
            best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        return best;
    }

    // whether the path's next cells come nearer to one of the pack than the feet are
    public static boolean toward(List<int[]> ahead, double[] feet, List<double[]> pack) {
        return nearer(ahead, AHEAD, NEARER, feet, pack);
    }

    // whether the way back leads off from them
    public static boolean wayFits(List<int[]> way, double[] feet, List<double[]> pack) {
        return way != null && !way.isEmpty() && !nearer(way, WAY_AHEAD, WAY_NEARER, feet, pack);
    }

    // (Tuning zp_pack_trail_clear, a fix of 28 Dec 2026, on) whether the way back passes one of the zombified piglins that were not counted after the buddy: the
    // pack calls them all, and one that walked in along the trail struck first, 2.9 s into the walk back, with no early run allowed during a walk
    // (realfort-opnieuw-proef r8, dead). one the feet are by already is no reason, unless the way goes nearer to it
    public static final String CLEAR = "zp_pack_trail_clear";
    static final double PASS = 5;
    // the cells ahead looked at while the walk is under way
    public static final int COMING = 8;

    public static boolean clearOn() {
        return Tuning.get(CLEAR, 0) > 0;
    }

    public static boolean passes(List<int[]> way, int count, double[] feet, List<double[]> others) {
        for (double[] o : others) {
            double now = nearest(List.of(o), feet[0], feet[1], feet[2]);
            for (int i = 0; i < Math.min(count, way.size()); i++) {
                int[] c = way.get(i);
                double off = nearest(List.of(o), c[0] + 0.5, c[1], c[2] + 0.5);
                if (off <= PASS && off < now - 1) return true;
            }
        }
        return false;
    }

    private static boolean nearer(List<int[]> cells, int count, double by, double[] feet, List<double[]> pack) {
        double now = nearest(pack, feet[0], feet[1], feet[2]);
        for (int i = 0; i < Math.min(count, cells.size()); i++) {
            int[] c = cells.get(i);
            if (nearest(pack, c[0] + 0.5, c[1], c[2] + 0.5) <= now - by) return true;
        }
        return false;
    }

    // every one of them stands lower than a jump and a step
    public static boolean above(double y, List<double[]> pack) {
        if (pack.isEmpty()) return false;
        for (double[] p : pack) if (p[1] > y - BELOW) return false;
        return true;
    }

    // may one begin now: a pack about, not in contact, the task not just handed the wheel back
    // (a wait at the walk's end) the wait is of no use once none of them came nearer for STILL ticks: one that calms does so in 3 s unseen and 39 s at
    // most, and those that never saw the buddy never do
    static final long STILL = 900;
    static final double STILL_NEARER = 1;
    private long stillSince = -1;
    private double stillNearest;

    // waits: the feet stand at the walk's end. why it is over, else null
    public String still(long now, boolean waits, double nearest) {
        if (mode != Mode.WALK || !waits || stillSince < 0 || now < stillSince || nearest < stillNearest - STILL_NEARER) {
            stillSince = mode == Mode.WALK && waits ? now : -1;
            stillNearest = nearest;
            return null;
        }
        if (now - stillSince < STILL) return null;
        stillSince = -1;
        String why = "none of them came nearer in " + STILL / 20 + " s of waiting";
        // they are still angry (calm ones end it sooner, over): the full rest had the task go straight back down into them with no walk away allowed for a
        // minute, dead 35 and 27 s later without a run (realfort-staan.B r27 and r45, 28 Dec 2026)
        if (++capped < WALKS) return cut(now, why + ", still angry");
        capped = 0;
        return end(now, why);
    }

    public boolean asks(long now, List<double[]> pack, double nearest) {
        if (mode != Mode.NONE || pack.isEmpty() || nearest < CONTACT) return false;
        return restUntil == Long.MIN_VALUE || now >= restUntil || restUntil - now > REST;
    }

    // (Tuning zp_pack_no_descent, a fix of 27 Dec 2026, on) in every rest of the walks and of the early run too: no way down to within INTO of one of a known
    // pack. the task's path is dropped for REFUSE ticks and looked for anew, their cells dearer still (PiglinPack.REFUSED_FACTOR); with nothing but such ways for
    // REFUSE_CAP it is let through, till that pack is gone. a buddy at 20 hp stood 12 above five that did not see it, dug its shaft onto them and lost 29 hp and
    // its totem (realfort-omheen-proef r3)
    public static final String NO_DESCENT = "zp_pack_no_descent";
    static final double INTO = 4;
    static final int LOWER = 2;
    static final long REFUSE = 20;
    static final long REFUSE_CAP = 2400;
    // refusals farther apart than this are not one row
    static final long REFUSE_GAP = 300;
    private long refuseUntil = Long.MIN_VALUE;
    private long refusedFrom;
    private boolean letThrough;

    // a cell of the path's next ones LOWER or more under the feet and within INTO of one of them
    public static boolean into(List<int[]> ahead, double feetY, List<double[]> pack) {
        for (int i = 0; i < Math.min(AHEAD, ahead.size()); i++) {
            int[] c = ahead.get(i);
            if (c[1] <= feetY - LOWER && nearest(pack, c[0] + 0.5, c[1], c[2] + 0.5) <= INTO) return true;
        }
        return false;
    }

    public enum Refusal { NONE, BEGUN, ON, LET_THROUGH }

    // one tick with nothing else of the pack rules under way. known: there is a known pack; into: the path leads down to it
    public Refusal refuse(long now, boolean known, boolean into) {
        if (!known || refuseUntil != Long.MIN_VALUE && refuseUntil - now > REFUSE) {
            refuseUntil = Long.MIN_VALUE;
            letThrough = false;
            if (!known) return Refusal.NONE;
        }
        if (refuseUntil != Long.MIN_VALUE && now < refuseUntil) return Refusal.ON;
        if (!into || letThrough) return Refusal.NONE;
        if (refuseUntil == Long.MIN_VALUE || now - refuseUntil > REFUSE_GAP) refusedFrom = now;
        if (now - refusedFrom >= REFUSE_CAP) {
            letThrough = true;
            return Refusal.LET_THROUGH;
        }
        refuseUntil = now + REFUSE;
        return Refusal.BEGUN;
    }

    public void begin(Mode as, long now) {
        // (another pack, minutes on: the last one's walks do not count)
        if (restUntil != Long.MIN_VALUE && now - restUntil > FORGET) capped = 0;
        mode = as;
        stillSince = -1;
        since = packAt = now;
    }

    // one tick of what is under way: null while it goes on, else why it is over
    public String over(long now, boolean pack, boolean above) {
        if (now < since) return end(now, "the clock went back");
        if (pack) packAt = now;
        if (mode == Mode.LEDGE) {
            if (!pack) return cut(now, "none after the buddy");
            if (!above) return cut(now, "one has come up");
            return now - since >= LEDGE_CAP ? end(now, "past its cap") : null;
        }
        if (now - packAt >= CALM) {
            String why = end(now, "none after the buddy for " + CALM / 20 + " s");
            restUntil = Long.MIN_VALUE;
            capped = 0;
            return why;
        }
        if (now - since < CAP) return null;
        // still angry: soon again, or the task walks back into them within the rest
        if (pack && ++capped < WALKS) return cut(now, "past its cap, the pack still angry");
        capped = 0;
        return end(now, "past its cap");
    }

    // over before its cap
    public String cut(long now, String why) {
        end(now, why);
        restUntil = now + REST_SHORT;
        return why;
    }

    public String end(long now, String why) {
        mode = Mode.NONE;
        restUntil = now + REST;
        return why;
    }

    // another world: nothing of the last pack counts there. kept, the count of capped walks went from one order's pack to the next one's, whose
    // first walk was taken for the second: a rest of 60 s, and the task went down into the five that stood waiting (realfort-onthouden-proef r19)
    public void clear() {
        mode = Mode.NONE;
        refuseUntil = Long.MIN_VALUE;
        letThrough = false;
        restUntil = Long.MIN_VALUE;
        capped = 0;
    }

    public Mode mode() {
        return mode;
    }

    public long held(long now) {
        return now - since;
    }
}
