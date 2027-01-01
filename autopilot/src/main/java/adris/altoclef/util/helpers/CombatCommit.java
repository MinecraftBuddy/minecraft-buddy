package adris.altoclef.util.helpers;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// the pure half of "do something about it, and then actually finish", for every dimension: mobs are ignored until one
// really needs dealing with, and then we commit. "really" is doing a lot of work there: the task walks on past crowds,
// shooters and lit creepers, only a mob chewing on us in contact or actual danger gets the wheel. a fight holds until
// its target is dead or gone, a run holds until we are far away and nothing is following. no world in here, just numbers, so every transition can be tested without minecraft.
// what differs between the overworld, the nether and the end is who counts as a foe and what kind of foe it is (FoeRules),
// the machine itself does not know where it is
//
// the thing it replaced is a stack of small latches (a fight latch, a charge latch, a run latch, a park timer, a hold)
// that each handed the wheel back when they expired. one commitment has one way in and one way out, and nothing in
// between lets go
public final class CombatCommit {

    // a mob that hit us is only a fight while it is this close. a skeleton plinking from ten blocks is answered by walking,
    // a moving target is a bad target
    public static final double CONTACT = CombatRules.CONTACT_RANGE;
    // the warden's sonic boom reaches about this far, and a boom is a run whatever the hp
    public static final double BOOM_RANGE = 15;
    public static final double RANGED_RUN_RANGE = 12;
    public static final float FLEE_HP = CombatRules.FLEE_HEALTH;
    // under this hp, with wither or fire on us, we do not pick a path fight
    public static final float LINGER_PICK_HP = 16;
    public static final double WITHER_PACK_RANGE = 10;
    // heavy hitters are run from at this hp instead (see CombatRules.HEAVY_FLEE_HEALTH for why it is its own number)
    public static final float HEAVY_FLEE_HP = CombatRules.HEAVY_FLEE_HEALTH;
    // at or below FLEE_HP anything angry this close is a reason to leave
    public static final double LOW_HP_RANGE = CombatRules.LOW_HP_RANGE;
    // "it hit us" is remembered this long. a skeleton that landed an arrow ten seconds ago and is still standing there
    // is the same skeleton
    public static final long HIT_MEMORY = 200;
    // a hit this recent is news (the cooldown only listens to news)
    public static final long FRESH = 5;

    // a fight target this far away and quiet for LOST_TICKS is somebody else's problem now. we are not chasing a zombie
    // across the map, the task has places to be
    public static final double LOST_RANGE = 6;
    public static final long LOST_TICKS = 60;
    // ten seconds of not getting any closer: it is on a pillar, across water, or just not coming
    public static final long STALL_TICKS = 200;
    public static final double PROGRESS = 0.5;
    // the target ran away this much from the best we had: that is the new baseline, not progress
    public static final double RUNAWAY_SLACK = 3;

    // a run is over 24 blocks out (flat) with nothing angry within 12 for two seconds, or at 25 s. it used to be 50/16/45,
    // which was a lot of jogging for one zombie
    public static final double RUN_DISTANCE = 24;
    public static final double RUN_CLEAR = 12;
    public static final long RUN_CLEAR_TICKS = 40;
    public static final long RUN_CAP = 500;
    // (pack_run_again) the second runs from one wither skeleton's pack inside the zone expiry (three minutes)
    public static final int PACK_RUNS_AGAIN = 2;
    // (wither_run_shake) the leg a clear run goes on while a wither skeleton is still after the buddy: at most this long
    public static final long SHAKE_CAP = 120;
    // a run that starts within this long of the end of one that was over as clear goes on from it: its origin, and RUN_DISTANCE
    // further than we stand. a run that was over at 24 blocks with nothing within 12 while three skeletons shot from 13 came
    // straight back as a new run, whose goal was any cell 24 from where it stood: the cheapest of those was back along the cave,
    // past the skeletons, and it ran there and out again until they shot it dead. (the cooldown and two seconds; a run ended by
    // its cap starts afresh from where it got to.) at most RERUN_LEGS legs in a row, then a run starts afresh
    public static final long RERUN_TICKS = CombatCommit.COOLDOWN + 40;
    public static final int RERUN_LEGS = 3;

    // cornered: a run that went nowhere for CORNER_TICKS with something on top of us (CORNER_RANGE), or for twice that with
    // something angry anywhere within CORNER_WATCH (a shooter we can't get away from). the window only runs while something
    // angry is within CORNER_WATCH, so standing still to eat does not count as being stuck
    public static final double CORNER_WATCH = LOW_HP_RANGE;
    public static final double CORNER_RANGE = CombatRules.CONTACT_RANGE;
    public static final long CORNER_TICKS = 60;
    public static final long CORNER_FAR_TICKS = 120;
    public static final double CORNER_PROGRESS = 1.5;

    // a run that has gone nowhere for this long with nothing angry within CORNER_WATCH is not a run, it is a bot standing at
    // a lava lake with a pathfinder that keeps saying no. over, instead of spinning until the cap. with something near the
    // cornered rule above already has an answer (fight it)
    public static final long RUN_STUCK_TICKS = 100;

    // a run that is really trying to move (a path executing, or the search came back with none) and has moved us less than this
    // far over this many such ticks with a melee foe in contact (ReachRules.MELEE_REACH, eye to box) has no room: it is the
    // cornered fight now and not after CORNER_TICKS. ticks where the run is not trying (the search still going, a bite, the air,
    // water) do not count at all: standing still there is by design and says nothing about room
    public static final long NO_ROOM_TICKS = 10;
    public static final double NO_ROOM_BLOCKS = 1;

    // after any commitment ends, only a fresh hit starts the next one. low hp too: only for something on top of us or one
    // that just hit us, see trigger
    public static final long COOLDOWN = 100;

    // a mob in contact that is standing in the path (or in the block we want to place) is a fight even before it swings:
    // walking past it is not an option when it is the thing in the way, and baritone will try to place a block into it
    // forever. no path progress for WAY_BOXED_TICKS with one in contact is the same thing in a 1 wide hole, where "the path"
    // is a pillar going nowhere. the cornered rule above is the run's version of this and wants 3 s, this one 1.5
    public static final long WAY_BOXED_TICKS = 30;
    public static final double WAY_PROGRESS = 1;
    // an in-the-way fight is over once it is this far off (and not hitting us), the path is clear again
    public static final double WAY_RELEASE = 4;
    // a flyer fight lets go this far past contact, so a blaze bobbing at the edge does not flip it on and off
    public static final double FLYER_SLACK = 1.5;
    // baritone drops the path for a tick or two between giving up on a place and the next search. that is not "we stopped
    // wanting to move", so the boxed clock only starts over after this long without a path
    public static final long WAY_GAP_TICKS = 10;

    // the target is a zombie we cannot reach and another melee mob that hit us stands in reach: after this long of that we
    // swing at the one that is actually there. two zombies taking turns through each other's i-frames are not this, the
    // target stays in reach for those
    public static final long TAKEOVER_TICKS = 20;

    // a crowd is this many foes actually on us (see engaged): a run whatever the hp. two is a fight, hurt or not
    public static final int CROWD_SIZE = 3;

    // a fast melee mob that already hit us this close is not outrun: at a run decision (low hp, crowd) it is the cornered fight
    public static final double FAST_FIGHT_RANGE = 4;
    // that corner lets go once the fast mob has been off us this long. one tick is not enough: its own hit knocks it past the range
    // above, and at low hp that would be us turning our back on the first bite
    public static final long FAST_CORNER_RELEASE_TICKS = 20;

    // a blaze this close on our own floor is worth the walk: past this, or hovering, is the chase the rods task warns about
    public static final double BLAZE_SWAP_RANGE = 6;
    public static final double BLAZE_FLOOR_HEIGHT = 1.5;

    // a run that keeps taking hits is not working. every hit knocks us out of contact, so a mob that runs in, swings, gets
    // knocked off and runs in again never added up to a second of anything. this many hits landed while we run (each one
    // counted once) and an armed bot turns on it
    public static final int RUN_HITS = 2;
    // hits in the first this many ticks of a run do not count. a crowd run starts with them on us, and they get their swings in
    // while we turn round and the first path comes back: that is why we are running, not news that it is not working.
    // (player i-frames are about 10 ticks and a zombie swings about every 20, so this is a swing or two each)
    public static final long RUN_HIT_GRACE = 30;

    // a sniper we could not get to (a cliff skeleton, one across water) is left alone this long, a lobber for LOBBER_GIVE_UP_TICKS.
    // the run out of its sight is cheap, the fight that stalls is not, so the sniper gets three times the patience
    public static final long SNIPER_GIVE_UP_TICKS = 1800;

    // a run from shooters is over once none of them has had a line to us this long (a leaf flickering in the way is not cover)
    public static final long LOS_CLEAR_TICKS = 20;

    // how far a lobber that hit us is still worth a fight (FoeRules.WITCH_HIT_RANGE is the same number from the other side:
    // how far a witch can be and still be what the poison is blamed on)
    public static final double LOBBER_RANGE = FoeRules.WITCH_HIT_RANGE;

    // a fight with a ranged foe we chose to go and get (a lobber, or a sniper that pinned us down) that stalled is not tried
    // again for this long: the next qualifying hit in that time is a run out of its range. thirty seconds, then it is a fight again
    public static final long LOBBER_GIVE_UP_TICKS = 600;

    // a lobber counts as landing hits for the next-target pick when its last one is this fresh. the witch throws about every three
    // seconds (60 tick attack interval) and half the throws miss, so FRESH (5 ticks) would almost never be true at the moment a
    // target dies
    public static final long LOBBER_PICK_TICKS = 100;

    // the tracker only lists hostiles closer than this, and it is how far a sniper can be and still pin us down
    public static final double FOE_RANGE = 16;
    // a piglin brute with a line on us this close is a run before its first swing (8 to 13 is most of the bar)
    public static final double BRUTE_RUN_RANGE = 12;
    // a wither skeleton with a line on us this close is a fight to start in the Nether, whatever else has a line on us: it is the
    // swordsman that walks up while the blazes shoot, and a path fight that waits for it is how we get hit from both sides
    // (not past WAY_RELEASE: a start further out than the release line would clear after the hold and start again, forever)
    public static final double WITHER_START_RANGE = WAY_RELEASE;
    // an in-the-way fight on a melee foe lets go only after the foe stood past WAY_RELEASE this long without hitting us. our own
    // swing knocks it back a block or two, and one tick out there is not the path being clear
    public static final long WAY_RELEASE_TICKS = 30;
    // a shooter with a line to us that hit us this lately counts as near for the low hp rule, whatever the distance
    public static final long SHOT_MEMORY = 100;
    // a shooter that was a reason not to eat stays one this long after it stops being (a line that flickers behind a tree, a
    // skeleton that steps out past the range): the meal is 1.6 s and one arrow in it is 4
    public static final long SHOT_LATCH = 60;

    // a ranged hit on us keeps the bite closed for SHOT_MEMORY ticks, however far off the shooter stood (past FOE_RANGE it is no foe
    // at all, so nothing else would remember it)
    public static long hitLatch(long until, long now) {
        return Math.max(until, now + SHOT_MEMORY);
    }
    // a shot this fresh (two seconds) breaks the run latch for the low hp rule: the latch is for fights that ended, not for arrows
    public static final long SHOT_FRESH = 40;

    // the bail line moves with how hard we are being hit: leave when a hit like the last big one would put us at or under
    // FLEE_HP, not when we are already there. the biggest single drop in the last NEXT_HIT_WINDOW ticks (capped, a fall or a
    // creeper is not a model for the next swing) is the guess. at armor 0 with hits of 3 to 5 the line sits at 11 to 13, in full
    // iron (about 2 an arrow) it is the old 10. checking "<= 8" only ever passed at 6 when the hits skip over 8
    public static final long NEXT_HIT_WINDOW = 40;
    public static final float NEXT_HIT_CAP = 6;
    // two steps further apart than this are not one continuous watch (the chain was off), a drop across the gap is no hit
    private static final long HIT_WATCH_GAP = 10;

    // whether a run is really trying to get somewhere this tick, for noRoomFight. the "search came back with no path" half is
    // only believed while it is the latest news: any path executing or search going takes the count of failures as the new base
    public static final class Drive {
        private int base;

        public boolean trying(boolean running, boolean pathing, boolean searching, int failures, boolean usingItem, boolean onGround,
                              boolean inWater) {
            if (!running || pathing || searching) {
                base = failures;
            }
            boolean failed = running && !pathing && !searching && failures > base;
            return running && (pathing || failed) && !usingItem && onGround && !inWater;
        }
    }

    // never hit us
    public static final long NEVER = Long.MAX_VALUE / 4;

    public enum Mode {
        NONE, FIGHT, RUN
    }

    // why a commitment started, so the chain can say so when it does
    public enum Why {
        NONE, HIT, LOW_HP, HEAVY, CORNERED,
        // it was standing in our path (or we were boxed in with it) and the path could not go on
        IN_WAY,
        // the run hit its cap with something still on our heels, so we turned around (boxed in rules, like CORNERED).
        // a run that something in contact keeps biting through turns around for the same reason
        CHASED,
        // enough of them on us at once (CROWD_SIZE): not a fight to take
        CROWD,
        // something hit us and we have nothing better than bare hands. a punch is not a fight, feet are
        UNARMED,
        // a lobber we already failed to get to hit us again: not another fight, a run out of its range
        LOBBER,
        // hurt, and a shooter with a line to us hit us lately: near enough to leave, whatever the distance
        SHOT,
        // a skeleton that is shooting us and we are fit to fight it: one target, till it is dead
        PINNED,
        // a cube or an angry piglin walked up to us on a lava rim: hit it first, its first hit is a knock into the lava
        RIM,
        // a creeper we already stepped from back beside us again (CreeperStep.REPEAT_WINDOW): stepping a third time is the
        // loop, leaving is not
        REPEAT_CREEPER,
        // melee only chasers we cannot outrun, and a pillar under us they cannot reach over (PerchRules)
        PERCH,
        // (the buddy's fork, S137 step 3, Tuning risk_flee) the danger meter is at flee: the buddy dies before it kills what is
        // on it, or its hp less the next three seconds' loss comes to the margin. it stands for the count rules (a crowd, the
        // flee line, a heavy hitter at its line, a hurt walk under shooters) where the meter decides the runs
        DANGER,
        // (the buddy's fork, Tuning wither_gap) two or three wither skeletons near at good health: the fight from a cell they
        // cannot enter, found or made, instead of the run (WitherGapRules)
        GAP
    }

    public enum Event {
        NONE, FIGHT_START, RUN_START,
        // the target died and somebody else was already on us, so no gap
        FIGHT_NEXT,
        FIGHT_DEAD, FIGHT_LOST, FIGHT_STALLED,
        // an in-the-way fight whose mob stepped off, the path is ours again
        FIGHT_CLEARED,
        FIGHT_TO_RUN,
        RUN_CLEAR, RUN_CAP, RUN_STUCK,
        RUN_TO_FIGHT,
        // the cap came with us still hurt and chased: a fight
        RUN_CHASED_FIGHT,
        // the perch starts and ends. the words are the perch notes', not CombatLog's
        PERCH_START, PERCH_END,
        // (skel_close_rule) the walk up to a skeleton stopped for a second one in sight, the brain's cover takes the buddy
        FIGHT_TO_COVER,
        // (skel_cover_over_runs) a run under the cover's hp line took a skeleton's arrow: it ends, the buddy digs in where it stands
        RUN_TO_COVER,
        // (Tuning wither_gap) the fight from a cell wither skeletons cannot enter starts and ends; the why, the cell and the
        // reason are in the gap note that goes out right after
        GAP_START, GAP_END
    }

    // what sort of foe it is, which is the only thing the machine needs to know about a species
    public enum Kind {
        NORMAL,
        // hovers where we cannot walk up to it (a blaze). it counts as a shooter (FoeRules.shoots), and like any shooter
        // it is only a fight once it is in contact
        FLYER,
        // lands 8 to 13 in one swing (hoglin, brute, vindicator): a run at HEAVY_FLEE_HP instead of FLEE_HP
        HEAVY,
        // not a fight at any hp (warden, wither): whatever fires, it is a run
        UNTOUCHABLE,
        // throws things from where it stands (the witch). a poison that keeps ticking is the hit, so one that hit us is a fight
        // from LOBBER_RANGE and not only in contact: it never walks up to us, and waiting for it is how a minute of poison happens
        LOBBER,
        // angry at us and not worth leaving: it teleports and chases, so a run is just free hits. fought to the end at any hp
        // (the water floor is the chain's, see EndermanWater). a calm one is never a foe at all
        ENDERMAN
    }

    // an angry hostile that can hurt us, as plain numbers. sinceHit: ticks since it hit us (NEVER for not yet)
    // reachGap: eye to the nearest point of its box, the three block reach (ReachRules). infinite when nobody measured
    // it, which is every foe that does not come from the world: the no room rule only believes a gap somebody really took
    // sight: it has a line to us (only asked for shooters that hit us lately, so false is the default and the cheap answer).
    // sinceHitBefore: ticks since the hit before the last one (NEVER for fewer than two), a shooter that keeps hitting us (nothing reads it since the pin window went, it is just carried)
    // fast: it moves at CombatRules.FAST_MOB_SPEED or better (spiders, slimes and magma cubes of any size, piglins, angry zombified piglins), so a run does not shake it
    // splitType: "slime" or "magma_cube" for the cube family, null for everything else. splits: it is big enough to leave splits
    // behind when it dies. x/y/z is where it stands (only read for the family, see splitHeir)
    public record Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind, double reachGap,
                      boolean sight, long sinceHitBefore, boolean fast, String splitType, boolean splits, double x, double y, double z,
                      boolean knocker, boolean brute, boolean wet, boolean wither, boolean patrol) {
        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind, double reachGap,
                   boolean sight, long sinceHitBefore, boolean fast, String splitType, boolean splits, double x, double y, double z,
                   boolean knocker, boolean brute, boolean wet, boolean wither) {
            this(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, false);
        }

        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind, double reachGap,
                   boolean sight, long sinceHitBefore, boolean fast, String splitType, boolean splits, double x, double y, double z,
                   boolean knocker) {
            this(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, false, false, false, false);
        }

        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind, double reachGap,
                   boolean sight, long sinceHitBefore, boolean fast) {
            this(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, null, false, 0, 0, 0, false, false, false, false, false);
        }

        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind, double reachGap,
                   boolean sight, long sinceHitBefore) {
            this(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, false);
        }

        public Foe withFast(boolean fast) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        // knocker: a melee hit of its shoves us (cubes of any size, an angry zombified piglin), see CombatRules.rimKnocker
        public Foe withKnocker(boolean knocker) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        // brute: a piglin brute, the one heavy hitter we run from before it swings (see bruteComing)
        public Foe withBrute(boolean brute) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        // wither: a wither skeleton, the fortress swordsman we start on when it comes within WITHER_START_RANGE (see witherComing)
        public Foe withWither(boolean wither) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        // patrol: a pillager and we are dressed and armed for it (FoeRules.patrol). it keeps up with a run at 0.35 and a run kills
        // nothing, so a pack of them is one target at a time until the hp line, not a crowd or a second shooter to leave
        public Foe withPatrol(boolean patrol) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        // wet: it, or we, are in the water. a trident drowned in the sea is not a skeleton on a ledge, see sniper
        public Foe withWet(boolean wet) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        // (S137, the repair after smoke9, Tuning risk_blaze_bite) a blaze in its bite during the meter's run: a melee chaser, so
        // the hits it lands through the run and a lost flee turn on it as on a wither skeleton (DangerShadow.biting)
        public Foe inBite() {
            return new Foe(id, distance, false, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        public Foe withSplit(String splitType, boolean splits, double x, double y, double z) {
            return new Foe(id, distance, ranged, creeper, sinceHit, kind, reachGap, sight, sinceHitBefore, fast, splitType, splits, x, y, z, knocker, brute, wet, wither, patrol);
        }

        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind, double reachGap) {
            this(id, distance, ranged, creeper, sinceHit, kind, reachGap, false, NEVER);
        }

        // a plain mob
        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit) {
            this(id, distance, ranged, creeper, sinceHit, Kind.NORMAL);
        }

        public Foe(int id, double distance, boolean ranged, boolean creeper, long sinceHit, Kind kind) {
            this(id, distance, ranged, creeper, sinceHit, kind, Double.POSITIVE_INFINITY);
        }

        // how far away a hit of its counts as "on us" for the fight rules: in contact, or for a lobber where it stands
        public double strikeRange() {
            return kind == Kind.LOBBER ? LOBBER_RANGE : CONTACT;
        }

        // close enough that a swing of ours lands, by the three block number
        public boolean inReach() {
            return reachGap <= ReachRules.MELEE_REACH;
        }

        // close enough that the kill task swings instead of letting it come (ReachRules.killReach, on a plain player's arm). the
        // aura goes by inReach, so for the last 0.3 of it the aura may swing and the task won't
        public boolean inTaskReach() {
            return reachGap <= ReachRules.MELEE_REACH - ReachRules.KILL_REACH_MARGIN;
        }

        // never a reason to run, whatever the hp or the headcount
        public boolean standsAndFights() {
            return kind == Kind.ENDERMAN;
        }

        public boolean melee() {
            return !ranged && !creeper;
        }

        public boolean hitUs() {
            return sinceHit <= HIT_MEMORY;
        }

        public boolean fresh() {
            return sinceHit <= FRESH;
        }

        // a plain bow-and-arrow sort of shooter: no lobber (own rule), no hoverer, nothing we only run from. none of them in the
        // water: nobody walks up to a skeleton by swimming, and a trident drowned out there swims faster than we do, so the
        // hp runs stay on (the lone sniper exemption would pin us in a fight we cannot take)
        public boolean sniper() {
            return bow() && !wet;
        }

        // the sniper with the water left out: a skeleton up to its knees still shoots, and on a swim every one of them reads as wet
        public boolean bow() {
            return ranged && !creeper && kind == Kind.NORMAL;
        }

        // it shot us lately and still has a line: at low hp that is as good as standing next to us
        public boolean shooting() {
            return ranged && !creeper && sight && distance <= FOE_RANGE && sinceHit <= SHOT_MEMORY;
        }

        // this one is a run, not a fight, at this hp
        public boolean mustRun(float health) {
            return kind == Kind.UNTOUCHABLE || (kind == Kind.HEAVY && health <= HEAVY_FLEE_HP);
        }

        // something we only ever run from, close enough to matter. the warden: within 8, or booming us from out to 15. a
        // heavy hitter only once it has got to us (hit us from within 8, or in contact): one just standing around in a
        // bastion is walked past like anything else, otherwise the nether is one long jog
        public boolean danger(float health) {
            if (!mustRun(health)) return false;
            // (a shooter of them from twelve: a trident drowned throws from ten, so eight let the throw come first)
            if (kind == Kind.UNTOUCHABLE) return distance <= (ranged ? RANGED_RUN_RANGE : LOW_HP_RANGE) || (hitUs() && distance <= BOOM_RANGE);
            return distance <= CONTACT || (hitUs() && distance <= LOW_HP_RANGE);
        }
    }

    // everything one tick of the machine wants to know. target is the foe we are fighting looked up on its own (it can be
    // alive and outside the foe list), null when it is dead or gone. way is the path's side of things. armed: anything better
    // than a fist in the bag (a sword, an axe, or a tool that hits harder than a hand)
    // trying: the run is really trying to get somewhere this tick, see noRoomFight. false by default, so nothing that does not say
    // so can flip a run into a fight with it
    // creeperRepeat: CreeperStep just started a step on a creeper that came back (CreeperStep.escalate), idle makes it a run
    // body: hunger, food and whether a heal-up hold is allowed at all (RecoverHold). NONE by default, which never holds
    // boxed: every side of us is a wall or a mob (BoxRules), so a run has nowhere to go. false by default
    // nextHit: the machine's own guess at the next hit (see NEXT_HIT_WINDOW), filled in by step() from the hp it watches. whatever
    // a caller puts there is replaced, 0 by default
    // watched: a shooter that is not a foe (an uncharged blaze at range is not in the hostile list) has a line to us right now. only the
    // heal-up hold's re-run reads it, so it breaks the line before the meal and not after. false by default
    // lingering: wither, poison or fire is on us right now, so the damage keeps coming after the swing that started it. false by default
    public record Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying,
                       boolean creeperRepeat, RecoverHold.Body body, boolean boxed, float nextHit, boolean watched, boolean lingering) {
        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying,
                    boolean creeperRepeat, RecoverHold.Body body, boolean boxed, float nextHit, boolean watched) {
            this(now, health, x, z, foes, target, way, armed, trying, creeperRepeat, body, boxed, nextHit, watched, false);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying,
                    boolean creeperRepeat, RecoverHold.Body body, boolean boxed, float nextHit) {
            this(now, health, x, z, foes, target, way, armed, trying, creeperRepeat, body, boxed, nextHit, false, false);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying,
                    boolean creeperRepeat, RecoverHold.Body body, boolean boxed) {
            this(now, health, x, z, foes, target, way, armed, trying, creeperRepeat, body, boxed, 0);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying,
                    boolean creeperRepeat, RecoverHold.Body body) {
            this(now, health, x, z, foes, target, way, armed, trying, creeperRepeat, body, false);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying,
                    boolean creeperRepeat) {
            this(now, health, x, z, foes, target, way, armed, trying, creeperRepeat, RecoverHold.Body.NONE);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed, boolean trying) {
            this(now, health, x, z, foes, target, way, armed, trying, false);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way, boolean armed) {
            this(now, health, x, z, foes, target, way, armed, false);
        }

        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target, Way way) {
            this(now, health, x, z, foes, target, way, true, false);
        }

        // no path in the picture
        public Tick(long now, float health, double x, double z, List<Foe> foes, Foe target) {
            this(now, health, x, z, foes, target, Way.NONE, true, false);
        }

        // hp is at or under the bail line, counting the next hit
        public boolean low() {
            return health - nextHit <= FLEE_HP;
        }

        // hp as the heavy hitter rules see it. their line is the higher of HEAVY_FLEE_HP and the moving one, so past the 2 it
        // already sits above the flee line the hp slides down by the rest, instead of every call learning a second number
        public float guardHealth() {
            return CombatCommit.guardHealth(health, nextHit);
        }

        Tick withNextHit(float hit) {
            return new Tick(now, health, x, z, foes, target, way, armed, trying, creeperRepeat, body, boxed, hit, watched, lingering);
        }

        Tick withNow(long at) {
            return new Tick(at, health, x, z, foes, target, way, armed, trying, creeperRepeat, body, boxed, nextHit, watched, lingering);
        }
    }

    // inWay: ids of mobs sitting in the next few path nodes or the block baritone wants to place. pathing: something wants us
    // to move (a path or a search going), y: our height, a pillar out of a hole is progress too
    // weapon: a sword or an axe in the bag (not just a tool), which is what an in the way fight or a walk up to a skeleton needs.
    // true when nobody asked
    // rim: we stand on a lava rim or a ledge over a drop (LavaShore.edgeNear) with a melee foe close, path or no path
    // lavaClose: lava within LavaShore.GROUND_CLEAR of us. only a cube ever asks, so the brain only looks with one about
    // lavaDepth: how far below the feet that lava lies, -1 when nobody looked
    public record Way(Set<Integer> inWay, boolean pathing, double y, boolean weapon, boolean rim, boolean lavaClose, int lavaDepth) {
        public static final Way NONE = new Way(Set.of(), false, 0);

        public Way(Set<Integer> inWay, boolean pathing, double y) {
            this(inWay, pathing, y, true);
        }

        public Way(Set<Integer> inWay, boolean pathing, double y, boolean weapon) {
            this(inWay, pathing, y, weapon, false, false, -1);
        }

        public Way withRim(boolean rim) {
            return new Way(inWay, pathing, y, weapon, rim, lavaClose, lavaDepth);
        }

        public Way withLavaClose(boolean lavaClose) {
            return new Way(inWay, pathing, y, weapon, rim, lavaClose, lavaDepth);
        }

        public Way withLavaDepth(int lavaDepth) {
            return new Way(inWay, pathing, y, weapon, rim, lavaClose, lavaDepth);
        }

        // the lava as the cube's rules read it (cubeLava below)
        public boolean cubeLava() {
            return CombatCommit.cubeLava(lavaClose, lavaDepth);
        }
    }

    // (Tuning cube_low_lava, a fault fix of 24 Dec 2026, on) a cube is left alone by lava, with no rim fight, no shield past arm's
    // reach and a let-go, since the wait for it would be a stand beside that lava. lava further below the feet than CUBE_LAVA_DEPTH is
    // a drop like any other: a pool seven down and on the other side switched all three off, and a cube on the route threw the
    // buddy off the rim at 20 hp (realfort-t2o run 6). a one wide bridge with lava two under its floor keeps the old rule
    static final int CUBE_LAVA_DEPTH = 3;

    public static boolean cubeLava(boolean lavaClose, int lavaDepth) {
        return lavaClose && !(lavaDepth > CUBE_LAVA_DEPTH && Tuning.get("cube_low_lava", 1) > 0);
    }

    // what started a commitment: the mob, and the reason (HEAVY and LOW_HP are runs, the foe is just who to name)
    public record Trigger(Why why, Foe foe) {
    }

    // the rule for "does anything here really need dealing with". almost always no: a crowd around us, a skeleton
    // shooting from range, a lit creeper and a zombie ten blocks off are all scenery and the task walks on.
    // freshOnly is the cooldown. danger is never old news, low hp only counts something in contact or a fresh hit, and
    // the fight only a fresh hit.
    // 1. something we never fight at this hp has got to us (a heavy hitter at 10 hp that hit us or is in contact, the
    //    warden within 8 or booming us): a run
    // 2. we are hurt and something angry is within 8 (or a shooter with a line to us has hit us in the last SHOT_MEMORY ticks,
    //    from anywhere): a run. in the cooldown only if it is on top of us or just hit us,
    //    a run that ran out of time or a fight we turned around for ends with the others still about, and "within 8"
    //    alone would start the same run all over again
    // 3. it hit us and it is in contact: a fight. hitting back is the only way that one stops
    public static Trigger trigger(float health, List<Foe> foes, boolean freshOnly) {
        return trigger(health, 0, foes, freshOnly);
    }

    static float guardHealth(float health, float nextHit) {
        return health - Math.max(0, nextHit - (HEAVY_FLEE_HP - FLEE_HP));
    }

    public static Trigger trigger(float health, float nextHit, List<Foe> foes, boolean freshOnly) {
        return trigger(health, nextHit, nextHit, foes, freshOnly);
    }

    // lowHit is what the low hp line projects, nextHit still feeds the heavy hitter guard. they differ in a one on one fight
    // (see lowHit), where the real hp is the line and not the hp after the next swing lands
    static Trigger trigger(float health, float nextHit, float lowHit, List<Foe> foes, boolean freshOnly) {
        return trigger(health, nextHit, lowHit, foes, freshOnly, false);
    }

    // onFight: there is a fight target (see shooterFight)
    static Trigger trigger(float health, float nextHit, float lowHit, List<Foe> foes, boolean freshOnly, boolean onFight) {
        float guard = guardHealth(health, nextHit);
        Foe danger = null;
        Foe near = null;
        int on = 0;
        boolean shot = false;
        for (Foe foe : foes) {
            if (foe.danger(guard) && (danger == null || foe.distance < danger.distance)) danger = foe;
            boolean counts = !freshOnly || foe.distance <= CONTACT || foe.fresh();
            // a shooter with a line that hit us lately is near enough, however far it stands
            if (counts && (foe.distance <= LOW_HP_RANGE || foe.shooting()) && (near == null || foe.distance < near.distance)) near = foe;
            if (foe.kind() == Kind.NORMAL && !foe.creeper() && !foe.ranged() && engaged(foe, freshOnly)) on++;
            if (foe.ranged() && !foe.creeper() && foe.shooting()) shot = true;
        }
        if (danger != null) return new Trigger(Why.HEAVY, danger);
        // (a crowd as the crowd rule counts it, the skeleton on us among them, is that rule's and not a low hp run)
        float line = crowded(health, foes, freshOnly, onFight) ? FLEE_HP : fleeLine(on, shot);
        // (the buddy's fork: a lone wither skeleton is a fight we stay in before it is our target too, see lowHit and loneWither)
        if (loneWither(foes, freshOnly, guard) || (witherPairFight() && witherPair(foes, freshOnly, guard))) {
            lowHit = Math.min(lowHit, LINGER_HIT);
        }
        if (health - lowHit <= line && near != null && !shooterFight(foes, freshOnly, guard, onFight)) return new Trigger(near.distance <= LOW_HP_RANGE ? Why.LOW_HP : Why.SHOT, near);
        Foe hit = hitInContact(foes, freshOnly);
        return hit == null ? null : new Trigger(Why.HIT, hit);
    }

    // one wither skeleton on our floor and nothing else on us, shooting at us or dangerous: the hp line is the one a fight
    // against it keeps (lowHit), not the one after its next 4.5. a skeleton that hit us on the walk, outside a fight, sent us
    // off at 12 hp; in a fortress's corridors the run's path turned back into it and a bite on the way stopped us, five hits
    // taken running and seven of eight from the front with the shield down, where the fight's shield had taken all three it
    // was up for (attempt 220, 4 Nov 2026)
    static boolean loneWither(List<Foe> foes, boolean freshOnly, float guard) {
        int withers = 0;
        int on = 0;
        for (Foe foe : foes) {
            if (foe.danger(guard)) return false;
            if (foe.creeper() && foe.distance() <= LOW_HP_RANGE) return false;
            if (foe.shooting()) return false;
            if (foe.wither() && foe.distance() <= WITHER_PACK_RANGE && Math.abs(foe.y()) <= 4) withers++;
            if (foe.melee() && engaged(foe, freshOnly)) on++;
        }
        return withers == 1 && on <= 1;
    }

    // Tuning wither_pair_fight (off; 12 Nov 2026): two wither skeletons on our floor and nothing else on us, shooting at us or
    // dangerous, are fought where we stand, the nearest first, down to WITHER_PAIR_LINE (the company line of two, fleeLine)
    // with the fight's own projected hit (LINGER_HIT), not the next 4.5. the run from a pair is what killed under the potion:
    // 9 of 11 such deaths began 'RUN from 2 wither_skeletons [HEAVY]', 6 of them at full hp; the pair kept pace and hit from
    // behind (the read of 12 Nov 2026, 12:10). three or more stay a run
    static final float WITHER_PAIR_LINE = FLEE_HP + 2; // (FLEE_HP + COMPANY_FLEE_STEP, declared below)

    static boolean witherPairFight() {
        return Tuning.get("wither_pair_fight", 0) > 0;
    }

    // Tuning wither_pair_start (1 Dec 2026, the critic on the pair fight from a base): the hp above which the pair fight
    // begins, never below its bail line plus the fight's projected hit (WITHER_PAIR_LINE + LINGER_HIT, 12, the default). A
    // fight begun at 12.1-15 is one blow or a wither tick from the LOW_HP run in contact, the run that killed; 16 asks for room
    static float witherPairStart() {
        return Math.max(WITHER_PAIR_LINE + LINGER_HIT, (float) Tuning.get("wither_pair_start", 0));
    }

    // exactly two wither skeletons on our floor within WITHER_PACK_RANGE, no more than the two on us, none dangerous, no creeper
    // close and no shooter with a line that hit us lately
    static boolean witherPair(List<Foe> foes, boolean freshOnly, float guard) {
        int withers = 0;
        int on = 0;
        for (Foe foe : foes) {
            if (foe.danger(guard)) return false;
            if (foe.creeper() && foe.distance() <= LOW_HP_RANGE) return false;
            if (foe.shooting()) return false;
            if (foe.wither() && foe.distance() <= WITHER_PACK_RANGE && Math.abs(foe.y()) <= 4) withers++;
            if (foe.melee() && engaged(foe, freshOnly)) on++;
        }
        return withers == 2 && on <= 2;
    }

    // the low hp line with company short of a crowd: two more with a second plain melee mob on us, two more with a shooter that
    // has a line on us while one is. one zombie after another in a cave at y -51, never three on it at once (so no crowd), each
    // killed and each landing a hit first: it left at 9 hp with two zombies and a skeleton on it and was dead before the run got
    // going, in full iron (the runner, 3 Nov 2026, attempt 96). a crowd keeps its own rule (at any hp), and heavy hitters,
    // creepers and anything alone keep FLEE_HP
    static final float COMPANY_FLEE_STEP = 2;

    static float fleeLine(int on, boolean shot) {
        if (on == 0 || on >= CROWD_SIZE) return FLEE_HP;
        return FLEE_HP + (on >= 2 ? COMPANY_FLEE_STEP : 0) + (shot ? COMPANY_FLEE_STEP : 0);
    }

    // the closest thing that hit us and is close enough to swing at
    private static Foe hitInContact(List<Foe> foes, boolean freshOnly) {
        Foe hit = null;
        for (Foe foe : foes) {
            boolean hitCounts = freshOnly ? foe.fresh() : foe.hitUs();
            if (hitCounts && foe.distance <= foe.strikeRange() && (hit == null || foe.distance < hit.distance)) hit = foe;
        }
        return hit;
    }

    // actually on us: it hit us and is within the swarm range, or it is in contact and could hit us (no creepers, those are
    // the creeper step's). bystanders do not count, three zombies milling about at five blocks are scenery as usual
    static boolean engaged(Foe foe, boolean freshOnly) {
        boolean hit = freshOnly ? foe.fresh() : foe.hitUs();
        if (hit && foe.distance() <= CombatRules.SWARM_RANGE) return true;
        return !foe.creeper() && foe.distance() <= CONTACT;
    }

    // one skeleton that is shooting us and at most one melee mob on us: kill the melee one in contact, then walk up to the skeleton and kill that. none
    // of the hp runs (LOW_HP, SHOT) apply to it: in a cave there is no outrunning arrows, every run was just
    // more arrows in the back and the skeleton never died. this deliberately beats the old "bail at hp 8" line for this one shape.
    // two shooters, a creeper close, a third mob on us or anything the danger rules want is not this shape, those keep their runs
    static boolean shooterFight(List<Foe> foes, boolean freshOnly, float guard) {
        return shooterFight(foes, freshOnly, guard, false);
    }

    // onFight: a fight is on, so a sniper that hit us lately still counts as landing arrows when its line flickers or it reloads
    static boolean shooterFight(List<Foe> foes, boolean freshOnly, float guard, boolean onFight) {
        int snipers = 0;
        boolean landing = false;
        int on = 0;
        for (Foe foe : foes) {
            if (foe.danger(guard)) return false;
            if (foe.creeper() && foe.distance() <= LOW_HP_RANGE) return false;
            if (foe.sniper()) {
                snipers++;
                landing |= foe.shooting() || (onFight && foe.hitUs() && foe.distance() <= FOE_RANGE);
            } else if (foe.ranged() && !foe.creeper() && foe.shooting()) {
                // a witch or a blaze with a line on us is its own rule
                return false;
            }
            // (melee only: the skeleton itself counts as engaged once it has hit us, and it is the one we are making room for)
            if (foe.melee() && engaged(foe, freshOnly)) on++;
        }
        return snipers == 1 && landing && on <= 1;
    }

    // too many on us to trade blows with: CROWD_SIZE of them at any hp
    public static boolean crowded(float health, List<Foe> foes, boolean freshOnly) {
        return crowded(health, foes, freshOnly, false);
    }

    static boolean crowded(float health, List<Foe> foes, boolean freshOnly, boolean onFight) {
        return crowded(foes, freshOnly, LavaShoreClear.on());
    }

    // tinyCubes (Tuning lava_exit_clear): a size-1 magma cube is no part of a crowd. it has 1 hp and dies to any blow, and the
    // run from four of them on a pocket of basalt in the lava sea went back through the lava, where they hit the swimming
    // buddy 22 times (LavaShoreClear)
    static boolean crowded(List<Foe> foes, boolean freshOnly, boolean tinyCubes) {
        int on = 0;
        for (Foe foe : foes) {
            // (a patrol is the one crowd we stay for, see withPatrol. the hp line still ends it)
            if (engaged(foe, freshOnly) && !foe.patrol() && !(tinyCubes && tinyCube(foe))) on++;
        }
        return on >= CROWD_SIZE;
    }

    // a magma cube of the smallest size: it leaves no splits (withSplit's splits is false for a cube of 1 max health)
    static boolean tinyCube(Foe foe) {
        return "magma_cube".equals(foe.splitType()) && !foe.splits();
    }

    // what the food chain is up to, for a run's meal: a shooter has a line on us, how far the nearest fast melee mob is (see
    // CombatRules.FAST_MOB_SPEED, infinity for none), and whether a bite is already under way
    // nearestMelee: the closest melee mob of any kind (infinity for none), hungry: the food bar is not full. both only matter to a
    // fight, which may take a bite when nothing can reach us (see fightBite)
    // nearestWither: the closest tracked wither skeleton, seen or not, foe or not (infinity for none). one that walked behind a
    // pillar is still walking at us, and the bite it caught was the one it came round the corner for
    // poisonRun: poison_run_bite's case holds (poisonRun below); witchShut: a witch keeps the meal shut (WitchRules.keepsMealShut)
    // afterPoison: that case holds for a poison that has just run out (poison_after_bite), for the log line
    // keep: the bite under way is finished whatever plain mob is close (bite_finish, BiteFinish.keep)
    public record Bite(boolean shotAt, double nearestFast, boolean biting, double nearestMelee, boolean hungry, double nearestWither,
                       boolean poisonRun, boolean witchShut, boolean afterPoison, boolean keep) {
        public static final Bite NONE = new Bite(false, Double.POSITIVE_INFINITY, false);

        public Bite(boolean shotAt, double nearestFast, boolean biting, double nearestMelee, boolean hungry, double nearestWither,
                    boolean poisonRun, boolean witchShut) {
            this(shotAt, nearestFast, biting, nearestMelee, hungry, nearestWither, poisonRun, witchShut, false);
        }

        public Bite(boolean shotAt, double nearestFast, boolean biting, double nearestMelee, boolean hungry, double nearestWither,
                    boolean poisonRun, boolean witchShut, boolean afterPoison) {
            this(shotAt, nearestFast, biting, nearestMelee, hungry, nearestWither, poisonRun, witchShut, afterPoison, false);
        }

        public Bite(boolean shotAt, double nearestFast, boolean biting) {
            this(shotAt, nearestFast, biting, 0, false);
        }

        public Bite(boolean shotAt, double nearestFast, boolean biting, double nearestMelee, boolean hungry) {
            this(shotAt, nearestFast, biting, nearestMelee, hungry, Double.POSITIVE_INFINITY);
        }

        public Bite(boolean shotAt, double nearestFast, boolean biting, double nearestMelee, boolean hungry, double nearestWither) {
            this(shotAt, nearestFast, biting, nearestMelee, hungry, nearestWither, false, false);
        }

        Bite notBiting() {
            return new Bite(shotAt, nearestFast, false, nearestMelee, hungry, nearestWither, poisonRun, witchShut, afterPoison, false);
        }
    }

    // (Tuning poison_run_bite, 13 Dec 2026, the critic's (a) of 11 Dec in full, critic-log 13 Dec 15:55) a poisoned run may bite
    // with a shooter's line on it. poison stops near 1 hp (PoisonMobEffect), so the arrow or the harming splash after it is what
    // kills; a steak at a bar of 16 turns on the fast regen (about 8 hp in 4 s against about 3 of poison) and keeps the hp above
    // one arrow. realfort-mobs11 r37 ran 13 s from 10 to 1.8 hp, poisoned, hunger 17 and saturation 0, 'a shooter has a line
    // on us', no bite with 56 beef in the bag, and a skeleton's arrow ended it at 0.83. the case: poison_hungry on, poisoned, the
    // bar under 20, hp at most POISON_BITE_HP and at least POISON_BITE_TO_COME of poison still to come
    public static final float POISON_BITE_HP = 14;
    public static final double POISON_BITE_TO_COME = 3;
    // the start: no zombie or creeper (any melee foe) within POISON_BITE_START, nothing fast within POISON_BITE_START_FAST, no
    // wither skeleton within RUN_BITE_START, no lit creeper, no witch keeping the meal shut. a zombie gains about 2.4 blocks on a
    // buddy chewing and a spider about 5.1, so a bite begun at 6 and 9 ends with them at about 3.6 and 3.9
    public static final double POISON_BITE_START = 6;
    public static final double POISON_BITE_START_FAST = 9;
    // once chewing only a melee foe within this, a lit creeper or that witch drops the bite
    public static final double POISON_BITE_ABORT = 3;

    static boolean poisonRunBiteOn() {
        return Tuning.get("poison_run_bite", 0) > 0;
    }

    // the case of poison_run_bite (the key read by the caller, so the rule tests without the file)
    public static boolean poisonRun(boolean key, boolean poisonHungry, boolean poisoned, int food, float hp, double poisonToCome) {
        return key && poisonHungry && poisoned && food < 20 && hp <= POISON_BITE_HP && poisonToCome >= POISON_BITE_TO_COME;
    }

    public static boolean poisonRun(boolean poisoned, int food, float hp, double poisonToCome) {
        return poisonRun(poisonRunBiteOn(), CombatRules.poisonHungryOn(), poisoned, food, hp, poisonToCome);
    }

    // (Tuning poison_after_bite, a fault fix of 23 Dec 2026, on; minecraft-critic changed it, critic-log) the poison's case at low hp,
    // where it shut too soon. on: the poison still to come is capped at the hp above 1 (BurnClock.poisonHp), so under 4 hp
    // POISON_BITE_TO_COME was never met however long the poison ran; under POISON_AFTER_HP it no longer counts. after: the poison
    // gone at 2 hp made the witch shut the meal again, and her harming splash was next (realfort-mobs20 r62: 5 s at hp 2.0, food
    // 18, 48 beef, no bite); for POISON_AFTER_TICKS a witch counts as she does during the poison. another shooter's line keeps
    // the bite shut there (shotNow, without the latch)
    public static final float POISON_AFTER_HP = 8;
    public static final long POISON_AFTER_TICKS = 100;

    static boolean poisonAfterOn() {
        return Tuning.get("poison_after_bite", 0) > 0;
    }

    public static boolean poisonLow(boolean key, boolean poisonHungry, boolean poisoned, int food, float hp) {
        return key && poisonHungry && poisoned && food < 20 && hp > 0 && hp < POISON_AFTER_HP;
    }

    public static boolean poisonLow(boolean poisoned, int food, float hp) {
        return poisonLow(poisonRunBiteOn() && poisonAfterOn(), CombatRules.poisonHungryOn(), poisoned, food, hp);
    }

    // since: ticks since the poison was last seen on this player in this world, negative for never
    public static boolean poisonJustOver(boolean key, boolean poisoned, long since, int food, float hp) {
        return key && !poisoned && since >= 0 && since <= POISON_AFTER_TICKS && food < 20 && hp > 0 && hp < POISON_AFTER_HP;
    }

    public static boolean poisonJustOver(boolean poisoned, long since, int food, float hp) {
        return poisonJustOver(poisonRunBiteOn() && poisonAfterOn() && CombatRules.poisonHungryOn(), poisoned, since, food, hp);
    }

    // poison_run_bite's gate, in place of the run's lines while the case holds: a shooter's line and the shot latch do not count
    static boolean poisonBiteOpen(Bite bite, boolean creeperClose) {
        if (!bite.poisonRun() || creeperClose || bite.witchShut()) return false;
        if (bite.biting()) return bite.nearestMelee() >= POISON_BITE_ABORT;
        return bite.nearestMelee() >= POISON_BITE_START && bite.nearestFast() >= POISON_BITE_START_FAST
                && bite.nearestWither() >= CombatRules.RUN_BITE_START;
    }

    // (bite_finish) the bite goes on: a lit creeper and a witch that keeps the meal shut still end it, as the wither skeleton in its
    // blow's reach does in BiteFinish.keep
    static boolean biteKept(Bite bite, boolean creeperClose) {
        return bite.keep() && bite.biting() && bite.poisonRun() && !creeperClose && !bite.witchShut();
    }

    // a fight is no mealtime, except when we are hungry and no melee mob is within FIGHT_BITE_RANGE: the skeleton we are walking up
    // to cannot stop a bite, and regen needs the food bar (hunger 17 with no saturation means no regen at all)
    static final double FIGHT_BITE_RANGE = 4;

    private static boolean fightBite(Bite bite) {
        return bite.hungry() && bite.nearestMelee() > FIGHT_BITE_RANGE && !fightBiteWither(bite);
    }

    // (Tuning fight_bite_wither, a fix of 12 Dec 2026, on) and no wither skeleton within the run's line (CombatRules.RUN_BITE_START),
    // seen or not, foe or not: nearestMelee counts only the foe list, and one walking in from 4.4 blocks let a bite at hunger 17
    // drop the shield; its blow brought Wither, a crowd run from three made 2 blocks with blows from behind, and the Wither ticks
    // killed the anchor's one death of the afternoon (realfort-t2c r76 at a1). a bite takes 1.6 s and one closes about 4 blocks a
    // second, so a whole bite needs a start at about 9 blocks; at 17 there is no regen to lose by waiting (the critic, 12 Dec)
    static boolean fightBiteWitherOn() {
        return Tuning.get("fight_bite_wither", 1) > 0;
    }

    private static boolean fightBiteWither(Bite bite) {
        return fightBiteWitherOn() && bite.nearestWither() < CombatRules.RUN_BITE_START;
    }

    // is this foe a reason not to sit down to a meal: a shooter in SHOOTER_RANGE with a line to us right now, or one that already
    // hit us lately and still has a line, however far it stands (the range is for the ones that have not proved anything yet).
    // lineToUs is the ray the caller cast, only asked for the first kind
    public static boolean shotAt(Foe foe, boolean lineToUs) {
        if (!foe.ranged() || foe.creeper()) return false;
        return foe.shooting() || (foe.distance() <= CombatRules.SHOOTER_RANGE && (foe.sight() || lineToUs));
    }

    // fight / flee / eat for the food chain. a fight is never a mealtime. a run is one on a hysteresis pair: a bite may start
    // with nothing angry within RUN_BITE_START (nothing fast within RUN_BITE_START_FAST, nothing shooting at us), and once it
    // has started only a threat inside RUN_BITE_ABORT drops it. a hurt bot that never eats while it runs just bleeds slower,
    // and one line for both made every follower at 9 cancel the bite (the numbers are in CombatRules). the commitment stays
    // through a bite, it does not even hand the wheel over.
    // with nobody committed it is calm unless a lit creeper is close or we are hurt with something near. nearest is the
    // distance to the closest angry thing, infinity for none
    public static CombatRules.Stance stance(Mode mode, float health, double nearest, boolean creeperClose, boolean gapple) {
        return stance(mode, health, nearest, creeperClose, gapple, Bite.NONE);
    }

    public static CombatRules.Stance stance(Mode mode, float health, double nearest, boolean creeperClose, boolean gapple,
                                            Bite bite) {
        return stance(mode, health, nearest, creeperClose, gapple, bite, false);
    }

    // recovering: the heal-up hold is on (RecoverHold). with nothing committed it eats by the run's bite lines, not the calm
    // ones: we are standing about hurt with whatever we ran from somewhere out there
    public static CombatRules.Stance stance(Mode mode, float health, double nearest, boolean creeperClose, boolean gapple,
                                            Bite bite, boolean recovering) {
        return stance(mode, health, nearest, creeperClose, gapple, bite, recovering, true);
    }

    // hasFood: see CombatRules.stance
    public static CombatRules.Stance stance(Mode mode, float health, double nearest, boolean creeperClose, boolean gapple,
                                            Bite bite, boolean recovering, boolean hasFood) {
        if (biteKept(bite, creeperClose)) return CombatRules.Stance.CALM;
        boolean fighting = fighting(mode, recovering, health, nearest, creeperClose, bite);
        // chewing a gapple counts as "biting" too, and the abort line is 5: without this the gapple that a hurt run wants at
        // 5 to 10 blocks would be dropped on the next tick and picked up on the one after, forever
        if (!fighting && gapple && mode == Mode.RUN && bite.biting() && health <= FLEE_HP) {
            fighting = fighting(mode, recovering, health, nearest, creeperClose, bite.notBiting());
        }
        // (at gapple hp a fight keeps the gapple stance below, that bite is the better one)
        if (mode == Mode.FIGHT && gapple && health <= FLEE_HP) fighting = true;
        // (poison_run_bite) poisoned with the gate open, a shooter's line is no reason to put the bite off
        boolean poisonOpen = poisonBiteOpen(bite, creeperClose);
        // a calm meal right after a ranged hit is the same arrow, hurt or not (the golden apple is still fine)
        if (!fighting && mode == Mode.NONE && bite.shotAt() && health <= FLEE_HP && !gapple && !poisonOpen) return CombatRules.Stance.FLEE;
        if (!fighting) return CombatRules.Stance.CALM;
        CombatRules.Stance stance = CombatRules.stance(true, health, nearest, gapple, hasFood);
        // the quick bite at hp 4 is for nothing next to us. committed means something is close, so feet first, bite later
        // (and not right after a ranged hit either: a quick bite at hp 4 in a shooter's sight is the arrow that finishes the meal)
        if (stance == CombatRules.Stance.EAT && (mode != Mode.NONE || (bite.shotAt() && !poisonOpen))) return CombatRules.Stance.FLEE;
        return stance;
    }

    private static boolean fighting(Mode mode, boolean recovering, float health, double nearest, boolean creeperClose, Bite bite) {
        // (poison_run_bite) the run's lines and the heal hold's (which are the run's) give way to the poison's gate while it is open
        boolean poisonOpen = poisonBiteOpen(bite, creeperClose);
        return switch (mode) {
            case FIGHT -> !fightBite(bite);
            case RUN -> !poisonOpen && (runBiteBlocked(nearest, bite) || runBiteWither(bite));
            default -> creeperClose || (health <= FLEE_HP && nearest <= LOW_HP_RANGE)
                    || (recovering && !poisonOpen && runBiteBlocked(nearest, bite));
        };
    }

    // (Tuning run_bite_wither, route jar 3) a run starts no bite with a wither skeleton within CombatRules.RUN_BITE_WITHER
    static double runBiteWitherRange() {
        return Tuning.get("run_bite_wither", 0);
    }

    private static boolean runBiteWither(Bite bite) {
        return !bite.biting() && bite.nearestWither() < runBiteWitherRange();
    }

    private static boolean runBiteBlocked(double nearest, Bite bite) {
        return bite.biting() ? nearest < CombatRules.RUN_BITE_ABORT
                : bite.shotAt() || nearest < CombatRules.RUN_BITE_START || bite.nearestFast() < CombatRules.RUN_BITE_START_FAST
                || bite.nearestWither() < CombatRules.RUN_BITE_START;
    }

    // why the stance is what it is, for the log line that says so when it changes (and so why a hurt bot is not eating).
    // only ever built when a line is going out
    public static String stanceWhy(Mode mode, float health, double nearest, boolean creeperClose, Bite bite) {
        return stanceWhy(mode, health, nearest, creeperClose, bite, false);
    }

    public static String stanceWhy(Mode mode, float health, double nearest, boolean creeperClose, Bite bite, boolean recovering) {
        String near = Double.isInfinite(nearest) ? "nothing angry in sight" : "nearest " + Math.round(nearest) + " blocks";
        boolean holding = recovering && mode == Mode.NONE;
        if (biteKept(bite, creeperClose)) return near + ", the bite is finished (bite_finish)";
        if (!fighting(mode, recovering, health, nearest, creeperClose, bite)) {
            if (mode == Mode.FIGHT) return "fighting, no melee mob within " + (int) FIGHT_BITE_RANGE;
            // (poison_run_bite: said apart, so the meals it opens can be counted)
            boolean poisonOpen = poisonBiteOpen(bite, creeperClose) && (mode == Mode.RUN || holding)
                    && (bite.shotAt() || runBiteBlocked(nearest, bite) || runBiteWither(bite));
            if (poisonOpen) return (holding ? "recovering" : "running") + (bite.afterPoison() ? ", the poison just over" : ", poisoned") + ", no melee mob within "
                    + (int) (bite.biting() ? POISON_BITE_ABORT : POISON_BITE_START) + ", free to eat (" + (bite.afterPoison() ? "poison_after_bite" : "poison_run_bite") + ")";
            if (holding) return "recovering, " + near + ", free to eat";
            return mode == Mode.RUN ? "running, " + near + ", free to eat" : "calm, " + near;
        }
        // (the lit creeper and the low hp line say their own thing, the rest is the run's bite lines)
        if (holding && !creeperClose && !(health <= FLEE_HP && nearest <= LOW_HP_RANGE)) return "recovering, " + near + ", too close to eat";
        return switch (mode) {
            case FIGHT -> bite.hungry() && bite.nearestMelee() > FIGHT_BITE_RANGE && fightBiteWither(bite)
                    ? "fighting, a wither skeleton " + Math.round(bite.nearestWither()) + " blocks off, too close to start a bite"
                    : "fighting, no meals mid fight";
            case RUN -> bite.biting() ? "running, " + near + ", too close to keep chewing"
                    : bite.shotAt() ? "running, a shooter has a line on us"
                    : nearest >= CombatRules.RUN_BITE_START && bite.nearestWither() < Math.max(CombatRules.RUN_BITE_START, runBiteWitherRange())
                    ? "running, a wither skeleton " + Math.round(bite.nearestWither()) + " blocks off, too close to start a bite"
                    : nearest >= CombatRules.RUN_BITE_START ? "running, something fast is too close to start a bite"
                    : "running, " + near + ", too close to eat";
            default -> creeperClose ? "a lit creeper is close"
                    : "hp " + Math.round(health) + " with something within " + (int) LOW_HP_RANGE + ", " + near;
        };
    }

    // ---- state

    private Mode mode = Mode.NONE;
    private Why why = Why.NONE;
    private int targetId = -1;
    // what the target was and where it stood the last time we saw it alive, for the splits it leaves behind (see splitHeir)
    private String lastSplitType;
    private boolean lastSplits;
    // the target was an angry enderman: teleporting out of the foe list is not dying (see targetGone)
    private boolean lastEnder;
    private double lastSplitX;
    private double lastSplitY;
    private double lastSplitZ;
    // when the splitter's target was first seen gone, -1 while it is alive
    private long splitGoneAt = -1;
    private boolean cornered;
    // when a run from a creeper that keeps coming back ended within CREEPER_RUN_NOWHERE of where it started (-1: never)
    private long creeperRunNowhereAt = -1;
    static final double CREEPER_RUN_NOWHERE = 3;
    static final long CREEPER_FIGHT_AFTER = 600;

    // a run from a creeper that keeps coming back got nowhere a little ago: the next repeat is fought (the idle decision's
    // creeperRepeat branch), so the brain's foe list must carry the creeper then
    public boolean creeperFightDue(long now) {
        return creeperRunNowhereAt >= 0 && now - creeperRunNowhereAt < CREEPER_FIGHT_AFTER;
    }

    private static Foe nearestCreeper(Tick t) {
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.creeper() && foe.distance() <= LOW_HP_RANGE && (best == null || foe.distance() < best.distance())) best = foe;
        }
        return best;
    }

    private double originX;
    private double originZ;
    // how far from the origin this run has to get (RUN_DISTANCE, or more for a run that goes on from the last, see RERUN_TICKS)
    private double runDistance = RUN_DISTANCE;
    private int runLegs;
    // the last run's origin, legs and end, for the next run that starts soon after it
    private double lastRunX;
    private double lastRunZ;
    private int lastRunLegs;
    private long lastRunEnd = Long.MIN_VALUE / 2;
    private boolean lastRunClear;
    // why the last run ran (creeper_way_ban asks it once the run is over, when `why` is NONE again)
    private Why lastRunWhy = Why.NONE;
    private long startTick;
    private long lastTick = Long.MIN_VALUE;
    // how far step() pulled the clock forward this tick. the foes' sinceHit counts on the raw clock, so a hit's own time is
    // now - sinceHit - skew (or the same hit reads two ticks newer every time the clock slips and counts twice)
    private long clockSkew;
    private float lastHp;
    private final java.util.ArrayDeque<HitSize> hitSizes = new java.util.ArrayDeque<>();
    private long cooldownUntil = Long.MIN_VALUE / 2;
    // the commitment that ended on this step right before the one step() returned started, NONE when nothing chained
    private Event endedFirst = Event.NONE;

    // fight bookkeeping
    private double bestDistance;
    private long progressAt;
    private long farSince = -1;
    // when a melee in-the-way target first stood past WAY_RELEASE, -1 while it is close or has hit us
    private long releaseSince = -1;

    // run bookkeeping
    private long clearSince = -1;
    // (wither_run_shake) when the run's extra leg began, -1 for none, and when a wither skeleton was last in the foe list
    private long shakeSince = -1;
    private long witherListed = -1;
    // (risk_flee) a run for the meter's flee is over once the meter has been under cover this long: the clock on it
    private long calmSince = -1;
    // this run is from shooters: it is over when none has a line to us (LOS_CLEAR_TICKS), not when we are 12 blocks off, and
    // noSightSince is the clock on that
    private boolean losRun;
    private long noSightSince = -1;
    // a run turned into a fight (cornered, chased, no room): no new run starts until nothing is within RUN_CLEAR for
    // RUN_CLEAR_TICKS, the run's own clear test. only the warden and the heavy hitters get past it. without this the fight ended
    // with a cube bouncing out at five blocks and the same tick's low hp rule started a fresh run with a fresh grace
    private boolean runLatch;
    private long latchClearSince = -1;
    // times the latch let a low hp or crowd run through since it last fully cleared. one: a pack behind us does not get to eat
    // us one zombie at a time, but a second turn after that run is final, so run, turn, run, turn cannot flap
    private int latchBreaks;
    // the latch came from a turn on a chase (hitThrough, the cap). a corner, a box or a fast mob made it for a reason, those stay final
    private boolean latchChased;
    // (risk_flee, the meter deciding) the melee mob a run was turned into a fight on because the run did not shake it: it kept
    // hitting through the run, it was still on us at the run's cap, or the run went nowhere with it in reach (no room, the
    // corner). while it is alive within LOW_HP_RANGE the fight is left only for the warden, whatever the meter reads, and the
    // fight does not switch off it: the meter's flee is what it hit through, so another run is more of the same. -1: none.
    // the third smoke of S137 step 3: a wither skeleton in a fortress corridor landed 10 of its 13 hits during such runs, and
    // every run of the four died to one. the fourth: the hold was set only where the meter's flee counted (not on ground the
    // field priced calm) and a switch to a blaze cleared it, so 2 of 3 turned fights were a run again within 2 s with the
    // skeleton alive, and three no-room corner fights the same
    private int holdId = -1;
    // how far off the held chaser may be and still hold the fight: LOW_HP_RANGE, NO_WAY_RANGE for a lost flee's
    private double holdRange = LOW_HP_RANGE;
    // (risk_flee) when the last fight's target died or left the world. the meter reads every few ticks and counts a mob it
    // saw alive: its flee in the next METER_STALE_TICKS is the dead one's, so it starts and bails nothing (the fourth smoke
    // of S137 step 3: three no-room corner fights ended in a run with nobody left, on the reading that still had the kill
    // 2 off at 100%)
    private long killedAt = Long.MIN_VALUE / 2;
    private int killedId = -1;
    static final long METER_STALE_TICKS = 10;
    // hits landed on us this run after the grace, and per foe the tick of the last one we counted: one hit seen for a hundred
    // ticks is still one hit, the next swing from the same mob is a new one
    private int runHits;
    private final Map<Integer, Long> runHitAt = new HashMap<>();
    private long cornerSince = -1;
    private double cornerX;
    private double cornerY;
    private double stuckY;
    private double cornerZ;
    private long stuckSince = -1;
    private double stuckX;
    private double stuckZ;
    private long noRoomSince = -1;
    // (Tuning run_turn_fight, route jar 3) the farthest this run has got from its origin, -1 before its first tick
    private double runBest = -1;
    private int noRoomCount;
    private double noRoomX;
    private double noRoomZ;
    // the fight we are in came from the no room rule (the log says so)
    private boolean noRoom;
    // this fight stands in for a run (it came from one, or a run was skipped because we are boxed in): when it ends hurt the
    // hold uses the run's hp line, not the fight's
    private boolean runLine;
    // cornered only because we are boxed in right now: when the box opens the normal bail rules are back
    private boolean boxCorner;
    // cornered because a fast mob is on us (not a box): the warden and the heavy hitters still get us out of there
    private boolean fastCorner;
    // that fast corner is the lone wither skeleton one (loneWither): a crowd still bails it
    private boolean witherCorner;
    // since when nothing fast has been on us in a fast corner, -1 while something is
    private long fastClearSince = -1;
    // since when the melee target has been out of reach (takeover)
    private long outReachSince = -1;

    // the biggest hit taken since this chase started, kept across run renewals while the chasers overlap (chaseIds) and wiped once
    // nothing is committed. nextHit alone forgets a 4 damage swing two seconds later, and the chase decisions are for the long game
    private float runMaxHit;
    private Set<Integer> chaseIds = new HashSet<>();
    private Set<Integer> joiners = Set.of();

    // the perch (PerchRules): the world's side of this tick, fed by the brain. null means no facts and no perch
    private PerchRules.Facts perch;
    private int perchH;
    private double perchStartY;
    private int perchColX;
    private int perchColZ;
    // since when we have been standing at the top of it, -1 while still building
    private long perchTopSince = -1;
    private long perchQuietSince = -1;
    private long perchCapAt;
    private long perchStartedAt;
    private int perchShotBase;
    private String perchNote;
    // a perch that failed (we got hit on top, knocked off, no pillar) is not tried again for a while, that is what the old rules are for
    private long perchFailedAt = Long.MIN_VALUE / 2;
    private long lastPerchAt = Long.MIN_VALUE / 2;
    private double lastPerchX;
    private double lastPerchZ;
    private int rePerches;

    // the idle boxed-in window (inTheWay)
    private long wayBoxSince = -1;
    private long wayGapSince = -1;
    private double wayBoxX;
    private double wayBoxY;
    private double wayBoxZ;

    // when a fight with a lobber last stalled, for the run that replaces the next fight with it (see LOBBER_GIVE_UP_TICKS)
    private long lobberGaveUpAt = Long.MIN_VALUE / 2;
    // the same for a sniper we went after because it pinned us down. its own clock: a witch we could not reach says nothing
    // about a skeleton
    private long sniperGaveUpAt = Long.MIN_VALUE / 2;
    // this fight is with a ranged foe we chose to go and get (a lobber, or a sniper that is shooting us): a stall or a lost track means we
    // could not get to it, and that is remembered
    private boolean atRange;
    // this fight is on a lobber we picked because it was landing hits when the last target died (lobberNext): only the hard floor
    // and the danger rules leave it, see fight
    private boolean lobberPick;
    // this fight got into contact with its target at some point (a lobber we never touched was out of reach, whatever ended it)
    private boolean contacted;

    // mobs we gave up on, and when. they get another go when they hit us again
    private final Map<Integer, Long> ignored = new HashMap<>();
    // (cube_let_go_once) when each cube was last let go by lava
    private final Map<Integer, Long> lavaLetGo = new HashMap<>();
    // heavy hitters we already ran from for standing in the path, and when. the second time one of them is in the way we walk on
    // (it hits us and that is the HIT fight, or the path goes round) instead of running the same 24 blocks over and over
    private final Map<Integer, Long> ranFrom = new HashMap<>();
    // (pack_run_again) how many of those runs were second ones, inside the zone expiry of the one before
    private final Map<Integer, Integer> ranAgain = new HashMap<>();

    // heal up before going back in: on after a commitment that ended hurt. not a mode, nothing is committed while it holds
    private final RecoverHold recover = new RecoverHold();

    // (the buddy's fork, S137 step 3, Tuning risk_flee) the danger meter's level (DangerShadow) when the meter decides the
    // runs, set by the brain before each step; null when the count rules do (the switch off, or no meter here: the End). with
    // a level, a run starts at flee (Why.DANGER) where the flee search has somewhere calmer to go (calmHere, blindUntil),
    // and is over once the meter has been under cover for RUN_CLEAR_TICKS, and the
    // count rules start none: a crowd, the flee line and the hurt chase, a heavy hitter at its line or in the way, a pack of
    // wither skeletons, a hurt walk under shooters or a second shooter, the heal hold's re-run. what is not about how much
    // danger stays: the warden (the meter has no row for it), a creeper that keeps coming back, a lobber given up on, bare
    // hands, an enderman about, the perch, and a run that goes nowhere turning into the cornered fight
    private DangerMeter.Level meter;
    // (risk_flee) the mob field prices the buddy's own cell as calm ground (the flee goal's test at its feet): the flee search
    // has nowhere calmer to take it. no DANGER run starts there, and one that came there is over after RUN_CLEAR_TICKS
    // whatever the meter says. the first smoke ran on the spot 130 times in 161, "from nothing in sight"
    private boolean calmHere;
    // a DANGER run that ended on calm ground while the meter still said cover or flee: the field does not price what the
    // meter counts (a push by a hazard, a mob whose line the cells do not see), so another run would be one step off this
    // ground and back. none starts before this tick: the fight, the cover and the task go on
    private long blindUntil = Long.MIN_VALUE / 2;
    public static final long BLIND_TICKS = 200;
    // (risk_flee_route) the task is on its way to a place by a route the buddy outlives, or at work there, or this fight began
    // on that way and the buddy outlives it and the rest of the route (RouteRisk, the brain says; decision 10, the piece in
    // hand): the meter's flee starts no run and bails no fight. the place is a reason to get there all the same
    private boolean goalWay;

    public void meter(DangerMeter.Level level) {
        meter(level, false);
    }

    // (the buddy's fork, Tuning witch_no_melee, a fix of 13 Nov 2026, on; the brain hands it in before each step, off in a bare
    // machine) a witch is no melee fight: one whose throw or poison hit us is a run out of its range (Why.LOBBER) at once, and it is
    // never a fight's target, next target or a corner's. walked up to, it drinks its healing, throws harming and poison point blank
    // and slowness on top: one went from 20 hp to 1 in 6 s while the buddy fought it at the gold mine, and skeletons finished it
    // (M3.3's smoke 5, run 1)
    private boolean witchNoMelee;

    public void witchNoMelee(boolean on) {
        witchNoMelee = on;
    }

    // (Tuning pack_run_early, a fix of 3 Dec 2026, on; PackRunEarly) the pack of wither skeletons as the brain saw it before this
    // step, null with the key off or outside the nether: two or more on our floor within 8 with a line, the nearest closing, is
    // the run at 8 and not at WITHER_START_RANGE
    private PackRunEarly.Pack pack;
    // (lines only) each pack run, early or at 4, measured to its end
    private final PackRunEarly.GapWatch packGap = new PackRunEarly.GapWatch();
    // the pack's lines, on a line of their own (the step's other notes may be written on the same step)
    private String packNote;

    public void packFacts(PackRunEarly.Pack facts) {
        pack = facts;
    }

    // (Tuning zp_pack_seen, zp_pack_run, fixes of 26 Dec 2026, on; PiglinPack) the angry zombified piglins on their way to the buddy, handed in
    // by the brain before each step, none in a bare machine or with the keys off
    private double piglinsNearest = Double.POSITIVE_INFINITY;
    private Set<Integer> piglinsToRunFrom = Set.of();

    public void piglinFacts(double nearest, Set<Integer> runFrom) {
        piglinsNearest = nearest;
        piglinsToRunFrom = runFrom;
    }

    // (Tuning zp_pack_early, zp_pack_no_perch, fixes of 27 Dec 2026, on) size: how many of a pack are after the buddy, 0 for no pack; closing: how much
    // nearer the nearest came; walking: the buddy is being led away over its own trail (PackAway)
    private int piglinPackSize;
    private double piglinsClosing;
    private boolean piglinsWalked;
    private final PiglinPack.Early piglinEarly = new PiglinPack.Early();

    public void piglinPack(int size, double closing, boolean walking) {
        piglinPackSize = size;
        piglinsClosing = closing;
        piglinsWalked = walking;
    }

    // (Tuning warden_anger, a fix of 28 Dec 2026, on; WardenSpot) the nearest warden by its anger, handed in by the brain before each step,
    // none in a bare machine or with the key off. an angry one follows as fast as the buddy sprints and booms from 15, through walls: a
    // run begun at 8 and clear at 12 was overtaken twice in half a minute, dead (realfort-omwegmet r1). so from an angry one the run begins within
    // WARDEN_ANGRY, from an agitated one within WARDEN_NEAR, and it is over past WARDEN_ANGRY, or past WARDEN_NEAR once it is calm.
    // a calm one is walked on from, as before: within 8 it is a run
    static final double WARDEN_ANGRY = 24;
    static final double WARDEN_NEAR = 16;
    // two runs in a row that reached their cap this near to where they began (no way out): no run from an agitated one for a minute
    static final double WARDEN_NOWHERE = 8;
    static final long WARDEN_REST = 1200;
    private double wardenAngry = Double.POSITIVE_INFINITY;
    private double wardenAgitated = Double.POSITIVE_INFINITY;
    private double wardenCalm = Double.POSITIVE_INFINITY;
    private int wardenCaps;
    // this run had a warden after us: clear needs no distance from where it began (warden_boom_goal)
    private boolean wardenRun;
    // this run had a warden after us: its height counts as ground gained. a run down the own shaft was "stuck" after five seconds, 10 blocks
    // lower, and the walk went back up to the warden, five times over (warden_dig, realfort-woedezonder 28 Dec 2026)
    private boolean wardenDig;
    private double originY;
    // the tests' own answer for that switch, null for the switch
    Boolean wardenHeight;
    private long wardenRestUntil = Long.MIN_VALUE;

    public void wardenFacts(double angry, double agitated, double calm) {
        wardenAngry = angry;
        wardenAgitated = agitated;
        wardenCalm = calm;
    }

    // a warden to run from by its anger
    private boolean wardenAfterUs(long now) {
        return wardenAngry <= WARDEN_ANGRY || wardenAgitated <= WARDEN_NEAR && now >= wardenRestUntil;
    }

    // (Tuning warden_run_on, a fix of 28 Dec 2026, on) an angry warden after us, or an agitated one close by, is what the buddy runs from: a
    // lesser mob that blocks the run gets two blows and the run goes on. a cornered fight never ended for it: a zombie was walked up
    // to with the warden at 2 (realfort-wardendiep r2), a spider held the run up in the own tunnel (r10), both dead of the next blow
    static final double WARDEN_CLOSE = 8;
    static final long WARDEN_FIGHT_TICKS = 26;

    private boolean wardenEndsFight(Tick t) {
        return cornered && !t.boxed() && t.now() - startTick >= WARDEN_FIGHT_TICKS
                && (wardenAngry <= WARDEN_ANGRY || wardenAgitated <= WARDEN_CLOSE) && Tuning.get(WardenSpot.RUN_ON_SWITCH, 0) > 0;
    }

    boolean noPerchForTest;

    // (warden_no_perch) its boom reaches up a pillar, and up there the buddy stands still
    private boolean wardenNoPerch() {
        return wardenAngry <= WARDEN_ANGRY && (noPerchForTest || Tuning.get(WardenSpot.PERCH_SWITCH, 0) > 0);
    }

    // a run is not clear with this warden about
    private boolean wardenAbout() {
        return Math.min(wardenAngry, wardenAgitated) <= WARDEN_ANGRY || why == Why.HEAVY && wardenCalm <= WARDEN_NEAR;
    }

    // the run from an angry pack before its first blow. it is no foe till then (PiglinPack), so the run begins with no foe of its own: its goal and
    // its price have the pack (CombatBrain.crowd, withPack), it is clear when none is within RUN_CLEAR. waited for, the first blows came in on
    // a buddy that then had to turn round: 4 of 22 trial runs lost over 30 hp
    private boolean piglinsEarly(Tick t) {
        boolean asks = piglinEarly.asks(t.now(), piglinsToRunFrom.size(), piglinsNearest, piglinsClosing, piglinsWalked);
        return asks && !notchHeld && Tuning.get(PiglinPack.EARLY, 0) > 0 && !t.way().rim();
    }

    // (zp_pack_notch_first) there is a slot in the rock that is ready in time: this step begins no early run, the slot is begun right after it
    private boolean notchHeld;

    public void notchHold(boolean held) {
        notchHeld = held;
    }

    private Event startPiglinRun(Tick t) {
        piglinEarly.ran(t.now());
        Event out = startRun(t, Why.CROWD, Event.RUN_START);
        if (mode == Mode.RUN) {
            addPackNote(String.format(java.util.Locale.ROOT, "piglin run early: %d angry zombified piglins, nearest %.1f, closing %.1f, hp %.1f (zp_pack_early)",
                    piglinPackSize, piglinsNearest, piglinsClosing, t.health()));
        }
        return out;
    }

    public String takePackNote() {
        String note = packNote;
        packNote = null;
        return note;
    }

    private void addPackNote(String line) {
        packNote = packNote == null ? line : packNote + "; " + line;
    }

    // (Tuning shield_takeover, a fix of 3 Dec 2026, on; the brain hands it in before each step, off in a bare machine) a melee foe
    // in reach whose blow the shield took counts as one that hit us for the takeover: a blocked blow leaves no hurt, so in a
    // fight on a magma cube it could not reach a wither skeleton stood at 0.6-1.0 for 7 s, its blows on the shield, and the
    // fight never turned on it ("No way to get to the target")
    private boolean shieldTakeover;
    // foe id to the tick the shield took its blow (CombatBrain puts each blocked blow on the nearest melee foe in reach)
    private final Map<Integer, Long> shieldBlocks = new HashMap<>();
    // the foe a takeover turned on by its blocked blow alone this step, -1 for none (the brain's line names it)
    private int shieldTurned = -1;

    public void shieldTakeover(boolean on) {
        shieldTakeover = on;
    }

    // (Tuning wither_corner_next, a fix of 17 Dec 2026, on) a corner fight goes on to the next wither skeleton in reach after a
    // kill, also when its blows all landed on the shield. the corner's next one had to have hurt us, so the better the shield
    // worked the sooner the fight was over: four blows blocked, one of three dead at 17.7 hp, and the pack's run began with
    // the nearest at 0.9, straight through the other two with the shield down, six blows in three seconds and 9 rods lost
    // (realfort-voorraad.A r3)
    private boolean witherCornerNext;

    public void witherCornerNext(boolean on) {
        witherCornerNext = on;
    }

    // (Tuning wither_before_cube, a fix of 13 Dec 2026, on; CubeReach.witherFirstOn) a pick that is a slime or magma cube gives
    // way to a wither skeleton in our reach: hits within ten ticks of each other count only above the last
    // (LivingEntity.hurtServer), so one dead cube of several buys nothing, while the skeleton's blow brings Wither. a run from a
    // wither pack stopped among small cubes, 'cornered, no room, fighting magma_cube' with three wither skeletons at 1-3 m and
    // the turn to one 2 s late (realfort-boven-proef-a5 r1). the no-room pick, the pick after a kill and the target in reach
    private boolean witherBeforeCube;

    public void witherBeforeCube(boolean on) {
        witherBeforeCube = on;
    }

    // the wither skeleton in our reach that goes before a cube pick, else the pick itself (a wither skeleton is no cube, so the
    // turn is one way: no ping-pong between the two)
    private Foe witherOverCube(Tick t, Foe pick) {
        if (!witherBeforeCube || pick == null || pick.splitType() == null) return pick;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (!foe.wither() || !foe.melee() || !foe.inReach() || foe.kind() == Kind.UNTOUCHABLE
                    || gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best != null ? best : pick;
    }

    // (Tuning cornered_line: the critic's change of 15 Dec 2026) a foe in reach counts as one only with a line to us
    // (Mob.hasLineOfSight, the ray the mob's own swing asks in MeleeAttackGoal.canPerformAttack), and a bow mob in reach with a
    // line that hit us may be the cornered fight's or the takeover's pick. a no-room run fought a silverfish behind a waxed
    // copper block, mining the block with the sword, while a skeleton 1.1 blocks off shot every 3 s for 55 s: reach was eye to
    // box with no line, both picks took melee foes only, and contact by distance alone never let the fight stall
    // (realfort-mobs12 r45, 14 Dec 2026, a death on the way home through a trial chamber). the ids come from the world each
    // tick (CombatBrain: the foes in reach with no line), none with the switch off
    private boolean corneredLine;
    private Set<Integer> noLine = Set.of();

    // (cornered_line) the foes in reach (eye to box, the three block number) that have no line to us: behind a block a mob's own
    // swing cannot land either (MeleeAttackGoal.canPerformAttack asks the same ray), so it is no foe in reach for the cornered picks.
    // the fight's target too when it is no foe any more: a spider that calmed down behind a stone left the foes, counted as in
    // reach with a line, and held the fight for 29 s while the zombie beside the buddy bit 29 times, in full diamond
    // (realfort-mobs17 r6, 19 Dec 2026). line = whether the mob with this id has a line to us
    public static Set<Integer> noLineInReach(List<Foe> foes, Foe target, java.util.function.IntPredicate line) {
        Set<Integer> out = new java.util.HashSet<>();
        for (Foe foe : foes) {
            if (!foe.creeper() && foe.inReach() && !line.test(foe.id())) out.add(foe.id());
        }
        if (target != null && !out.contains(target.id()) && !target.creeper() && target.inReach() && !line.test(target.id())) out.add(target.id());
        return out;
    }

    public void lineFacts(boolean on, Set<Integer> noLine) {
        corneredLine = on;
        this.noLine = on && noLine != null ? noLine : Set.of();
    }

    // in reach, and with cornered_line on, with a line to us
    private boolean reachable(Foe foe) {
        return foe.inReach() && !noLine.contains(foe.id());
    }

    // (cornered_line) a plain shooter (the skeleton kinds, a pillager) in reach with a line, that hit us or whose blow the shield
    // took: it may take a cornered pick. never from a shooter target, so two shooters never take turns
    private boolean bowInReach(Tick t, Foe foe) {
        return corneredLine && foe.ranged() && !foe.creeper() && foe.kind() == Kind.NORMAL && reachable(foe)
                && hitOrBlocked(shieldTakeover, foe.sinceHit(), sinceShieldBlock(foe.id(), t.now()))
                && !gaveUpOn(foe, t.now()) && !stillIgnored(foe, t.now());
    }

    public void shieldBlocked(int id, long now) {
        shieldBlocks.put(id, now);
        if (shieldBlocks.size() > 32) shieldBlocks.values().removeIf(at -> now - at > HIT_MEMORY || at > now);
    }

    public int takeShieldTurned() {
        int id = shieldTurned;
        shieldTurned = -1;
        return id;
    }

    // ticks since the shield took a blow of this foe, NEVER for none
    private long sinceShieldBlock(int id, long now) {
        Long at = shieldBlocks.get(id);
        return at == null || at > now ? NEVER : now - at;
    }

    // (shield_takeover) the foe hit us lately, or the shield took its blow lately with the key on
    static boolean hitOrBlocked(boolean on, long sinceHit, long sinceBlock) {
        return sinceHit <= HIT_MEMORY || (on && sinceBlock <= HIT_MEMORY);
    }

    // (shield_takeover) the melee foe a blow the shield took is put on: the nearest in reach by the gap to its box (the blow
    // knocks it back off the shield, a step at most), null for none in reach
    public static Foe blockedBy(List<Foe> foes) {
        Foe best = null;
        for (Foe foe : foes) {
            if (!foe.melee() || !foe.inReach()) continue;
            if (best == null || foe.reachGap() < best.reachGap()) best = foe;
        }
        return best;
    }

    // (the buddy's fork, Tuning unarmed_no_corner_fight, a fix of 13 Nov 2026, on; the brain hands it in before each step, off in
    // a bare machine) unarmed, a run with no room is no fight: the brain puts a block between the buddy and the mob, or digs down
    // and shuts the cell over the buddy's head (CornerWallTask), and the run holds there. only with neither to be had (no full
    // block in the bag and no ground to dig) is it the fight as before, the last resort. armed, nothing changes. test heel's
    // first six deaths: two were this fight, bare-handed, "cornered, no room, fighting zombie", 20 to 0 hp in 12 s with sand or
    // dirt in hand
    private boolean unarmedWall;
    // the world's side, handed in before each step: a wall is to be had here (a full block in the bag, or ground under the
    // buddy to dig), and how the brain's build of the current one stands
    private boolean wallOffered;
    private WallState wallState = WallState.NONE;
    private boolean walling;
    // counts every wall and every round of one: the brain starts a new build when it changes
    private int wallRound;
    // the rounds of the wall under way: a melee hit past a wall that stood is the next round (a block on the side the mob came
    // round to, or deeper down), WALL_ROUNDS at most
    private int wallRounds;
    private int wallFoeId = -1;
    private long wallSince = -1;
    private long wallBuiltAt = -1;
    private long wallFailedAt = Long.MIN_VALUE / 2;

    // up within WALL_BUILD_TICKS (two cells dug by hand and the top shut is about 3 s), held WALL_HOLD_TICKS at most with
    // something still about; a hit that lands WALL_SETTLE_TICKS after the wall stood got past it; a wall given up is not tried
    // again for WALL_RETRY_TICKS (the fight then, the last resort)
    public static final long WALL_BUILD_TICKS = 160;
    public static final long WALL_HOLD_TICKS = 600;
    public static final long WALL_SETTLE_TICKS = 10;
    public static final int WALL_ROUNDS = 4;
    public static final long WALL_RETRY_TICKS = 200;

    // how the brain's build stands: none under way, building, up, or given up
    public enum WallState {
        NONE, BUILDING, BUILT, FAILED
    }

    public void unarmedNoCornerFight(boolean on) {
        unarmedWall = on;
    }

    // (the buddy's fork, Tuning unarmed_no_chase_fight, a fix of 13 Nov 2026, on; handed in by the brain like the corner's switch)
    // unarmed, the run's turn to fight a chaser it did not shake (the cap, a run come back toward its start) is the cornered
    // run's wall instead, and the fight only with nothing to wall with. armed, nothing changes. test heel's Hana: "chased too
    // long, turning to fight zombie" with no weapon, 17 to 8.7 hp in 2 s
    private boolean chaseWall;

    public void unarmedNoChaseFight(boolean on) {
        chaseWall = on;
    }

    public void wallFacts(boolean offered, WallState state) {
        wallOffered = offered;
        wallState = state == null ? WallState.NONE : state;
    }

    // a run held behind its wall: the brain builds it, then the buddy stands
    public boolean walling() {
        return mode == Mode.RUN && walling;
    }

    public int wallRound() {
        return wallRound;
    }

    public int wallFoeId() {
        return wallFoeId;
    }

    // (the buddy's fork, Tuning skel_cover and skel_close_rule, fixes of 13 Nov 2026, on; SkelCover has the rules) the overworld's
    // skeletons as the brain sees them, handed in before each step; null in the other dimensions, with both keys off and in a bare
    // machine, and every rule below is as before then. kinds: the ids of the skeletons, strays, bogged and parched about; lines:
    // those of them with a line to the buddy within range, by sight; close: skel_close_rule is on; sword, armour: a sword in the
    // bag or in hand, the armour pieces worn; cover: the brain's cover takes the buddy this tick (skel_cover: under its hp line,
    // a skeleton with a line, a block or ground to dig at hand). test heel's five skeleton deaths: runs through or back into the
    // shooters' lines, and walks up to skeletons hurt, unarmoured or with others in sight
    // (skel_cover_over_runs, a fix of 14 Nov 2026) dig: two down where the buddy stands come out with the tools at hand and the
    // floor holds (the dug-in cover is on offer, the one that keeps melee mobs off too); lavaNear: lava within a knock of the
    // feet, or under an open edge there; overRuns: the key
    // (witch_cover, a fix of 14 Nov 2026) witches: the ids of the witches about with the key on (empty with it off), a kind the
    // cover acts on as it does on the skeletons' (coverKind), never one the close rule asks about
    // (pillbox_hold_melee, a fix of 14 Nov 2026) shut: the buddy stands in the cover with the four cells at the eye's height and
    // the one over the head solid (a shut pillbox or a dug-in hole with its top), false with the key off: a melee mob at the walls
    // cannot reach in, so it holds against melee mobs as the dug-in cover does
    // (cover_melee_hold, 24 Nov 2026) walled: the four cells at the eye's height around the feet solid, top or not; wallsUp: how
    // many of those four stand while the cover's task runs (0 when it does not); adultZombies: the ids of the melee foes that
    // are adult zombie kinds (a zombie, husk, drowned or zombie villager, not a baby, not riding). handed in with the key on or
    // off (off: the hold's note only), false, 0 and empty in a bare machine
    public record Skel(Set<Integer> kinds, Set<Integer> lines, boolean close, boolean sword, int armour, boolean cover, float closeHp,
                       double range, boolean dig, boolean lavaNear, boolean overRuns, Set<Integer> witches, boolean shut,
                       boolean walled, int wallsUp, Set<Integer> adultZombies) {
        public Skel(Set<Integer> kinds, Set<Integer> lines, boolean close, boolean sword, int armour, boolean cover, float closeHp,
                    double range, boolean dig, boolean lavaNear, boolean overRuns, Set<Integer> witches, boolean shut) {
            this(kinds, lines, close, sword, armour, cover, closeHp, range, dig, lavaNear, overRuns, witches, shut, false, 0, Set.of());
        }

        public Skel(Set<Integer> kinds, Set<Integer> lines, boolean close, boolean sword, int armour, boolean cover, float closeHp,
                    double range, boolean dig, boolean lavaNear, boolean overRuns, Set<Integer> witches) {
            this(kinds, lines, close, sword, armour, cover, closeHp, range, dig, lavaNear, overRuns, witches, false);
        }

        public Skel(Set<Integer> kinds, Set<Integer> lines, boolean close, boolean sword, int armour, boolean cover, float closeHp,
                    double range) {
            this(kinds, lines, close, sword, armour, cover, closeHp, range, false, false, false);
        }

        public Skel(Set<Integer> kinds, Set<Integer> lines, boolean close, boolean sword, int armour, boolean cover, float closeHp,
                    double range, boolean dig, boolean lavaNear, boolean overRuns) {
            this(kinds, lines, close, sword, armour, cover, closeHp, range, dig, lavaNear, overRuns, Set.of());
        }

        // a kind the cover acts on: a skeleton's, or (witch_cover) a witch
        public boolean coverKind(int id) {
            return kinds.contains(id) || witches.contains(id);
        }
    }

    private Skel skel;
    // the skeleton notes go out at most once per SKEL_NOTE_GAP ticks with the same words
    private static final long SKEL_NOTE_GAP = 100;
    private String skelSaid;
    private long skelSaidAt = Long.MIN_VALUE / 2;

    // (E1220-2359.1) the brain's word why its cover does not take the buddy this tick, null when it does or the cover is off
    private String coverWhyNot;

    public void coverWhyNot(String why) {
        coverWhyNot = why;
    }

    public void skelFacts(Skel facts) {
        skel = facts;
        // (cover_melee_hold) a cover that ended: the next one gets its own note
        if (facts == null || !facts.cover()) holdSaid = false;
    }

    // (cover_melee_hold) its note goes out once per cover (holdSaid), on a line of its own: the step's other notes come after it
    private String holdNote;
    private boolean holdSaid;

    public String takeHoldNote() {
        String note = holdNote;
        holdNote = null;
        return note;
    }

    public static boolean coverMeleeHoldOn() {
        return Tuning.get("cover_melee_hold", 0) > 0;
    }

    // (skel_cover) the cover takes the buddy and every shooter with a line that hit us lately is a skeleton kind: no run from
    // their arrows, the cover is the answer
    private boolean coverForShots(Tick t) {
        if (!coverTakes(t)) return false;
        for (Foe foe : t.foes()) {
            if (foe.ranged() && !foe.creeper() && foe.shooting() && !skel.coverKind(foe.id())) return false;
        }
        return true;
    }

    // (skel_cover) a run for low hp or for arrows that skeletons alone make: the cover takes the buddy, every shooter is a skeleton
    // kind, and nothing but skeletons stands within range (a melee mob or a creeper there is still the run). (skel_cover_over_runs)
    // or the dug-in cover in place of the run with melee mobs about, coverOverRun
    private boolean coverInstead(Tick t, Why reason, double range) {
        if (coverOverRun(t, reason)) return true;
        if ((reason != Why.SHOT && reason != Why.LOW_HP) || !coverForShots(t)) return false;
        for (Foe foe : t.foes()) {
            if (foe.distance() <= range && !skel.coverKind(foe.id())) return false;
        }
        return true;
    }

    // (Tuning skel_cover_over_runs, a fix of 14 Nov 2026, on) test heel: in 10 of 23 skeleton deaths the cover never got to hold,
    // a low hp, crowd or unarmed run (6 at night on open ground, 4 in crowded caves) took the wheel and the arrows landed during
    // it; 91 of the last 155 arrows landed in runs. two down with the top shut keeps zombies and spiders off as well as arrows
    // (CornerWall: the head under the feet of one at the rim, no line for its swing), so the cover takes the place of the low hp,
    // crowd and unarmed run (and the shot run) when the cover takes the buddy, every mob about is a skeleton kind or a plain melee
    // mob, no creeper within SkelCover.CREEPER_RANGE, no enderman about and no lava within a knock, and with a melee mob about
    // only where the ground digs. the run stays where it helps: a creeper close, lava near, a witch, a heavy hitter, ground that
    // will not dig with melee mobs about, no block and no ground at all (the cover is not on offer then)
    private boolean coverOverRun(Tick t, Why reason) {
        if (skel == null || !skel.overRuns()) return false;
        if (reason != Why.SHOT && reason != Why.LOW_HP && reason != Why.CROWD && reason != Why.UNARMED) return false;
        return coverHolds(t);
    }

    // (witch_cover) the cover's name in its notes: a witch's where a witch the cover acts on hit us lately
    // (mounted_no_run) a mount's where a mounted melee mob is about and no skeleton has a line
    private String coverName(Tick t) {
        if (skel != null && !skel.witches().isEmpty()) {
            for (Foe foe : t.foes()) {
                if (foe.kind() == Kind.LOBBER && foe.hitUs() && skel.witches().contains(foe.id())) return "witch cover";
            }
        }
        if ((skel == null || skel.lines().isEmpty()) && mountAbout(t) != null) return "mount cover";
        return "skeleton cover";
    }

    // (witch_cover, a fix of 14 Nov 2026, on: WitchRules) a witch's hit where the dug-in cover holds is the cover in place of the
    // run out of its range (Why.LOBBER): test heel's runs from a witch ran from the buddy's own spot, in a tunnel along its line,
    // ended clear at 12 with the witch following to 16, and the heal-up after stood still while it walked back. the run stays
    // where the cover does not hold (water, lava near, a creeper close, an enderman, melee mobs where the ground will not dig)
    private boolean witchCoverInstead(Tick t, Foe witch) {
        return skel != null && skel.witches().contains(witch.id()) && coverHolds(t);
    }

    static boolean witchCoverBailOn() {
        return Tuning.get("witch_cover_bail", 0) > 0;
    }

    // (Tuning skel_cover_bail, off: E1123-2105.3) test heel, overworld since 19 Nov: a fight's bail at low hp with a skeleton
    // about ran 24 blocks with the shield down and died within 40 s in 49 of 140 runs (35%); the same run from idle(), where
    // the cover is asked first, became the cover in 551 and died in 12%. fight() asked the cover only for a witch or a mount.
    // narrowed by the critic (23 Nov): only a bail for low hp or arrows, only with a skeleton kind that shot us lately and
    // still has a line, and never a fresh dig with a melee mob in contact (one can drop into the open hole before its top is
    // shut; mobs do not push each other) unless the buddy stands shut in already. a crowd's run stays a run (5% died)
    static boolean skelCoverBailOn() {
        return Tuning.get("skel_cover_bail", 0) > 0;
    }

    // the skeleton kind behind a LOW_HP or SHOT bail where the cover holds and takes the buddy, nearest first, or null
    private Foe skelBailShooter(Tick t, Why bail) {
        if (skel == null || (bail != Why.LOW_HP && bail != Why.SHOT)) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.distance() <= CONTACT && !skel.shut()) return null;
            if (!foe.shooting() || !skel.coverKind(foe.id())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        if (best == null || !coverInstead(t, bail, LOW_HP_RANGE)) return null;
        return best;
    }

    // (witch_cover_bail) the witch the cover acts on that hit the buddy within WITCH_BAIL_TICKS, nearest first, or null
    static final long WITCH_BAIL_TICKS = 100;

    private Foe witchHitLately(Tick t) {
        if (skel == null) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.kind() != Kind.LOBBER || !skel.witches().contains(foe.id()) || foe.sinceHit() > WITCH_BAIL_TICKS) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // (Tuning witch_bail_poison, on, a fault fix of 25 Dec 2026 as minecraft-critic changed it) the buddy is poisoned, as the brain hands it
    // in: poison outlasts WITCH_BAIL_TICKS (up to 45 s), and its ticks are no hits, so a fight left at 8 hp, 8 s after the last splash,
    // was a run in the witch's line (realfort-mobs38 r39). of 25 such runs in 14 days 7 were dead within a minute
    private boolean bailPoison;

    public void witchBailPoison(boolean poisoned) {
        bailPoison = poisoned;
    }

    // the witch behind a bail: the one that hit lately, else with poison on the buddy the nearest with a line, for low hp or arrows alone
    // and with no melee mob near enough to drop into the open hole
    private Foe witchBail(Tick t, Why bail) {
        Foe hit = witchHitLately(t);
        if (hit != null || !bailPoison || skel == null || bail != Why.LOW_HP && bail != Why.SHOT) return hit;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.distance() <= CONTACT && !skel.shut()) return null;
            if (foe.kind() != Kind.LOBBER || !foe.sight() || !skel.witches().contains(foe.id())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // (witch_bail_poison) a witch's splash in a run for low hp or arrows that finds the buddy off the ground by its own knock: the cover
    // is owed on landing, as at a fight's bail. arrowEndsRun asks for the ground within FRESH ticks, all spent in the air
    private void oweCoverInRun(Tick t) {
        if (fleeGround || walling || skel == null || why != Why.LOW_HP && why != Why.SHOT || !witchCoverBailOn()
                || Tuning.get("cover_owed", 0) <= 0 || Tuning.get("witch_bail_poison", 1) <= 0) return;
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.LOBBER && skel.witches().contains(foe.id()) && foe.sinceHit() <= FRESH) {
                coverOwedUntil = t.now() + COVER_OWED_TICKS;
                return;
            }
        }
    }

    // (Tuning cover_owed) until when the cover refused at a fight's bail is still taken on landing: a knock lifts the buddy for
    // about half a second
    static final long COVER_OWED_TICKS = 20;
    private long coverOwedUntil = Long.MIN_VALUE;

    // the witch the owed cover is from, null with none owed, off the ground, a melee mob near enough to drop into the open hole,
    // or no cover to be had
    private Foe coverOwed(Tick t) {
        if (t.now() > coverOwedUntil || !fleeGround || walling) return null;
        if (skel == null || !skel.shut()) {
            for (Foe foe : t.foes()) if (foe.melee() && foe.distance() <= CONTACT) return null;
        }
        Foe witch = witchBail(t, why);
        return witch != null && witchCoverInstead(t, witch) ? witch : null;
    }

    // the dug-in cover takes the buddy and holds against what is about: every shooter with a line a kind the cover acts on, no
    // lava near, no enderman, no creeper within SkelCover.CREEPER_RANGE, and with a plain melee mob about only where the ground
    // digs (the rest: a witch with the key off, a heavy hitter, a wither skeleton, is the run's)
    // (pillbox_hold_melee) or where the buddy stands shut in already: test heel, a shut pillbox was left at once for a fight with a
    // spider, and skeletons and a zombie killed the buddy outside it
    private boolean coverHolds(Tick t) {
        if (!coverTakes(t) || skel.lavaNear()) return false;
        if (!coverForShots(t) || endermanAbout(t) != null || t.creeperRepeat()) return false;
        boolean melee = false;
        int zombies = 0;
        boolean others = false;
        for (Foe foe : t.foes()) {
            if (skel.coverKind(foe.id())) continue;
            if (foe.creeper()) {
                if (foe.distance() <= SkelCover.CREEPER_RANGE) return false;
                continue;
            }
            if (!foe.melee() || foe.kind() != Kind.NORMAL || foe.wither()) return false;
            if (coverFarMelee(t, foe)) continue;
            melee = true;
            if (skel.adultZombies().contains(foe.id())) zombies++;
            else others = true;
        }
        if (!melee || skel.dig() || skel.shut() || mountBox) return true;
        return zombieHold(zombies, others);
    }

    // (Tuning cover_zombie_far; E1223-0750.1) with a witch the cover holds against about, a plain melee mob too far off to be here
    // before a box of blocks is shut (1 to 3 s) does not void the cover: at 4 hp a box a second old was dropped for a run through
    // water because a zombie came within 16, and the harming on that run killed (realfort-dag02mobs-proef r13). adult zombies walk
    // slower than the rest. the cover from a skeleton alone is as it was
    static final double FAR_ZOMBIE = 8, FAR_MELEE = 12;

    private boolean coverFarMelee(Tick t, Foe foe) {
        if (foe.distance() <= (skel.adultZombies().contains(foe.id()) ? FAR_ZOMBIE : FAR_MELEE)) return false;
        if (Tuning.get("cover_zombie_far", 0) <= 0) return false;
        for (Foe other : t.foes()) {
            if (other.kind() == Kind.LOBBER && skel.witches().contains(other.id())) return true;
        }
        return false;
    }

    // (E1220-2359.1) the first clause of coverHolds that fails, in the same order, for the witch run's note; no side effects
    // (zombieHold's note is not touched) and nothing hangs on it. runs from a witch died within a minute in 20 of 90: which
    // clause sends them on the run decides what rule could keep them in the cover
    String coverFailWhy(Tick t, Foe witch) {
        if (skel != null && !skel.witches().contains(witch.id())) return "a witch the cover does not know";
        return coverFailWhy(t);
    }

    // the same for the cover the buddy is in or digging as a run or a fight ends it. a note, nothing hangs on it
    public String coverLost(Tick t) {
        return coverFailWhy(t);
    }

    private String coverFailWhy(Tick t) {
        if (skel == null) return "no cover facts";
        if (!coverTakes(t)) return "the cover does not take the buddy: " + (coverWhyNot == null ? "?" : coverWhyNot);
        if (skel.lavaNear()) return "lava near";
        if (!coverForShots(t)) return "another shooter with a line";
        if (endermanAbout(t) != null) return "an enderman about";
        if (t.creeperRepeat()) return "a creeper that comes back";
        boolean melee = false;
        for (Foe foe : t.foes()) {
            if (skel.coverKind(foe.id())) continue;
            if (foe.creeper()) {
                if (foe.distance() <= SkelCover.CREEPER_RANGE) {
                    return String.format(java.util.Locale.ROOT, "a creeper %.1f blocks off", foe.distance());
                }
                continue;
            }
            if (foe.wither()) return "a wither skeleton";
            if (!foe.melee()) return "a shooter of no cover kind";
            if (foe.kind() != Kind.NORMAL) return "a " + foe.kind().name().toLowerCase(java.util.Locale.ROOT) + " foe";
            if (coverFarMelee(t, foe)) continue;
            melee = true;
        }
        if (!melee || skel.dig() || skel.shut() || mountBox) return "none (it holds)";
        return "a melee mob where the ground will not dig";
    }

    // (Tuning cover_melee_hold, 24 Nov 2026, off) where the old rule leaves the cover for melee mobs (the ground will not dig, not
    // shut in), the cover holds against adult zombie kinds alone: any number of them with the four cells at the eye's height solid,
    // top or not (an adult zombie's attack box is its own box widened sideways only, so it cannot reach in over a wall at the
    // eye's height), and exactly one with a side of a pillbox under way still open (two of its four walls up at least; the box's
    // next cell goes toward it, SkelCoverTask). a baby, a spider or any other melee kind, or two zombies at an open side, break it
    // as before. one plain zombie at a pillbox not shut sent the buddy on the 24-block run into the skeletons' lines: 9 of 18
    // deaths in the cave drill, 7 with arrows in the back. with the key off only the note that it would have held
    // (Tuning witch_box_zombie, a fault fix of 23 Dec 2026, on) a pillbox from a witch with its four walls up and the top on its way,
    // about a second, holds against them too: at 10.7 hp the box was left for a zombie outside it, and the harming two seconds later
    // came in from above (realfort-spar-proef run 5). a side still open, a hole without a top or a box done without one is as it was
    private boolean witchBoxTop;

    public void witchBoxTop(boolean toCome) {
        witchBoxTop = toCome;
    }

    private boolean zombieHold(int zombies, boolean others) {
        if (others || zombies == 0) return false;
        if (witchBoxTop) {
            if (!holdSaid) {
                holdSaid = true;
                holdNote = "witch_box_zombie: the witch box's top goes on first, " + zombies + (zombies == 1 ? " zombie" : " zombies") + " outside";
            }
            return true;
        }
        String where = skel.walled() ? "walled" : zombies == 1 && skel.wallsUp() >= 2 ? "open side" : null;
        if (where == null) return false;
        boolean on = coverMeleeHoldOn();
        if (!holdSaid) {
            holdSaid = true;
            String count = zombies + (zombies == 1 ? " zombie" : " zombies");
            holdNote = (on ? "cover_melee_hold: held against " : "cover_melee_hold would hold: ") + count + " [" + where + "]";
        }
        return on;
    }

    // (skel_cover_over_runs) a run under the cover's hp line (the cover takes the buddy) that took a skeleton's arrow since it
    // started, where the ground digs: it ends and the buddy digs in where it stands. not a run from something only run from, a
    // creeper's, a witch's, the meter's, nor one held behind its wall
    private boolean arrowEndsRun(Tick t) {
        if (skel == null || !skel.overRuns() || !skel.dig() || walling) return false;
        if (why != Why.SHOT && why != Why.LOW_HP && why != Why.CROWD && why != Why.UNARMED) return false;
        // (flee_arrow_dig) the arrow counts for ARROW_DIG_TICKS, not FRESH: its knock lifts the buddy off the ground for about
        // half a second, and the ground is asked only on the ground, so a 5 tick window was mostly spent in the air
        boolean digKey = fleeArrowDigOn() && meter == null;
        long window = digKey ? ARROW_DIG_TICKS : FRESH;
        boolean arrow = false;
        // (witch_cover_bail) a witch's splash counts as an arrow here: the run under it went on to 0.9 hp
        boolean witches = witchCoverBailOn();
        for (Foe foe : t.foes()) {
            boolean witch = witches && foe.kind() == Kind.LOBBER && skel.witches().contains(foe.id());
            if (!witch && (!foe.ranged() || foe.creeper() || !skel.kinds().contains(foe.id()))) continue;
            if (foe.sinceHit() > window) continue;
            if (t.now() - foe.sinceHit() - clockSkew > startTick) arrow = true;
        }
        if (!arrow) return false;
        if (coverOverRun(t, why)) return true;
        if (!digKey || !arrowDigHolds(t)) return false;
        // (flee_arrow_dig) the cover did not take the buddy this tick (a retry waited for, the skeleton out of sight a moment):
        // the brain takes it on the step it hears of this (arrowDug), and until then the machine counts it as taken
        arrowDugAt = t.now();
        arrowDugNow = true;
        return true;
    }

    // (skel_close_rule) why a walk up to this skeleton is off, null when it may go or the rule has no say (not the overworld, the
    // key off, not a skeleton kind)
    private String closeRefusal(Tick t, Foe foe) {
        // (mount_hole) the hole from a rider is not left for the skeleton that rides along: the buddy climbed out of it for a fight with
        // the parched three seconds after it began, and the spear went on (the drill camel's first run)
        if (MountRules.holeOn() && coverHeld && skel != null && mountAbout(t) != null) return "a rider about, the cover holds";
        if (skel == null || !skel.close() || !skel.kinds().contains(foe.id())) return null;
        int others = 0;
        for (int id : skel.lines()) {
            if (id != foe.id()) others++;
        }
        return SkelCover.closeRefusal(t.health(), skel.sword(), skel.armour(), others, skel.closeHp(), skel.range());
    }

    // (skel_close_rule) the walk up to this skeleton under way: another skeleton with a line, by sight, stops it
    private String secondInSight(Foe target) {
        if (skel == null || !skel.close() || !skel.kinds().contains(target.id())) return null;
        int others = 0;
        for (int id : skel.lines()) {
            if (id != target.id()) others++;
        }
        return others == 0 ? null : SkelCover.closeRefusal(Float.MAX_VALUE, true, 1, others, 0, skel.range());
    }

    private void skelNote(Tick t, String note) {
        if (note.equals(skelSaid) && t.now() >= skelSaidAt && t.now() - skelSaidAt < SKEL_NOTE_GAP) return;
        skelSaid = note;
        skelSaidAt = t.now();
        idleNote = note;
    }

    private boolean noMelee(Foe foe) {
        return noMelee(foe, false);
    }

    // (witch_melee_reach) stuck: the run's corner (its pick, a cornered fight's next target), where any hand will do
    private boolean noMelee(Foe foe, boolean stuck) {
        return witchNoMelee && foe.kind() == Kind.LOBBER && !witchMelee(foe, stepFoes, stuck);
    }

    // (the buddy's fork, Tuning witch_melee_reach, a fix of 14 Nov 2026, on; the brain hands it in before each step, off in a bare
    // machine) a witch within reach is a melee foe after all (WitchRules.melee): with a sword or an axe at hand and no other shooter
    // with a line on the buddy within FOE_RANGE, or in any hand where the run is cornered. it has 26 hp and no armour, four or
    // five sword hits; the 13 Nov rule came from a fight with skeletons about, which this keeps out. test heel: a climb out of a
    // hole with the witch at 0 to 1 m for 24 s and the run stuck on its step, no swing; a stuck step in water with the witch at
    // 0.6 m while the cornered rule fought a zombie it could not reach
    private boolean witchReach;
    private boolean witchBlade;
    // this step's foes, for the other shooters' lines
    private List<Foe> stepFoes = List.of();

    public void witchMeleeFacts(boolean on, boolean blade) {
        witchMeleeFacts(on, blade, false);
    }

    // (witch_reach_shut) shut: the key on and the buddy shut in (SkelCoverTask.shutIn at the feet, on the ground)
    private boolean witchShut;

    public void witchMeleeFacts(boolean on, boolean blade, boolean shut) {
        witchReach = on;
        witchBlade = blade;
        witchShut = shut;
    }

    // (witch_melee_reach) this witch is one to swing at: the brain's aura asks it too (stuck: the run cornered, or the cover hit
    // through). false with the key off
    public boolean witchMelee(Foe witch, List<Foe> foes, boolean stuck) {
        return witchReach && WitchRules.melee(true, witch.inReach(), witchBlade, otherShooterLine(foes, witch), stuck);
    }

    // (the buddy's fork, Tuning witch_close_fight, off; WitchRules.closeFight; the brain hands it in before each step, off in a bare
    // machine) a witch within CLOSE_RANGE with a line is fought before any cover, dig or run, and the fight is not left for low hp
    // or its throws while the rule holds. blade: a sword or an axe in the bag, weak: weakness on the buddy (both asked only with
    // a witch within CLOSE_KEEP). the witch fought by the rule, -1 for none; when its line was lost, -1 while it has one
    private boolean witchClose;
    private boolean witchCloseBlade;
    private boolean witchWeak;
    private int witchCloseId = -1;
    private long witchCloseLineLostAt = -1;
    // (witch_close_fight) a fight of the rule lets go of its witch this long after its line was lost (no line, no throws)
    static final long WITCH_CLOSE_LINE_TICKS = 20;

    public void witchCloseFacts(boolean on, boolean blade, boolean weak) {
        witchClose = on;
        witchCloseBlade = blade;
        witchWeak = weak;
    }

    // (witch_close_fight) the nearest witch the rule fights now, for a run reason the fight may take the place of (none, low hp, a
    // shot), with no enderman about and no creeper coming back; null for none
    private Foe witchCloseFoe(Tick t, Why run) {
        if (!witchClose || (run != Why.NONE && run != Why.LOW_HP && run != Why.SHOT)) return null;
        if (meter != null || endermanAbout(t) != null || t.creeperRepeat()) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.LOBBER && foe.sight() && foe.distance() <= WitchRules.CLOSE_RANGE
                    && (best == null || foe.distance() < best.distance())) best = foe;
        }
        return best != null && witchCloseHolds(t, best, WitchRules.CLOSE_RANGE, best.sight()) ? best : null;
    }

    // (witch_close_fight) the rule holds for this witch within range, with a line (line: its own, or in a fight of the rule a
    // line lost less than WITCH_CLOSE_LINE_TICKS ago): not shut in, a blade, no weakness, no creeper within the low hp range,
    // no lava within a knock, and no other shooter's line unless boxed in
    private boolean witchCloseHolds(Tick t, Foe witch, double range, boolean line) {
        boolean creeper = false;
        for (Foe foe : t.foes()) creeper |= foe.creeper() && foe.distance() <= LOW_HP_RANGE;
        boolean lava = (t.way() != null && t.way().lavaClose()) || (skel != null && skel.lavaNear());
        return WitchRules.closeFight(witchClose, witch.distance(), range, line, skel != null && skel.shut(), witchCloseBlade, witchWeak,
                creeper, lava, otherShooterLine(t.foes(), witch), t.boxed());
    }

    // (witch_close_fight) the fight on that witch, with the note naming the rule
    private Event startWitchClose(Tick t, Foe witch, Why run) {
        idleNote = String.format(java.util.Locale.ROOT, "witch_close_fight: a witch %.1f blocks off with a line, a sword or an axe at hand, "
                + "not shut in, no other shooter with a line: a fight before any cover or run [%s] (hp %.1f)", witch.distance(), run, t.health());
        Event event = startFight(t, witch, Why.HIT, Event.FIGHT_START, false);
        witchCloseId = witch.id();
        witchCloseLineLostAt = -1;
        return event;
    }

    // (the buddy's fork, Tuning witch_strike, off; WitchRules.strike; the brain hands it in before each step) out of a witch's cover
    // with the hp back (onSight: also before any cover) the witch in sight within STRIKE_RANGE is walked up to and fought.
    // outAt: when that cover was left; raid: another raider about; the rest as witch_close_fight's. the witch struck at, -1 for
    // none; when it was last within STRIKE_REACH and last had a line; when the last strike at each witch began, and those that
    // never got within reach
    private boolean strikeKey;
    private boolean strikeOnSight;
    private long strikeOutAt = Long.MIN_VALUE / 2;
    private boolean strikeBlade;
    private boolean strikeWeak;
    private boolean strikePoisoned;
    private boolean strikeRaid;
    private int strikeId = -1;
    private long strikeNearAt;
    private long strikeLineAt;
    private final Map<Integer, Long> strikeSpent = new HashMap<>();
    private final Set<Integer> strikeMissed = new HashSet<>();

    public void witchStrikeFacts(boolean on, boolean onSight, long outAt, boolean blade, boolean weak, boolean poisoned, boolean raid) {
        strikeKey = on;
        strikeOnSight = onSight;
        strikeOutAt = outAt;
        strikeBlade = blade;
        strikeWeak = weak;
        strikePoisoned = poisoned;
        strikeRaid = raid;
    }

    // (witch_strike at 3) the skeletons and strays whose one line the strike goes past, null below 3 or in lighter armour; since when
    // another shooter's line that counts stands, and the witches a strike was let go for one already
    private Set<Integer> strikePast;
    private long strikeShotAt = Long.MIN_VALUE;
    private final Set<Integer> strikeShotOnce = new HashSet<>();

    public void witchStrikePast(Set<Integer> plain) {
        strikePast = plain;
    }

    // (Tuning strike_no_way) the witches the walk to a mob refuses (no path found to them lately): a strike at one stood still in
    // its line until the let go, 6 s and 6.1 hp a time against 2.0 for the others, none of 8 such witches dead
    private Set<Integer> strikeNoWay = Set.of();

    public void witchStrikeNoWay(Set<Integer> refused) {
        strikeNoWay = refused;
    }

    // (witch_strike at 3) the dash at the witch is under way: no shield goes up for an arrow, it walks at a fifth behind it
    public boolean strikeDash() {
        return strikePast != null && strikeId >= 0 && mode == Mode.FIGHT && targetId() == strikeId;
    }

    // another shooter's line against the strike under way: at 3 only once it has stood STRIKE_SHOT_TICKS
    private boolean strikeShot(Tick t, Foe witch) {
        if (!otherShooterLine(t.foes(), witch)) {
            strikeShotAt = Long.MIN_VALUE;
            return false;
        }
        if (strikePast == null) return true;
        if (strikeShotAt == Long.MIN_VALUE || t.now() < strikeShotAt) strikeShotAt = t.now();
        return t.now() - strikeShotAt >= WitchRules.STRIKE_SHOT_TICKS;
    }

    // the foes that carry their height over the buddy in y (CombatBrain fills it in; x and z stay 0): the pack rules, the blaze swap
    // and the strike at a witch ask for it. a witch's was never filled in until 19 Dec 2026, so one on a ledge 6 up was struck at,
    // missed, and left alone for a minute when it stood level (realfort-basis.B r49)
    public static boolean carriesHeight(Foe foe) {
        return foe.wither() || foe.kind() == Kind.FLYER || foe.kind() == Kind.LOBBER;
    }

    // (witch_strike) the nearest witch to strike at, for a run reason of the witch's own (its line, its throw) or none
    // (Tuning witch_strike_poison, on; L285, as minecraft-critic changed it on 22 Dec 2026) poison still to come and the cover to be
    // had: a witch out of reach is not struck, the cover is dug or finished and its exit arms a clean strike. closing in on a
    // witch swaps its slowness for harming, 6 a throw past any armour, and the poison runs on: 18 hp became 0.8
    // (realfort-dag28mobs-proef r3). the witch is not marked as struck. with no cover the strike stays: a run in its line is worse
    static final double STRIKE_POISON_LEFT = 2;
    private static final long STRIKE_HELD_GAP = 100;
    private double strikePoisonLeft;
    private long strikeHeldAt = Long.MIN_VALUE / 2;
    private String strikeHeldNote;

    // the hp the poison on the buddy still takes, 0 with the switch off
    public void witchStrikePoison(double left) {
        strikePoisonLeft = left;
    }

    // (cover_ground_retry) the cover failed for being off the ground and is asked again within half a second
    private boolean strikeCoverSoon;

    public void witchCoverSoon(boolean soon) {
        strikeCoverSoon = soon;
    }

    // the last strike held back, once, for the log
    public String takeStrikeHeld() {
        String note = strikeHeldNote;
        strikeHeldNote = null;
        return note;
    }

    private boolean strikePoisonHolds(Tick t, Foe witch) {
        if (strikePoisonLeft <= STRIKE_POISON_LEFT || witch.distance() <= WitchRules.STRIKE_REACH || !strikeCoverSoon && !witchCoverInstead(t, witch)) return false;
        if (t.now() - strikeHeldAt >= STRIKE_HELD_GAP || t.now() < strikeHeldAt) {
            strikeHeldAt = t.now();
            strikeHeldNote = String.format(java.util.Locale.ROOT, "witch_strike_poison: no strike at a witch %.1f blocks off, hp %.1f with "
                    + "%.0f of poison to come: the cover first", witch.distance(), t.health(), strikePoisonLeft);
        }
        return true;
    }

    private Foe strikeFoe(Tick t, Why run) {
        if (!strikeKey || run != Why.NONE && run != Why.SHOT && run != Why.LOBBER) return null;
        if (meter != null || endermanAbout(t) != null || t.creeperRepeat()) return null;
        int melee = 0;
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.distance() <= WitchRules.STRIKE_CROWD_RANGE) melee++;
        }
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.kind() != Kind.LOBBER || best != null && foe.distance() >= best.distance()) continue;
            if (foe.distance() > WitchRules.STRIKE_REACH && strikeNoWay.contains(foe.id())) continue;
            if (WitchRules.strikeArmed(true, strikeOnSight, t.now(), strikeOutAt, strikeSpent.getOrDefault(foe.id(), Long.MIN_VALUE / 2),
                    strikeMissed.contains(foe.id()))
                    && WitchRules.strike(foe.distance(), foe.y(), t.health(), strikePoisoned, foe.sight(), skel != null && skel.shut(), strikeBlade,
                    strikeWeak, strikeCreeper(t), strikeLava(t), otherShooterLine(t.foes(), foe), melee, strikeRaid)
                    && !strikePoisonHolds(t, foe)) best = foe;
        }
        return best;
    }

    // (Tuning witch_run_cover, off; E1220-2359.1, as minecraft-critic changed it on 22 Dec 2026) a run from a witch asked for the
    // strike and the cover once, at its start: a creeper or a zombie that refused both was gone seconds later and the run went on
    // for its 25 s in the witch's line, the splashes on the back (two deaths read, 20 hp to 0). now the run asks again: the strike
    // first, by its own gates, once it holds for TURN_STRIKE_TICKS; else the dug-in cover, once it holds for TURN_COVER_TICKS in a
    // run TURN_RUN_TICKS old, the witch within the strike's range with a line, no melee mob near enough to drop into the open
    // hole, TURN_COVER_HP or more, and once in TURN_AGAIN_TICKS. half of these runs get clear in 12 s and are left alone
    static final int TURN_STRIKE_TICKS = 5, TURN_COVER_TICKS = 10;
    static final long TURN_RUN_TICKS = 40, TURN_AGAIN_TICKS = 600;
    static final double TURN_MELEE_RANGE = 6;
    static final float TURN_COVER_HP = 8;
    private int turnStrike, turnCover;
    private long turnCoverAt = Long.MIN_VALUE / 2;
    private boolean turnLowSaid;
    private String turnWhy = "?";
    private boolean strikeFromRun;

    // the strike under way took over from a run: the run's path is still walked and has to go
    public boolean strikeFromRun() {
        return strikeFromRun;
    }

    private Event witchRunTurns(Tick t) {
        Foe struck = strikeFoe(t, why);
        turnStrike = struck == null ? 0 : turnStrike + 1;
        if (turnStrike >= TURN_STRIKE_TICKS) {
            String note = turnNote(t, struck, "the strike");
            Event event = startStrike(t, struck, Why.LOBBER);
            strikeFromRun = true;
            idleNote = note + "; " + idleNote;
            return event;
        }
        Foe witch = struck == null ? turnWitch(t) : null;
        turnCover = witch == null ? 0 : turnCover + 1;
        if (turnCover < TURN_COVER_TICKS || t.now() - startTick < TURN_RUN_TICKS || t.now() - turnCoverAt < TURN_AGAIN_TICKS) return null;
        // (the first firing, off the ground at the water's edge: the cover gave up after a second and the run began anew)
        if (!fleeGround) return null;
        if (t.health() < TURN_COVER_HP) {
            if (!turnLowSaid) idleNote = turnNote(t, witch, "no cover under " + Math.round(TURN_COVER_HP) + " hp, it would have been");
            turnLowSaid = true;
            return null;
        }
        turnCoverAt = t.now();
        idleNote = turnNote(t, witch, "the cover");
        return end(t, Event.RUN_TO_COVER);
    }

    private String turnNote(Tick t, Foe witch, String what) {
        return String.format(java.util.Locale.ROOT, "witch_run_cover: %s, hp %.1f, the witch %.1f blocks off, %.1f s into the run "
                + "(no cover at its start: %s; now: %s)", what, t.health(), witch.distance(), (t.now() - startTick) / 20.0, turnWhy, coverFailWhy(t, witch));
    }

    // the nearest witch within the strike's range with a line that the cover holds against, null for none or with a melee mob near
    private Foe turnWitch(Tick t) {
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.distance() <= TURN_MELEE_RANGE && (skel == null || !skel.shut())) return null;
            if (foe.kind() != Kind.LOBBER || !foe.sight() || foe.distance() > WitchRules.STRIKE_RANGE) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best != null && witchCoverInstead(t, best) ? best : null;
    }

    private boolean strikeCreeper(Tick t) {
        for (Foe foe : t.foes()) {
            if (foe.creeper() && foe.distance() <= LOW_HP_RANGE) return true;
        }
        return false;
    }

    private boolean strikeLava(Tick t) {
        return (t.way() != null && t.way().lavaClose()) || (skel != null && skel.lavaNear());
    }

    private boolean strikeKeeps(Tick t, Foe witch) {
        return WitchRules.strikeKeeps(witch.distance(), witch.sight() || t.now() - strikeLineAt < WitchRules.STRIKE_LINE_TICKS,
                skel != null && skel.shut(), strikeCreeper(t), strikeLava(t), strikeShot(t, witch));
    }

    private Event startStrike(Tick t, Foe witch, Why run) {
        long out = t.now() - strikeOutAt;
        String from = out >= 0 && out <= WitchRules.STRIKE_ARM_TICKS ? out / 20 + " s out of the witch cover"
                : strikePoisoned || witch.sinceHit() <= WitchRules.HIT_TICKS ? "after its hit" : "on sight";
        idleNote = String.format(java.util.Locale.ROOT, "witch_strike: %s, a witch %.1f blocks off with a line: "
                + "struck down before its throw [%s] (hp %.1f)", from, witch.distance(), run, t.health());
        Event event = startFight(t, witch, Why.HIT, Event.FIGHT_START, false);
        strikeId = witch.id();
        // (spent from its start, however it ends: the stall rule may end it before the rule's own let go, and the next tick struck
        // again. missed until it gets within reach)
        strikeSpent.values().removeIf(at -> t.now() - at > WitchRules.STRIKE_AGAIN_TICKS);
        strikeSpent.put(witch.id(), t.now());
        strikeMissed.retainAll(strikeSpent.keySet());
        strikeMissed.add(witch.id());
        strikeShotOnce.retainAll(strikeSpent.keySet());
        strikeNearAt = t.now();
        strikeLineAt = t.now();
        strikeShotAt = Long.MIN_VALUE;
        return event;
    }

    // another shooter with a line on the buddy within FOE_RANGE: a foe that shoots with its line (another witch, a skeleton, a
    // blaze), or a skeleton of the kinds the brain saw with one
    // (witch_strike at 3: one plain skeleton's alone is none)
    private boolean otherShooterLine(List<Foe> foes, Foe witch) {
        int past = -1;
        for (Foe foe : foes) {
            if (foe.id() == witch.id() || !foe.ranged() || foe.creeper() || !foe.sight() || foe.distance() > FOE_RANGE || foe.id() == past) continue;
            if (past >= 0 || strikePast == null || !strikePast.contains(foe.id())) return true;
            past = foe.id();
        }
        if (skel != null) {
            for (int id : skel.lines()) {
                if (id == witch.id() || id == past) continue;
                if (past >= 0 || strikePast == null || !strikePast.contains(id)) return true;
                past = id;
            }
        }
        return false;
    }

    // (the buddy's fork, Tuning mounted_no_run, a fix of 14 Nov 2026, on; MountRules; the brain hands it in before each step, off in
    // a bare machine) a melee mob riding a mount is never run from on foot: the mount outruns the buddy, and a run only gives it free
    // hits. mounted: the ids of the foes riding a living mount (a zombie on a zombie horse, a chicken jockey); blade: a sword or an
    // axe at hand. test heel: a night start with an empty hand ran 93 blocks uphill from a zombie on a zombie horse, four spear hits
    // from 3 blocks off on the way and two after it, dead
    private Set<Integer> mounted = Set.of();
    private boolean mountBlade;

    public void mountFacts(boolean on, Set<Integer> ids, boolean blade) {
        mounted = on ? ids : Set.of();
        mountBlade = on && blade;
    }

    // (Tuning mount_hole; MountRules.holeOn) ready: the cover would take the buddy if a run from a mounted mob asked for it, whatever the
    // hp; box: a pillbox is to be had from the bag or is going up, shut within a second or two: it holds against the rider too. took: a
    // run was turned into the cover this step, which the brain takes on hearing it
    private boolean mountReady;
    private boolean mountBox;
    private boolean mountAsks;
    private boolean mountTook;
    // (Tuning mount_no_perch) the mounted foes whose eye is high enough to reach a buddy up a pillar (MountRules.tall)
    private Set<Integer> tallMounts = Set.of();

    public void mountCover(boolean ready, boolean box, Set<Integer> tall) {
        mountReady = ready;
        mountBox = box;
        tallMounts = tall;
    }

    public boolean takeMountTook() {
        boolean took = mountTook;
        mountTook = false;
        return took;
    }

    private boolean tallMountNear(Tick t) {
        if (tallMounts.isEmpty()) return false;
        for (Foe foe : t.foes()) {
            if (tallMounts.contains(foe.id()) && foe.distance() <= SkelCover.RANGE) return true;
        }
        return false;
    }

    // the cover holds against what is about, asked for the run a mounted mob turns: ready counts as taken
    private boolean mountHolds(Tick t) {
        mountAsks = mountReady;
        boolean holds = coverHolds(t);
        mountAsks = false;
        if (holds && mountReady) mountTook = true;
        return holds;
    }

    private String mountFailWhy(Tick t) {
        mountAsks = mountReady;
        String why = coverFailWhy(t);
        mountAsks = false;
        return why;
    }

    // the nearest mounted melee foe the runs are about (MountRules.about), null for none
    private Foe mountAbout(Tick t) {
        if (mounted.isEmpty()) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (!mounted.contains(foe.id()) || !foe.melee() || !MountRules.about(foe.distance(), foe.hitUs())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // the runs a mount turns: the low hp, crowd, unarmed and shot runs (a creeper's, a heavy hitter's, a witch's and the meter's
    // keep theirs)
    private static boolean mountTurns(Why reason) {
        return reason == Why.LOW_HP || reason == Why.CROWD || reason == Why.UNARMED || reason == Why.SHOT;
    }

    // a run of those kinds with a mounted melee mob about is the cover where it holds (true: the brain's cover takes the buddy, a
    // run under way ends), else the run as before. the fight on a mount is the hit's, as for any melee mob: the brain wants the cover
    // for a mount only without a sword or an axe or under MountRules.FIGHT_HP, and the hit of one is the cover then too (mountHit)
    private boolean mountInstead(Tick t, Why reason) {
        if (!mountTurns(reason)) return false;
        Foe mount = mountAbout(t);
        if (mount == null) return false;
        if (mountHolds(t)) {
            skelNote(t, "mounted_no_run: foe #" + mount.id() + " on a mount, the cover in place of a run on foot [" + reason + "]");
            return true;
        }
        skelNote(t, "mounted_no_run: foe #" + mount.id() + " on a mount, no cover to be had here: the run [" + reason + "]"
                + (MountRules.holeOn() ? " (" + mountFailWhy(t) + ")" : ""));
        return false;
    }

    // the hit of a mounted melee mob with no sword or axe at hand or under MountRules.FIGHT_HP: the cover where it holds, in place of
    // the fight with a pickaxe or the bare-handed run
    private boolean mountHit(Tick t, Foe hit) {
        if (!mounted.contains(hit.id()) || !hit.melee() || MountRules.fight(mountBlade, t.health()) || !coverHolds(t)) return false;
        skelNote(t, "mounted_no_run: foe #" + hit.id() + " on a mount hit us, the cover in place of a " + (t.armed() ? "fight" : "run on foot"));
        return true;
    }

    public void meter(DangerMeter.Level level, boolean calmHere) {
        meter(level, calmHere, false);
    }

    public void meter(DangerMeter.Level level, boolean calmHere, boolean goalWay) {
        meter(level, calmHere, goalWay, Double.NaN, Double.NaN);
    }

    // fleeAhead: the hp the walked flee path's rest is expected to cost (the walk's last check), NaN for no word (no flee path,
    // or one not checked yet: a replan's new path keeps the last word); hpLeft: the hp a verdict counts (less the burn)
    public void meter(DangerMeter.Level level, boolean calmHere, boolean goalWay, double fleeAhead, double hpLeft) {
        meter = level;
        this.calmHere = level != null && calmHere;
        this.goalWay = level != null && goalWay;
        if (level != null && !Double.isNaN(fleeAhead) && !Double.isNaN(hpLeft)) {
            this.fleeAhead = fleeAhead;
            this.fleeHpLeft = hpLeft;
            fleeWord = fleeAhead >= hpLeft ? 1 : 0;
        }
    }

    // (S137, the repair after smoke8, Tuning risk_flee_lost, on under risk_flee) the walked flee path's last word: 1 its rest
    // is expected to cost the hp left, 0 not, -1 none in this run; since when it has said so, -1 for not
    private int fleeWord = -1;
    private long lostSince = -1;
    private double fleeAhead = Double.NaN;
    private double fleeHpLeft = Double.NaN;
    // a flee path priced at the hp left for this long (two of the meter's reads) is no way out
    static final long NO_WAY_TICKS = 10;
    // (wither_run_turn) only this long after the run began: later the hits decide (hitThrough)
    static final long PACK_WAY_TICKS = 60;
    // the chaser a lost flee turns on: a melee mob the meter counts (its melee list reaches 16)
    static final double NO_WAY_RANGE = 16;

    static boolean lostOn() {
        return Tuning.get("risk_flee", 0) >= 1 && Tuning.get("risk_flee_lost", 1) > 0;
    }

    // the meter at flee and somewhere calmer to go: not on ground the field prices calm, not while the field is known blind
    // to what the meter counts, and not while the task goes to its place by a route the buddy outlives
    private boolean meterFlee(Tick t) {
        return meter == DangerMeter.Level.FLEE && !calmHere && !goalWay && !(t.now() >= blindUntil - BLIND_TICKS && t.now() < blindUntil)
                && !(t.now() >= killedAt && t.now() - killedAt <= METER_STALE_TICKS);
    }

    public DangerMeter.Level meter() {
        return meter;
    }

    public Mode mode() {
        return mode;
    }

    public Why why() {
        return why;
    }

    public int targetId() {
        return targetId;
    }

    public boolean cornered() {
        return cornered;
    }

    public boolean noRoom() {
        return noRoom;
    }

    // which corner this is, for the log. they all read "cornered" otherwise and they do not end the same way. null when none of these
    public String cornerKind() {
        if (!cornered) return null;
        if (boxCorner) return "box";
        if (witherCorner) return "wither";
        return fastCorner ? "fast" : null;
    }

    // the brain hands over the world's side of the perch every tick, right before step
    public void perchFacts(PerchRules.Facts facts) {
        this.perch = facts;
    }

    public boolean perching() {
        return mode == Mode.FIGHT && why == Why.PERCH;
    }

    public int perchHeight() {
        return perching() ? perchH : 0;
    }

    public String takePerchNote() {
        String note = perchNote;
        perchNote = null;
        return note;
    }

    public double originX() {
        return originX;
    }

    // the last run's origin and why it ran, for what comes after it (creeper_way_ban)
    public double lastRunX() {
        return lastRunX;
    }

    public double lastRunZ() {
        return lastRunZ;
    }

    public Why lastRunWhy() {
        return lastRunWhy;
    }

    public double originZ() {
        return originZ;
    }

    public double runDistance() {
        return runDistance;
    }

    public long startTick() {
        return startTick;
    }

    // so the chain can still say how the old one ended when step() hands back the start of the next
    public Event endedFirst() {
        return endedFirst;
    }

    public boolean coolingDown(long now) {
        return now < cooldownUntil;
    }

    // (edge_wait_ban) the kill task let this foe go (EdgeWait): the fight ends as a stall. a cube beside the ledge is in contact, so
    // the stall clock never ran, and the banned cube stayed the target for five minutes (realfort-dag22anker-proef run 9)
    private int letGoId = -1;

    public void letGo(int id) {
        letGoId = id;
    }

    public boolean isIgnored(int id) {
        return ignored.containsKey(id);
    }

    // the heal-up hold is on. it outlives a re-run: a run that started from the hold comes back to it
    public boolean recovering() {
        return recover.on();
    }

    public RecoverHold recoverHold() {
        return recover;
    }

    public void reset() {
        // (lines only) a pack run that ends in a death or a new world still gets its line, taken by the brain
        if (packGap.on() && lastTick != Long.MIN_VALUE) addPackNote(packGap.end(lastTick));
        pack = null;
        piglinEarly.clear();
        shieldBlocks.clear();
        shieldTurned = -1;
        holdId = -1;
        lastSplitType = null;
        lastSplits = false;
        lastEnder = false;
        mode = Mode.NONE;
        why = Why.NONE;
        targetId = -1;
        cornered = false;
        lastTick = Long.MIN_VALUE;
        clockSkew = 0;
        hitSizes.clear();
        cooldownUntil = Long.MIN_VALUE / 2;
        endedFirst = Event.NONE;
        runLatch = false;
        latchClearSince = -1;
        latchBreaks = 0;
        latchChased = false;
        farSince = -1;
        releaseSince = -1;
        losRun = false;
        noSightSince = -1;
        clearSince = -1;
        shakeSince = -1;
        witherListed = -1;
        calmSince = -1;
        clearRunHits();
        cornerSince = -1;
        stuckSince = -1;
        noRoomSince = -1;
        noRoom = false;
        runLine = false;
        boxCorner = false;
        fastCorner = false;
        witherCorner = false;
        fastClearSince = -1;
        outReachSince = -1;
        wayBoxSince = -1;
        wayGapSince = -1;
        letGoId = -1;
        ignored.clear();
        rimChain.reset();
        lavaLetGo.clear();
        ranFrom.clear();
        ranAgain.clear();
        runMaxHit = 0;
        chaseIds.clear();
        joiners = Set.of();
        perch = null;
        perchH = 0;
        perchNote = null;
        perchFailedAt = Long.MIN_VALUE / 2;
        lastPerchAt = Long.MIN_VALUE / 2;
        rePerches = 0;
        gapFacts = null;
        gapPlan = null;
        gapQuietSince = -1;
        gapAgainAt = Long.MIN_VALUE / 2;
        notching = false;
        notchFacts = null;
        notchAgainAt = Long.MIN_VALUE / 2;
        gapNote = null;
        pairNote = null;
        lobberGaveUpAt = Long.MIN_VALUE / 2;
        sniperGaveUpAt = Long.MIN_VALUE / 2;
        atRange = false;
        walling = false;
        wallRounds = 0;
        wallFoeId = -1;
        wallSince = -1;
        wallBuiltAt = -1;
        wallFailedAt = Long.MIN_VALUE / 2;
        wallState = WallState.NONE;
        wallOffered = false;
        meleeWorst.clear();
        meleeHeldId = -1;
        arrowDugAt = Long.MIN_VALUE / 2;
        arrowDugNow = false;
        coverOwedUntil = Long.MIN_VALUE;
        creeperAlive = false;
        fleeGround = false;
        fleeBlade = false;
        coverHeld = false;
        coverLine = SkelCover.HP_LINE;
        recover.reset();
    }

    // a ranged foe that hit us when we already failed to reach one of its kind lately: running is the answer, a second fight
    // would stall the same (one that has walked into contact is a plain fight, that is the reachable witch)
    private boolean gaveUpOn(Foe foe, long now) {
        // (witch_no_melee: every witch, in contact too, is one we only run from)
        if (noMelee(foe)) return true;
        long at = foe.kind() == Kind.LOBBER ? lobberGaveUpAt : sniperGaveUpAt;
        boolean ranged = foe.kind() == Kind.LOBBER || foe.sniper();
        long patience = foe.kind() == Kind.LOBBER ? LOBBER_GIVE_UP_TICKS : SNIPER_GIVE_UP_TICKS;
        return ranged && foe.distance() > CONTACT && now >= at && now - at <= patience;
    }

    private void giveUpOn(Foe target, long now) {
        if (target.kind() == Kind.LOBBER) {
            lobberGaveUpAt = now;
        } else {
            sniperGaveUpAt = now;
        }
    }

    // hp that dropped between two steps is a hit, and the biggest of the lately ones is the guess for the next. pure numbers off
    // the hp we are handed, so a poison tick or a fall counts too and ages out in two seconds like the rest
    private float watchHits(Tick t) {
        boolean watching = lastTick != Long.MIN_VALUE && t.now() - lastTick <= HIT_WATCH_GAP;
        if (watching && lastHp - t.health() > 0.01f) hitSizes.addLast(new HitSize(t.now(), lastHp - t.health()));
        lastHp = t.health();
        while (!hitSizes.isEmpty() && t.now() - hitSizes.peekFirst().at() > NEXT_HIT_WINDOW) hitSizes.removeFirst();
        float biggest = 0;
        for (HitSize hit : hitSizes) biggest = Math.max(biggest, hit.size());
        return Math.min(biggest, NEXT_HIT_CAP);
    }

    private record HitSize(long at, float size) {
    }

    public Event step(Tick t) {
        // the server's time packet drags the clock back a tick or two under lag. that is not a new world (CombatBrain catches
        // those), so the clock just stands still instead of wiping a live run and every "since" going negative
        clockSkew = lastTick != Long.MIN_VALUE && t.now() < lastTick ? lastTick - t.now() : 0;
        if (clockSkew > 0) t = t.withNow(lastTick);
        // (one_melee_fight) the drop since the last step, read before watchHits moves lastHp on
        noteMeleeHit(t, lastTick != Long.MIN_VALUE && t.now() - lastTick <= HIT_WATCH_GAP ? lastHp - t.health() : 0);
        t = t.withNextHit(watchHits(t));
        stepFoes = t.foes();
        rimChainStep(t);
        if (mode != Mode.NONE) {
            runMaxHit = Math.max(runMaxHit, t.nextHit());
            // whoever joins the chase is part of it: the hit was theirs as much as the first lot's. a tick late on purpose, the ones
            // that just turned up are not yet the ones that hurt us (the decisions below ask who overlaps)
            chaseIds.addAll(joiners);
            joiners = nearMelee(t);
        } else {
            joiners = Set.of();
        }
        lastTick = t.now();
        endedFirst = Event.NONE;
        arrowDugNow = false;
        recover.update(t.now(), t.health(), mode != Mode.NONE, t.body());
        tickLatch(t);
        Mode before = mode;
        int oldTarget = targetId;
        Event event = switch (before) {
            case FIGHT -> fight(t);
            case RUN -> run(t);
            default -> idle(t);
        };
        // (lines only) a pack run's gap: each of its ticks counted, its line once it is over
        if (packGap.on()) {
            if (mode == Mode.RUN) {
                packGap.tick(t.now(), t.foes());
            } else {
                addPackNote(packGap.end(t.now()));
            }
        }
        if (before == Mode.NONE || mode != Mode.NONE) {
            if (mode == Mode.NONE) clearChase();
            return event;
        }
        // it just ended. whatever idle would start next tick starts now: a tick of NONE in between is a tick of the chain
        // letting go of the wheel and the user task walking with the mob still on us
        Event next = idle(afterEnd(t, oldTarget));
        if (next == Event.NONE) {
            if (mode == Mode.NONE) clearChase();
            return event;
        }
        endedFirst = event;
        return next;
    }

    // the latch lets go once nothing is within RUN_CLEAR for RUN_CLEAR_TICKS, whatever mode we are in
    private void tickLatch(Tick t) {
        if (!runLatch) return;
        double nearest = t.target() != null ? t.target().distance() : Double.POSITIVE_INFINITY;
        for (Foe foe : t.foes()) nearest = Math.min(nearest, foe.distance());
        // (zp_pack_seen)
        nearest = Math.min(nearest, piglinsNearest);
        if (nearest <= RUN_CLEAR) {
            latchClearSince = -1;
        } else if (latchClearSince < 0) {
            latchClearSince = t.now();
        } else if (t.now() - latchClearSince >= RUN_CLEAR_TICKS) {
            runLatch = false;
            latchBreaks = 0;
            latchChased = false;
        }
    }

    // a run reason the latch lets through: the warden and the heavy hitters always, the rest only once the latch is off. low hp
    // gets through whenever a melee mob is on us, crowd gets one break per latch, unless we are boxed or something fast is on us
    // (those stay the fight, see runOrBox)
    private Why unlatched(Why reason, Tick t) {
        if (!runLatch || reason == Why.HEAVY) return reason;
        if ((reason == Why.LOW_HP || reason == Why.CROWD || reason == Why.DANGER) && latchChased && latchBreaks == 0 && !t.boxed() && fastTarget(t) == null) {
            latchBreaks++;
            return reason;
        }
        // (the meter's flee is its own flee line: it gets through where low hp does, below)
        if (reason == Why.DANGER) {
            if (t.boxed() || fastTarget(t) != null) return Why.NONE;
            if (meleeOnUs(t) || (recover.on() && meleeNear(t, RecoverHold.RERUN_RANGE)) || (mode == Mode.NONE && recover.on() && shotJustNow(t))) return reason;
            return Why.NONE;
        }
        // under the flee line with something melee on us the latch has no say: another fight at that hp is the one that kills
        // us, and the break counter is for the crowd. boxed or with something fast on us it still stays the cornered fight, see
        // runOrBox. a shooter out there or a mob we gave up on is not that, the latch exists for exactly those
        if (reason == Why.LOW_HP && (t.health() <= FLEE_HP || (t.lingering() && t.low())) && !t.boxed() && fastTarget(t) == null && meleeOnUs(t)) return reason;
        // healing up and a melee mob is walking over: it has not hit us yet, so it is not "on us", but the fight that set the latch
        // is long over and the next one at this hp is the one that kills us
        if (reason == Why.LOW_HP && recover.on() && !t.boxed() && fastTarget(t) == null && meleeNear(t, RecoverHold.RERUN_RANGE)) return reason;
        // a shooter with a line that hit us a moment ago is not the fight that set the latch: standing in its sights is how the
        // meal turns into a funeral. only in the idle heal hold (a fight keeps its latch, recovery stays on through one). boxed or with
        // something fast on us it stays the cornered fight, same as above
        if (mode == Mode.NONE && recover.on() && (reason == Why.LOW_HP || reason == Why.SHOT) && !t.boxed() && fastTarget(t) == null && shotJustNow(t)) return reason;
        return Why.NONE;
    }

    // a ranged foe with a line to us that landed a hit within SHOT_FRESH ticks, one we have not given up on
    private boolean shotJustNow(Tick t) {
        for (Foe foe : t.foes()) {
            if (foe.shooting() && foe.sinceHit() <= SHOT_FRESH && !gaveUpOn(foe, t.now())) return true;
        }
        return false;
    }

    // a ranged foe in FOE_RANGE with a line to us, hit yet or not: the path fight we pick is not one to start in its sights
    private boolean seenByShooter(Tick t) {
        for (Foe foe : t.foes()) {
            if (foe.ranged() && !foe.creeper() && foe.sight() && foe.distance() <= FOE_RANGE && !gaveUpOn(foe, t.now())) return true;
        }
        return false;
    }

    // a melee foe we have not given up on within range
    private boolean meleeNear(Tick t, double range) {
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.distance() <= range && !gaveUpOn(foe, t.now()) && !stillIgnored(foe, t.now())) return true;
        }
        return false;
    }

    // the heal hold has a mob close and nothing decided: one line per IDLE_NOTE_GAP ticks saying what each gate thought, taken
    // by the brain (this class has no logger)
    private static final long IDLE_NOTE_GAP = 40;
    private long idleNoteAt = Long.MIN_VALUE / 2;
    private String idleNote;

    public String takeNote() {
        String note = idleNote;
        idleNote = null;
        return note;
    }

    private void noteIdle(Tick t, boolean cooling) {
        if (t.now() - idleNoteAt < IDLE_NOTE_GAP) return;
        Foe nearest = null;
        for (Foe foe : t.foes()) {
            if (foe.distance() <= 8 && (nearest == null || foe.distance() < nearest.distance())) nearest = foe;
        }
        if (nearest == null) return;
        idleNoteAt = t.now();
        Foe fast = fastTarget(t);
        idleNote = "heal hold, " + String.format(java.util.Locale.ROOT, "%.1f", nearest.distance()) + " from foe #" + nearest.id()
                + (nearest.melee() ? " (melee" : " (ranged") + (nearest.hitUs() ? ", has hit us" : "") + (nearest.fresh() ? ", fresh" : "")
                + "), hp " + String.format(java.util.Locale.ROOT, "%.1f", t.health()) + ", boxed " + t.boxed() + ", runLatch " + runLatch
                + ", latchBreaks " + latchBreaks + ", fastTarget " + (fast == null ? "none" : "#" + fast.id()) + ", ignored " + ignored.keySet()
                + ", meleeOnUs " + meleeOnUs(t) + ", reason " + runReason(t, cooling) + " / rerun " + rerun(t);
    }

    private static boolean meleeOnUs(Tick t) {
        for (Foe foe : t.foes()) {
            if (foe.melee() && engaged(foe, false)) return true;
        }
        return false;
    }

    // what idle would have seen next tick: no fight target (there is none with nothing committed), and not the target if it
    // just died. a dead one can still be in the foe list for a tick with its fresh hit, same idea as nextTarget skipping it.
    // one we gave up on but is alive stays, ignored does its job and danger is still danger
    private static Tick afterEnd(Tick t, int oldTarget) {
        boolean dead = oldTarget >= 0 && t.target() == null;
        List<Foe> foes = !dead ? t.foes() : t.foes().stream().filter(foe -> foe.id() != oldTarget).toList();
        return new Tick(t.now(), t.health(), t.x(), t.z(), foes, null, t.way(), t.armed(), t.trying(), t.creeperRepeat(),
                t.body(), t.boxed(), t.nextHit(), t.watched(), t.lingering());
    }

    // nothing is committed any more: the chase is over, its biggest hit goes with it
    private void clearChase() {
        runMaxHit = 0;
        chaseIds.clear();
        joiners = Set.of();
    }

    // a run or a fight starts: a new set of chasers is a new chase, the same ones keep the hit memory
    private void noteChase(Tick t) {
        Set<Integer> now = nearMelee(t);
        if (now.isEmpty()) return;
        if (!overlapsChase(now)) {
            runMaxHit = 0;
            chaseIds = now;
        } else {
            chaseIds.addAll(now);
        }
    }

    private static Set<Integer> nearMelee(Tick t) {
        Set<Integer> ids = new HashSet<>();
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.distance() <= LOW_HP_RANGE) ids.add(foe.id());
        }
        return ids;
    }

    private boolean overlapsChase(Set<Integer> now) {
        return chaseIds.isEmpty() || !Collections.disjoint(chaseIds, now);
    }

    // low for the chase decisions (turning round on a chase, the cap): the worst hit of the whole chase, not just the last two seconds.
    // only while the chasers are the ones that hit us, a fresh bunch has not hurt us yet
    private boolean lowChase(Tick t) {
        float memory = overlapsChase(nearMelee(t)) ? runMaxHit : 0;
        return t.health() - Math.max(t.nextHit(), memory) <= FLEE_HP;
    }

    // ---- the flee fixes of 17 Nov 2026 (test vlucht): each its own Tuning key, off; an A/B's B arm turns them on together.
    // in whole runs from a bare start 126 of 476 died before the iron tools, about 110 of 340 overworld deaths during a run:
    // a melee mob on the buddy that the run never shook off, arrows in the run (about 45 of 98 read), a run straight out of an
    // unfinished or broken skeleton cover (30 of 98)

    // the world's side, handed in by the brain before each step (fleeFacts). ground: the buddy stands on the ground; blade: a
    // sword or an axe in the bag (asked only with one_melee_fight on and a melee mob within LOW_HP_RANGE); coverHeld: the
    // skeleton cover was under way on the last step (SkelCover.Hold on); coverLine: the cover's hp line (SkelCover.hpLine). a
    // bare machine has no ground, no blade and no cover, so the rules below have nothing to act on there
    private boolean fleeGround;
    private boolean fleeBlade;
    private boolean coverHeld;
    private float coverLine = SkelCover.HP_LINE;

    public void fleeFacts(boolean ground, boolean blade, boolean coverHeld, float coverLine) {
        fleeGround = ground;
        fleeBlade = blade;
        this.coverHeld = coverHeld;
        this.coverLine = coverLine;
    }

    // (Tuning one_melee_fight, off) exactly one plain melee mob on the buddy is fought where it stands, not run from: the run
    // from one zombie at 8 to 11 hp with a sword in the bag was a jog with it hitting the buddy's back (7 of 16 deaths read with
    // a melee mob on the buddy, never shaken off). holdMelee, the fight's bail, hitThrough and capped ask meleeHold
    public static boolean oneMeleeFightOn() {
        return Tuning.get("one_melee_fight", 0) > 0;
    }

    // (Tuning cover_keep, off) the skeleton cover under way is not left for a run while the threat is arrows alone (coverKept)
    static boolean coverKeepOn() {
        return Tuning.get("cover_keep", 0) > 0;
    }

    // (Tuning flee_arrow_dig, off) a run under the cover's hp line that took a skeleton's arrow digs in where the buddy stands
    // when the ground digs, with no melee mob within KEEP_MELEE_RANGE, whether or not the cover took the buddy that tick
    // (arrowEndsRun, arrowDigHolds); the brain takes the cover on hearing it (arrowDug, SkelCover.Hold.force)
    public static boolean fleeArrowDigOn() {
        return Tuning.get("flee_arrow_dig", 0) > 0;
    }

    // (one_melee_fight) the hold's hp line: at least MELEE_HOLD_MIN_HP, and MELEE_HOLD_HITS of the mob's worst hit
    static final float MELEE_HOLD_MIN_HP = 4;
    static final float MELEE_HOLD_HITS = 2.5f;
    // (one_melee_fight) an hp drop with exactly one melee mob whose hit is this fresh is that mob's hit
    static final long HIT_OWNER_TICKS = 2;
    // (cover_keep, flee_arrow_dig) a melee mob this close is no longer "arrows alone"
    static final double KEEP_MELEE_RANGE = 4;
    // (flee_arrow_dig) how long an arrow in the run counts for the dig-in (1 s)
    public static final long ARROW_DIG_TICKS = 20;

    // (one_melee_fight) the biggest hit each melee mob landed, by its id; thinned to the foes about when it grows
    private final Map<Integer, Float> meleeWorst = new HashMap<>();
    // (one_melee_fight) the fight target the hold was said for, so the fight says it once
    private int meleeHeldId = -1;
    // (flee_arrow_dig) the step a run ended in a dig-in the cover had not taken the buddy for, and whether that was this step
    private long arrowDugAt = Long.MIN_VALUE / 2;
    private boolean arrowDugNow;

    private void noteMeleeHit(Tick t, float drop) {
        if (drop <= 0.01f) return;
        Foe owner = null;
        for (Foe foe : t.foes()) {
            if (!foe.melee() || foe.sinceHit() > HIT_OWNER_TICKS) continue;
            // (two hit at once: whose hit it was is not known)
            if (owner != null) return;
            owner = foe;
        }
        if (owner == null) return;
        if (meleeWorst.size() > 32) {
            Set<Integer> about = new HashSet<>();
            for (Foe foe : t.foes()) about.add(foe.id());
            meleeWorst.keySet().retainAll(about);
        }
        meleeWorst.merge(owner.id(), drop, Math::max);
    }

    // (one_melee_fight) the biggest hit this mob has landed (0 for none seen)
    float worstHit(int id) {
        return meleeWorst.getOrDefault(id, 0f);
    }

    // (one_melee_fight) the one plain melee mob whose fight is held in place of the hp run, null when the shape is not this one:
    // exactly one melee mob within LOW_HP_RANGE and it on the buddy (engaged), a plain one (no cube that splits, no wither
    // skeleton, not in the water), no creeper within LOW_HP_RANGE, nothing we only run from close (danger), at most one skeleton
    // with a line (lines: the cover's count by sight; the foes' own lines counted too) and no other shooter landing, a sword or an
    // axe in the bag, on the ground, nothing ticking on the buddy, and the hp at max(MELEE_HOLD_MIN_HP, MELEE_HOLD_HITS x its
    // worst hit) or more. its worst hit: the biggest it landed (worstHits), or the next hit the hp says (nextHit), the bigger
    static Foe meleeHold(List<Foe> foes, float health, float nextHit, Map<Integer, Float> worstHits, int lines, boolean blade,
                         boolean ground, boolean lingering) {
        if (!blade || !ground || lingering) return null;
        float guard = guardHealth(health, nextHit);
        Foe one = null;
        int bows = 0;
        for (Foe foe : foes) {
            if (foe.danger(guard)) return null;
            if (foe.creeper()) {
                if (foe.distance() <= LOW_HP_RANGE) return null;
                continue;
            }
            if (foe.ranged()) {
                if (foe.bow()) {
                    if ((foe.sight() || foe.shooting()) && foe.distance() <= FOE_RANGE) bows++;
                } else if (foe.shooting()) {
                    // a witch or a blaze landing its throws is not this shape
                    return null;
                }
                continue;
            }
            if (foe.distance() > LOW_HP_RANGE) continue;
            if (one != null) return null;
            one = foe;
        }
        if (one == null || !engaged(one, false) || one.kind() != Kind.NORMAL || one.wither() || one.wet() || one.splitType() != null) return null;
        if (Math.max(bows, lines) > 1) return null;
        return health >= meleeHoldLine(Math.max(nextHit, worstHits.getOrDefault(one.id(), 0f))) ? one : null;
    }

    static float meleeHoldLine(float worst) {
        return Math.max(MELEE_HOLD_MIN_HP, MELEE_HOLD_HITS * worst);
    }

    // (one_melee_fight) the hold with the key on, as the machine sees it now: not boxed in or with a fast mob on us (those keep
    // their cornered fight, which never bails), no enderman about, not the meter's call, not one we wrote off
    private Foe meleeHold(Tick t) {
        if (!oneMeleeFightOn() || meter != null || t.boxed() || fastTarget(t) != null || endermanAbout(t) != null) return null;
        Foe one = meleeHold(t.foes(), t.health(), t.nextHit(), meleeWorst, skel == null ? 0 : skel.lines().size(), fleeBlade, fleeGround,
                t.lingering());
        if (one == null || stillIgnored(one, t.now())) return null;
        return one;
    }

    private Event holdMelee(Tick t, Foe one) {
        idleNote = meleeHoldNote(t, one, "the fight, not the run");
        Event event = startFight(t, one, Why.HIT, Event.FIGHT_START, false);
        meleeHeldId = one.id();
        return event;
    }

    private String meleeHoldNote(Tick t, Foe one, String what) {
        float worst = Math.max(t.nextHit(), worstHit(one.id()));
        return String.format(java.util.Locale.ROOT, "one_melee_fight: foe #%d on the buddy %.1f blocks off, hp %.1f, its worst hit %.1f"
                + " (line %.1f): %s", one.id(), one.distance(), t.health(), worst, meleeHoldLine(worst), what);
    }

    // (cover_keep, flee_arrow_dig) the threat is arrows alone: nothing we only run from close, no creeper within
    // SkelCover.CREEPER_RANGE, and no melee mob within KEEP_MELEE_RANGE or on the buddy (one that hit it lately within the swarm
    // range: knocked back, it is still on the buddy)
    static boolean arrowsAlone(List<Foe> foes, float guard) {
        for (Foe foe : foes) {
            if (foe.danger(guard)) return false;
            if (foe.creeper()) {
                if (foe.distance() <= SkelCover.CREEPER_RANGE) return false;
                continue;
            }
            if (foe.melee() && (foe.distance() <= KEEP_MELEE_RANGE || engaged(foe, false))) return false;
        }
        return true;
    }

    // (Tuning cover_keep, off) a run for low hp, a shot or a crowd with the skeleton cover under way (taken on an earlier step
    // and still on: the hole or the pillbox going up, or one with a block short) is no run while the threat is arrows alone:
    // the cover goes on, is finished, or digs in (its own task's ways), and the run into the open does not start. the rest of
    // the old gate stays: every shooter with a line a kind the cover acts on, no lava near, no enderman, no creeper that keeps
    // coming back, not the meter's call. 30 of 98 deaths in a run read ran straight out of an unfinished or broken skeleton
    // cover; a run from it ended the cover (CombatBrain, "a run took over") with zombies 5 to 8 off or the ground not digging
    private boolean coverKept(Tick t, Why reason) {
        if (!coverKeepOn() || !coverHeld || meter != null || !coverTakes(t) || skel.lavaNear()) return false;
        if (reason != Why.SHOT && reason != Why.LOW_HP && reason != Why.CROWD) return false;
        if (!coverForShots(t) || endermanAbout(t) != null || t.creeperRepeat()) return false;
        if (!arrowsAlone(t.foes(), t.guardHealth())) return false;
        skelNote(t, coverName(t) + " kept: arrows alone, no melee mob within " + (int) KEEP_MELEE_RANGE + " [" + reason + "] (cover_keep)");
        return true;
    }

    // the cover takes the buddy this tick: the brain says so (SkelCover.Hold.takes), or (flee_arrow_dig) a run ended this step
    // or the last in a dig-in the cover had not taken the buddy for, which the brain takes on hearing it
    private boolean coverTakes(Tick t) {
        return skel != null && (skel.cover() || mountAsks || (t.now() >= arrowDugAt && t.now() - arrowDugAt <= 1));
    }

    // (flee_arrow_dig) the run that took an arrow ends in the dug-in cover without the cover's own say: under the cover's hp line,
    // no lava near, no enderman, no creeper that keeps coming back, every shooter with a line a kind the cover acts on, the
    // threat arrows alone, and every other foe about a plain melee mob or a creeper out of SkelCover.CREEPER_RANGE (the kinds
    // the dug-in cover holds against, as coverHolds asks them). the ground digging is the caller's (Skel.dig)
    private boolean arrowDigHolds(Tick t) {
        if (t.health() > coverLine || skel.lavaNear() || endermanAbout(t) != null || t.creeperRepeat()) return false;
        if (!arrowDigShape(t.foes(), t.guardHealth(), skel)) return false;
        return true;
    }

    static boolean arrowDigShape(List<Foe> foes, float guard, Skel skel) {
        if (!arrowsAlone(foes, guard)) return false;
        for (Foe foe : foes) {
            if (skel.coverKind(foe.id())) continue;
            if (foe.creeper()) continue;
            if (foe.ranged() && foe.shooting()) return false;
            if (!foe.melee() || foe.kind() != Kind.NORMAL || foe.wither()) return false;
        }
        return true;
    }

    // (flee_arrow_dig) the last step ended a run in a dig-in the cover had not taken the buddy for: the brain takes the cover now
    public boolean arrowDug() {
        return arrowDugNow;
    }

    // ---- PERCH

    // (Tuning perch_waits_bite, a fault fix of 23 Dec 2026, on) the ticks left of a bite that the poison's case opened, -1 for none. a
    // pillar begun 8 ticks into one at 7.4 hp cut it with the zombie 9.5 off, never left the floor, and the run died at the end of it
    private int biteLeft = -1;

    public void biteLeft(int ticks) {
        biteLeft = ticks;
    }

    static boolean biteBeforePerch(int left, List<Foe> foes) {
        if (left < 0) return false;
        for (Foe foe : foes) {
            if (foe.ranged() && !foe.creeper()) continue;
            double gain = foe.fast() ? BiteFinish.SPIDER_GAIN : BiteFinish.WALKER_GAIN;
            if (BiteFinish.arrival(foe.distance(), gain) <= left) return false;
        }
        return true;
    }

    // how tall a pillar to stack right here, 0 for not now. every chaser within 8 is a melee only perch species, at least one is heavy or
    // fast (or a run hit us already), no shooter has hit us lately, and the spot works (PerchRules.perchHeight)
    private int perchAt(Tick t) {
        PerchRules.Facts f = perch;
        // (mount_no_perch) no pillar of three with a rider about that reaches up it: speared off it a second later twice, both dead
        if (tallMountNear(t)) return 0;
        if (wardenNoPerch()) return 0;
        // (zp_pack_no_perch) nor with one of an angry pack about to arrive, struck or not: a run gave way to a pillar after nine ticks and the pack was on it
        if (piglinPackSize >= PiglinPack.PACK && piglinsNearest < PiglinPack.PERCH_CLEAR && Tuning.get(PiglinPack.NO_PERCH, 0) > 0) return 0;
        if (biteBeforePerch(biteLeft, t.foes())) return 0;
        if (f == null || t.now() - perchFailedAt < PerchRules.REPERCH_TICKS) return 0;
        if (why == Why.REPEAT_CREEPER && mode == Mode.RUN) return 0;
        if (t.now() - f.shotAt() <= PerchRules.SHOT_QUIET) return 0;
        // one re-perch near the last one, then the old rules
        if (t.now() - lastPerchAt < PerchRules.REPERCH_TICKS && Math.hypot(t.x() - lastPerchX, t.z() - lastPerchZ) < PerchRules.REPERCH_BLOCKS
                && rePerches >= PerchRules.REPERCH_MAX) return 0;
        // no room to build a pillar: the old rules
        if (!PerchRules.roomToStart(t.foes())) return 0;
        boolean pressing = runHits >= 1;
        for (Foe foe : t.foes()) {
            if (foe.ranged() && !foe.creeper() && foe.sinceHit() <= PerchRules.SHOT_QUIET) return 0;
            if (foe.distance() <= PerchRules.RANGE && (foe.kind() == Kind.HEAVY || foe.fast())) pressing = true;
        }
        return pressing ? PerchRules.perchHeight(f, t.foes()) : 0;
    }

    private Event startPerch(Tick t, int h, String trigger) {
        PerchRules.Facts f = perch;
        int chasers = 0;
        for (Foe foe : t.foes()) {
            if (foe.distance() <= PerchRules.RANGE) chasers++;
        }
        boolean again = t.now() - lastPerchAt < PerchRules.REPERCH_TICKS && Math.hypot(t.x() - lastPerchX, t.z() - lastPerchZ) < PerchRules.REPERCH_BLOCKS;
        rePerches = again ? rePerches + 1 : 0;
        lastPerchAt = t.now();
        lastPerchX = t.x();
        lastPerchZ = t.z();
        // it stands in for a run, so ending hurt the hold uses the run's hp line
        runLine = true;
        boxCorner = false;
        fastCorner = false;
        witherCorner = false;
        fastClearSince = -1;
        noRoom = false;
        contacted = false;
        lobberPick = false;
        atRange = false;
        mode = Mode.FIGHT;
        why = Why.PERCH;
        targetId = -1;
        cornered = false;
        startTick = t.now();
        farSince = -1;
        releaseSince = -1;
        wayBoxSince = -1;
        outReachSince = -1;
        perchH = h;
        perchStartY = f.feetY();
        perchColX = (int) Math.floor(t.x());
        perchColZ = (int) Math.floor(t.z());
        perchTopSince = -1;
        perchQuietSince = -1;
        perchCapAt = t.now() + PerchRules.CAP_TICKS;
        perchStartedAt = t.now();
        perchShotBase = f.shots();
        perchNote = "perch start: " + trigger + ", h " + h + ", chasers " + chasers + ", rim=" + t.way().rim();
        return Event.PERCH_START;
    }

    // (Tuning zp_pack_pillar, PackPillar) the pillar for an angry pack on its way, none of which is a foe before its first blow
    public boolean pillarMay(long now) {
        return mode == Mode.NONE && perch != null && now - perchFailedAt >= PerchRules.REPERCH_TICKS && now - perch.shotAt() > PerchRules.SHOT_QUIET;
    }

    public Event startPiglinPillar(Tick t, int h, int pack, double nearest) {
        if (!pillarMay(t.now())) return Event.NONE;
        return startPerch(t, h, String.format(java.util.Locale.ROOT, "%d angry zombified piglins, nearest %.1f (zp_pack_pillar)", pack, nearest));
    }

    private Event leavePerch(Tick t, String reason, boolean failed) {
        if (failed) perchFailedAt = t.now();
        perchNote = (failed ? "perch fail: " : "perch leave: ") + reason;
        return end(t, Event.PERCH_END);
    }

    // the whole perch fight. it skips the target bookkeeping and every bail the fight has (each would end a perch in seconds): up here
    // the foes cannot reach us, and what ends it is the short list below
    private Event perch(Tick t) {
        PerchRules.Facts f = perch;
        if (f == null) return leavePerch(t, "no facts", true);
        if (f.pillarFailed()) return leavePerch(t, "pillar went nowhere", true);
        if (wardenNoPerch()) return leavePerch(t, "an angry warden about (warden_no_perch)", true);
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.UNTOUCHABLE && foe.danger(t.guardHealth())) return leavePerch(t, "something we only run from", true);
        }
        if (f.shots() - perchShotBase >= PerchRules.SHOTS_LEAVE) return leavePerch(t, "a shooter hit us twice", true);
        // the creeper step is off up here and a blast at the foot of the pillar is not something we sit through
        if (f.creeper4()) return leavePerch(t, "a creeper at the foot", true);
        for (Foe foe : t.foes()) {
            if (foe.creeper() && foe.distance() <= PerchRules.LEAVE_RANGE) return leavePerch(t, "a creeper at the foot", true);
        }
        boolean top = f.grounded() && f.feetY() >= perchStartY + perchH - 0.05;
        if (top && perchTopSince < 0) {
            perchTopSince = t.now();
            perchColX = (int) Math.floor(t.x());
            perchColZ = (int) Math.floor(t.z());
        }
        if (perchTopSince >= 0) {
            // knocked off the column, or the column is shorter than it was
            if ((int) Math.floor(t.x()) != perchColX || (int) Math.floor(t.z()) != perchColZ || f.feetY() < perchStartY + perchH - 1.5) {
                return leavePerch(t, "knocked off the pillar", true);
            }
            // a melee hit that landed after we got to the top: the height was not enough
            for (Foe foe : t.foes()) {
                long at = t.now() - foe.sinceHit() - clockSkew;
                if (foe.melee() && at > perchTopSince + 2) return leavePerch(t, "hit on top by foe #" + foe.id(), true);
            }
        }
        double nearest = Double.POSITIVE_INFINITY;
        for (Foe foe : t.foes()) {
            if (foe.melee()) nearest = Math.min(nearest, foe.distance());
        }
        // (counted off the world when the brain did: the foe list loses a mob that cannot reach us, and one at the foot of the pillar cannot)
        boolean near6 = f.near6() >= 0 ? f.near6() > 0 : nearest <= PerchRules.LEAVE_RANGE;
        boolean near4 = f.near4() >= 0 ? f.near4() > 0 : nearest <= PerchRules.CAP_RANGE;
        // nobody within 6 for a while: the anger ran out, the pillar did its job
        if (!near6) {
            if (perchQuietSince < 0) perchQuietSince = t.now();
            if (t.now() - perchQuietSince >= PerchRules.QUIET_TICKS) {
                return leavePerch(t, "nobody within " + (int) PerchRules.LEAVE_RANGE + " blocks", false);
            }
        } else {
            perchQuietSince = -1;
        }
        // the renew below has no end of its own: a piglin at the foot that the hit cannot reach would keep us up here forever
        if (t.now() - perchStartedAt >= PerchRules.CAP_TICKS * 2) return leavePerch(t, "total cap", true);
        if (t.now() >= perchCapAt) {
            // something still at the foot is a reason to stay, not to climb down into it
            if (near4) {
                perchCapAt = t.now() + PerchRules.CAP_TICKS;
            } else {
                return leavePerch(t, "cap", false);
            }
        }
        return Event.NONE;
    }

    // ---- GAP (the buddy's fork, Tuning wither_gap, off; WitherGapRules)

    // the world's side of a gap, handed over by the brain every tick of one, right before step. null means no facts, and no gap
    private WitherGapRules.Facts gapFacts;
    private WitherGapRules.Plan gapPlan;
    private long gapStartedAt;
    private long gapQuietSince = -1;
    // a gap that failed holds the next one back till this tick (a clock that went back past it lets go at once)
    private long gapAgainAt = Long.MIN_VALUE / 2;
    private String gapNote;
    // (wither_pair_fight) the pair fight just started, for the brain's line; null for none
    private String pairNote;

    public String takePairNote() {
        String note = pairNote;
        pairNote = null;
        return note;
    }

    public void gapFacts(WitherGapRules.Facts facts) {
        this.gapFacts = facts;
    }

    public boolean gapping() {
        return mode == Mode.FIGHT && why == Why.GAP;
    }

    // the cell of the gap that holds now, null for none
    public WitherGapRules.Plan gapPlan() {
        return gapping() ? gapPlan : null;
    }

    public String takeGapNote() {
        String note = gapNote;
        gapNote = null;
        return note;
    }

    // a run is on, the switch is on and no failed gap holds the next one back: the brain may look for a cell. the start rule
    // (WitherGapRules.startNo) and the search are the brain's, it has the world
    public boolean gapMay(long now) {
        return mode == Mode.RUN && WitherGapRules.on() && (now >= gapAgainAt || now < gapAgainAt - WitherGapRules.RETRY_TICKS);
    }

    // the run becomes the fight from the plan's cell. run: what the step that started or carried the run handed back. a
    // RUN_START is not said (the run never took a step), a fight that turned into this run is (as endedFirst). withers and far:
    // how many wither skeletons and the farthest of them, for the note. NONE when no run is on, the switch is off, a failed gap
    // holds it back or something we only run from is about
    public Event startGap(Tick t, int withers, double far, WitherGapRules.Plan plan, Event run) {
        if (plan == null || !gapMay(t.now())) return Event.NONE;
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.UNTOUCHABLE && foe.danger(t.guardHealth())) return Event.NONE;
        }
        if (run != Event.RUN_START && run != Event.NONE) endedFirst = run;
        intoGap(t, plan);
        gapNote = WitherGapRules.startLine(withers, far, t.health(), plan);
        return Event.GAP_START;
    }

    private void intoGap(Tick t, WitherGapRules.Plan plan) {
        // it stands in for a run, so ending hurt the hold uses the run's hp line
        runLine = true;
        boxCorner = false;
        fastCorner = false;
        witherCorner = false;
        fastClearSince = -1;
        noRoom = false;
        contacted = false;
        lobberPick = false;
        atRange = false;
        // (unarmed_no_corner_fight) a wall the run was putting up is not the gap's: the cell is
        walling = false;
        mode = Mode.FIGHT;
        why = Why.GAP;
        targetId = -1;
        cornered = false;
        startTick = t.now();
        farSince = -1;
        releaseSince = -1;
        wayBoxSince = -1;
        outReachSince = -1;
        gapPlan = plan;
        gapStartedAt = t.now();
        gapQuietSince = -1;
        gapFacts = null;
        notching = false;
        notchFacts = null;
    }

    // ---- the slot against a pack of zombified piglins (Tuning zp_pack_notch, PackNotch): a gap whose facts and leave rule are its own
    private boolean notching;
    private PackNotch.Facts notchFacts;
    private long notchAgainAt = Long.MIN_VALUE / 2;

    public boolean notching() {
        return gapping() && notching;
    }

    public void notchFacts(PackNotch.Facts facts) {
        notchFacts = facts;
    }

    public boolean notchMay(long now) {
        return mode == Mode.NONE && (now >= notchAgainAt || now < notchAgainAt - PackNotch.RETRY);
    }

    // the early run from this pack was begun within its rest
    public boolean piglinsRan(long now) {
        return piglinEarly.ranLately(now);
    }

    public Event startNotch(Tick t, int pack, double nearest, WitherGapRules.Plan plan) {
        if (plan == null || !notchMay(t.now())) return Event.NONE;
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.UNTOUCHABLE && foe.danger(t.guardHealth())) return Event.NONE;
        }
        intoGap(t, plan);
        notching = true;
        gapNote = PackNotch.startLine(pack, nearest, t.health(), plan);
        return Event.GAP_START;
    }

    private Event notch(Tick t) {
        if (notchFacts != null && notchFacts.near() > 0) {
            gapQuietSince = -1;
        } else if (gapQuietSince < 0) {
            gapQuietSince = t.now();
        }
        String reason = PackNotch.leave(notchFacts, t.now() - gapStartedAt, gapQuietSince < 0 ? 0 : t.now() - gapQuietSince);
        // (the first step comes before the task's first facts)
        if (reason == null || notchFacts == null && t.now() - gapStartedAt < 5) return Event.NONE;
        // (one that ended with none left lets the next pack have its slot at once)
        if (gapQuietSince < 0 || t.now() - gapQuietSince < PackNotch.QUIET) notchAgainAt = t.now() + PackNotch.RETRY;
        gapNote = String.format(java.util.Locale.ROOT, "over after %.1f s, %s: %s, hp %.1f", (t.now() - gapStartedAt) / 20.0,
                notchFacts != null && notchFacts.in() ? "behind the sill" : "never behind the sill", reason, t.health());
        notchFacts = null;
        return end(t, Event.GAP_END);
    }

    // the whole gap. as the perch, it skips the target bookkeeping and every bail of the fight: in the cell the wither
    // skeletons cannot reach us, and what ends it is WitherGapRules.leave (hp, the clock, none left, the cell given up)
    private Event gap(Tick t) {
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.UNTOUCHABLE && foe.danger(t.guardHealth())) return leaveGap(t, "something we only run from", true);
        }
        if (notching) return notch(t);
        WitherGapRules.Facts f = gapFacts;
        if (f != null && f.withers() > 0) {
            gapQuietSince = -1;
        } else if (gapQuietSince < 0) {
            gapQuietSince = t.now();
        }
        long quiet = gapQuietSince < 0 ? 0 : t.now() - gapQuietSince;
        long in = t.now() - gapStartedAt;
        String reason = WitherGapRules.leave(f, t.health(), in, quiet);
        if (reason == null) return Event.NONE;
        return leaveGap(t, reason, WitherGapRules.failedLeave(f, t.health(), in));
    }

    private Event leaveGap(Tick t, String reason, boolean failed) {
        if (failed) gapAgainAt = t.now() + WitherGapRules.RETRY_TICKS;
        boolean wasIn = gapFacts != null && gapFacts.everIn();
        String then = failed ? ", the old way for " + WitherGapRules.RETRY_TICKS / 20 + " s" : t.health() < WitherGapRules.leaveHp() ? ", the old way" : "";
        gapNote = (wasIn ? "in the cell, leaving: " : "leaving before the cell at " + (gapPlan == null ? "?" : gapPlan.at()) + " was reached: ")
                + reason + then;
        gapFacts = null;
        return end(t, Event.GAP_END);
    }

    // ---- NONE

    private Event idle(Tick t) {
        forgetIgnored(t);
        boolean cooling = coolingDown(t.now());
        // danger is "anything that bad within 8", ignored or not, cooldown or not: leaving is not a fight with that one mob.
        // low hp in the cooldown wants it on top of us or a fresh hit, see trigger
        Why run = unlatched(runReason(t, cooling), t);
        // (witch_close_fight) a witch close with a line is fought before the cover or the run: the hands are off while a cover
        // goes in and its throws land, and a run takes them in the back
        Foe closeWitch = witchCloseFoe(t, run);
        if (closeWitch != null) return startWitchClose(t, closeWitch, run);
        // (witch_strike) the same for the witch that waited by the cover just left
        Foe struck = strikeFoe(t, run);
        if (struck != null) return startStrike(t, struck, run);
        // (skel_cover) hurt under skeletons' arrows is the cover, not a run through their lines
        if (coverInstead(t, run, LOW_HP_RANGE)) {
            skelNote(t, coverName(t) + " instead of a run [" + run + "]");
            // (skel_cover_over_runs) the cover in place of the run holds the wheel: no fight on what is on us either, that is
            // what the run was for
            if (coverOverRun(t, run)) return Event.NONE;
            run = Why.NONE;
        }
        // (cover_keep) the cover under way is not left for a run from arrows alone
        if (coverKept(t, run)) return Event.NONE;
        if (run != Why.NONE) {
            // (mounted_no_run) a mounted melee mob about: the cover, no run on foot
            if (mountInstead(t, run)) return Event.NONE;
            // (one_melee_fight) one plain melee mob on the buddy: its fight, not the run
            Foe one = run == Why.LOW_HP ? meleeHold(t) : null;
            if (one != null) return holdMelee(t, one);
            return runOrBox(t, run);
        }
        // cooldown or not: it is not something hitting us again, it is the creeper step going round in circles. a committed
        // fight asks the same thing at its top, the fight walking us back to the creeper is how the circle keeps going
        if (t.creeperRepeat()) {
            // the last run from it got nowhere (no safe heading, water or a drop all round): it is fought, the shield up as it
            // swells (a raised shield takes a creeper's blast whole). it ran 0 blocks in a loop, held at three blocks with the
            // shield up, for minutes (the runner, 3 Nov 2026, attempt 109)
            Foe creeper = nearestCreeper(t);
            if (creeper != null && t.armed() && creeperRunNowhereAt >= 0 && t.now() - creeperRunNowhereAt < CREEPER_FIGHT_AFTER) {
                return startFight(t, creeper, Why.HIT, Event.FIGHT_START, false);
            }
            return startRun(t, Why.REPEAT_CREEPER, Event.RUN_START);
        }
        // healing up: whatever comes back near is a run again, before it is a fight and whatever the cooldown says. we are
        // standing here because we are hurt, and trading blows at 10 hp is how the last run started
        // (not with the meter deciding: its flee was asked above)
        if (meter == null && recover.on() && endermanAbout(t) == null) {
            Why again = unlatched(rerun(t), t);
            // (witch_close_fight) the same in the heal hold
            Foe holdWitch = witchCloseFoe(t, again);
            if (holdWitch != null) return startWitchClose(t, holdWitch, again);
            // (skel_cover) a skeleton's arrow in the heal hold, or one walking about close, is the cover, not a run through its line
            if (coverInstead(t, again, RecoverHold.RERUN_RANGE)) {
                skelNote(t, coverName(t) + " instead of a run [" + again + "]");
                if (coverOverRun(t, again)) return Event.NONE;
                again = Why.NONE;
            }
            // (cover_keep) the same in the heal hold
            if (coverKept(t, again)) return Event.NONE;
            if (again != Why.NONE) {
                // (mounted_no_run) the same in the heal hold
                if (mountInstead(t, again)) return Event.NONE;
                // (one_melee_fight) the same in the heal hold
                Foe one = again == Why.LOW_HP ? meleeHold(t) : null;
                if (one != null) return holdMelee(t, one);
                return runOrBox(t, again);
            }
        }
        // the fight is only for one we have not given up on, or one that has hit us since. with nothing in hand better than a
        // fist it is a run instead: a punch is not a fight, and the cornered rules still turn us round when a run goes nowhere
        // one that hit us from out there is the target too, not only one in contact: the fight waits for it where it teleports
        Foe ender = endermanOnUs(t);
        if (ender != null) return startFight(t, ender, Why.HIT, Event.FIGHT_START, false);
        // one about to swing counts too: the shield needs 5 ticks to come up and its first hit would land before that
        Foe close = endermanClose(t);
        if (close != null) return startFight(t, close, Why.HIT, Event.FIGHT_START, false);
        if (recover.on()) noteIdle(t, cooling);
        // healing up under the flee line with the run rules saying run (the latch is what kept it from starting), an old hit is
        // not a reason to start swinging: only one that hit us just now is. boxed, something fast, or an enderman or shooter
        // making rerun say anything but LOW_HP means no run to take instead, so the old hit still fights
        boolean freshHitsOnly = cooling || (meter != null
                ? recover.on() && meter == DangerMeter.Level.FLEE && !t.boxed() && fastTarget(t) == null && endermanAbout(t) == null
                : recover.on() && t.health() <= FLEE_HP && !t.boxed() && fastTarget(t) == null && rerun(t) == Why.LOW_HP && endermanAbout(t) == null);
        Foe hit = hitInContact(candidates(t), freshHitsOnly);
        if (hit != null) {
            // (no run for these while an enderman is about: it follows, so a swing at what is on us is the better trade)
            boolean enderAbout = endermanAbout(t) != null;
            if (gaveUpOn(hit, t.now()) && !enderAbout) {
                // (witch_cover) where the dug-in cover holds, the cover takes the buddy in place of the run out of its range
                if (hit.kind() == Kind.LOBBER && witchCoverInstead(t, hit)) {
                    skelNote(t, "witch cover instead of a run [LOBBER]");
                    return Event.NONE;
                }
                if (noMelee(hit)) idleNote = "witch_no_melee: a witch hit us from " + Math.round(hit.distance()) + " blocks, no melee fight: a run out of its range"
                        + " (no cover: " + coverFailWhy(t, hit) + ")";
                String noCover = coverFailWhy(t, hit);
                Event ran = startRun(t, Why.LOBBER, Event.RUN_START);
                turnWhy = noCover;
                return ran;
            }
            // (witch_no_melee: with an enderman about the witch is no run and no fight either, the rules below go on)
            if (!noMelee(hit)) {
                // (witch_melee_reach) a witch in reach with a sword or an axe at hand and no other shooter's line: the fight, not
                // the cover in place of a run
                if (witchNoMelee && hit.kind() == Kind.LOBBER) {
                    // (witch_reach_shut) never out of a shut cover for it: the witch outside has no line through the walls and
                    // the top, the cover holds (its step goes on: no fight takes over)
                    if (witchShut) {
                        skelNote(t, String.format(java.util.Locale.ROOT, "witch_reach_shut: shut in, the witch #%d %.1f blocks off "
                                + "outside: no fight (hp %.1f)", hit.id(), hit.distance(), t.health()));
                        return Event.NONE;
                    }
                    idleNote = String.format(java.util.Locale.ROOT, "witch_melee_reach: a witch in reach %.1f blocks off, a sword or an axe "
                            + "at hand, no other shooter with a line: a fight (hp %.1f)", hit.distance(), t.health());
                    return startFight(t, hit, Why.HIT, Event.FIGHT_START, false);
                }
                // (skel_cover_over_runs) under skeletons' arrows with the dug-in cover to be had: the hole, not the unarmed run
                // through their lines nor a fight in them (27 of the last 155 arrows landed in fights); a skeleton that walked up
                // and hit is fought only where the close rule would walk up to it (the hp, a sword, armour, no second one)
                boolean skelHit = skel != null && skel.kinds().contains(hit.id());
                String noClose = skelHit && t.armed() ? closeRefusal(t, hit) : null;
                if ((!skelHit || !t.armed() || noClose != null) && coverOverRun(t, Why.UNARMED)) {
                    // (pillbox_hold_melee: shut in where the ground does not dig, the melee mob at the walls is no reason to leave)
                    if (skel.shut() && !skel.dig() && hit.melee()) {
                        skelNote(t, "pillbox_hold_melee: shut in, foe #" + hit.id() + " at the walls: no " + (t.armed() ? "fight" : "run"));
                    } else {
                        skelNote(t, !t.armed() ? coverName(t) + " instead of a run [UNARMED]"
                                : coverName(t) + " instead of a fight with foe #" + hit.id() + (noClose != null ? ": " + noClose : ""));
                    }
                    return Event.NONE;
                }
                // (mounted_no_run) a mounted mob's hit with no blade or the hp for it: the cover
                if (mountHit(t, hit)) return Event.NONE;
                if (!t.armed() && !hit.standsAndFights() && !enderAbout) {
                    // (mounted_no_run) unarmed with a mounted melee mob about: the cover, no run on foot
                    if (mountInstead(t, Why.UNARMED)) return Event.NONE;
                    return startRun(t, Why.UNARMED, Event.RUN_START);
                }
                return startFight(t, hit, Why.HIT, Event.FIGHT_START, false);
            }
        }
        // a cube or an angry piglin close on a rim and no hit yet: its first hit is the knock into the lava, so we hit first
        Foe rim = rimEngage(t, cooling);
        if (rim != null) return startFight(t, rim, Why.RIM, Event.FIGHT_START, false);
        // not in contact, but a skeleton is shooting us. one target and kill it. hurt, or more than one of them, is a run out of
        // their sight instead (the low hp run above already took the hurt case when it was close enough to count)
        List<Foe> shooters = snipers(t, cooling);
        if (!shooters.isEmpty()) {
            Foe sniper = shooters.get(0);
            // a pickaxe beats a fist but it is still ten swings on the far end of a walk full of arrows. armed is for what is
            // already on us, going to get one wants the real thing
            boolean realWeapon = t.armed() && t.way().weapon();
            // (with an enderman about the run is off, a skeleton on us is the armed fight below or nothing)
            boolean hurtRun = t.low() && !(realWeapon && shooterFight(candidates(t), cooling, t.guardHealth()));
            // (with the meter deciding, hurt or a second shooter is its call; a sniper we gave up on is still walked away from)
            boolean countRun = meter == null && (hurtRun || secondShooter(shooters));
            // (skel_cover: the cover takes the buddy, so neither that run nor a walk up; the rules after this one still ask)
            boolean cover = coverForShots(t);
            boolean runFirst = (countRun || gaveUpOn(sniper, t.now())) && endermanAbout(t) == null;
            if (runFirst && !cover) return startRun(t, Why.SHOT, Event.RUN_START);
            if (runFirst) {
                skelNote(t, "skeleton cover instead of a run [SHOT]");
            } else {
                // (the buddy's fork, Tuning shooter_pack, on, a fix: a skeleton standing among wither skeletons is not walked up to,
                // the walk ends inside their reach; a run out of the shooter's sight instead. box 2's route-19 run 51, 10 Nov 2026: a
                // fight on a skeleton walked 14 blocks into a pack of 3 the danger meter had at flee, the run began inside it, dead)
                // (with the meter deciding, the pack's skeleton is not walked up to and not run from: the meter runs when it is too much)
                boolean pack = realWeapon && shooterPackOn() && shooterInPack(candidates(t), sniper) && endermanAbout(t) == null;
                if (pack && meter == null) return startRun(t, Why.SHOT, Event.RUN_START);
                // (bare hands and pickaxes do not go and get a skeleton, they keep walking till it hurts and then it is the run above)
                if (realWeapon && !pack) {
                    // (skel_close_rule) in the overworld only at 16 hp or more, with a sword, armour on and no second skeleton in
                    // sight; else the cover, or the run as above where the cover does not take (with the meter deciding, its call)
                    String noClose = closeRefusal(t, sniper);
                    if (noClose == null) return startFight(t, sniper, Why.PINNED, Event.FIGHT_START, false);
                    boolean away = !cover && meter == null && endermanAbout(t) == null;
                    skelNote(t, "not closing on the skeleton: " + noClose + (cover ? ", into cover" : away ? ", a run out of its sight" : ""));
                    if (away) return startRun(t, Why.SHOT, Event.RUN_START);
                }
            }
        }
        // not a swing yet, but it is the thing in the way. cooldown or not: the cooldown is about not picking a fight again
        // with what is around us, and this one is a path that cannot go on until it is gone
        Foe way = inTheWay(t);
        // a heavy hitter in the path is not a fight we go and pick, at any hp: one swing is 8 to 13 and they come in threes.
        // it is a run, and the sweep keeps a zone round where we ran from (RunZones) so the path does not walk back into it.
        // one that hits us is still the HIT fight above, that is unchanged
        // (with the meter deciding, a heavy hitter in the path is walked past like anything else: the meter runs when it is too much)
        if (way == null && meter == null && endermanAbout(t) == null) {
            Foe heavy = heavyInTheWay(t);
            if (heavy != null) {
                int h = perchAt(t);
                if (h > 0) return startPerch(t, h, "heavy in the way");
                ranFrom.put(heavy.id(), t.now());
                return startRun(t, Why.HEAVY, Event.RUN_START);
            }
            Foe brute = bruteComing(t);
            if (brute != null) {
                ranFrom.put(brute.id(), t.now());
                return startRun(t, Why.HEAVY, Event.RUN_START);
            }
        }
        // (Tuning pack_run_early, a fix of 3 Dec 2026, on) two or more wither skeletons on our floor with a line within 8, the
        // nearest closing: the run starts now, not at the 4 below where the first blows land before the sprint. outside the
        // cooldown, as the rule below
        Foe early = packEarly(t);
        if (early != null) return startPackRun(t, early, Event.RUN_START);
        if (piglinsEarly(t)) return startPiglinRun(t);
        // a wither skeleton close with a line on us: one target, hit it first. outside the cooldown and past the shooter-sight gate
        // below (a fortress always has a blaze looking at us), because its walk to us is the thing that costs the hp
        Foe wither = witherComing(t);
        if (wither != null) {
            // (hurt, or a pack of them on our floor: not a fight we pick. a skeleton we turn down still walks up and hits us, so it is
            // a run from it, once, instead of nothing)
            // (the buddy's fork: hurt alone is still its fight, down to the line a fight against it keeps; the run at 15.8 hp
            // headed back into the corridor it came from and took the hit from the front, attempt 220)
            // (with the meter deciding, a pack is no fight we pick and no run: the meter runs when it is too much)
            if (otherWither(t, wither)) {
                // (Tuning wither_pair_fight: two of them and nothing else on us is the nearest one fought where we stand)
                if (meter == null && witherPairFight() && t.health() > witherPairStart()
                        && witherPair(t.foes(), false, t.guardHealth())) {
                    // (its own line, so a drill can count the fights this switch started: the start itself reads "in our way" as a
                    // lone one does)
                    pairNote = String.format(java.util.Locale.ROOT, "two within %.0f, the nearest #%d at %.1f, hp %.1f",
                            WITHER_PACK_RANGE, wither.id(), wither.distance(), t.health());
                    return startFight(t, wither, Why.IN_WAY, Event.FIGHT_START, false);
                }
                if (meter == null) {
                    ranFrom.put(wither.id(), t.now());
                    Event event = startRun(t, Why.HEAVY, Event.RUN_START);
                    // (lines only: the run at 4 is measured as the early one is)
                    if (mode == Mode.RUN) packGap.start(t.now(), wither.distance());
                    return event;
                }
            } else {
                return startFight(t, wither, Why.IN_WAY, Event.FIGHT_START, false);
            }
        }
        // (not with bare hands: it would punch the thing down to the flee line. it hits us, and that is the unarmed run above)
        // (and not with a pickaxe either: the way fight is one we pick, it wants a sword or an axe)
        // (and not hurt: a path fight is one we pick, and at this hp we do not pick them)
        // (and not with a shooter that has a line on us: the walk to the thing in the way is a walk in its sights)
        if (way == null || !t.armed() || !t.way().weapon() || t.low() || seenByShooter(t)) return Event.NONE;
        if (t.lingering() && t.health() < LINGER_PICK_HP) return Event.NONE;
        return startFight(t, way, Why.IN_WAY, Event.FIGHT_START, false);
    }

    // the run's rim shield is up this tick and stands us still on purpose: the on the spot timers start over, so the shield never
    // counts toward a cornered fight or a stuck run. once it lets go the run gets its whole window to walk again
    public void pauseCorner() {
        cornerSince = -1;
        stuckSince = -1;
    }

    // the closest knocker within RIM_ENGAGE_RANGE while we stand on a rim. armed, above the flee line, not crowded and not in a
    // run latch (those are the run rules' call, and idle already asked them), and never one we gave up on
    // not a cube with lava this close: the fight parks us next to the lava to wait for it and the hop lands anyway. we walk on,
    // and if it does catch us that is the plain HIT fight
    private Foe rimEngage(Tick t, boolean cooling) {
        if (!t.way().rim() || !t.armed() || runLatch || t.health() <= FLEE_HP || crowded(t.health(), t.foes(), cooling)) return null;
        Foe best = null;
        for (Foe foe : candidates(t)) {
            if (!CombatRules.rimKnocker(foe) || foe.distance() > CombatRules.RIM_ENGAGE_RANGE) continue;
            if (t.way().cubeLava() && foe.splitType() != null) continue;
            if (foe.mustRun(t.guardHealth()) || gaveUpOn(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // a run for a crowd or low hp, unless every side of us is a wall or a mob: a run from there is a few seconds of digging
    // with the thing still hitting us, so it is the cornered fight straight away. the rest (heavy hitters, the warden, a creeper
    // that keeps coming back, a lobber) keep their run, the fight would only bail again
    private Event runOrBox(Tick t, Why reason) {
        int h = perchAt(t);
        if (h > 0) return startPerch(t, h, "run " + reason);
        if (reason == Why.CROWD || reason == Why.LOW_HP || reason == Why.DANGER) {
            Foe on = t.boxed() ? boxedTarget(t) : null;
            if (on == null) on = fastTarget(t);
            if (on != null) {
                Event event = startFight(t, on, Why.CORNERED, Event.RUN_TO_FIGHT, true);
                runLine = true;
                boxCorner = t.boxed();
                fastCorner = !t.boxed();
                witherCorner = fastCorner && !on.fast();
                return event;
            }
        }
        return startRun(t, reason, Event.RUN_START);
    }

    // a fast melee mob that has hit us, close, with a weapon in hand to answer it: a run is a jog with it biting our back, so
    // that is the fight. cubes, slimes and spiders move at 0.3 or better (see CombatBrain.fast). in the heal-up hold it is
    // seen from further off: knockback puts the thing past the close range and a re-run from it is the cornered death anyway
    private Foe fastTarget(Tick t) {
        if (!t.armed()) return null;
        double range = recover.on() ? RecoverHold.RERUN_RANGE : FAST_FIGHT_RANGE;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (!foe.fast() || !foe.melee() || !foe.hitUs() || foe.distance() > range || foe.kind() == Kind.UNTOUCHABLE) continue;
            // (zp_pack_run) an adult of a pack does 3.45 blocks a second, a sprint 5.6: with a way out (PackWayOut) that is a run
            if (piglinsToRunFrom.contains(foe.id())) continue;
            if (foe.mustRun(t.guardHealth()) || gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best != null ? best : loneWither(t);
    }

    // a wither skeleton that hit us from close, with no other melee mob within 8: not fast, but the same cornered fight. 4.5 a
    // swing in the back plus the wither ticks finish a run long before it gets 24 blocks, so turning round is the better bet,
    // flee line or not. two of them, or anything else melee with it, is the normal run (and a crowd mid fight still bails)
    private Foe loneWither(Tick t) {
        Foe wither = null;
        for (Foe foe : t.foes()) {
            if (!foe.melee() || foe.distance() > LOW_HP_RANGE) continue;
            if (wither != null || !foe.wither()) return null;
            wither = foe;
        }
        if (wither == null || !wither.hitUs() || wither.distance() > FAST_FIGHT_RANGE) return null;
        // (three on us counts the shooters too: a skeleton and two blazes landing hits is the crowd run, not this)
        if (crowded(t.health(), t.foes(), false, true)) return null;
        if (gaveUpOn(wither, t.now()) || stillIgnored(wither, t.now())) return null;
        return wither;
    }

    // who we swing at when there is nowhere to go: whatever is in contact, a melee foe first. never the warden, never one we only
    // run from, never a creeper (that is the creeper step's)
    private Foe boxedTarget(Tick t) {
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.distance() > CONTACT || foe.creeper() || foe.kind() == Kind.UNTOUCHABLE || foe.mustRun(t.guardHealth())) continue;
            if (gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || (foe.melee() && !best.melee()) || (foe.melee() == best.melee() && foe.distance() < best.distance())) best = foe;
        }
        return best;
    }

    // the low hp rule's foes, minus the ones we gave up on: anything within RERUN_RANGE, or a shooter with a line that just hit us
    private Why rerun(Tick t) {
        boolean near = false;
        boolean shot = false;
        // (the shooter fight is not run from while healing either, the skeleton is the next kill. a watched blaze still counts)
        // (only if we'd actually go and get it: with a pickaxe nobody's coming, and that was us healing in its sights)
        if (t.armed() && t.way().weapon() && shooterFight(candidates(t), false, t.guardHealth())) return t.watched() ? Why.SHOT : Why.NONE;
        for (Foe foe : candidates(t)) {
            if (foe.standsAndFights() || gaveUpOn(foe, t.now())) continue;
            if (foe.distance() <= RecoverHold.RERUN_RANGE) near = true;
            if (foe.shooting() && foe.fresh()) shot = true;
        }
        if (near) return Why.LOW_HP;
        // a blaze with a line that has not hit us yet counts too: the meal is a long stand in its sights
        return shot || t.watched() ? Why.SHOT : Why.NONE;
    }

    // skeletons with a line to us that hit us lately, nearest first. in the cooldown only a fresh hit counts
    private List<Foe> snipers(Tick t, boolean freshOnly) {
        return candidates(t).stream()
                .filter(foe -> foe.sniper() && foe.shooting() && (!freshOnly || foe.fresh()))
                .sorted(java.util.Comparator.comparingDouble(Foe::distance))
                .toList();
    }

    // (Tuning shooter_pack) at least SHOOTER_PACK wither skeletons within SHOOTER_PACK_RANGE of the shooter (by their feet; a foe
    // with no place known, all of x, y and z 0, counts as none)
    static final int SHOOTER_PACK = 2;
    static final double SHOOTER_PACK_RANGE = 8;

    static boolean shooterPackOn() {
        return Tuning.get("shooter_pack", 1) > 0;
    }

    static boolean shooterInPack(List<Foe> foes, Foe shooter) {
        if (shooter.x() == 0 && shooter.y() == 0 && shooter.z() == 0) return false;
        int n = 0;
        for (Foe foe : foes) {
            if (!foe.wither() || foe.id() == shooter.id() || (foe.x() == 0 && foe.y() == 0 && foe.z() == 0)) continue;
            double dx = foe.x() - shooter.x(), dy = foe.y() - shooter.y(), dz = foe.z() - shooter.z();
            if (dx * dx + dy * dy + dz * dz <= SHOOTER_PACK_RANGE * SHOOTER_PACK_RANGE) n++;
        }
        return n >= SHOOTER_PACK;
    }

    // two of them shooting ends the one target deal, unless they are a patrol: those we kill in turn (see withPatrol)
    private static boolean secondShooter(List<Foe> shooters) {
        return shooters.stream().filter(foe -> !foe.patrol()).count() >= 2;
    }

    // the closest one in contact that is in the path, or any in contact when the path has gone nowhere for 1.5 s. never a
    // creeper (a lit one is CreeperStep's, an unlit one in the way is not worth the swing and the bang), never one we only
    // run from, never one we gave up on
    private Foe inTheWay(Tick t) {
        Foe close = null;
        Foe blocking = null;
        for (Foe foe : candidates(t)) {
            // (no shooters: they back off on their own, so in the way at 3 and gone at 5 is a fight, a clear, and the same
            // fight again a few steps later, and they never block a cell for long anyway)
            if (foe.distance() > CONTACT || !foe.melee() || foe.mustRun(t.guardHealth())) continue;
            // (heavy hitters are heavyInTheWay's, a run. not a swing at any hp, and not the boxed in pick either)
            if (foe.kind() == Kind.HEAVY) continue;
            if (close == null || foe.distance() < close.distance()) close = foe;
            if (t.way().inWay().contains(foe.id()) && (blocking == null || foe.distance() < blocking.distance())) blocking = foe;
        }
        if (blocking != null) {
            wayBoxSince = -1;
            return blocking;
        }
        // boxed in: the path wants to go somewhere and has not got 1 block anywhere (up counts) with one of them on us
        if (t.way().pathing()) {
            wayGapSince = -1;
        } else if (wayGapSince < 0) {
            wayGapSince = t.now();
        }
        boolean gaveUp = wayGapSince >= 0 && t.now() - wayGapSince >= WAY_GAP_TICKS;
        if (close == null || gaveUp) {
            wayBoxSince = -1;
            return null;
        }
        if (!t.way().pathing()) return null;
        double y = t.way().y();
        if (wayBoxSince < 0 || Math.sqrt(sq(t.x() - wayBoxX) + sq(y - wayBoxY) + sq(t.z() - wayBoxZ)) >= WAY_PROGRESS) {
            wayBoxSince = t.now();
            wayBoxX = t.x();
            wayBoxY = y;
            wayBoxZ = t.z();
            return null;
        }
        if (t.now() - wayBoxSince < WAY_BOXED_TICKS) return null;
        wayBoxSince = -1;
        return close;
    }

    // a heavy hitter in contact that sits in the next path nodes. same filter as inTheWay, minus the boxed in half: boxed in
    // with one on us is the cornered rules' business
    private Foe heavyInTheWay(Tick t) {
        for (Foe foe : candidates(t)) {
            if (foe.kind() != Kind.HEAVY || foe.distance() > CONTACT || !foe.melee() || !t.way().inWay().contains(foe.id())) continue;
            // (a run we already made for this one, lately: not again. RunZones is what keeps the sweep's path off it)
            Long ran = ranFrom.get(foe.id());
            if (ran != null && t.now() >= ran && t.now() - ran < RunZones.EXPIRY_TICKS) continue;
            return foe;
        }
        return null;
    }

    // a brute that has a line on us inside BRUTE_RUN_RANGE, at any hp: the first hit is 8 or more, so waiting for contact is
    // the whole mistake. hoglins are left out on purpose, they wander crimson forests and a 12 block rule there is a jog.
    // not the same brute twice inside the zone expiry, RunZones keeps the sweep off it
    static boolean bruteRun(Foe foe, Map<Integer, Long> ranFrom, long now) {
        if (!foe.brute() || !foe.sight() || foe.distance() > BRUTE_RUN_RANGE) return false;
        Long ran = ranFrom.get(foe.id());
        return ran == null || now < ran || now - ran >= RunZones.EXPIRY_TICKS;
    }

    private Foe bruteComing(Tick t) {
        for (Foe foe : candidates(t)) {
            if (bruteRun(foe, ranFrom, t.now())) return foe;
        }
        return null;
    }

    // an aware wither skeleton with a line on us inside WITHER_START_RANGE (4), when we have a sword or an axe in hand and are not low.
    // the Nether only (the foe is only marked there): everywhere else mobs are still ignored by default
    private Foe witherComing(Tick t) {
        if (!t.armed() || !t.way().weapon() || t.low()) return null;
        Foe best = null;
        for (Foe foe : candidates(t)) {
            if (!foe.wither() || !foe.sight() || foe.distance() > WITHER_START_RANGE || gaveUpOn(foe, t.now())) continue;
            // (one we already ran from is not run from twice inside the zone expiry, same as bruteRun)
            // (Tuning wither_ran_lone, a fault fix of 19 Dec 2026, on) that is about the run: one that comes after us alone is the
            // fight it always is. left out of both, the buddy walked on with the shield down till its first blow. a run from a pack
            // ends with the nearest 12 to 14 off and that one is there in about two seconds: 41 of the 56 fights a wither
            // skeleton's blow began in 96 hours came within 30 s of such a run, 38 of them won
            Long ran = ranFrom.get(foe.id());
            if (ran != null && t.now() >= ran && t.now() - ran < RunZones.EXPIRY_TICKS
                    && (Tuning.get("wither_ran_lone", 0) <= 0 || otherWither(t, foe))) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // (Tuning pack_run_early) the nearest of a pack that is a run now (PackRunEarly.early), null for none. not with the meter
    // deciding (its run is its own), not from one we ran from inside the zone expiry (as witherComing), and not where the pair
    // fight would take the pair (wither_pair_fight, off: it fights the nearest at 4 as before)
    private Foe packEarly(Tick t) {
        if (pack == null || meter != null || !PackRunEarly.early(true, pack.withers(), pack.nearest(), pack.closing())) return null;
        Foe nearest = null;
        for (Foe foe : t.foes()) {
            if (foe.id() == pack.nearestId() && foe.wither()) nearest = foe;
        }
        if (nearest == null || gaveUpOn(nearest, t.now())) return null;
        // (Tuning pack_run_again, a fault fix of 19 Dec 2026, on) a pack that comes on again is run from again, PACK_RUNS_AGAIN times
        // in the expiry: left out, the buddy walked back into the leader it had shaken and waited for its blow (28 packs hit the
        // buddy within a minute of a run that ended clear in 96 hours, 10 of them seen within 8 and closing with no second run)
        if (ranLately(nearest.id(), t.now())
                && (Tuning.get("pack_run_again", 0) <= 0 || ranAgain.getOrDefault(nearest.id(), 0) >= PACK_RUNS_AGAIN)) return null;
        if (witherPairFight() && t.health() > witherPairStart() && witherPair(t.foes(), false, t.guardHealth())) return null;
        return nearest;
    }

    private boolean ranLately(int id, long now) {
        Long ran = ranFrom.get(id);
        return ran != null && now >= ran && now - ran < RunZones.EXPIRY_TICKS;
    }

    // (pack_run_early) the run from the pack, its line, and its gap measured
    private Event startPackRun(Tick t, Foe nearest, Event event) {
        ranAgain.put(nearest.id(), ranLately(nearest.id(), t.now()) ? ranAgain.getOrDefault(nearest.id(), 0) + 1 : 0);
        ranFrom.put(nearest.id(), t.now());
        Event out = startRun(t, Why.HEAVY, event);
        if (mode != Mode.RUN) return out;
        addPackNote(String.format(java.util.Locale.ROOT, "pack run early: %d wither skeletons, nearest %.1f, closing %.1f",
                pack.withers(), nearest.distance(), pack.closing()));
        packGap.start(t.now(), nearest.distance());
        return out;
    }

    private static double sq(double v) {
        return v * v;
    }

    // what makes a fight in progress (or one about to start) a run instead, NONE for fit to fight. the same danger rules
    // as trigger(), plus the fight target itself (it can be outside the foe list and still be the thing to leave)
    private Why runReason(Tick t, boolean freshOnly) {
        return runReason(t, freshOnly, t.nextHit());
    }

    // another wither skeleton within WITHER_PACK_RANGE of us, on our floor (the ones through the fortress floors do not count). a wither
    // skeleton's y is its height over us, see CombatBrain.withSplit
    private static boolean otherWither(Tick t, Foe self) {
        return witherNear(t, self.id());
    }

    // a wither skeleton on our floor, or the one we are fighting: the ticks are eating hp and standing still for an enderman is the wait
    // it needs to walk up and hit twice
    private static boolean witherOnFloor(Tick t) {
        return witherNear(t, -1) || (t.target() != null && t.target().wither());
    }

    // any wither skeleton on our floor in WITHER_PACK_RANGE, bar the one with this id (-1: none barred)
    static boolean witherNear(Tick t, int notId) {
        for (Foe foe : t.foes()) {
            if (foe.id() != notId && foe.wither() && foe.distance() <= WITHER_PACK_RANGE && Math.abs(foe.y()) <= 4) return true;
        }
        return false;
    }

    // a committed fight against one melee mob is not left for the hp it would have after the next hit: a 4 damage hitter
    // would send us off at 12 hp, and the run is the thing that gets us hit in the back. the real hp is the line there,
    // a second melee mob near, a shooter with a line on us, and everything not yet fighting, keep the projected one
    private static final float LINGER_HIT = 2;

    private static float lowHit(Tick t) {
        Foe target = t.target();
        // a lone wither skeleton is a fight we stay in: its hit is 4.5 and the bail at 12.5 hp is what turned our back on it
        // (while the wither effect is on, the ticks keep going after we stop swinging, so a small projected hit moves the bail up to ~10 hp)
        if (target != null && target.wither() && !otherWither(t, target)) return t.lingering() ? LINGER_HIT : 0;
        // (Tuning wither_pair_fight: the same for a pair of them, see witherPair)
        if (target != null && target.wither() && witherPairFight() && witherPair(t.foes(), false, t.guardHealth())) {
            return t.lingering() ? LINGER_HIT : 0;
        }
        // (one hit is the whole cost only when nothing keeps ticking after it: wither and fire do)
        if (t.lingering() || target == null || !target.melee() || target.standsAndFights()) return t.nextHit();
        for (Foe foe : t.foes()) {
            if (foe.id() == target.id()) continue;
            if (foe.shooting() || (foe.melee() && foe.distance() <= LOW_HP_RANGE)) return t.nextHit();
        }
        return 0;
    }

    private Why runReason(Tick t, boolean freshOnly, float lowHit) {
        return runReason(t, freshOnly, lowHit, t.target() != null);
    }

    // onFight: a fight is on even when the target was taken out of the picture (see shooterFight)
    private Why runReason(Tick t, boolean freshOnly, float lowHit, boolean onFight) {
        if (wardenAfterUs(t.now())) return Why.HEAVY;
        if (meter != null) return meterReason(t);
        Foe target = t.target();
        // (the same "has it got to us" rule as for anything else, the fight target just gets asked too)
        if (target != null && target.danger(t.guardHealth())) return Why.HEAVY;
        // an angry enderman is never a reason to leave (low hp, crowd or otherwise), so the rules below do not get to see it
        List<Foe> foes = leavable(t.foes());
        Trigger trigger = trigger(t.health(), t.nextHit(), lowHit, foes, freshOnly, onFight);
        // and with one about, nothing else is either: it teleports onto us, so a run is just free hits. only the warden and the heavy
        // hitters (the danger rules) still get us out of there
        if (endermanAbout(t) != null) return trigger != null && trigger.why() == Why.HEAVY ? Why.HEAVY : Why.NONE;
        if (trigger != null && trigger.why() != Why.HIT) return trigger.why();
        if (target != null && !target.standsAndFights() && t.health() - lowHit <= FLEE_HP && target.distance() <= LOW_HP_RANGE
                && !shooterFight(foes, freshOnly, t.guardHealth(), onFight)) return Why.LOW_HP;
        // a crowd on us is not a fight to take, at any hp. only the ones actually on us count (engaged), never bystanders
        if (crowded(t.health(), foes, freshOnly, onFight)) return Why.CROWD;
        return Why.NONE;
    }

    // the nearest angry enderman within FOE_RANGE, the fight target counted too (it can be outside the foe list). hitUsOnly: only
    // one that has hit us lately, which is what starts or takes over a fight (a merely angry one is no reason to start swinging, it
    // comes to us, unless it is already within FIGHT_SHIELD_RANGE, see endermanClose). skipIgnored: not one we wrote off after it stalled or wandered off, unless it hit us since
    private Foe nearestEnderman(Tick t, boolean hitUsOnly, boolean skipIgnored) {
        Foe best = null;
        Foe target = t.target();
        if (target != null && target.standsAndFights() && target.distance() <= FOE_RANGE && (!hitUsOnly || target.hitUs())) best = target;
        for (Foe foe : t.foes()) {
            if (!foe.standsAndFights() || foe.distance() > FOE_RANGE || (hitUsOnly && !foe.hitUs())) continue;
            if (skipIgnored && stillIgnored(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // what holds the runs back: an angry one nearby counts even after we wrote it off, it is still about
    private Foe endermanAbout(Tick t) {
        return witherOnFloor(t) ? null : nearestEnderman(t, false, false);
    }

    // what a run turns round for: one we have not written off
    private Foe endermanToFight(Tick t) {
        return witherOnFloor(t) ? null : nearestEnderman(t, false, true);
    }

    private Foe endermanOnUs(Tick t) {
        return nearestEnderman(t, true, true);
    }

    // an angry one that has not hit us yet but is close enough to swing next: fight it now so the shield is up for that swing
    private Foe endermanClose(Tick t) {
        Foe best = witherOnFloor(t) ? null : nearestEnderman(t, false, true);
        return best != null && best.distance() <= CombatRules.FIGHT_SHIELD_RANGE ? best : null;
    }

    // the foes a run can be about: everyone but the ones we stand and fight
    static List<Foe> leavable(List<Foe> foes) {
        for (Foe foe : foes) {
            if (foe.standsAndFights()) return foes.stream().filter(f -> !f.standsAndFights()).toList();
        }
        return foes;
    }

    // the same tick with one foe gone from the list and no fight target, for asking what the rest of them would say
    private static Tick withoutFoe(Tick t, int id) {
        List<Foe> foes = t.foes().stream().filter(foe -> foe.id() != id).toList();
        return new Tick(t.now(), t.health(), t.x(), t.z(), foes, null, t.way(), t.armed(), t.trying(), t.creeperRepeat(),
                t.body(), t.boxed(), t.nextHit(), t.watched(), t.lingering());
    }

    private static boolean anyDanger(Tick t) {
        if (t.target() != null && t.target().danger(t.guardHealth())) return true;
        for (Foe foe : t.foes()) {
            if (foe.danger(t.guardHealth())) return true;
        }
        return false;
    }

    // (risk_flee) the run reason when the meter decides: the warden close is a run at any level (the meter has no row for
    // it), the meter at flee is one, unless an angry enderman is about (it teleports onto us, a run is free hits), and
    // nothing else is
    private Why meterReason(Tick t) {
        if (untouchable(t)) return Why.HEAVY;
        if (!meterFlee(t) || endermanAbout(t) != null) return Why.NONE;
        return Why.DANGER;
    }

    // something only ever run from (the warden), close enough to matter
    private boolean untouchable(Tick t) {
        if (wardenAfterUs(t.now())) return true;
        if (t.target() != null && t.target().kind() == Kind.UNTOUCHABLE && t.target().danger(t.guardHealth())) return true;
        for (Foe foe : t.foes()) {
            if (foe.kind() == Kind.UNTOUCHABLE && foe.danger(t.guardHealth())) return true;
        }
        return false;
    }

    // "too much to stand and fight now": with the count rules a heavy hitter at its line or the warden (anyDanger); with the
    // meter the warden, or the meter at flee
    private boolean danger(Tick t) {
        if (meter == null) return wardenAfterUs(t.now()) || anyDanger(t);
        return untouchable(t) || meterFlee(t);
    }

    // the reason a run for danger() goes by: the meter's flee, else the heavy hitter's or the warden's
    private Why dangerWhy(Tick t) {
        return meter != null && !untouchable(t) ? Why.DANGER : Why.HEAVY;
    }

    // the foes minus the ones we gave up on (unless they have hit us since)
    private List<Foe> candidates(Tick t) {
        if (ignored.isEmpty()) return t.foes();
        return t.foes().stream().filter(foe -> !stillIgnored(foe, t.now())).toList();
    }

    private boolean stillIgnored(Foe foe, long now) {
        Long at = ignored.get(foe.id());
        if (at == null) return false;
        // the last hit is at or before the moment we gave up on it: no news
        return foe.sinceHit() >= now - at;
    }

    private void forgetIgnored(Tick t) {
        if (ignored.isEmpty()) return;
        ignored.entrySet().removeIf(e -> t.now() - e.getValue() > 6000 || t.now() < e.getValue());
        lavaLetGo.entrySet().removeIf(e -> t.now() - e.getValue() > LAVA_LET_GO_TICKS || t.now() < e.getValue());
    }

    // ---- FIGHT

    private Event fight(Tick t) {
        if (why == Why.PERCH) return perch(t);
        if (why == Why.GAP) return gap(t);
        Foe target = t.target();
        // (the target died or left: the meter's flee of the next ticks is stale, killedAt. once per target, the waits in
        // targetGone come back here every tick)
        if (target == null && killedId != targetId) {
            killedId = targetId;
            killedAt = t.now();
        }
        // the box opened (the zombie in the only gap died, we got knocked out): no longer the cornered fight, so the bail rules
        // below are asked again
        if (boxCorner && !t.boxed()) {
            boxCorner = false;
            cornered = false;
            if (why == Why.CORNERED) why = Why.HIT;
        }
        // same idea for the fast corner: the mob that made it a corner stopped being on us, so the bail rules get asked again.
        // the latch stays, it already knows about the hp line
        if (fastCorner && !t.boxed() && fastTarget(t) == null) {
            if (fastClearSince < 0) fastClearSince = t.now();
            if (t.now() - fastClearSince >= FAST_CORNER_RELEASE_TICKS) {
                fastCorner = false;
                witherCorner = false;
                cornered = false;
                fastClearSince = -1;
                if (why == Why.CORNERED) why = Why.HIT;
            }
        } else {
            fastClearSince = -1;
        }
        // the step keeps backing us off the same creeper and the fight keeps walking us back to it: the second go is the run's.
        // boxed in a run goes nowhere, so there the fight stays
        // (not when the run from it got nowhere: then this fight is the one with the creeper, see idle)
        boolean creeperFight = creeperRunNowhereAt >= 0 && t.now() - creeperRunNowhereAt < CREEPER_FIGHT_AFTER;
        if (t.creeperRepeat() && !t.boxed() && !creeperFight) {
            String again = strikeByCreeper(t, target);
            Event event = startRun(t, Why.REPEAT_CREEPER, Event.FIGHT_TO_RUN);
            if (again != null) idleNote = again;
            return event;
        }
        // the bail-outs, and the only ones: the danger rules. a wobble above 8 is a fight, and so is hp 8 with nothing
        // within 8 (the last thing we were hitting died, that is a won fight, not a reason to run 24 blocks). boxed in
        // there is nowhere to bail to, so a cornered fight never asks
        // a fight we turned around for is out in the open though: the warden or a heavy walking up is still a run
        // (holdId: the fight with a chaser the meter's run did not shake is left only for the warden while that chaser lives)
        boolean wasHeld = holdId >= 0;
        Foe held = heldChaser(t);
        Why bail = held != null ? (untouchable(t) ? Why.HEAVY : Why.NONE)
                : !cornered ? runReason(t, false, lowHit(t)) : (why == Why.CHASED || fastCorner) && danger(t) ? dangerWhy(t) : Why.NONE;
        // the fight we turned on a chase is the one cornered fight that may still bail, once (unlatched counts it): a real corner
        // (box, fast mob, no room) is never CHASED, and the enderman's own rules stay out of it. the kill itself is not a bail,
        // targetGone chains to the next one or ends it
        if (held == null && cornered && bail == Why.NONE && target != null && why == Why.CHASED && !boxCorner && !fastCorner && endermanAbout(t) == null) {
            Why again = runReason(t, false, lowHit(t));
            if (again == Why.LOW_HP || again == Why.CROWD || again == Why.DANGER) bail = again;
        }
        // the witch we picked over the zombies is not walked away from at 11 hp for being a witch (that is how it lobs for a
        // minute while we hit zombies): the hp line is the hard one, at or under it the run is on again
        // (only the part the witch itself causes: a second skeleton or a crowd still ends it, one skeleton is the shooter fight)
        // a second skeleton on us is not the one-target fight any more
        if (bail == Why.NONE && why == Why.PINNED && meter == null && secondShooter(snipers(t, false)) && endermanAbout(t) == null) bail = Why.SHOT;
        // (skel_close_rule) the walk up to a skeleton in the overworld stops for a second one with a line, by sight (the rule above
        // waits for its hit): into the cover when it takes the buddy, else the run as above
        if (bail == Why.NONE && why == Why.PINNED && !contacted && target != null && meter == null && endermanAbout(t) == null) {
            String second = secondInSight(target);
            if (second != null) {
                boolean cover = coverForShots(t);
                skelNote(t, "not closing on the skeleton: " + second + (cover ? ", into cover" : ", a run out of its sight"));
                if (cover) return end(t, Event.FIGHT_TO_COVER);
                bail = Why.SHOT;
            }
        }
        if (lobberPick && meter == null && endermanAbout(t) == null) {
            if ((bail == Why.LOW_HP || bail == Why.SHOT) && t.health() > FLEE_HP) bail = runReason(withoutFoe(t, targetId), false, t.nextHit(), true);
            if (bail == Why.NONE && t.health() <= FLEE_HP) bail = Why.LOW_HP;
        }
        // (one_melee_fight) the low hp bail from the one plain melee mob we are fighting waits for the hold's own line
        if (bail == Why.LOW_HP && held == null && target != null && meter == null) {
            Foe one = meleeHold(t);
            if (one != null && one.id() == target.id()) {
                if (meleeHeldId != target.id()) {
                    meleeHeldId = target.id();
                    idleNote = meleeHoldNote(t, one, "the fight goes on");
                }
                bail = Why.NONE;
            }
        }
        // the latch is about melee on us, so a run under the hp line with only the blaze left would never get past it, and the
        // hp line is the one thing the pick promised to keep
        boolean blazeHpLine = lobberPick && meter == null && target != null && target.kind() == Kind.FLYER && t.health() <= FLEE_HP;
        if (!blazeHpLine) bail = unlatched(bail, t);
        // (witch_close_fight) the rule's witch fight is not left for low hp or the witch's own throws while the rule holds within
        // CLOSE_KEEP (a creeper close, lava, another shooter's line, a shut box or the witch walking off still end it, and a
        // heavy hitter or a crowd as before); under weakness it is left for the witch's line: a run out of its range, or the
        // witch cover where that holds (the fight drags)
        if (target != null && target.id() == witchCloseId && witchClose && held == null && meter == null) {
            if (witchWeak) {
                if (bail == Why.NONE) {
                    idleNote = "witch_close_fight: weakness on the buddy, out of the witch's line";
                    bail = Why.LOBBER;
                }
            } else if ((bail == Why.LOW_HP || bail == Why.SHOT) && witchCloseHolds(t, target, WitchRules.CLOSE_KEEP, target.sight()
                    || witchCloseLineLostAt < 0 || t.now() - witchCloseLineLostAt < WITCH_CLOSE_LINE_TICKS)) {
                bail = Why.NONE;
            }
        }
        // (witch_strike) nor is the strike for the witch's own line and throw (WitchRules.strikeKeeps). low hp ends it at the hard
        // line alone: its throw landing lifts the line to 12 (fleeLine), which turned the dash round at 11 hp half way
        if (target != null && target.id() == strikeId && held == null && meter == null
                && (bail == Why.SHOT || bail == Why.LOBBER || bail == Why.LOW_HP && t.health() > FLEE_HP)
                && strikeKeeps(t, target)) bail = Why.NONE;
        // the lone wither skeleton corner is one skeleton's: a crowd turning up is a crowd again, latch or no latch (loneWither
        // says no to a crowd too, so the stay below lets it go)
        if (bail == Why.NONE && witherCorner && meter == null && crowded(t.health(), t.foes(), false, true)) bail = Why.CROWD;
        // (Tuning pack_run_early) the same pack closing while the fight is on something else (a cube it cannot reach, a blaze):
        // the run, as from idle. not while the target is a wither skeleton (the lone one's fight and its corner keep their
        // rules), not cornered, not holding a chaser the meter's run did not shake
        if (bail == Why.NONE && held == null && !cornered && target != null && !target.wither()) {
            Foe early = packEarly(t);
            if (early != null) return startPackRun(t, early, Event.FIGHT_TO_RUN);
        }
        if (wardenEndsFight(t)) return startRun(t, Why.HEAVY, Event.FIGHT_TO_RUN);
        if (bail != Why.NONE) {
            // (before the stay below: a fast mob that hit us makes the fight stay, and up on a pillar there is nothing to stay for)
            int perchHeight = perchAt(t);
            if (perchHeight > 0) return startPerch(t, perchHeight, "fight bail " + bail);
            // boxed in, a crowd or low hp is no reason to leave: there is no leaving. this fight is the cornered one from here.
            // the same goes for something fast that has hit us and is close: it comes along on the run
            Foe fast = fastTarget(t);
            boolean stay = (bail == Why.CROWD || bail == Why.LOW_HP || bail == Why.DANGER) && (t.boxed() || fast != null);
            if (!stay) {
                // (mounted_no_run) a bail with a mounted melee mob about: into the cover where it holds, no run on foot
                if (mountTurns(bail) && mountAbout(t) != null && mountHolds(t)) {
                    skelNote(t, "mounted_no_run: foe #" + mountAbout(t).id() + " on a mount, the cover in place of the fight's run [" + bail + "]");
                    return end(t, Event.FIGHT_TO_COVER);
                }
                // (Tuning witch_cover_bail, a fix of 19 Nov 2026, on) a witch that hit lately: into the cover where it holds, as
                // idle() does with a witch's hit; the fight's bail ran 47 blocks with the witch following and poison ticking, and
                // took cover only at 0.9 hp (heel-58-mc2)
                Foe witch = witchCoverBailOn() ? witchBail(t, bail) : null;
                if (witch != null && witchCoverInstead(t, witch)) {
                    skelNote(t, "witch_cover_bail: witch #" + witch.id() + (witch.sinceHit() > WITCH_BAIL_TICKS ? " about, the poison still on (witch_bail_poison)"
                            : " hit us") + ", the cover in place of the fight's run [" + bail + "]");
                    return end(t, Event.FIGHT_TO_COVER);
                }
                if (witch != null) {
                    skelNote(t, String.format(java.util.Locale.ROOT, "witch bail: witch #%d %.1f blocks off, hp %.1f, a run [%s] (no cover: %s)", witch.id(),
                            witch.distance(), t.health(), bail, coverFailWhy(t, witch)));
                }
                if (witch != null && !fleeGround && Tuning.get("cover_owed", 0) > 0) coverOwedUntil = t.now() + COVER_OWED_TICKS;
                // (Tuning skel_cover_bail, off) a skeleton's arrows behind the bail: into the cover where it holds, as idle()
                // does before the same run. with the key off only its note, so the would-be covers can be counted in A
                Foe shooter = skelBailShooter(t, bail);
                if (shooter != null) {
                    if (skelCoverBailOn()) {
                        skelNote(t, "skel_cover_bail: skeleton #" + shooter.id() + " shot us, the cover in place of the fight's run [" + bail + "]");
                        return end(t, Event.FIGHT_TO_COVER);
                    }
                    skelNote(t, "skel_cover_bail would cover: skeleton #" + shooter.id() + " shot us [" + bail + "]");
                }
                return startRun(t, bail, Event.FIGHT_TO_RUN);
            }
            cornered = true;
            runLine = true;
            boxCorner = t.boxed();
            fastCorner = !t.boxed();
            witherCorner = fastCorner && !fast.fast();
            runLatch = true;
            latchChased = false;
            latchClearSince = -1;
            if (why != Why.CHASED) why = Why.CORNERED;
        }
        if (target != null) noteSplit(target);
        if (target == null) return targetGone(t, wasHeld);
        // (the held chaser is not switched off: an enderman, a blaze or a mob in reach waits till it is dead. the fourth smoke
        // of S137 step 3: "still chased, next blaze" while the wither skeleton hit on, dead 3 s later)
        if (held != null && held.id() == target.id()) return fightOn(t, target);
        // an enderman that hit us is the target over whatever we are on, it is the one that cannot be walked away from
        // (the lone wither corner does not carry over to a new target, same as targetGone)
        boolean chain = cornered && !witherCorner;
        Why swapWhy = why == Why.PINNED || cornered != chain ? Why.HIT : why;
        Foe ender = endermanOnUs(t);
        if (ender != null && ender.id() != target.id() && (!target.standsAndFights() || !target.hitUs()) && !witherOnFloor(t)) {
            return startFight(t, ender, swapWhy, Event.FIGHT_NEXT, chain);
        }
        Foe blaze = blazeToSwap(t, target);
        if (blaze != null) {
            // (a real target change, not a dead one, so it gets its own line next to the "next" one)
            idleNote = "blaze #" + blaze.id() + " on our floor with a line on us, it goes first";
            Event event = startFight(t, blaze, Why.HIT, Event.FIGHT_NEXT, false);
            // picked over what is on us, same deal as the witch: no swapping straight back, and only the hard hp line ends it
            lobberPick = true;
            return event;
        }
        Foe swap = takeover(t, target);
        if (swap != null) {
            String again = strikeBitten(t, target, swap);
            Event event = startFight(t, swap, swapWhy, Event.FIGHT_NEXT, chain);
            if (again != null) idleNote = again;
            return event;
        }
        return fightOn(t, target);
    }

    // (Tuning cube_let_go_once, a fix of 20 Nov 2026, on) a cube let go by lava that has hit us since is not let go by lava again
    // for LAVA_LET_GO_TICKS: the fight goes on, and the kill task's shore walk (groundWalk) takes the buddy off the rim before it
    // swings. let go again and again, the route walked on beside it and the cube hit on: 3 of 15 nether deaths in six hours of
    // test heel, two knocked off a rim into lava, one among the splits at a gold ore (heel-88 r5, heel-87-mc1 r3, heel-87-mc2 r2)
    static final long LAVA_LET_GO_TICKS = 600;

    private boolean cubeBackAfterLetGo(Foe target, long now) {
        if (Tuning.get("cube_let_go_once", 0) <= 0) return false;
        Long at = lavaLetGo.get(target.id());
        return at != null && now - at <= LAVA_LET_GO_TICKS && target.sinceHit() < now - at;
    }

    private final RimChain rimChain = new RimChain();

    // (rim_chain_let_go) a swing of ours went out
    public void struck() {
        rimChain.blow();
    }

    // (rim_chain_let_go) a fight on a rim with a magma cube ended as a stall: with the row long enough all those below are let go
    private void rimStall(Tick t, Foe target) {
        if (why != Why.RIM || !"magma_cube".equals(target.splitType()) || !RimChain.on()) return;
        long now = t.now();
        if (!rimChain.stalled(startTick, now, t.x(), t.way().y(), t.z())) return;
        StringBuilder who = new StringBuilder();
        int n = 0;
        for (Foe foe : t.foes()) {
            double flat = Math.hypot(foe.x() - t.x(), foe.z() - t.z()), lower = t.way().y() - foe.y();
            if (!"magma_cube".equals(foe.splitType())
                    || !rimChain.goes(flat, lower, Math.min(foe.sinceHit(), sinceShieldBlock(foe.id(), now)), now)) continue;
            ignored.put(foe.id(), now);
            rimChain.letGo(foe.id());
            n++;
            who.append(who.isEmpty() ? "" : ", ").append(String.format(java.util.Locale.ROOT, "#%d %.1f lower %.1f beside%s", foe.id(), lower, flat,
                    foe.splits() ? "" : " small"));
        }
        idleNote = String.format(java.util.Locale.ROOT, "rim_chain_let_go: %d rim fights in a row with no blow in %d s, %d magma cubes below let go (%s; hp %.1f)",
                rimChain.stalls(), rimChain.lasted(now) / 20, n, who, t.health());
    }

    // (rim_chain_let_go) a blow either way ends the row, and a cube let go that has come up to us counts again
    private void rimChainStep(Tick t) {
        if (rimChain.stalls() > 0) {
            for (Foe foe : t.foes()) {
                if (foe.splitType() != null && Math.min(foe.sinceHit(), sinceShieldBlock(foe.id(), t.now())) <= 1) rimChain.blow();
            }
        }
        if (!rimChain.holdsAny()) return;
        rimChain.keep(ignored.keySet());
        for (Foe foe : t.foes()) {
            if (rimChain.climbedUp(foe.id(), t.way().y() - foe.y(), t.now())) ignored.remove(foe.id());
        }
    }

    // the fight goes on with this target: whether it is over (let go by lava, stepped out of the way, drifted off, lost, stalled)
    private Event fightOn(Tick t, Foe target) {
        if (letGoId >= 0) {
            boolean now = letGoId == target.id() && !target.hitUs();
            letGoId = -1;
            if (now) {
                ignored.put(target.id(), t.now());
                if (atRange) giveUpOn(target, t.now());
                rimStall(t, target);
                return end(t, Event.FIGHT_STALLED);
            }
        }
        // a cube we can't swing at with lava this close: all the task does from here is stand and let it come. written off like a
        // stall, so the route runs until it hits us again. goes by the task's reach and not the aura's: in the gap between them the
        // task still won't swing and StandCap doesn't count it. boxed in there is no route to go back to. a stuck run's fight stays too:
        // the walk already failed, letting go is the same stuck run and this same pick ten ticks later
        boolean stuckRunFight = cornered && !boxCorner && !fastCorner;
        if (target.splitType() != null && t.way().cubeLava() && !target.inTaskReach() && !t.boxed() && !stuckRunFight
                && !cubeBackAfterLetGo(target, t.now())) {
            ignored.put(target.id(), t.now());
            lavaLetGo.put(target.id(), t.now());
            idleNote = String.format(java.util.Locale.ROOT, "let go of #%d, out of reach by lava (gap %.1f, hp %.1f, lava %d down)", target.id(), target.reachGap(), t.health(), t.way().lavaDepth());
            Event cleared = end(t, Event.FIGHT_CLEARED);
            // (end just offered us a heal hold, which is the same stand beside the same lava under a nicer name, and rerun won't
            // hear about this cube now. RecoverHold gets its chance after a run or a fight somewhere better)
            recover.reset();
            return cleared;
        }
        // it stepped out of the way and is not on us: the path goes on. (one that hit us since is a normal fight now and
        // goes by the normal rules below)
        // (the rim fight lets go one block past where it starts, CombatRules.RIM_RELEASE, so it does not flip back on)
        double release = why == Why.RIM ? CombatRules.RIM_RELEASE : WAY_RELEASE;
        double off = why == Why.RIM ? CombatRules.rimDistance(target, t.x(), t.way().y(), t.z()) : target.distance();
        boolean past = (why == Why.IN_WAY || why == Why.RIM) && off > release && !target.hitUs();
        // (a melee foe has to stay out there for WAY_RELEASE_TICKS: our own swing knocks it a block past the line for a tick)
        if (past && why == Why.IN_WAY && target.melee()) {
            if (releaseSince < 0) releaseSince = t.now();
            if (t.now() - releaseSince >= WAY_RELEASE_TICKS) return end(t, Event.FIGHT_CLEARED);
        } else if (past) {
            return end(t, Event.FIGHT_CLEARED);
        } else {
            releaseSince = -1;
        }
        // a blaze drifted off after it hit us: it is only a fight in contact, chasing it along a ledge is how we get shot off
        // (not one we walked over to on purpose, see blazeToSwap: that one is out of contact by design until it leaves our floor)
        if (target.kind() == Kind.FLYER && target.distance() > CONTACT + FLYER_SLACK && !walkingToBlaze(t, target)) return end(t, Event.FIGHT_CLEARED);
        // (witch_close_fight) the rule's witch is never walked after: past CLOSE_KEEP, or out of its line for WITCH_CLOSE_LINE_TICKS
        // (no line, no throws, and a kill task without one digs toward it), the fight is over
        if (target.id() == witchCloseId && witchClose) {
            if (target.sight()) {
                witchCloseLineLostAt = -1;
            } else if (witchCloseLineLostAt < 0) {
                witchCloseLineLostAt = t.now();
            }
            boolean lineGone = witchCloseLineLostAt >= 0 && t.now() - witchCloseLineLostAt >= WITCH_CLOSE_LINE_TICKS;
            if (target.distance() > WitchRules.CLOSE_KEEP || lineGone) {
                idleNote = String.format(java.util.Locale.ROOT, "witch_close_fight: the witch %s, no walk after it (hp %.1f)",
                        lineGone ? "out of its line" : String.format(java.util.Locale.ROOT, "%.1f blocks off", target.distance()), t.health());
                witchCloseId = -1;
                return end(t, Event.FIGHT_CLEARED);
            }
        }
        // (witch_strike) a dash, no chase: not within STRIKE_REACH for STRIKE_CLOSE_TICKS, no line for STRIKE_LINE_TICKS, or another
        // shooter's line while still out of reach, lets go
        if (target.id() == strikeId) {
            if (target.sight()) strikeLineAt = t.now();
            boolean near = target.distance() <= WitchRules.STRIKE_REACH;
            if (near) {
                strikeNearAt = t.now();
                strikeMissed.remove(target.id());
            }
            boolean blind = t.now() - strikeLineAt >= WitchRules.STRIKE_LINE_TICKS;
            boolean shot = !near && strikeShot(t, target);
            if (blind || shot || t.now() - strikeNearAt >= WitchRules.STRIKE_CLOSE_TICKS) {
                idleNote = String.format(java.util.Locale.ROOT, "witch_strike: let go, the witch %s (%.1f blocks off, hp %.1f)",
                        blind ? "out of sight" : shot ? "not reached before another shooter's line" : "not reached", target.distance(), t.health());
                if (shot && !blind && strikePast != null && strikeShotOnce.add(target.id())) {
                    strikeMissed.remove(target.id());
                    strikeSpent.put(target.id(), t.now() - WitchRules.STRIKE_AGAIN_TICKS + WitchRules.STRIKE_SHOT_REST);
                }
                if (blind && near && Tuning.get("strike_rearm_blind", 0) > 0 && strikeRearm(t, target)) {
                    idleNote += "; strike_rearm_blind: still within reach, the strike may start again";
                }
                strikeId = -1;
                return end(t, Event.FIGHT_CLEARED);
            }
        }
        // out of play: wandered off past LOST_RANGE and not hitting us. if it wants another go, that is a new fight
        // (not a sniper we are still walking up to: it is far by design, an arrow in the air or a miss is no reason to lose it
        // after three seconds, only the stall rule below writes that one off)
        // (witch_strike: nor the witch dashed at, its own let go above has it: a dash up a slope was called lost 7 blocks off)
        if (target.distance() > LOST_RANGE && !(why == Why.PINNED && !contacted) && target.id() != strikeId) {
            if (farSince < 0) farSince = t.now();
            if (t.now() - farSince >= LOST_TICKS && target.sinceHit() > LOST_TICKS) {
                // boxed in, the second tier picks within 8, so a lost one would be picked again every few seconds. same
                // deal as a stall: written off until it hits us again
                if (cornered || target.standsAndFights()) ignored.put(target.id(), t.now());
                // a ranged foe we never reached and lost track of is the same story as one that stalled: the poison goes on
                if (atRange && !contacted) giveUpOn(target, t.now());
                return end(t, Event.FIGHT_LOST);
            }
        } else {
            farSince = -1;
        }
        // getting anywhere? contact is the best kind of progress, closing in counts, running off just moves the baseline
        double d = target.distance();
        // (from a standing pillbox a foe by its wall that has not hit us is no progress: a wither skeleton outside the box held
        // the fight for 6.4 game minutes, unreachable and never hitting, realfort-b run 4; the stall rule lets it go)
        // (a walker only: with blazes in it too the fight let go of every blaze hanging by the box, 53 killed against 90,
        // realfort-a-bent-l)
        boolean byTheBox = BlazeShelter.boxStands(t.now(), 40) && target.kind() != Kind.FLYER && target.sinceHit() > STALL_TICKS;
        // (cornered_line) a target behind a wall is no contact, however near: the stall rule may let it go
        if (d <= CONTACT && !byTheBox && !noLine.contains(target.id())) {
            contacted = true;
            bestDistance = d;
            progressAt = t.now();
        } else if (d < bestDistance - PROGRESS) {
            bestDistance = d;
            progressAt = t.now();
        } else if (d > bestDistance + RUNAWAY_SLACK) {
            bestDistance = d;
        }
        if (t.now() - progressAt >= STALL_TICKS) {
            ignored.put(target.id(), t.now());
            if (atRange) giveUpOn(target, t.now());
            rimStall(t, target);
            return end(t, Event.FIGHT_STALLED);
        }
        return Event.NONE;
    }

    // a blaze with a line on us that lately hit us, close and on our own floor, while we trade blows with something else. the
    // fire and the fireballs are most of the damage in that spot and it takes three or four swings, so it goes first. only from a
    // plain melee target: an enderman comes to us anyway, and turning from a wither skeleton or a heavy hitter is a free hit in
    // the back. boxed there is no walking over, and a walk along a rim is how we get shot off it
    private Foe blazeToSwap(Tick t, Foe target) {
        if (!t.armed() || t.health() <= FLEE_HP || t.boxed() || t.way().rim() || endermanAbout(t) != null) return null;
        if (!target.melee() || target.kind() != Kind.NORMAL || target.wither()) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.kind() != Kind.FLYER || !foe.shooting() || foe.distance() > BLAZE_SWAP_RANGE || Math.abs(foe.y()) > BLAZE_FLOOR_HEIGHT) continue;
            if (gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // the blaze we picked is still a walk away. it gets the slack on both lines so one bob over the line does not end the fight, and
    // under the hp line nobody is walking anywhere for it
    private boolean walkingToBlaze(Tick t, Foe target) {
        return lobberPick && t.health() > FLEE_HP && target.distance() <= BLAZE_SWAP_RANGE + FLYER_SLACK
                && Math.abs(target.y()) <= BLAZE_FLOOR_HEIGHT + FLYER_SLACK;
    }

    // (Tuning strike_rearm_bite; E1223-0750.1) a spider's bite of 0.4 hp ended the strike at a witch after one blow, and the witch
    // stood booked as struck for a minute: nobody swung at it for 11 s within 4.5 blocks at 19 hp, it drank and threw, and 68 of
    // the last 70 hp were its (realfort-dag02mobs-proef r13). so a takeover by a plain melee mob takes the witch off the books,
    // once in STRIKE_AGAIN_TICKS a witch, and idle strikes again by its own gates once that mob is dead. the takeover itself
    // stays: with the bite on us the walk at a witch 4 off is the worse one
    private final Map<Integer, Long> strikeRearmed = new HashMap<>();

    private String strikeBitten(Tick t, Foe target, Foe swap) {
        if (target.id() != strikeId || Tuning.get("strike_rearm_bite", 0) <= 0) return null;
        if (!swap.melee() || swap.kind() != Kind.NORMAL || swap.wither() || swap.creeper() || swap.standsAndFights()) return null;
        if (!strikeRearm(t, target)) return null;
        return String.format(java.util.Locale.ROOT, "strike_rearm_bite: #%d bit into the strike at a witch %.1f blocks off (hp %.1f), "
                + "the strike may start again", swap.id(), target.distance(), t.health());
    }

    // the witch off the books, once in STRIKE_AGAIN_TICKS a witch; false when that was spent
    private boolean strikeRearm(Tick t, Foe target) {
        strikeRearmed.values().removeIf(at -> t.now() - at > WitchRules.STRIKE_AGAIN_TICKS || at > t.now());
        if (strikeRearmed.putIfAbsent(target.id(), t.now()) != null) return false;
        strikeSpent.remove(target.id());
        strikeMissed.remove(target.id());
        return true;
    }

    // (Tuning strike_rearm_creeper; E1223-1503.2) the same for a creeper: the run from one two seconds into the strike left the witch
    // booked as struck and missed for a minute, and 50 s on it stood 8 off with a line at 20 hp and was not struck: 20 to 0.4
    // (realfort-hekseten9b-proef r12). strikeCreeper still keeps a strike off while a creeper is close
    private String strikeByCreeper(Tick t, Foe target) {
        if (target == null || target.id() != strikeId || target.kind() != Kind.LOBBER || Tuning.get("strike_rearm_creeper", 0) <= 0) return null;
        if (!strikeRearm(t, target)) return null;
        return String.format(java.util.Locale.ROOT, "strike_rearm_creeper: a creeper ended the strike at a witch %.1f blocks off (hp %.1f), "
                + "the strike may start again", target.distance(), t.health());
    }

    // (Tuning strike_rearm_blind, in the strike's let go; 24 Dec 2026) the same for a witch out of sight within STRIKE_REACH: two
    // seconds behind a corner or the buddy's own box left it booked for a minute, and a second later it stood 2.1 off with a line at
    // 20 hp and was not struck: 20 to 2.1 (realfort-mobs21 r69). further off it stays booked: that is a chase

    // the one we are swinging at is not the one hitting us. a shooter target with a melee foe that hit us in reach: that foe,
    // once. a melee target that has been out of reach for TAKEOVER_TICKS with such a foe in reach: that foe. anything else stays,
    // the first kill matters most and two foes taking turns must not make us ping-pong
    private Foe takeover(Tick t, Foe target) {
        // (the enderman comes to us, standing for it is the fight. swapping to whatever else is in reach would just swap back)
        if (target.standsAndFights()) return null;
        // the witch we picked over the zombies stays picked: swapping straight back to the one biting us is the loop this pick
        // exists to end. boxed in we cannot walk to it anyway, so the swing at what is on us is the old rule's
        if (lobberPick && !t.boxed()) return null;
        // (wither_before_cube) a cube in reach would hold the pick below; a wither skeleton in reach takes it
        Foe wither = witherOverCube(t, target);
        if (wither != target) return wither;
        boolean shooter = target.ranged() && !target.creeper();
        if (!shooter && !target.melee()) {
            outReachSince = -1;
            return null;
        }
        if (!shooter) {
            if (reachable(target)) {
                outReachSince = -1;
                return null;
            }
            if (outReachSince < 0) outReachSince = t.now();
            if (t.now() - outReachSince < TAKEOVER_TICKS) return null;
        }
        Foe best = null;
        for (Foe foe : t.foes()) {
            // (cornered_line) from a melee target, a bow mob in reach with a line that hit us is a candidate too
            boolean bow = !shooter && bowInReach(t, foe);
            if (foe.id() == target.id() || !foe.melee() && !bow || foe.kind() == Kind.UNTOUCHABLE || foe.mustRun(t.guardHealth())) continue;
            // (same wither rule as the other enderman paths)
            if (foe.standsAndFights() && witherOnFloor(t)) continue;
            // (shield_takeover: a blow the shield took counts as a hit)
            if (!hitOrBlocked(shieldTakeover, foe.sinceHit(), sinceShieldBlock(foe.id(), t.now()))) continue;
            if (!reachable(foe) || gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || foe.reachGap() < best.reachGap()) best = foe;
        }
        if (best != null && !best.hitUs()) shieldTurned = best.id();
        return best;
    }

    // the target died or left the world. if somebody else is already on us, carry straight on (a gap here is a tick of
    // the user task walking with a zombie in our face), otherwise it is over
    private Event targetGone(Tick t, boolean wasHeld) {
        // (a chased fight stays CHASED, it is the same reason we turned around)
        Why boxed = why == Why.CHASED ? Why.CHASED : Why.CORNERED;
        // the lone wither corner was that skeleton's and nobody else's: whoever is next gets the normal bail rules
        boolean chain = cornered && !witherCorner;
        // (risk_flee) the held chaser is dead: a melee mob on us is more of the same chase, hit yet or not, ahead of a shooter
        // that hit. the hold goes on with it (the fourth smoke, t2 19:59: the next pick was a blaze that had hit over a fresh
        // wither skeleton 1.8 off, the blaze fight bailed for the meter at hp 4, and the skeleton killed the buddy on the run)
        if (wasHeld && meter != null) {
            Foe on = meleeInContact(t);
            if (on != null) return hold(startFight(t, on, Why.CHASED, Event.FIGHT_NEXT, true), on);
        }
        Foe lobber = lobberNext(t);
        if (lobber != null) {
            Event event = startFight(t, lobber, chain ? boxed : Why.HIT, Event.FIGHT_NEXT, chain);
            lobberPick = true;
            return event;
        }
        // (wither_before_cube) a cube pick gives way to a wither skeleton in reach
        Foe heir = witherOverCube(t, splitHeir(t));
        if (heir != null) return startFight(t, heir, chain ? boxed : Why.HIT, Event.FIGHT_NEXT, chain);
        Foe next = witherOverCube(t, nextTarget(t));
        if (next != null) return startFight(t, next, chain ? boxed : Why.HIT, Event.FIGHT_NEXT, chain);
        // (PINNED: it is a walk away by design, a HIT fight would call that lost after three seconds)
        Foe patrol = patrolNext(t);
        if (patrol != null) return startFight(t, patrol, Why.PINNED, Event.FIGHT_NEXT, false);
        // a boxed in fight never asked the bail rules, so the warden standing on us when the last thing dies is still ours to
        // leave: a gap and a five second cooldown next to it is not a plan
        // (under the meter that is the warden alone: its flee in this tick is the dead target's, killedAt)
        if (cornered && danger(t)) return startRun(t, dangerWhy(t), Event.FIGHT_TO_RUN);
        // a cube that splits spawns its children when the body is removed, about a second after the last hit (the death animation).
        // ending the fight here hands the wheel to whatever walks next, and the children show up behind it. a short wait, then over
        if (lastSplits) {
            if (splitGoneAt < 0) splitGoneAt = t.now();
            if (t.now() - splitGoneAt <= SPLIT_WAIT_TICKS) return Event.NONE;
        }
        // an angry enderman that blinked away is not a dead one: it comes back angry and hits for 3.8 a second. the fight
        // waits for it (same clock as the split wait), and an enderman that shows up inside the wait is the same fight
        if (lastEnder) {
            if (splitGoneAt < 0) splitGoneAt = t.now();
            Foe back = endermanToFight(t);
            if (back != null) return startFight(t, back, cornered ? boxed : Why.HIT, Event.FIGHT_NEXT, cornered);
            if (t.now() - splitGoneAt <= ENDER_WAIT_TICKS) return Event.NONE;
        }
        rimChain.blow();
        return end(t, Event.FIGHT_DEAD);
    }

    // the next one of a patrol that is shooting us. nextTarget only takes what is in contact and the rest of them shoot from
    // six blocks, so that was fight over, a cooldown and arrows in the meantime. the hp line already had its say in fight().
    // cornered or boxed there is no walking over to it, those keep their own rules
    private Foe patrolNext(Tick t) {
        if (cornered || t.boxed()) return null;
        Foe best = null;
        for (Foe foe : candidates(t)) {
            if (!foe.patrol() || !foe.shooting() || foe.id() == targetId || ignored.containsKey(foe.id()) || gaveUpOn(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // a lobber that has been landing hits on us just now, from where it can see us, when the last target dies: it is the next one, ahead
    // of whatever zombie is nearest. the old order (nearest in reach first, a run for anything lobbing at low hp after) left us
    // trading blows with zombies at 11 hp while it threw from 10 blocks away. only at this moment: a live target is never dropped
    // for it. at or under the hp line it is not a fight to pick (the low hp run has it), and not bare handed
    private Foe lobberNext(Tick t) {
        // (boxed in there is no walking to it, the heavy hitter or the warden is a run and not a pick, see targetGone)
        if (!t.armed() || t.health() <= FLEE_HP || t.boxed() || anyDanger(t)) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.id() == targetId || foe.kind() != Kind.LOBBER || foe.sinceHit() > LOBBER_PICK_TICKS || !foe.sight() || foe.distance() > LOBBER_RANGE) continue;
            if (gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // how far from the corpse a split can spawn and still be the same fight. they pop out within about a block, 3 is the margin
    static final double SPLIT_RANGE = 3.0;
    // the death animation is 20 ticks, the rest is margin
    static final long SPLIT_WAIT_TICKS = 30;
    // a teleport and the walk back is a few seconds at most, three is plenty
    static final long ENDER_WAIT_TICKS = 60;

    private void noteSplit(Foe foe) {
        lastSplitType = foe.splitType();
        lastSplits = foe.splits();
        lastEnder = foe.standsAndFights();
        lastSplitX = foe.x();
        lastSplitY = foe.y();
        lastSplitZ = foe.z();
        splitGoneAt = -1;
    }

    // a slime or magma cube just died: the same kind next to the corpse is its split and the same fight. they have not hit us yet,
    // so the "must have hit us" rule of nextTarget loses them, the fight ends, and whatever walks next walks past a cube that is
    // about to bite (on a ledge, that bite is a knock into the drop)
    private Foe splitHeir(Tick t) {
        if (lastSplitType == null) return null;
        Foe best = null;
        double bestGap = Double.MAX_VALUE;
        for (Foe foe : t.foes()) {
            if (foe.id() == targetId || !lastSplitType.equals(foe.splitType()) || !foe.melee() || foe.kind() == Kind.UNTOUCHABLE
                    || foe.mustRun(t.guardHealth()) || ignored.containsKey(foe.id()) || gaveUpOn(foe, t.now())) continue;
            double gap = Math.sqrt(Math.pow(foe.x() - lastSplitX, 2) + Math.pow(foe.y() - lastSplitY, 2) + Math.pow(foe.z() - lastSplitZ, 2));
            if (gap <= SPLIT_RANGE && gap < bestGap) {
                best = foe;
                bestGap = gap;
            }
        }
        return best;
    }

    // (wither_corner_next) the next wither skeleton of a corner fight: the nearest in reach or within CORNER_RANGE, hit or not. not on a rim (a blow
    // from the pack is a fall there) and not with a shooter's hit on us lately (the corner is in its line)
    private Foe witherCornerNext(Tick t) {
        if (!witherCornerNext || t.way().rim()) return null;
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.ranged() && foe.hitUs()) return null;
            if (foe.id() == targetId || !foe.wither() || !foe.inReach() && foe.distance() > CORNER_RANGE || gaveUpOn(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    private Foe nextTarget(Tick t) {
        Foe best = null;
        if (cornered) {
            // still boxed in: whatever is touching us and has hit us (bar the one thing that is never a fight, and creepers: that
            // is the creeper step's, a fresh zombie standing next to us is not a reason to keep swinging)
            for (Foe foe : t.foes()) {
                if (foe.id() != targetId && foe.kind() != Kind.UNTOUCHABLE && !foe.creeper() && !noMelee(foe, true) && foe.hitUs() && foe.distance() <= CORNER_RANGE
                        && (best == null || foe.distance() < best.distance())) best = foe;
            }
            return best != null ? best : witherCornerNext(t);
        }
        // the next thing chewing on us, same rule as starting one. (not one we gave up on, idle sorts that out once this fight
        // is over, and not one we only run from, runReason already had its say)
        List<Foe> rest = candidates(t).stream()
                .filter(foe -> foe.id() != targetId && !ignored.containsKey(foe.id()) && !foe.mustRun(t.guardHealth()) && !gaveUpOn(foe, t.now()))
                .toList();
        return hitInContact(rest, false);
    }

    private Event startFight(Tick t, Foe foe, Why reason, Event event, boolean boxedIn) {
        // (a chain keeps the hold while its chaser lives, heldChaser lets it go; a fight from no fight has none, end cleared it)
        // a new fight with a mob we once gave up on is a clean slate with it (it hit us since, or we are boxed in with it)
        ignored.remove(foe.id());
        strikeId = -1;
        strikeFromRun = false;
        noteChase(t);
        // (a chain in a fast corner is still that corner. wiping it here left cornered on with nothing able to ever end it, and
        // took the heavy bail with it)
        fastCorner = fastCorner && event == Event.FIGHT_NEXT && boxedIn;
        if (!fastCorner) fastClearSince = -1;
        witherCorner = false;
        noRoom = false;
        outReachSince = -1;
        // (a chain on a fight keeps where it came from)
        if (event != Event.FIGHT_NEXT) {
            runLine = event == Event.RUN_TO_FIGHT;
            boxCorner = false;
        }
        if (event == Event.RUN_TO_FIGHT || event == Event.RUN_CHASED_FIGHT) {
            runLatch = true;
            latchChased = event == Event.RUN_CHASED_FIGHT;
            latchClearSince = -1;
        }
        contacted = false;
        lobberPick = false;
        meleeHeldId = -1;
        atRange = foe.kind() == Kind.LOBBER || reason == Why.PINNED;
        walling = false;
        mode = Mode.FIGHT;
        why = reason;
        targetId = foe.id();
        noteSplit(foe);
        cornered = boxedIn;
        startTick = t.now();
        bestDistance = foe.distance();
        progressAt = t.now();
        farSince = -1;
        releaseSince = -1;
        wayBoxSince = -1;
        return event;
    }

    // ---- RUN

    // a run starting now goes on from the last one (see RERUN_TICKS). a clock that went backwards (a new world) is a fresh run
    static boolean rerun(long now, long lastRunEnd, int lastRunLegs) {
        return now >= lastRunEnd && now - lastRunEnd <= RERUN_TICKS && lastRunLegs < RERUN_LEGS;
    }

    private Event startRun(Tick t, Why reason, Event event) {
        Event three = contactThree(t, reason);
        if (three != null) return three;
        // (lines only) a pack run that gives way to another run is over
        if (packGap.on()) addPackNote(packGap.end(t.now()));
        noteChase(t);
        holdId = -1;
        fleeWord = -1;
        lostSince = -1;
        walling = false;
        mode = Mode.RUN;
        why = reason;
        targetId = -1;
        cornered = false;
        // (a creeper that keeps coming back has its own measure of a run that got nowhere, from where this one starts)
        if (reason != Why.REPEAT_CREEPER && lastRunClear && rerun(t.now(), lastRunEnd, lastRunLegs)) {
            originX = lastRunX;
            originZ = lastRunZ;
            runLegs = lastRunLegs + 1;
            runDistance = Math.hypot(t.x() - originX, t.z() - originZ) + RUN_DISTANCE;
        } else {
            originX = t.x();
            originZ = t.z();
            runLegs = 1;
            runDistance = RUN_DISTANCE;
        }
        originY = t.way() == null ? 0 : t.way().y();
        startTick = t.now();
        turnStrike = 0;
        turnCover = 0;
        turnLowSaid = false;
        turnWhy = "?";
        clearSince = -1;
        shakeSince = -1;
        witherListed = -1;
        calmSince = -1;
        noSightSince = -1;
        losRun = (reason == Why.SHOT || reason == Why.LOW_HP) && t.foes().stream().anyMatch(foe -> foe.sniper() && foe.shooting())
                && t.foes().stream().noneMatch(foe -> foe.distance() <= LOW_HP_RANGE && (!foe.ranged() || foe.creeper()));
        clearRunHits();
        cornerSince = -1;
        stuckSince = -1;
        noRoomSince = -1;
        noRoom = false;
        runBest = -1;
        return event;
    }

    // (unarmed_no_corner_fight) the corner of an unarmed run: true when a wall goes up instead of the fight (the brain builds it,
    // the run holds behind it, wallHold). false is the fight: armed, the switch off, nothing to wall with, or a wall given up lately
    private boolean wallInstead(Tick t, Foe foe) {
        return wallInstead(t, foe, false);
    }

    // chased: (unarmed_no_chase_fight) the turn on a chaser the run did not shake, not a corner; the same wall, its own switch
    private boolean wallInstead(Tick t, Foe foe, boolean chased) {
        if (!(chased ? chaseWall : unarmedWall) || t.armed() || !foe.melee()) return false;
        String what = chased ? "chased too long and unarmed" : "cornered and unarmed";
        boolean failedLately = t.now() >= wallFailedAt && t.now() - wallFailedAt < WALL_RETRY_TICKS;
        if (!wallOffered || failedLately) {
            idleNote = what + ", " + (wallOffered ? "the wall given up " + (t.now() - wallFailedAt) / 20 + " s ago" : "no block")
                    + ": fighting as the last resort";
            return false;
        }
        walling = true;
        wallRound++;
        wallRounds = 1;
        wallFoeId = foe.id();
        wallSince = t.now();
        wallBuiltAt = -1;
        // (the run's own clocks start over behind the wall: the buddy stands still there by design)
        noRoomSince = -1;
        noRoom = false;
        cornerSince = -1;
        stuckSince = -1;
        clearSince = -1;
        idleNote = String.format(java.util.Locale.ROOT, "%s: a wall instead of a fight with foe #%d %.1f blocks off (hp %.1f)",
                what, foe.id(), foe.distance(), t.health());
        return true;
    }

    // (unarmed_no_corner_fight) the run held behind its wall. let go of (null: the run's own rules from this tick, and a corner
    // is the fight then) when the build failed, was not up within WALL_BUILD_TICKS, something we only run from came, or melee
    // hits got past it WALL_ROUNDS times; a hit past it before that is the next round. over as a run when nothing melee is
    // within CORNER_WATCH for RUN_CLEAR_TICKS, or WALL_HOLD_TICKS after it stood (the run ends, no fight: what cannot reach the
    // buddy is no reason for one)
    private Event wallHold(Tick t) {
        String lost = null;
        if (wallState == WallState.FAILED) lost = "the build failed";
        else if (untouchable(t)) lost = "something we only run from";
        if (lost == null && wallBuiltAt < 0 && wallState == WallState.BUILT) wallBuiltAt = t.now();
        if (lost == null && wallBuiltAt < 0 && t.now() - wallSince >= WALL_BUILD_TICKS) lost = "not up in " + WALL_BUILD_TICKS / 20 + " s";
        if (lost == null && wallBuiltAt >= 0) {
            for (Foe foe : t.foes()) {
                long at = t.now() - foe.sinceHit() - clockSkew;
                if (!foe.melee() || !foe.hitUs() || at <= wallBuiltAt + WALL_SETTLE_TICKS) continue;
                if (wallRounds >= WALL_ROUNDS) {
                    lost = "hit past it " + wallRounds + " times";
                    break;
                }
                wallRounds++;
                wallRound++;
                wallFoeId = foe.id();
                wallSince = t.now();
                wallBuiltAt = -1;
                idleNote = "cornered and unarmed: foe #" + foe.id() + " hit past the wall, round " + wallRounds;
                return Event.NONE;
            }
        }
        if (lost != null) {
            walling = false;
            wallFailedAt = t.now();
            idleNote = "cornered and unarmed: the wall given up (" + lost + "), the run's own rules again";
            return null;
        }
        double nearest = Double.POSITIVE_INFINITY;
        for (Foe foe : t.foes()) {
            if (foe.melee()) nearest = Math.min(nearest, foe.distance());
        }
        if (nearest > CORNER_WATCH) {
            if (clearSince < 0) clearSince = t.now();
            if (t.now() - clearSince >= RUN_CLEAR_TICKS) return end(t, Event.RUN_CLEAR);
        } else {
            clearSince = -1;
        }
        if (wallBuiltAt >= 0 && t.now() - wallBuiltAt >= WALL_HOLD_TICKS) return end(t, Event.RUN_CAP);
        return Event.NONE;
    }

    // a run that is not moving us with a melee foe in reach: nowhere to run, so this is the cornered fight already. the same
    // exit as the corner window below, only quicker, and it needs a gap somebody measured (see Foe.reachGap)
    private Event noRoomFight(Tick t) {
        Foe onUs = null;
        for (Foe foe : t.foes()) {
            if (foe.melee() && foe.kind() != Kind.UNTOUCHABLE && reachable(foe) && (onUs == null || foe.distance() < onUs.distance())) onUs = foe;
        }
        // (cornered_line) no melee foe in reach with a line: a bow mob in reach with one that hit us is the fight
        if (onUs == null) {
            for (Foe foe : t.foes()) {
                if (bowInReach(t, foe) && (onUs == null || foe.distance() < onUs.distance())) onUs = foe;
            }
        }
        if (onUs == null) {
            noRoomSince = -1;
            return Event.NONE;
        }
        // (not trying: paused, the count and the anchor stay where they were)
        if (!t.trying()) return Event.NONE;
        if (noRoomSince < 0 || Math.hypot(t.x() - noRoomX, t.z() - noRoomZ) >= NO_ROOM_BLOCKS) {
            noRoomSince = t.now();
            noRoomCount = 1;
            noRoomX = t.x();
            noRoomZ = t.z();
        } else {
            noRoomCount++;
        }
        if (noRoomCount < NO_ROOM_TICKS) return Event.NONE;
        // (wither_before_cube) the nearest in reach a cube: a wither skeleton in reach is the fight
        onUs = witherOverCube(t, onUs);
        // (unarmed_no_corner_fight) unarmed: a wall instead, the fight only with nothing to wall with
        if (wallInstead(t, onUs)) return Event.NONE;
        Event event = hold(startFight(t, onUs, Why.CORNERED, Event.RUN_TO_FIGHT, true), onUs);
        noRoom = true;
        return event;
    }

    // (Tuning wither_run_shake, off: 19 Dec 2026, as minecraft-critic changed it) a run that is clear goes on while a wither
    // skeleton is still after the buddy: in the foe list, which holds only what is angry and within FOE_RANGE (16), about the
    // range one follows to (26.3's Mob.FOLLOW_RANGE, 16 give or take a tenth). over once none was listed for RUN_CLEAR_TICKS, or
    // after SHAKE_CAP. the run ended with the pack 12 to 13 off and still coming, the task turned straight back into it, and a
    // second later the gap was 4 (the median of 50 such ends; 85 of 140 clear runs were hit again within the minute)
    private boolean shakes(Tick t) {
        if (Tuning.get("wither_run_shake", 0) <= 0) return false;
        if (witherListed < 0 || t.now() - witherListed >= RUN_CLEAR_TICKS) return shakeEnd(t, "none after the buddy");
        if (shakeSince < 0) {
            shakeSince = t.now();
            addPackNote(String.format(java.util.Locale.ROOT, "run shake: clear, a wither skeleton still after the buddy, running on (at most %d s)",
                    SHAKE_CAP / 20));
        }
        return t.now() - shakeSince < SHAKE_CAP || shakeEnd(t, "still followed at the cap");
    }

    private boolean shakeEnd(Tick t, String how) {
        if (shakeSince >= 0) addPackNote(String.format(java.util.Locale.ROOT, "run shake over, %s, after %.1f s", how, (t.now() - shakeSince) / 20.0));
        return false;
    }

    // the run is on its extra leg: the chasers are kept ahead of as far as they follow, and no bite is begun
    public boolean shaking() {
        return mode == Mode.RUN && shakeSince >= 0;
    }

    private Event run(Tick t) {
        // an angry enderman about turns any run into the fight: it teleports onto us, nothing outruns it. the warden still wins
        Foe ender = endermanToFight(t);
        // (a run from the warden or a heavy hitter is not ours to turn, it ends where it ends: that mob is still about once we are past 8)
        // (nor while a wither skeleton is on our floor: standing still to swat the enderman is the wait it needs to walk up and
        // hit twice, and the wither ticks are already eating the hp the fight would need)
        if (ender != null && why != Why.HEAVY && !danger(t)) {
            return startFight(t, ender, Why.CHASED, Event.RUN_CHASED_FIGHT, false);
        }
        // (unarmed_no_corner_fight) a run held behind its wall has the wall's ends, none of the run's below
        if (walling) {
            Event held = wallHold(t);
            if (held != null) return held;
        }
        // (skel_cover_over_runs) a skeleton's arrow in the run under the cover's hp line: the run ends, the buddy digs in here
        if (arrowEndsRun(t)) {
            skelNote(t, String.format(java.util.Locale.ROOT, "skeleton cover: an arrow in the run [%s] at %.1f hp, digging in where the buddy stands",
                    why, t.health()));
            return end(t, Event.RUN_TO_COVER);
        }
        // (mounted_no_run) a mounted melee mob about the run: it ends in the cover where the buddy stands
        if (!walling && mountInstead(t, why)) return end(t, Event.RUN_TO_COVER);
        // (cover_owed) the witch's cover the fight's bail could not take for being off the ground: taken on landing
        oweCoverInRun(t);
        Foe owed = coverOwed(t);
        if (owed != null) {
            coverOwedUntil = Long.MIN_VALUE;
            skelNote(t, String.format(java.util.Locale.ROOT, "cover_owed: on the ground again %d ticks into the run [%s], the cover from witch #%d "
                    + "%.1f blocks off, hp %.1f", t.now() - startTick, why, owed.id(), owed.distance(), t.health()));
            return end(t, Event.RUN_TO_COVER);
        }
        // (witch_run_cover) what kept the buddy from the strike or the cover when a witch's run began is gone: the run ends in it
        if (why == Why.LOBBER && !walling && Tuning.get("witch_run_cover", 0) > 0) {
            Event turned = witchRunTurns(t);
            if (turned != null) return turned;
        }
        // melee only things we cannot outrun: stack up right here instead of jogging (and instead of turning round on them later)
        int perchH = perchAt(t);
        if (perchH > 0) return startPerch(t, perchH, "run " + why);
        double fromOrigin = Math.hypot(t.x() - originX, t.z() - originZ);
        double nearest = Double.POSITIVE_INFINITY;
        for (Foe foe : t.foes()) {
            nearest = Math.min(nearest, foe.distance());
            if (foe.wither()) witherListed = t.now();
        }
        // (creeper_gone_run_end) the run for a creeper that keeps coming back is over once no creeper is listed (it blew, died or
        // went) while a witch is: running on in the witch's line, slower than the witch with a bite on the move, gave it harming
        // on the back until dead (mobs18 r44, 20 Dec 2026). not off the ground: afloat there is no cover to dig. idle then hands the witch's next hit to the cover again
        if (why == Why.REPEAT_CREEPER && fleeGround && Tuning.get("creeper_gone_run_end", 0) > 0 && !creeperAlive && creeperGoneWitchStays(t.foes())) {
            long nowhere = creeperRunNowhereAt;
            idleNote = "creeper_gone_run_end: the creeper is gone and a witch is not: the run for it ends";
            Event over = end(t, Event.RUN_CLEAR);
            // the creeper is gone, so this run's distance says nothing about the next one that comes back
            creeperRunNowhereAt = nowhere;
            return over;
        }
        // RUN_CLEAR and the sight count both stop short of a bow: 12 blocks is well inside SHOOTER_RANGE, and a skeleton round a
        // corner is one step from its line again. neither ending counts until it is out of range. the cap still ends the run
        boolean bowRange = inBowRange(t);
        if (wardenAfterUs(t.now())) {
            wardenRun = wardenHeight != null ? wardenHeight : Tuning.get(WardenSpot.BOOM_SWITCH, 0) > 0;
            wardenDig = Tuning.get(WardenSpot.DIG_SWITCH, 0) > 0;
        }
        // clear means nothing angry within RUN_CLEAR. the clock is on whether or not we are far enough yet, so the moment
        // we are far enough the answer is already in
        // (zp_pack_seen) nor with an angry zombified piglin on its way within it that has not hit us yet
        if (Math.min(nearest, piglinsNearest) <= RUN_CLEAR || bowRange || wardenAbout()) {
            clearSince = -1;
        } else if (clearSince < 0) {
            clearSince = t.now();
        }
        // (wither_run_shake) the extra leg into the run's cap ends as the clear it was
        if (t.now() - startTick >= RUN_CAP) return shaking() && clearSince >= 0 ? end(t, Event.RUN_CLEAR) : capped(t);
        // (risk_flee) the meter's run is over once the meter has been under cover (calm or fight) for RUN_CLEAR_TICKS: the flee
        // search took us where the field is calm, however far that was. on ground the field prices calm it is over after
        // as long whatever the meter says: there is nowhere calmer to go, and standing there as a "run" helps nothing
        boolean meterRun = why == Why.DANGER && meter != null;
        if (meterRun) {
            boolean under = meter == DangerMeter.Level.CALM || meter == DangerMeter.Level.FIGHT;
            if (under || calmHere) {
                if (calmSince < 0) calmSince = t.now();
                if (t.now() - calmSince >= RUN_CLEAR_TICKS) {
                    if (!under) {
                        blindUntil = t.now() + BLIND_TICKS;
                        idleNote = "the run ended on ground the mob field prices calm with the meter still at " + meter.word()
                                + ": no run for the danger meter for " + BLIND_TICKS / 20 + " s";
                    }
                    return end(t, Event.RUN_CLEAR);
                }
            } else {
                calmSince = -1;
            }
        } else if (losRun) {
            // the line is the whole point: out of sight is out of range, however few blocks that took
            boolean seen = t.foes().stream().anyMatch(foe -> foe.ranged() && !foe.creeper() && foe.sight());
            if (seen || bowRange) {
                noSightSince = -1;
            } else if (noSightSince < 0) {
                noSightSince = t.now();
            } else if (t.now() - noSightSince >= LOS_CLEAR_TICKS) {
                return end(t, Event.RUN_CLEAR);
            }
        } else if ((fromOrigin >= runDistance || wardenRun) && clearSince >= 0 && t.now() - clearSince >= RUN_CLEAR_TICKS && !shakes(t)) {
            return end(t, Event.RUN_CLEAR);
        }

        // running is not shaking it: it keeps landing hits, in contact or not. armed, that is a fight (the same boxed in fight
        // as the cap's, so it finishes this target and cannot flip back to a run on the next tick). unarmed, a punch is still
        // not a fight, the run goes on and the corner and cap rules decide
        boolean holds = creeperHolds(t);
        Event hitThrough = holds ? Event.NONE : hitThrough(t);
        if (hitThrough != Event.NONE) return hitThrough;

        Event cramped = holds ? Event.NONE : noRoomFight(t);
        if (cramped != Event.NONE) return cramped;

        Event priced = holds || meterRun ? Event.NONE : packNoWay(t);
        if (priced != Event.NONE) return priced;

        Event lost = holds || !meterRun ? Event.NONE : fleeLost(t);
        if (lost != Event.NONE) return lost;

        // (not the meter's run: the flee search prices the mobs on the way, and a way back past the origin can be its cheapest)
        Event turned = holds || meterRun ? Event.NONE : turnedBack(t, fromOrigin);
        if (turned != Event.NONE) return turned;

        if (nearest > CORNER_WATCH) {
            cornerSince = -1;
            return stuck(t);
        }
        // something is close, the corner window below is the one that counts and this one starts over when it leaves
        stuckSince = -1;
        if (cornerSince < 0 || Math.hypot(t.x() - cornerX, t.z() - cornerZ) >= CORNER_PROGRESS || wardenDig && Math.abs(t.way().y() - cornerY) >= CORNER_PROGRESS) {
            cornerY = t.way().y();
            cornerSince = t.now();
            cornerX = t.x();
            cornerZ = t.z();
            return Event.NONE;
        }
        // on the spot for three seconds with something on top of us, or six with something anywhere within the watch range
        long stuck = t.now() - cornerSince;
        if (stuck < CORNER_TICKS || (nearest > CORNER_RANGE && stuck < CORNER_FAR_TICKS)) return Event.NONE;
        // nowhere to go and it is close: armed or not, hurt or not, this is a fight. never a creeper (the creeper step's). on top
        // of us anything else will do, further out only something we could walk up to and hit and have not given up on (a skeleton across water that
        // stalled a fight would be picked again every six seconds, with a run in between, for as long as we stood there).
        // the warden is the exception to "anything will do": never a fight in any state, boxed in or not
        Foe closest = null;
        for (Foe foe : t.foes()) {
            if (holds) break;
            // (witch_melee_reach: a witch within reach is the corner's pick too, in any hand)
            if (foe.distance() > CORNER_WATCH || foe.kind() == Kind.UNTOUCHABLE || noMelee(foe, true)) continue;
            if (foe.creeper() || (foe.distance() > CORNER_RANGE && ignored.containsKey(foe.id()))) continue;
            if (closest == null || foe.distance() < closest.distance()) closest = foe;
        }
        // nobody worth a fight: the run goes on, the cap or the mob settles it
        if (closest == null) return Event.NONE;
        // (unarmed_no_corner_fight) unarmed: a wall instead, the fight only with nothing to wall with
        if (wallInstead(t, closest)) return Event.NONE;
        return hold(startFight(t, closest, Why.CORNERED, Event.RUN_TO_FIGHT, true), closest);
    }

    // (Tuning run_turn_fight, on by default, route jar 3) a run that has come back RUN_TURN_BACK toward its origin from the
    // farthest it got, with a melee foe still within LOW_HP_RANGE, is a fight with that foe: the way on was gone and the run
    // was taking the buddy back past what it ran from. route jar 2 run 1 ran 57 blocks west from three wither skeletons,
    // turned back east with one on its heels, took two hits of 4.5 and ran on toward a blaze; the attempts 214, 215 and 220
    // the same. a path round an obstacle doubles back a few blocks, so 8, about a chaser's reach and two seconds of its walk
    static final double RUN_TURN_BACK = 8;

    private Event turnedBack(Tick t, double fromOrigin) {
        runBest = Math.max(runBest, fromOrigin);
        if (runBest - fromOrigin < RUN_TURN_BACK || Tuning.get("run_turn_fight", 0) <= 0) return Event.NONE;
        Foe chaser = chaser(t);
        if (chaser == null || !chaser.melee()) return Event.NONE;
        // (unarmed_no_chase_fight) unarmed: a wall instead, the fight only with nothing to wall with
        if (wallInstead(t, chaser, true)) return Event.NONE;
        return startFight(t, chaser, Why.CHASED, Event.RUN_CHASED_FIGHT, true);
    }

    private static boolean inBowRange(Tick t) {
        for (Foe foe : t.foes()) {
            if (foe.bow() && foe.distance() <= CombatRules.SHOOTER_RANGE) return true;
        }
        return false;
    }

    // the cap with nothing on us is just the end of a run. chased with something still inside 8, ending it only meant a fresh
    // run with a fresh origin on the very next tick, forever. so turn around and fight, unless we are under the flee line:
    // there the fresh origin is the point, a new run of the same kind instead of a fight we would lose
    private Event capped(Tick t) {
        // a melee chaser within 8 at the cap perches whatever chased() says: ending here is a run with a fresh origin, turning is a plain fight
        int perchH = perchAt(t);
        if (perchH > 0) return startPerch(t, perchH, "run cap");
        if (!chased(t)) return end(t, Event.RUN_CAP);
        Foe chaser = chaser(t);
        // (with the meter deciding: under flee the chaser is fought. at flee a melee chaser on us, in contact or one that hit us
        // on this run, is fought too, armed: the run did not shake it and the next would not. with nobody on us the run ends
        // and the next one starts on the same step. either way a melee chaser fought is held, holdId)
        if (meter != null) {
            if (chaser == null || untouchable(t) || creeperHolds(t)) return end(t, Event.RUN_CAP);
            if (danger(t)) {
                countRunHits(t);
                Foe on = t.armed() ? hitPick(t) : null;
                if (on == null) return end(t, Event.RUN_CAP);
                return hold(startFight(t, on, Why.CHASED, Event.RUN_CHASED_FIGHT, true), on);
            }
            // (unarmed_no_chase_fight) unarmed: a wall instead, the fight only with nothing to wall with
            if (wallInstead(t, chaser, true)) return Event.NONE;
            return hold(startFight(t, chaser, Why.CHASED, Event.RUN_CHASED_FIGHT, true), chaser);
        }
        // nobody to turn on: the warden (danger starts the next run on the same step), or only a creeper at range or mobs we
        // gave up on (the run just ends, the cooldown waits for one of them to get on us or hit us)
        // and with danger about a fight would only bail again on the next step, so it is the next run straight away
        if (chaser == null || anyDanger(t) || creeperHolds(t)) return end(t, Event.RUN_CAP);
        if (lowChase(t) && !t.boxed() && fastTarget(t) == null) {
            // (one_melee_fight) the one plain melee mob on the buddy at the cap, the hp at its line: turned on, not a new run
            Foe one = meleeHold(t);
            if (one == null) return startRun(t, Why.LOW_HP, Event.RUN_START);
            idleNote = meleeHoldNote(t, one, "on the buddy at the run's cap, turning on it");
            chaser = one;
        }
        // (unarmed_no_chase_fight) unarmed: a wall instead, the fight only with nothing to wall with
        if (wallInstead(t, chaser, true)) return Event.NONE;
        return startFight(t, chaser, Why.CHASED, Event.RUN_CHASED_FIGHT, true);
    }

    // (creeper_alive_run; E1223-1503.1) a living creeper within CREEPER_ALIVE_RANGE, in the foe list or not: one the reach check calls
    // stalled, as a run leaves it behind, drops out of the list, and the run ended with it 11 blocks back; it was at the buddy's
    // side 4 s later, in the middle of the strike at the witch (realfort-hekseten9b-proef r3, 20 to 0.0 hp)
    public static final double CREEPER_ALIVE_RANGE = 12;
    private boolean creeperAlive;

    public void creeperAlive(boolean alive) {
        creeperAlive = alive;
    }

    // (creeper_gone_run_end) no creeper in the foe list (angry and within 16) and a witch in it
    static boolean creeperGoneWitchStays(List<Foe> foes) {
        boolean witch = false;
        for (Foe foe : foes) {
            if (foe.creeper()) return false;
            witch |= foe.kind() == Kind.LOBBER;
        }
        return witch;
    }

    // a run that exists because the creeper step kept going round stays a run while that creeper is still within 8: turning on
    // the zombie walks us straight back to it, which is the loop the run was started for
    private boolean creeperHolds(Tick t) {
        if (why != Why.REPEAT_CREEPER) return false;
        for (Foe foe : t.foes()) {
            if (foe.creeper() && foe.distance() <= LOW_HP_RANGE) return true;
        }
        return false;
    }

    // RUN_HITS hits after the grace and the run is not working. armed with nothing we only run from about, turn on it (boxed
    // in rules). no pick this tick keeps the count, the next tick asks again
    private Event hitThrough(Tick t) {
        countRunHits(t);
        // (with the meter deciding, its flee does not hold the turn back: the hits say the run is not shaking the chaser, and
        // the meter's flee is the run it hits through. the warden still does. the fight then holds, whatever the meter reads:
        // holdId)
        if (runHits < RUN_HITS || !t.armed() || (meter == null ? danger(t) : untouchable(t))) return Event.NONE;
        // hurt, turning round is the fight that ends us. the run keeps going, boxed in the corner rules still fight
        // (the worst hit of the chase counts, not just the last two seconds of them; with the meter deciding there is no such
        // line: the fight holds)
        // (one_melee_fight: not when it is the one plain melee mob on the buddy and the hp holds its line)
        Foe one = meter == null && lowChase(t) ? meleeHold(t) : null;
        if (meter == null && lowChase(t) && one == null) return Event.NONE;
        if (one != null) idleNote = meleeHoldNote(t, one, "it hit through the run, turning on it");
        Foe pick = one != null ? one : hitPick(t);
        if (pick == null) return Event.NONE;
        return hold(startFight(t, pick, Why.CHASED, Event.RUN_CHASED_FIGHT, true), pick);
    }

    // (risk_flee) a run turned into a fight on this mob because the run did not shake it: with the meter deciding and a melee
    // mob, the fight holds while it lives within LOW_HP_RANGE (holdId)
    private Event hold(Event event, Foe foe) {
        return hold(event, foe, LOW_HP_RANGE);
    }

    // range: how far off the held chaser may be and still hold the fight
    private Event hold(Event event, Foe foe, double range) {
        if (meter != null && foe.melee() && foe.kind() != Kind.UNTOUCHABLE) {
            holdId = foe.id();
            holdRange = range;
        }
        return event;
    }

    // (Tuning wither_run_turn, off, under test) the run from a wither skeleton pack whose own path is expected to cost the hp left,
    // with one of them in contact, is no way out: the corner fight, the shield up, in its place. over 60 hours of logs such a run
    // was hit 8 times of 8, 2.4 blows in six seconds, 3 dead within twenty; with a free path 28% were hit (17 Dec 2026)
    // 2 (the critic's change, 17 Dec 2026): the run from exactly three with one in contact does not begin at all (contactThree).
    // over 60 hours of logs 14 such runs lost 5 within a minute, 14 from two lost 1: two stay a run, four or more too
    private int witherRunTurn;
    // (2) how far off the three are counted, and the hp it takes to fight three
    static final double THREE_RANGE = 6;
    static final float THREE_HP = 16;
    private double packAhead = Double.NaN;
    private double packHp = Double.NaN;

    // ahead: the hp the run's own path is expected to cost, NaN for no word
    public void packWay(int rule, double ahead, double hp) {
        witherRunTurn = rule;
        packAhead = ahead;
        packHp = hp;
    }

    // (wither_run_turn 2) in place of a run from a pack (startRun): the corner fight with the nearest of exactly three, decided
    // before the run's first tick so the shield stays up. null for the run. a corner fight under way is not begun again
    private Event contactThree(Tick t, Why reason) {
        if (witherRunTurn < 2 || reason != Why.HEAVY && reason != Why.CROWD || meter != null || !t.armed() || t.way().rim() || untouchable(t)
                || t.health() < THREE_HP || mode == Mode.FIGHT && why == Why.CORNERED) return null;
        Foe pick = null;
        int three = 0;
        for (Foe foe : t.foes()) {
            if (foe.ranged() && foe.hitUs()) return null;
            if (!foe.wither() || foe.distance() > THREE_RANGE || Math.abs(foe.y()) > 4) continue;
            three++;
            if (!gaveUpOn(foe, t.now()) && (pick == null || foe.distance() < pick.distance())) pick = foe;
        }
        if (three != 3 || pick == null || pick.distance() > CORNER_RANGE) return null;
        idleNote = String.format(java.util.Locale.ROOT, "wither_run_turn: three wither skeletons within %.0f at %.1f hp, the nearest %.1f blocks off: no run [%s], the corner fight",
                THREE_RANGE, t.health(), pick.distance(), reason);
        Event event = startFight(t, pick, Why.CORNERED, Event.RUN_TO_FIGHT, true);
        noRoom = true;
        return event;
    }

    private Event packNoWay(Tick t) {
        if (witherRunTurn != 1 || why != Why.HEAVY && why != Why.CROWD || meter != null || !(packAhead >= packHp) || !t.armed() || t.way().rim() || untouchable(t)
                || t.now() - startTick > PACK_WAY_TICKS) return Event.NONE;
        Foe pick = null;
        for (Foe foe : t.foes()) {
            if (foe.ranged() && foe.hitUs()) return Event.NONE;
            if (!foe.wither() || foe.distance() > CORNER_RANGE || gaveUpOn(foe, t.now())) continue;
            if (pick == null || foe.distance() < pick.distance()) pick = foe;
        }
        if (pick == null) return Event.NONE;
        idleNote = String.format(java.util.Locale.ROOT, "wither_run_turn: the run's own path is expected to cost %.1f hp at %.1f hp, turning on the wither skeleton %.1f blocks off",
                packAhead, packHp, pick.distance());
        Event event = hold(startFight(t, pick, Why.CORNERED, Event.RUN_TO_FIGHT, true), pick);
        noRoom = true;
        return event;
    }

    // (S137, the repair after smoke8, Tuning risk_flee_lost, on under risk_flee) the meter's run whose own flee path has been
    // expected to cost the hp left for NO_WAY_TICKS has no way out to walk: armed, it turns on the closest melee mob within
    // NO_WAY_RANGE now and holds that fight while the mob lives within that range. smoke8 r4: a flee from two wither skeletons
    // walked a bridge to its end and back past them, its paths priced 15 to 52 hp at 9.6 hp, and turned to fight only at the
    // run's cap, at 2.1 hp
    private Event fleeLost(Tick t) {
        if (fleeWord != 1) lostSince = -1;
        else if (lostSince < 0 || t.now() < lostSince) lostSince = t.now();
        if (!lostOn() || lostSince < 0 || t.now() - lostSince < NO_WAY_TICKS || !t.armed() || untouchable(t)) return Event.NONE;
        Foe pick = null;
        for (Foe foe : t.foes()) {
            if (!foe.melee() || foe.creeper() || foe.kind() == Kind.UNTOUCHABLE || foe.distance() > NO_WAY_RANGE) continue;
            if (foe.mustRun(t.guardHealth()) || gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (pick == null || foe.distance() < pick.distance()) pick = foe;
        }
        if (pick == null) return Event.NONE;
        idleNote = String.format(java.util.Locale.ROOT, "the flee's own path is expected to cost %.1f hp at %.1f hp: no way out, turning on foe #%d %.1f blocks off",
                fleeAhead, fleeHpLeft, pick.id(), pick.distance());
        return hold(startFight(t, pick, Why.CHASED, Event.RUN_CHASED_FIGHT, true), pick, NO_WAY_RANGE);
    }

    // the closest melee mob within CORNER_RANGE that is not the target, never the warden, a creeper or one given up on
    private Foe meleeInContact(Tick t) {
        Foe best = null;
        for (Foe foe : t.foes()) {
            if (foe.id() == targetId || !foe.melee() || foe.kind() == Kind.UNTOUCHABLE || foe.distance() > CORNER_RANGE) continue;
            if (gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (best == null || foe.distance() < best.distance()) best = foe;
        }
        return best;
    }

    // the chaser the fight holds for, alive within LOW_HP_RANGE (the target or one of the foes); null, and the hold let go,
    // once it is dead, gone or farther
    private Foe heldChaser(Tick t) {
        if (holdId < 0) return null;
        if (t.target() != null && t.target().id() == holdId && t.target().distance() <= holdRange) return t.target();
        for (Foe foe : t.foes()) {
            if (foe.id() == holdId && foe.distance() <= holdRange) return foe;
        }
        holdId = -1;
        return null;
    }

    // a hit counts wherever the hitter is within SWARM_RANGE, not just in contact: the tick we hear about a hit is the tick it
    // knocked us back, so the mob that did it is three or four blocks off by then. never one we only run from (the warden is
    // in there), never one we gave up on and that has not hit us since
    private void countRunHits(Tick t) {
        for (Foe foe : t.foes()) {
            if (!foe.hitUs() || !foe.melee() || foe.distance() > CombatRules.SWARM_RANGE) continue;
            if (foe.mustRun(t.guardHealth()) || stillIgnored(foe, t.now())) continue;
            long at = t.now() - foe.sinceHit() - clockSkew;
            if (at <= startTick + RUN_HIT_GRACE) continue;
            Long counted = runHitAt.get(foe.id());
            if (counted != null && at <= counted) continue;
            runHitAt.put(foe.id(), at);
            runHits++;
        }
    }

    // who the hits turn us on: the closest melee foe in contact, else the closest one that landed a counted hit this run and is
    // still within 8. same "never one we only run from, no creeper, nothing we gave up on" as chaser()
    // (Tuning hit_pick_cube_hitter, a fault fix of 16 Dec 2026, on; the critic's change) a cube in contact is the pick only when
    // it landed a counted hit itself: the turn is on the mob the run is not shaking, and a cube that never hit is not it. a run
    // from three wither skeletons took their two blows, opened a gap of 6 and turned on a magma cube in its lane that had not
    // hit, 2 s on a rim stair while the skeletons closed from 10 m to 2, and the second run died under Wither (realfort-t2f
    // r93, 15 Dec 2026, look 273). any other foe in contact stays the pick: a fresh wither skeleton there gets no back
    private boolean hitPickCubeHitter;

    public void hitPickCubeHitter(boolean on) {
        hitPickCubeHitter = on;
    }

    static boolean contactPick(boolean ruleOn, boolean cube, boolean landedHit) {
        return !ruleOn || !cube || landedHit;
    }

    private Foe hitPick(Tick t) {
        Foe onUs = null;
        Foe hitter = null;
        for (Foe foe : t.foes()) {
            if (!foe.melee() || foe.mustRun(t.guardHealth()) || gaveUpOn(foe, t.now()) || stillIgnored(foe, t.now())) continue;
            if (foe.distance() <= CONTACT && (onUs == null || foe.distance() < onUs.distance())
                    && contactPick(hitPickCubeHitter, foe.splitType() != null, runHitAt.containsKey(foe.id()))) onUs = foe;
            if (foe.distance() <= LOW_HP_RANGE && runHitAt.containsKey(foe.id()) && (hitter == null || foe.distance() < hitter.distance())) {
                hitter = foe;
            }
        }
        return onUs != null ? onUs : hitter;
    }

    private void clearRunHits() {
        runHits = 0;
        runHitAt.clear();
    }

    // still on our heels at the cap: hurt with something near, or a crowd that is still on us
    private boolean chased(Tick t) {
        // (with the meter deciding: anything still within 8)
        if (meter != null) return t.foes().stream().anyMatch(foe -> foe.distance() <= LOW_HP_RANGE);
        if (crowded(t.health(), t.foes(), false)) return true;
        if (!lowChase(t)) return false;
        for (Foe foe : t.foes()) {
            if (foe.distance() <= LOW_HP_RANGE) return true;
        }
        return false;
    }

    // who to turn around on: the closest one on top of us or that hit us from inside 8, else the closest inside 8 we could
    // walk up to and hit (same "no creeper, nothing we gave up on" as the corner pick). never the warden
    private Foe chaser(Tick t) {
        Foe onUs = null;
        Foe near = null;
        for (Foe foe : t.foes()) {
            if (foe.distance() > LOW_HP_RANGE || foe.kind() == Kind.UNTOUCHABLE) continue;
            // (a lobber or sniper we could not reach is not who the run turns round on)
            if (gaveUpOn(foe, t.now())) continue;
            if (!foe.creeper() && (foe.distance() <= CONTACT || foe.hitUs()) && (onUs == null || foe.distance() < onUs.distance())) onUs = foe;
            if (!foe.creeper() && !ignored.containsKey(foe.id()) && (near == null || foe.distance() < near.distance())) near = foe;
        }
        return onUs != null ? onUs : near;
    }

    // nothing angry within CORNER_WATCH and no ground gained for RUN_STUCK_TICKS: the pathfinder has nowhere to take us (a lava
    // lake, the edge of the loaded world, an island)
    private Event stuck(Tick t) {
        if (stuckSince < 0 || Math.hypot(t.x() - stuckX, t.z() - stuckZ) >= CORNER_PROGRESS || wardenDig && Math.abs(t.way().y() - stuckY) >= CORNER_PROGRESS) {
            stuckY = t.way().y();
            stuckSince = t.now();
            stuckX = t.x();
            stuckZ = t.z();
            return Event.NONE;
        }
        // (wither_run_shake: on the extra leg the run was clear already, and it is over as that)
        return t.now() - stuckSince >= RUN_STUCK_TICKS ? end(t, shaking() ? Event.RUN_CLEAR : Event.RUN_STUCK) : Event.NONE;
    }

    // ---- the end of anything

    private Event end(Tick t, Event event) {
        // a run from a creeper that keeps coming back that got nowhere: the next time it comes back it is fought (below, idle)
        if (mode == Mode.RUN && why == Why.REPEAT_CREEPER && Math.hypot(t.x() - originX, t.z() - originZ) < CREEPER_RUN_NOWHERE) {
            creeperRunNowhereAt = t.now();
        }
        if (mode == Mode.RUN && why == Why.HEAVY) {
            boolean nowhere = event == Event.RUN_CAP && Math.hypot(t.x() - originX, t.z() - originZ) < WARDEN_NOWHERE
                    && !(wardenDig && Math.abs(t.way().y() - originY) >= WARDEN_NOWHERE);
            wardenCaps = nowhere ? wardenCaps + 1 : 0;
            if (wardenCaps >= 2) {
                wardenCaps = 0;
                wardenRestUntil = t.now() + WARDEN_REST;
            }
        }
        wardenRun = false;
        wardenDig = false;
        if (mode == Mode.RUN) {
            lastRunX = originX;
            lastRunZ = originZ;
            lastRunLegs = runLegs;
            lastRunEnd = t.now();
            lastRunClear = event == Event.RUN_CLEAR;
            lastRunWhy = why;
        }
        // (mode is still the one that is ending)
        recover.ended(t.now(), mode == Mode.FIGHT && runLine ? Mode.RUN : mode, t.health(), t.body());
        runLine = false;
        holdId = -1;
        boxCorner = false;
        fastCorner = false;
        witherCorner = false;
        mode = Mode.NONE;
        why = Why.NONE;
        targetId = -1;
        cornered = false;
        farSince = -1;
        releaseSince = -1;
        clearSince = -1;
        calmSince = -1;
        clearRunHits();
        cornerSince = -1;
        stuckSince = -1;
        losRun = false;
        walling = false;
        cooldownUntil = t.now() + COOLDOWN;
        return event;
    }
}
