package adris.altoclef.util.helpers;

/**
 * Tuning camp_walk_hold (on since 23 Dec 2026; 20 Dec 2026, row E1220-2002.1): blazes with no path to them are let go while the walk to the spawner's
 * camp is not done. On a bridge over the lava sea, 9 blocks short of the camp, its whole path found and 50 blocks in the bag, the fight
 * chose blaze after blaze out of reach: 101 times "no path to a blaze" in 15 minutes, no rod, a stall. The walk's own give-up clock
 * stood still meanwhile, as a chase counts for it only beyond CampStallRules.LEFT of the camp. In four days 56 of 2957 runs had a
 * minute or more of such a chase before their first rod, 44 of them right after a path to the camp was found.
 *
 * With it on, after BANS no-path bans and QUIET with no rod and no blaze in a bite, every blaze past a bite is let go, so the walk has
 * the wheel: only under fire resistance, where a blaze's ball neither hurts nor pushes (without it the chase stays as it was). It ends at
 * the camp itself and not near it (one step closer and the chase would be back), at a rod, at a blaze in a bite, as the potion runs out,
 * and after STALL of the walk's own ticks with no step closer; then the spawner is dropped, as camp_stall drops one, however near it was.
 * BlazeAboveHold is its sister for when no spawner is held.
 *
 * Since 23 Dec 2026 (row E1223-0630.1) also while a spawner is held whose walk has not begun: one taken back in the middle of a chase
 * left no walk and so no clock, and the buddy stood under the fortress floor for 20 minutes, blaze after blaze overhead with no path.
 * The hold then gives the walk its turn; IDLE of the task's own ticks in a hold with no walk drops the spawner. Without the potion there
 * is no hold, only the drop: BANS bans and VAIN with no walk begun, no rod, no blaze killed near the spawner and none in a bite.
 */
public final class CampWalkHold {
    static final int BANS = 4;
    static final long QUIET = 60 * 20;
    static final long STALL = 90 * 20;
    /** In a hold, this long with no tick of the walk: it never got its turn. */
    static final long IDLE = 120 * 20;
    /** With no hold and no walk begun, this long of chasing in vain. */
    static final long VAIN = 120 * 20;
    /** The potion's ticks left for a hold to begin, and to go on. */
    static final int POTION_BEGIN = 30 * 20;
    static final int POTION_ON = 5 * 20;
    /** One step of the stall clock at most: digging for blocks, a brew or another chain at the wheel is not the walk's time. */
    private static final long STEP = 20;

    private static int bans;
    private static long quietSince = Long.MIN_VALUE / 2;
    private static long lastWalk = -1;
    private static boolean holding;
    /** The nearest the walk came in this hold, negative before its first tick. */
    private static double best = -1;
    private static long stall;
    private static int rods = -1;
    private static long lastTurn = -1;
    private static long idle;
    private static long vain;

    private CampWalkHold() {
    }

    public static boolean on() {
        return Tuning.get("camp_walk_hold", 1) > 0;
    }

    /** A blaze banned for no path. */
    public static synchronized void banned() {
        bans++;
    }

    /**
     * The rods task's tick, before the fight picks a blaze: the rods in the bag, whether a walk to a spawner's camp is under way and not
     * there yet, the ticks of fire resistance left and whether a blaze is in a bite. True as a hold begins: the walk's clocks start again.
     */
    public static synchronized boolean tick(long now, int rodsNow, boolean walking, int potion, boolean blazeInBite) {
        boolean changed = rods >= 0 && rodsNow != rods;
        rods = rodsNow;
        if (changed || blazeInBite || !walking || now < quietSince || holding && potion < POTION_ON || quietSince == Long.MIN_VALUE / 2) {
            reset(now);
            return false;
        }
        if (holding || !begins(bans, now - quietSince, potion)) return false;
        holding = true;
        best = -1;
        lastWalk = -1;
        stall = 0;
        return true;
    }

    /** A tick of the walk itself, so far from the camp: true after STALL of them with no step closer, and the hold is over. */
    public static synchronized boolean walked(long now, double toCamp) {
        if (!holding) return false;
        long step = lastWalk < 0 || now < lastWalk ? 0 : Math.min(now - lastWalk, STEP);
        lastWalk = now;
        if (RouteRules.campCloser(best < 0 ? null : best, toCamp)) {
            best = toCamp;
            stall = 0;
            return false;
        }
        stall += step;
        if (stall < STALL) return false;
        reset(now);
        return true;
    }

    /**
     * The clocks of a walk that does not come, after tick() on a tick still on the way: whether the walk to this spawner has begun,
     * whether it had the wheel just now, whether a box or a brew has it (its time counts for neither clock). True: the spawner is given up.
     */
    public static synchronized boolean noWalk(long now, boolean begun, boolean walkedNow, boolean busy) {
        long step = lastTurn < 0 || now < lastTurn ? 0 : Math.min(now - lastTurn, STEP);
        lastTurn = now;
        if (busy) return false;
        boolean gives;
        if (holding) {
            idle = walkedNow ? 0 : idle + step;
            gives = idle >= IDLE;
        } else {
            vain = begun ? 0 : vain + step;
            gives = bans >= BANS && vain >= VAIN;
        }
        if (gives) reset(now);
        return gives;
    }

    /** Another spawner held, or a blaze killed near this one with no hold on: the count starts again. */
    public static synchronized void restart(long now) {
        reset(now);
    }

    /** Whether the bans, the quiet and the potion start a hold (pure). */
    static boolean begins(int bansSince, long quietTicks, int potion) {
        return bansSince >= BANS && quietTicks >= QUIET && potion >= POTION_BEGIN;
    }

    /** Whether a blaze dist off is let go now: every one past a bite, above or level. */
    public static synchronized boolean skips(double dist, double bite) {
        return holding && dist > bite;
    }

    public static synchronized boolean holds() {
        return holding;
    }

    private static void reset(long now) {
        bans = 0;
        quietSince = now;
        holding = false;
        stall = 0;
        idle = 0;
        vain = 0;
    }

    /** (RunMemory) bans counted, a hold under way, rods counted. */
    static synchronized long kept() {
        return bans + (holding ? 1 : 0) + (rods >= 0 ? 1 : 0);
    }

    /** A new order (RunMemory.orderStart). */
    public static synchronized void clear() {
        bans = 0;
        quietSince = Long.MIN_VALUE / 2;
        lastWalk = -1;
        holding = false;
        best = -1;
        stall = 0;
        rods = -1;
        lastTurn = -1;
        idle = 0;
        vain = 0;
    }
}
