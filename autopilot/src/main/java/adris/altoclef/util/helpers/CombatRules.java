package adris.altoclef.util.helpers;

import java.util.List;

// the pure half of "are we in a fight, and what do we do about our health bar". no world, just numbers, so the eat
// vs fight vs flee call can be tested without minecraft. MobDefenseChain feeds it real data and FoodChain listens.
//
// the bug this exists for: health <= 10 made the food chain eat, eating made the defense chain switch itself off, and
// vanilla cannot swing a sword while chewing. a piglin was very happy about this
public final class CombatRules {

    // a lit fuse this close and we do not sit down to eat. we do not run from it either, walking past is faster
    public static final double CREEPER_RANGE = 10;

    // "is it on top of us": the only range a fight starts from (it also has to have hit us), and the corner rule's
    public static final double CONTACT_RANGE = 3;
    // melee mobs this close make a crowd for the weapon pick and the crits. not a reason to run any more, just to swing
    // for damage per second
    public static final double SWARM_RANGE = 6;
    // at or below FLEE_HEALTH anything angry this close is a reason to leave
    public static final double LOW_HP_RANGE = 8;

    // at or below this (half hearts) in a fight we leave instead of trading blows. the one hp line: the commitment, the
    // chain's checks and the kill aura's shield gate all read this and nothing else
    public static final float FLEE_HEALTH = 8;
    // the one exception, and it is a named one: a heavy hitter (hoglin, brute, vindicator...) lands 8 to 13
    // in one swing, so at 10 hp it is already "one hit from the respawn screen" and not a fight to start or to stay in.
    // nearly everything else hits for less than 8 (the wither skeleton is a plain fight with its own bail, see
    // CombatCommit.lowHit), which is why the flee line is where it is
    public static final float HEAVY_FLEE_HEALTH = 10;
    // at or below this a bite is better than a fight we are losing, as long as nothing is on top of us
    public static final float CRITICAL_HEALTH = 4;
    public static final double QUICK_BITE_CLEARANCE = 3;
    // a run may sit down to a bite when the nearest thing angry at us is at least RUN_BITE_START away (and nothing that shoots
    // has a line on us), and once it has started it is only dropped when somebody gets inside RUN_BITE_ABORT. one line for
    // both made a follower at 9 cancel every bite, and a bite that never lands is just a slower run.
    // the arithmetic: a bite is 32 ticks (1.6 s) and a chewing player walks at a fifth of the speed, about 0.9 blocks a second
    // (and cannot sprint). a zombie goes about 2.3 (the speed attribute counts twice for a mob, once as the speed and once as
    // the forward input), so it gains about 1.5 blocks a second, 2.4 over a bite: a bite started at 10 ends with it at 7.6,
    // 2.6 blocks clear of the abort line. a spider (0.3) goes about 4 and gains 5.1 over a bite, a baby zombie (0.345) about
    // 5.2 and gains 6.9: no pair of lines gives those margin at 10, and widening the abort line would drop every bite, so
    // they are kept out of "may start" instead: nothing that fast within RUN_BITE_START_FAST, which is the abort line plus
    // the worst gain (6.9) plus a block of slack, after which they end a bite at 6 or more
    public static final double RUN_BITE_START = 10;
    public static final double RUN_BITE_ABORT = 5;
    public static final double RUN_BITE_START_FAST = 13;
    // (Tuning run_bite_wither, route jar 3: 0 turns it off) a run starts no bite while a wither skeleton is within this. it
    // chases at 1.2 times its speed, about 3.3 blocks a second; over a bite it closes 3.8 on a chewing buddy and 5.3 on one
    // the run has stood still at its goal, its reach is about 2, and a second more (3.3) goes by before the run is up to
    // speed again: 10.6. route jar 2 run 1 started bites at 10 and 11 with one following, and each was followed by a 4.5 hit
    // within four seconds, so 14
    public static final double RUN_BITE_WITHER = 14;
    // a mob with at least this movement speed attribute is "fast" for the bite (spiders, baby zombies, vindicators, and an
    // angry zombified piglin at 0.23 + 0.05; a plain zombie is 0.23, a skeleton 0.25). the epsilon is float noise on 0.28
    public static final double FAST_MOB_SPEED = 0.28 - 1e-6;
    // a shooter this far off with a line to us counts as "being shot at": no sitting down to a meal in its sights
    public static final double SHOOTER_RANGE = 15;
    // a committed melee fight has the shield up from this far out: most things swing once every 20 ticks or so and the
    // shield needs 5 to block. up, it holds one block past that, our own swing knocks the target back a bit and every
    // re-raise is 5 ticks of no block
    public static final double FIGHT_SHIELD_RANGE = CONTACT_RANGE + 1.5;
    public static final double FIGHT_SHIELD_HOLD = FIGHT_SHIELD_RANGE + 1;
    // on a rim (see rimShield) a melee foe this close is one hit from knocking us off
    public static final double RIM_SHIELD_FOE_RANGE = 4;
    // a cube counts as on us this close (EntityHelper). a flat CONTACT_RANGE was a small cube's reach, but a size 4 one is two
    // blocks wide and bites from past 3, so its first hit was in before it was a foe. its own width on top covers every size
    public static double cubeBiteRange(double width) {
        return CONTACT_RANGE + width;
    }
    // a cube or an angry piglin this close on a rim starts the fight before its first hit (CombatCommit.rimEngage). a big
    // cube covers three blocks in one hop, so at three the hit was in before the fight was. the fight lets go at
    // RIM_RELEASE, one block past it
    public static final double RIM_ENGAGE_RANGE = 5;
    public static final double RIM_RELEASE = RIM_ENGAGE_RANGE + 1;

    // (Tuning cube_rim_flat, a fault fix of 19 Dec 2026, on) how far off the rim fight's foe is for its release: a magma cube over
    // the flat, for a big one goes up past 4 blocks in a hop and comes down within one hop and its reach, 5.8 (size 4). 4.7 off and
    // 4.5 up it read 6.5 and was let go, the route walked on under it and it knocked the buddy off a one-wide bridge
    // (realfort-t2j r21). everything else as it was: no place of theirs is kept (Foe.x), and a slime hops 1.25 high
    public static double rimDistance(CombatCommit.Foe foe, double x, double z) {
        if (!"magma_cube".equals(foe.splitType()) || Tuning.get("cube_rim_flat", 0) <= 0) return foe.distance();
        return Math.min(foe.distance(), Math.hypot(foe.x() - x, foe.z() - z));
    }

    // (Tuning cube_rim_fallen, a fault fix of 24 Dec 2026, on) a cube this far under the feet is no longer over us in a hop but off the
    // rim itself: its distance is the plain one again. over the flat alone one that had dropped off the bridge stayed "near" at 25
    // blocks down, the fight held on to it at the edge with two blazes about, and the buddy went over (realfort-dag08anker run 9)
    public static final double CUBE_FALLEN = 4;

    public static double rimDistance(CombatCommit.Foe foe, double x, double y, double z) {
        return cubeFallen(foe.y(), y) ? foe.distance() : rimDistance(foe, x, z);
    }

    public static boolean cubeFallen(double cubeY, double y) {
        return Tuning.get("cube_rim_fallen", 1) > 0 && y - cubeY >= CUBE_FALLEN;
    }

    // the run's rim shield (rimRunFoe) looks this far: it stops the run, so only for what is about to land
    public static final double RIM_RUN_RANGE = 3;
    // the run's rim shield is up this many ticks in a row on one foe and then the run moves on, so it can never pin us there
    // (the commit's corner timer is held while it is up, see CombatCommit.pauseCorner)
    public static final int RIM_HOLD_TICKS = 60;

    // the meal rules, all in one place so the food chain and the tests read the same numbers.
    // natural regeneration only runs with the hunger bar at 18 or more, so hurt and under it means eat until it is there.
    // the older rules (hp under BRUISED_HEALTH, or hunger at HUNGRY_AT or less) leave a band where a bot neither regenerates
    // nor eats, and this closes it
    public static final int REGEN_HUNGER = 18;
    // any missing hp counts. at 18.6 with the bar on 17 nothing regenerates and nothing eats, and the next fight starts
    // from there. a steak into a bar of 17 wastes a few points, the bag carries plenty
    public static final float HURT_HEALTH = 20;
    // at or below this health any hunger under 20 is a meal
    public static final float DESPERATE_HEALTH = 10;
    // the older rules (the food chain config defaults): hungry at or below HUNGRY_AT, or below BRUISED_HEALTH with a
    // bar that is above it
    public static final int HUNGRY_AT = 10;
    public static final int BRUISED_HEALTH = 14;

    private CombatRules() {
    }

    // hurt, and the hunger bar is under the line where we start healing by ourselves
    public static boolean healingMeal(float health, int hunger) {
        return health < HURT_HEALTH && hunger < REGEN_HUNGER;
    }

    // standing still only heals if the bar is high enough or there is something to eat that does it
    public static boolean canRegen(int hunger, boolean healFood) {
        return hunger >= REGEN_HUNGER || healFood;
    }

    public static boolean desperateMeal(float health, int hunger) {
        return health <= DESPERATE_HEALTH && hunger < 20;
    }

    // hungry enough for a bite in a fight. burning counts at any bar short of full: fire takes 1 a second through armor for
    // 15 seconds after lava, and only a full bar with saturation in it heals faster than that (up to 2 a second). at 18 the
    // slow regen loses to the fire
    public static boolean fightHungry(int hunger, boolean burning) {
        return hunger < REGEN_HUNGER || (burning && hunger < 20);
    }

    // (Tuning poison_hungry, a fix of poison_eat of 11 Dec 2026, on) poison counts as burning does: 1 hp every 1.25 s, and only
    // a full bar with saturation in it heals faster (up to 2 a second); at 18 or 19 the slow regen loses. poison_eat let a
    // poisoned buddy bite near a witch, but no meal rule wanted one above 17: three witch deaths in a cave on one day, each
    // a single poison splash taking 17-20 hp at saturation 0 with no meal (cascade realfort-mobs9 r2, r22, r37, 11 Dec)
    public static boolean poisonHungryOn() {
        return Tuning.get("poison_hungry", 0) > 0;
    }

    // the bar's condition for a bite in a fight: burning, or poisoned with poison_hungry, counts at any bar short of full
    public static boolean fightHungry(int hunger, boolean burning, boolean poisoned, boolean poisonKey) {
        return fightHungry(hunger, burning || (poisonKey && poisoned));
    }

    // (Tuning cave_topup, 11 Dec 2026, on) under the ground of the overworld the bar is kept full while nothing is near: a witch
    // in a cave splashes from 10 blocks, and its poison is outhealed only at a full bar with saturation in it. the cave deaths
    // came at a bar of 16 to 20 with saturation 0 to 1 (the rig's realfort-mobs9 r2, r22, r37 and wide2 r48,
    // 11 Dec); saturation is spent before the bar drops, so a bar under 20 means none is left. the bag keeps a reserve: the
    // buddy goes looking for food on no order, so a top-up never eats into the last CAVE_TOPUP_RESERVE points
    public static final int CAVE_TOPUP_RESERVE = 48;

    public static boolean netherTopupOn() {
        return Tuning.get("nether_topup", 1) > 0;
    }

    // (Tuning nether_topup, 13 Dec 2026) in the nether, a bar under 20, the bag above the reserve, and the run's bite lines
    // clear: no wither skeleton within RUN_BITE_WITHER (a bite takes 1.6 s at a fifth of the walk, one closes about 3 blocks
    // a second: a whole bite needs a start 10 to 11 off), no blaze within RUN_BITE_START. the caller adds the calm stance and
    // nobody shooting (the critic, 13 Dec 2026)
    public static boolean netherTopup(boolean on, boolean nether, int hunger, int foodScore, double nearestWither, double nearestBlaze) {
        return on && nether && hunger < 20 && foodScore >= CAVE_TOPUP_RESERVE
                && nearestWither >= RUN_BITE_WITHER && nearestBlaze >= RUN_BITE_START;
    }

    // (Tuning nether_topup_sight, a fix of 13 Dec 2026, on) the nether top-up's gate by what can reach a chewing buddy, not
    // by distance alone: the 14 m gate fired in none of 18 smoke runs over the fortresses, where a wither skeleton is nearly
    // always within 14, and three wither deaths that night began their fight at a bar of 16-17 with no regen at all (t2c
    // r130, realfort-boven-proef-a5 r1, realfort-kubus-proef r2). a wither skeleton targets only what it sees, within its
    // follow range 16 (+11.5%); one with a line closes about 3 blocks a second on a chewing buddy (the critic, 13 Dec 2026)
    public static boolean netherTopupSightOn() {
        return Tuning.get("nether_topup_sight", 1) > 0;
    }

    // no wither skeleton this close at all (t2c r76: one walked in at 4.4 with the stance still calm)
    public static final double TOPUP_WITHER_NEAR = 6;
    // no wither skeleton within this with a line to us, or chasing (isAggressive, synced to the client)
    public static final double TOPUP_WITHER_SEEN = 18;
    // no blaze this close; a blaze with a line within SHOOTER_RANGE only counts without fire resistance (its balls are fire)
    public static final double TOPUP_BLAZE_NEAR = 3;
    // a top-up under way stops for a wither skeleton with a line or chasing within this, or any hostile within TOPUP_BREAK_NEAR
    public static final double TOPUP_BREAK_SEEN = 10;
    public static final double TOPUP_BREAK_NEAR = 5;

    // witherNear: the nearest live wither skeleton; witherSeen: the nearest with a line to us or chasing; blazeNear, blazeSeen
    // likewise (blazeSeen by its line only); hostileNear: the nearest hostile within TOPUP_BREAK_NEAR; fireRes: fire
    // resistance with more than its lava margin left
    public static boolean netherTopupSight(int hunger, int foodScore, double witherNear, double witherSeen, double blazeNear,
                                           double blazeSeen, double hostileNear, boolean fireRes) {
        return hunger < 20 && foodScore >= CAVE_TOPUP_RESERVE
                && netherTopupClear(witherNear, witherSeen, blazeNear, blazeSeen, hostileNear, fireRes);
    }

    // the gate's part that is about the mobs, for the log of how much of the time it is clear. it holds the stop's lines as
    // well: without them a blaze or a cube 3 to 5 off let a top-up start and stopped it on the same tick, every tick (the
    // first smoke, realfort-eten-proef, 13 Dec 2026: 50 stops in two runs on one lane)
    public static boolean netherTopupClear(double witherNear, double witherSeen, double blazeNear, double blazeSeen,
                                           double hostileNear, boolean fireRes) {
        return witherNear > TOPUP_WITHER_NEAR && witherSeen > TOPUP_WITHER_SEEN && blazeNear > TOPUP_BLAZE_NEAR
                && (fireRes || blazeSeen > SHOOTER_RANGE) && !netherTopupBreaks(witherSeen, hostileNear);
    }

    // a nether top-up under way stops: a wither skeleton with a line or chasing within TOPUP_BREAK_SEEN, or any hostile within
    // TOPUP_BREAK_NEAR
    public static boolean netherTopupBreaks(double witherSeen, double hostileNear) {
        return witherSeen <= TOPUP_BREAK_SEEN || hostileNear <= TOPUP_BREAK_NEAR;
    }

    public static boolean caveTopupOn() {
        return Tuning.get("cave_topup", 0) > 0;
    }

    // overworld: the nether has no sky light anywhere. sky light 0 at the feet: under the ground, or under a full roof
    public static boolean caveTopup(boolean on, boolean overworld, int skyLight, int hunger, int foodScore, boolean calm) {
        return on && overworld && skyLight == 0 && hunger < 20 && foodScore >= CAVE_TOPUP_RESERVE && calm;
    }

    // the chain asked for the wheel at this priority. a priority is a promise that something is running, so with no task
    // (or one that was born finished, a run we are already outside of) it is a zero. the live bug was eleven seconds of
    // "Mob Defense holds the wheel at 70.0 with nothing running"
    public static float wheelPriority(float priority, boolean hasTask, boolean taskFinished) {
        if (priority <= 0) return priority;
        return hasTask && !taskFinished ? priority : 0;
    }

    public enum Stance {
        // not fighting, eat whenever the food chain wants
        CALM,
        // fighting and healthy enough to keep at it. no eating, you cannot swing and chew
        FIGHT,
        // fighting and losing. run, eat once we are out of it
        FLEE,
        // fighting but about to die with nothing next to us, one bite is worth it
        EAT,
        // fighting and holding a gapple, which is what gapples are for
        EAT_GAPPLE;

        // the food chain may chew right now
        public boolean mayEat() {
            return this == CALM || this == EAT || this == EAT_GAPPLE;
        }
    }

    // above the flee line: healthy enough for the aura to put a shield up and for a fight to carry on
    public static boolean aboveFleeLine(float health) {
        return health > FLEE_HEALTH;
    }

    // the shield in every committed melee fight: the target is melee and close, or the pillager we walked up to (point blank
    // its bolts come from right where the shield faces). with a sword there is no crit hop for it to
    // veto (a sword never hops) and a melee target comes to us, one that never does is dropped by the stall rule. up: it is up
    // already, and then the hold range is the one asked
    public static boolean fightShield(boolean up, int targetId, List<CombatCommit.Foe> foes) {
        double reach = up ? FIGHT_SHIELD_HOLD : FIGHT_SHIELD_RANGE;
        for (CombatCommit.Foe foe : foes) {
            if (foe.id() == targetId && (foe.melee() || foe.patrol()) && foe.distance() <= reach) return true;
        }
        return false;
    }

    // the shield comes down for the walk up. a raised shield is a third of the speed and a mid jump lands short, and three blocks
    // of that under fire is longer than the hit it would have blocked. once it is in contact the path does not matter
    // (Tuning fight_shield_melee_walk, a fix of 28 Nov 2026, on) not for a melee target: it walks to us, and down until contact
    // the shield came up 0-4 ticks before its first blow, which lands at about 2 blocks; a block needs 5 on the server, which
    // counts about 2 behind. 110 of 120 wither skeleton blows that landed in a committed fight were the fight's first, the
    // shield raised late or just down (the read of 28 Nov), against FIGHT_SHIELD_RANGE above. the walk-up rule is for a
    // shooter or a patrol we close on
    public static boolean fightShieldDown(boolean pathLive, double targetDistance) {
        return fightShieldDown(pathLive, targetDistance, false, false);
    }

    public static boolean fightShieldDown(boolean pathLive, double targetDistance, boolean melee, boolean meleeWalkOn) {
        return pathLive && targetDistance > CONTACT_RANGE && !(meleeWalkOn && melee);
    }

    // whether the aura's shield holds us still. a fight never does: a paused path never gets its first tick, so nothing ever
    // walks anywhere (same word as MobDefenseChain.startShielding). the rim guard and the plain aura shield still do, standing is the point there
    public static boolean auraShieldStandsStill(boolean fighting) {
        return !fighting;
    }

    // a fully blocked hit skips the knockback (not for a hoglin or zoglin, they still throw us), so on a ledge above a drop the shield is up whenever a melee foe is close. a
    // creeper is not a melee foe to the rules and the aura keeps the shield off it anyway. shooters are the blazeInContact
    // flag's business (a blaze that came to bite), a skeleton at point blank is not a knockback problem
    public static boolean rimShield(boolean edgeNear, boolean blazeInContact, List<CombatCommit.Foe> foes) {
        return rimShield(edgeNear, blazeInContact, foes, false);
    }

    // lavaClose: a cube past arm's reach doesn't count. this shield stands us still and the aura can't land a swing from there, so
    // it would be the wait CombatCommit.rimEngage just talked us out of. one in reach keeps it, that stand has a swing in it
    public static boolean rimShield(boolean edgeNear, boolean blazeInContact, List<CombatCommit.Foe> foes, boolean lavaClose) {
        if (!edgeNear) return false;
        if (blazeInContact) return true;
        for (CombatCommit.Foe foe : foes) {
            if (lavaClose && foe.splitType() != null && !foe.inReach()) continue;
            if (foe.melee() && foe.distance() <= RIM_SHIELD_FOE_RANGE) return true;
        }
        return false;
    }

    // the edge scan (the way fight's engage reads it) looks as far as the engage does, the shield keeps its own closer rule. a
    // scan that only woke at the shield's four blocks made the engage work at four, and a hopping cube covers that in one go
    public static final double RIM_SCAN_RANGE = Math.max(RIM_SHIELD_FOE_RANGE, RIM_ENGAGE_RANGE);

    public static boolean rimScan(boolean blazeInContact, List<CombatCommit.Foe> foes) {
        if (blazeInContact) return true;
        for (CombatCommit.Foe foe : foes) {
            if (foe.melee() && foe.distance() <= RIM_SCAN_RANGE) return true;
        }
        return false;
    }

    // a plain melee foe whose hit shoves us (cubes of any size, an angry zombified piglin). heavy hitters, hoglins included, are
    // not it: the aura keeps its shield off them and a run from them is the heavy rules' business
    public static boolean rimKnocker(CombatCommit.Foe foe) {
        return foe.knocker() && foe.melee() && foe.kind() == CombatCommit.Kind.NORMAL;
    }

    // a slime or magma cube among them. target may be null
    public static boolean cubeAbout(List<CombatCommit.Foe> foes, CombatCommit.Foe target) {
        if (target != null && target.splitType() != null) return true;
        for (CombatCommit.Foe foe : foes) {
            if (foe.splitType() != null) return true;
        }
        return false;
    }

    // on a rim in a run: the closest foe within RIM_RUN_RANGE that is a knocker or has hit us (plain melee only), or null.
    // the run walks on with it biting and the next hit is the knock into the lava, so the shield goes up for it
    public static CombatCommit.Foe rimRunFoe(boolean edgeNear, List<CombatCommit.Foe> foes) {
        return rimRunFoe(edgeNear, foes, false);
    }

    // witherGoes (rim_wither_run): a wither skeleton is not one of them, the run outruns it (RimWither)
    public static CombatCommit.Foe rimRunFoe(boolean edgeNear, List<CombatCommit.Foe> foes, boolean witherGoes) {
        if (!edgeNear) return null;
        CombatCommit.Foe best = null;
        for (CombatCommit.Foe foe : foes) {
            if (witherGoes && foe.wither()) continue;
            if (!foe.melee() || foe.kind() != CombatCommit.Kind.NORMAL || foe.distance() > RIM_RUN_RANGE) continue;
            if (!foe.knocker() && !foe.hitUs()) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // nearestThreat is the distance to the closest mob that can actually hurt us (infinity for none)
    public static Stance stance(boolean inCombat, float health, double nearestThreat, boolean hasGapple) {
        return stance(inCombat, health, nearestThreat, hasGapple, true);
    }

    // hasFood: the food chain has something it would eat. without it the EAT stance is a promise nobody can keep (it still
    // sets the in-combat flag in the food chain and the bucket chain), so it is the flee stance instead
    public static Stance stance(boolean inCombat, float health, double nearestThreat, boolean hasGapple, boolean hasFood) {
        if (!inCombat) return Stance.CALM;
        if (health <= FLEE_HEALTH && hasGapple) return Stance.EAT_GAPPLE;
        if (health <= CRITICAL_HEALTH && nearestThreat > QUICK_BITE_CLEARANCE && hasFood) return Stance.EAT;
        if (health <= FLEE_HEALTH) return Stance.FLEE;
        return Stance.FIGHT;
    }
}
