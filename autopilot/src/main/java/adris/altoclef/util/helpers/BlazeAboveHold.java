package adris.altoclef.util.helpers;

import adris.altoclef.Debug;

/**
 * Tuning blaze_above_hold (on; 13 Dec 2026, a fault fix, row E1203-0905.4): with every spawner of the run given up, the
 * fight kept choosing KILL on blazes hovering above with no path to them, and nothing ever handed the wheel back to the
 * fortress sweep (campChaseStall only runs while a camp walk to a found spawner exists). A blaze that sees its target does
 * not move (Blaze's shooting branch has no move order), and a no-path ban lasts two minutes, so with a few of them above
 * one came back about every 10 s: 84 to 125 "no path ... above us" lines and every potion spent there (a3 and a5 on the
 * rig's anchor, 3 Dec and 12 Dec 2026).
 *
 * With it on: once BANS no-path bans on blazes more than ABOVE above the buddy came with no rod and no blaze in a bite for
 * QUIET, and no spawner is held, blazes more than ABOVE above and past a bite are not picked for HOLD; the ones at the
 * buddy's level or in a bite still are, so the sweep takes over only when those above are all there is. A rod, a blaze in a
 * bite or a spawner found ends the hold and starts the count again. The critic's terms (13 Dec 2026): no ban round a
 * dropped spawner, since a kill there is what takes it back (camp_takeback).
 */
public final class BlazeAboveHold {
    /** How far above the buddy a blaze counts as "above": out of a sword's reach from the floor. */
    public static final double ABOVE = 3.0;
    static final int BANS = 4;
    static final long QUIET = 60 * 20;
    static final long HOLD = 5 * 60 * 20;

    private static int bans;
    private static long quietSince = Long.MIN_VALUE / 2;
    private static long until = Long.MIN_VALUE / 2;
    private static boolean noSpawner;
    private static int rods = -1;

    private BlazeAboveHold() {
    }

    public static boolean on() {
        return Tuning.get("blaze_above_hold", 1) > 0;
    }

    /** A blaze banned for no path, dy above the buddy (pure but for the log line). */
    public static synchronized void banned(long now, double dy) {
        if (dy <= ABOVE) return;
        bans++;
        if (!holds(now) && fires(bans, now - quietSince, noSpawner)) {
            until = now + HOLD;
            Debug.logInternal(String.format(java.util.Locale.ROOT,
                    "rods: %d blazes above with no path and no rod for %d s, no spawner held: the blazes above are let go for up to %d s, the sweep goes on (blaze_above_hold)",
                    bans, (now - quietSince) / 20, HOLD / 20));
        }
    }

    /** Whether the bans and the quiet so far start a hold (pure, BlazeAboveHoldTest). */
    static boolean fires(int bansSince, long quietTicks, boolean noSpawnerHeld) {
        return noSpawnerHeld && bansSince >= BANS && quietTicks >= QUIET;
    }

    /**
     * The rods task's tick: the rods in the bag, whether a spawner is held, whether a blaze is in a bite. A rod gained, a
     * blaze in a bite or a spawner held ends a hold and starts the count again.
     */
    public static synchronized void tick(long now, int rodsNow, boolean spawnerHeld, boolean blazeInBite) {
        boolean gained = rods >= 0 && rodsNow > rods;
        // (rods gone from the bag: brewed, or stored at home for a new order; either way the count starts again)
        boolean spent = rods >= 0 && rodsNow < rods;
        rods = rodsNow;
        noSpawner = !spawnerHeld;
        // (the first tick of a run starts the quiet clock; a clock behind us is a new world)
        boolean fresh = quietSince == Long.MIN_VALUE / 2;
        if (fresh) {
            reset(now);
            return;
        }
        if (gained || spent || blazeInBite || spawnerHeld || now < quietSince) {
            if (holds(now)) {
                Debug.logInternal("rods: the hold on the blazes above ends: " + (gained ? "a rod" : spent ? "rods left the bag" : blazeInBite ? "a blaze in a bite" : spawnerHeld ? "a spawner held" : "a new world")
                        + " (blaze_above_hold)");
            }
            reset(now);
        }
    }

    /** Whether a blaze dy above the buddy and dist off is let go now. */
    public static synchronized boolean skips(long now, double dy, double dist, double bite) {
        return holds(now) && skipped(dy, dist, bite);
    }

    // (pure, BlazeAboveHoldTest) only the ones above and past a bite
    static boolean skipped(double dy, double dist, double bite) {
        return dy > ABOVE && dist > bite;
    }

    static synchronized boolean holds(long now) {
        return now < until && now >= until - HOLD;
    }

    static synchronized void reset(long now) {
        bans = 0;
        quietSince = now;
        until = Long.MIN_VALUE / 2;
    }

    /** (RunMemory) bans counted, a hold under way, rods counted. */
    static synchronized long kept() {
        return bans + (until != Long.MIN_VALUE / 2 ? 1 : 0) + (rods >= 0 ? 1 : 0);
    }

    /** A new order (RunMemory.orderStart). */
    public static synchronized void clear() {
        bans = 0;
        quietSince = Long.MIN_VALUE / 2;
        until = Long.MIN_VALUE / 2;
        noSpawner = false;
        rods = -1;
    }
}
