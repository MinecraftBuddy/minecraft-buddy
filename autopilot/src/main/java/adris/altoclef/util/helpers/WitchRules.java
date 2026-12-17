package adris.altoclef.util.helpers;

// (the buddy's fork, Tuning witch_cover, witch_melee_reach and poison_eat, fixes of 14 Nov 2026, on) the overworld's witches, the
// rules with no minecraft in them: the brain (CombatBrain) asks them, SkelCover.Hold holds the cover, CombatCommit keeps the
// LOBBER run and the melee, FoodChain the golden apple. test heel since 13 Nov: 14 deaths to a witch, 11 at the gold mine. the
// witch throws poison first (about 1 hp a 1.25 s, never under 1 hp), then harming every 3 s while it is within 10 with a line;
// the poison took 10 to 17 hp of each loss and one or two harming hits of 4 to 6 finished it, 15 to 30 s from the first tick.
// the run from it (Why.LOBBER) ran 24 blocks from the buddy's own spot, in a tunnel along the witch's line, ended clear at 12
// with the witch following to 16 and throwing from 10, and the heal-up after it stood still while the witch walked back; no
// bite while it had a line (a shooter), and no swing at 1 m with the run stuck (witch_no_melee)
public final class WitchRules {
    private WitchRules() {
    }

    // (witch_cover) a witch's hit, or a poison tick with a witch about, is the skeleton cover: two down with the top shut, the
    // pillbox from the bag where the ground will not dig (the witch throws only with a line, and a shut top stops an arcing
    // splash); out once the poison is over, the hp is back to the cover's rule and no witch has had a line for 5 s
    public static boolean coverOn() {
        return Tuning.get("witch_cover", 0) > 0;
    }

    // (witch_melee_reach) a witch within reach is a melee foe: a sword or an axe at hand and no other shooter with a line, or any
    // hand once the run is cornered (or the cover could not keep it off)
    public static boolean meleeReachOn() {
        return Tuning.get("witch_melee_reach", 0) > 0;
    }

    // (witch_reach_shut, a fault fix of 17 Dec 2026, on) the reach rule's fight never starts out of a shut cover: with the four
    // cells at the eye's height and the one over the head solid, the witch outside has no line to throw through, and its poison
    // stops at 1 hp; the cover holds. realfort-trekzo3 r17: dug in and shut at 15.8 hp, mid-bite, the reach rule took over for a
    // witch 4.5 blocks off, the path broke out one block up into the open, and three harming splashes killed the buddy within
    // 15 s. the critic's own word on the close fight (29 Nov): never out of a shut box
    public static boolean reachShutOn() {
        return Tuning.get(REACH_SHUT, 0) > 0;
    }

    public static final String REACH_SHUT = "witch_reach_shut";

    // (witch_reach_shut) whether the reach rule's fight on a witch waits: the key, and the buddy shut in
    public static boolean reachWaits(boolean key, boolean shut) {
        return key && shut;
    }

    // (witch_close_fight, off: the draw run of 29 Nov 2026) a witch close with a line is fought before any cover, dig or run. at hp
    // 6.8 with a witch 1.2 to 1.9 blocks off with a line, idle() took "witch cover instead of a run [LOW_HP]" ahead of
    // witch_melee_reach's fight; the hands were off while the pillbox went in and the dig ran, the hole stayed open on top, then a
    // run, and its harming potions killed the buddy. the witch has 26 hp, drinks healing while hurt and throws every 3 s (poison
    // first, within 3 weakness 25% of the time, else harming); four plain diamond hits take about 2.5 s. the rule keeps away from
    // what went wrong before with the reach rule: never out of a shut box (it dug through its own wall), never a chase (10 s of
    // walking up and swinging with no kill), and not under weakness (the fight drags: leave its line)
    public static boolean closeFightOn() {
        return Tuning.get("witch_close_fight", 0) > 0;
    }

    // (witch_close_fight) a witch this close starts the fight, and the fight holds it to CLOSE_KEEP
    public static final double CLOSE_RANGE = 4;
    public static final double CLOSE_KEEP = 5;

    // (witch_close_fight) this witch is fought now: the key, within range (CLOSE_RANGE to start, CLOSE_KEEP to keep) with a line,
    // the buddy not shut in, a sword or an axe at hand, no weakness on the buddy, no creeper close and no lava within a knock, and
    // no other shooter with a line on the buddy unless stuck (witch_melee_reach's exclusion)
    public static boolean closeFight(boolean key, double distance, double range, boolean line, boolean shut, boolean blade, boolean weak,
                                     boolean creeperClose, boolean lavaClose, boolean otherLine, boolean stuck) {
        if (!key || distance > range || !line || shut || !blade || weak || creeperClose || lavaClose) return false;
        return stuck || !otherLine;
    }

    // (witch_strike, off: 17 Dec 2026) out of a witch's cover at the hp line the witch that stands near is struck down, not waited
    // for. shut in there is never a line, so "no witch's line for 5 s" came true with the witch still about (it forgets an unseen
    // target after 3 s and strolls within 10 blocks): of 44 such exits in five days of logs 21 took the same witch's potions within
    // a minute, about 25 hp each, two deaths. it was in sight about 5 s before its first hit, and no rule did anything in that time.
    // each new attack of a witch begins with 3 s before the throw, four diamond hits kill it, and the fights begun within reach at
    // 18 hp or more (47) had no death in 15 s. once an exit, for STRIKE_ARM_TICKS after it
    public static boolean strikeOn() {
        return Tuning.get("witch_strike", 0) > 0;
    }

    public static final long STRIKE_ARM_TICKS = 400;
    // a witch throws from 10; more than three up or down is a climb, not a dash
    public static final double STRIKE_RANGE = 10;
    public static final double STRIKE_HEIGHT = 3;
    public static final float STRIKE_HP = 16;
    // let go when not this near for STRIKE_CLOSE_TICKS, or with no line for STRIKE_LINE_TICKS
    public static final double STRIKE_REACH = 4.5;
    public static final long STRIKE_CLOSE_TICKS = 80;
    public static final long STRIKE_LINE_TICKS = 40;

    // (witch_strike) the exit of a witch's cover at outAt still arms the strike, and the last one began before it
    public static boolean strikeArmed(boolean key, long now, long outAt, long spentAt) {
        return key && outAt > spentAt && now >= outAt && now - outAt <= STRIKE_ARM_TICKS;
    }

    // (witch_strike) this witch is struck down now: in range and on about our floor with a line, the hp for a throw on the way in, no
    // poison running, and closeFight's own conditions
    public static boolean strike(double distance, double dy, float hp, boolean poisoned, boolean line, boolean shut, boolean blade,
                                 boolean weak, boolean creeperClose, boolean lavaClose, boolean otherLine) {
        return Math.abs(dy) <= STRIKE_HEIGHT && hp >= STRIKE_HP && !poisoned
                && closeFight(true, distance, STRIKE_RANGE, line, shut, blade, weak, creeperClose, lavaClose, otherLine, false);
    }

    // (poison_eat) poisoned, a witch 5 or more off or with no line keeps no meal shut; a golden apple under 10 hp
    public static boolean poisonEatOn() {
        return Tuning.get("poison_eat", 0) > 0;
    }

    // a witch this close counts for the cover (it throws from 10 and walks in to that; its follow range is 16)
    public static final double RANGE = 16;
    // a witch's hit this fresh takes the cover (10 s, the hit memory: the poison's ticks blame it again while it has a line)
    public static final long HIT_TICKS = CombatCommit.HIT_MEMORY;
    // (poison_eat) a witch closer than this with a line still keeps a bite shut: its next throw lands before the bite is down
    public static final double EAT_CLOSE = 5;
    // (poison_eat) under this hp while poisoned the golden apple goes down (its regen outheals the poison)
    public static final float GAPPLE_HP = 10;

    // (witch_cover) the cover is wanted for a witch: the overworld, alive, a witch within RANGE, and a witch's hit lately or the
    // poison on
    public static boolean coverWanted(boolean overworld, float hp, boolean hitLately, boolean poisoned, double nearest) {
        return overworld && hp > 0 && nearest <= RANGE && (hitLately || poisoned);
    }

    // (witch_melee_reach) this witch is a melee foe: the key, within reach, and a sword or an axe at hand with no other shooter
    // (a skeleton, a stray, another witch) with a line on the buddy within 16; stuck (the run cornered there, the cover hit
    // through), any hand. the 13 Nov rule (witch_no_melee) came from a fight with skeletons about: one went 20 hp to 1 in 6 s
    public static boolean melee(boolean key, boolean inReach, boolean blade, boolean otherLine, boolean stuck) {
        if (!key || !inReach) return false;
        return stuck || (blade && !otherLine);
    }

    // (poison_eat) this witch keeps a meal shut: with the key off or no poison on, as before (every shooter in range with a line);
    // poisoned, only one closer than EAT_CLOSE with a line
    public static boolean keepsMealShut(boolean key, boolean poisoned, double distance, boolean line) {
        if (!key || !poisoned) return true;
        return distance < EAT_CLOSE && line;
    }

    // (poison_eat) the golden apple: poisoned under GAPPLE_HP with one in the bag, where a meal may go down at all
    public static boolean gapple(boolean key, boolean poisoned, float hp, boolean hasGapple, boolean mayEat) {
        return key && poisoned && hp < GAPPLE_HP && hasGapple && mayEat;
    }
}
