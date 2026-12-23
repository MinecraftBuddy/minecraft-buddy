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

    // (Tuning witch_reach_building, a fault fix of 23 Dec 2026, on) the same while the pillbox goes up: its four walls stand and
    // the top is still to come. shut asks for the top, so a witch that came within reach in that half second took the buddy into a
    // fight from inside its own walls: no way out, no swing through them, and her bottles came in over the top for 24 s, 20 hp to 0
    // (realfort-hekseten2-proef r9). a box that ends without a top is no longer building: the fight as before
    public static final String REACH_BUILDING = "witch_reach_building";

    public static boolean reachWaits(boolean key, boolean shut, boolean buildingKey, boolean wallsUpTopToCome) {
        return key && (shut || (buildingKey && wallsUpTopToCome));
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

    // (witch_strike, at 3 by default since 18 Dec 2026) out of a witch's cover at the hp line the witch that stands near is struck down, not waited
    // for. shut in there is never a line, so "no witch's line for 5 s" came true with the witch still about (it forgets an unseen
    // target after 3 s and strolls within 10 blocks): of 44 such exits in five days of logs 21 took the same witch's potions within
    // a minute, about 25 hp each, two deaths. it was in sight about 5 s before its first hit, and no rule did anything in that time.
    // each new attack of a witch begins with 3 s before the throw, four diamond hits kill it, and the fights begun within reach at
    // 18 hp or more (47) had no death in 15 s. once an exit, for STRIKE_ARM_TICKS after it.
    // at 2 also on sight, before any cover: the cover goes in under the throws and its poison runs on in the hole, so it costs the
    // hp of the fight, 40 s, and leaves the witch by the hole (realfort-heks4-proef runs 2 and 3: 94 hp in two covers; a pillbox at
    // 19 hp with the witch 3.7 off, 0.5 hp left). of 110 unhurt first sights within 10 at 16 hp or more 75% were hit within 60 s
    public static boolean strikeOn() {
        return Tuning.get("witch_strike", 0) > 0;
    }

    public static boolean strikeOnSight() {
        return Tuning.get("witch_strike", 0) >= 2;
    }

    // at 3 also past the line of ONE plain skeleton or stray, in STRIKE_PAST_ARMOUR or more: its arrow is 0.7 to 1.3 through full
    // diamond, one in 3 s, and the witch's potions go through it. at 2 the strike let go within a second for that line, rested 60 s
    // and the covers after it cost 85 hp in two runs (realfort-heks4.B r14 and r15). a bogged poisons, a parched weakens, a second
    // witch and a trident hurt: those still stop it
    public static boolean strikePastOn() {
        return Tuning.get("witch_strike", 0) >= 3;
    }

    public static final int STRIKE_PAST_ARMOUR = 16;
    // (at 3) another shooter's line lets go once it has stood this long, and the first let go for one rests this long, not a minute
    public static final long STRIKE_SHOT_TICKS = 10;
    public static final long STRIKE_SHOT_REST = 200;

    public static final long STRIKE_ARM_TICKS = 400;
    // a witch throws from 10; more than three up or down is a climb, not a dash
    public static final double STRIKE_RANGE = 10;
    public static final double STRIKE_HEIGHT = 3;
    // poisoned, its next throws are harming ones: 6 and the poison's 2.4 every 3 s, so two more hearts to start with
    public static final float STRIKE_HP = 16;
    public static final float STRIKE_HP_POISONED = 18;
    // no start with this many melee mobs within STRIKE_CROWD_RANGE, or with another raider (a raid's witch) within STRIKE_RAID_RANGE
    public static final int STRIKE_CROWD = 2;
    public static final double STRIKE_CROWD_RANGE = 8;
    public static final double STRIKE_RAID_RANGE = 16;
    // kept while within STRIKE_KEEP; let go when not within STRIKE_REACH for STRIKE_CLOSE_TICKS, or with no line for STRIKE_LINE_TICKS
    public static final double STRIKE_KEEP = 12;
    public static final double STRIKE_REACH = 4.5;
    public static final long STRIKE_CLOSE_TICKS = 120;
    public static final long STRIKE_LINE_TICKS = 40;
    // one strike a witch in this long
    public static final long STRIKE_AGAIN_TICKS = 1200;

    // (witch_strike) a strike at this witch may begin: the last one at it (spentAt) rested, or a witch's cover left at outAt since.
    // one that never got within STRIKE_REACH (missed) rests its whole time: a witch on a ledge stays out of reach after a cover too
    public static boolean strikeArmed(boolean key, boolean onSight, long now, long outAt, long spentAt, boolean missed) {
        boolean rested = now - spentAt > STRIKE_AGAIN_TICKS;
        if (!key || missed && !rested) return false;
        return onSight && rested || outAt > spentAt && now >= outAt && now - outAt <= STRIKE_ARM_TICKS;
    }

    // (witch_strike) this witch is struck down now: in range and on about our floor with a line, the hp for a throw on the way in, no
    // crowd, no raid, and closeFight's own conditions
    public static boolean strike(double distance, double dy, float hp, boolean poisoned, boolean line, boolean shut, boolean blade,
                                 boolean weak, boolean creeperClose, boolean lavaClose, boolean otherLine, int melee, boolean raid) {
        return Math.abs(dy) <= STRIKE_HEIGHT && hp >= (poisoned ? STRIKE_HP_POISONED : STRIKE_HP) && melee < STRIKE_CROWD && !raid
                && closeFight(true, distance, STRIKE_RANGE, line, shut, blade, weak, creeperClose, lavaClose, otherLine, false);
    }

    // (witch_strike) the strike under way is not left for the witch's own line and throw. its throw landing, the poison and the hp
    // under the start's line included: turning round 4 to 9 blocks off takes every next throw (low hp ends it as any fight). another
    // shooter's line counts until the witch is in reach
    public static boolean strikeKeeps(double distance, boolean line, boolean shut, boolean creeperClose, boolean lavaClose, boolean otherLine) {
        return closeFight(true, distance, STRIKE_KEEP, line, shut, true, false, creeperClose, lavaClose, otherLine, distance <= STRIKE_REACH);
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
