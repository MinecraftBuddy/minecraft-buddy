package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// (the buddy's fork, Tuning fish_swim, on: 17 Dec 2026) salmon and cod hunted by a swim of the buddy's own (FishHuntTask). the walk
// to a fish is Baritone's, which goes into no cell with water over it: an order of 16 salmon took 5 in 90 s from a shore and 3 in
// the 30 minutes after, with 323 searches that found no path and 76 bans of 2 minutes (realfort-nooit run 7). the rules here are
// plain numbers: which fish, when to let one go, when to breathe, when to move on to other water
public final class FishSwim {

    public static final String SWITCH = "fish_swim";
    // a fish this near is swum at; not deeper under the surface than this (8 down is 2 s and back)
    public static final double RANGE = 16;
    public static final int DEPTH = 8;
    // one further off, known to the client, is first swum up to over the surface
    public static final double APPROACH = 64;
    // a drop of the ordered kind in the water within this is swum through before the next fish
    public static final double DROP_RANGE = 10;
    // up at the first, down again only from the second (of 300): WorldSurvivalChain's own line at 120 has no second one, so a hunt
    // without its own went down again after a breath or two
    public static final int AIR_UP = 150;
    public static final int AIR_DOWN = 280;
    // a fish is let go when no block nearer in the first, or after the second; left alone for the third
    public static final long STALL_TICKS = 60;
    public static final long FISH_TICKS = 200;
    public static final long SKIP_TICKS = 400;
    // this many let go in a row, or none to swim at for IDLE_TICKS: on to other water HOP_NEAR to HOP_FAR off, HOP_APART from every
    // place hunted. fish come back 24 to 64 from the buddy, so water just left fills again behind it
    public static final int MISSES = 3;
    public static final long IDLE_TICKS = 100;
    public static final int HOP_NEAR = 48;
    public static final int HOP_FAR = 64;
    public static final double HOP_APART = 40;
    // the first water is looked for this often, in the chunks this far round
    public static final long SEEK_TICKS = 100;
    public static final int SEEK_CHUNKS = 12;
    // out of the water with a drowned with a trident within this, or with DROWNED_PACK of any: to land away from them, and no hunt
    // within SHUN of the place for SHUN_TICKS. with the swim alone stopped the walk after the fish went on in the same water for
    // 90 s under 14 tridents, the shield up, and died (realfort-vis-proef run 4). a
    // plain one is the fight's: in diamond its blow took 0.7, and with one in sight nearly all day in a river the swim stood
    // still for three of its first four minutes (realfort-vis-proef run 1)
    public static final double DROWNED = 24;
    // ashore or on the way to other water only within this: a trident is thrown from 10. with 24 there too the buddy stood on the
    // bank 22 blocks from the drowned for 75 s, still going away from it (realfort-vis4-proef run 1)
    public static final double DROWNED_ASHORE = 14;
    // (fish_leave_land) a leaving ends only this far off: with one about DROWNED off it began and ended each two seconds, eighteen
    // new picks and eleven dashes on one way ashore (realfort-zeeland-proef run 5)
    public static final double LEFT = 30;
    public static final int DROWNED_PACK = 3;
    public static final double SHUN = 40;
    public static final long SHUN_TICKS = 4800;
    // the land looked for in rings out to here, anew this often as the drowned move
    public static final int LEAVE_FAR = 64;
    public static final long LEAVE_TICKS = 60;
    // water further off is taken too, out at sea with no land about, as if this much further
    public static final double LEAVE_WET = 30;
    // (fish_leave_land) with a trident about: land whose straight way passes each of them at PASS or more, or no nearer than it is
    // now, is kept for LATCH_TICKS at most, and swum to by hand from as far as the air lasts
    // (7: at 8 a shore 40 off passed at just under it lost to one 65 off)
    public static final double PASS = 7;
    public static final long LATCH_TICKS = 600;
    public static final double DASH = 56;
    // a fish has 3 hp: a sword charged this far kills it, and waiting for more lets it swim off
    public static final float CHARGE = 0.6f;

    // a squid has 10 hp and takes two blows of an iron or diamond sword at this charge, ten ticks apart: a blow sooner than that falls
    // within its hurt time and does nothing
    public static final float CHARGE_SQUID = 0.8f;
    // it bolts from the first blow, up to 15 blocks: from then on it is the one swum after, this long without gain, this long in all,
    // from this far and this deep
    public static final long HURT_STALL_TICKS = 100;
    public static final long HURT_TICKS = 300;
    public static final double HURT_RANGE = 24;
    public static final int HURT_DEPTH = 12;
    public static final int HURT_AIR = 200;

    private FishSwim() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    public static boolean squid() {
        return Tuning.get("squid_swim", 0) > 0;
    }

    // how deep under the surface one is swum after: the one hurt deeper, with the air for it
    public static int depth(boolean hurt, int air) {
        return hurt && air > HURT_AIR ? HURT_DEPTH : DEPTH;
    }

    // how far off a drowned counts: swimming after the fish, or ashore and under way
    public static double drownedRange(boolean swimming) {
        return swimming ? DROWNED : DROWNED_ASHORE;
    }

    // (Tuning fish_leave_far, a fault fix of 24 Dec 2026, on) leaving ends at DROWNED on land too: it ended at DROWNED_ASHORE, and
    // there the walk on to other water and the leaving took turns each second, in its line for 13 s (drietand2.B run 4)
    public static double drownedRange(boolean swimming, boolean leaving) {
        if (leaving && leaveLand()) return LEFT;
        return leaving && leaveFar() ? DROWNED : drownedRange(swimming);
    }

    public static boolean leaveFar() {
        return Tuning.get("fish_leave_far", 0) > 0;
    }

    // (Tuning fish_leave_land, 24 Dec 2026, on) from a trident drowned to the land with a clear way, whatever water is nearer: water 8
    // off beat the shore 37 off, again each 3 s, out to 59 from land and dead there (realfort-oeverdraai-proef run 6). and in the
    // water it counts from DROWNED on the way to other water too, which never leads past one
    public static boolean leaveLand() {
        return Tuning.get("fish_leave_land", 0) > 0;
    }

    // the straight way from px, pz to x, z keeps PASS from each of these (x, z pairs), or comes no nearer to it than now
    public static boolean wayClear(double px, double pz, double x, double z, List<double[]> tridents) {
        double way = Math.hypot(x - px, z - pz);
        for (double[] d : tridents) {
            double along = way < 0.1 ? 0 : Math.max(0, Math.min(1, ((d[0] - px) * (x - px) + (d[1] - pz) * (z - pz)) / (way * way)));
            double pass = Math.hypot(px + (x - px) * along - d[0], pz + (z - pz) * along - d[1]);
            if (pass < Math.min(PASS, Math.hypot(px - d[0], pz - d[1]) - 0.5)) return false;
        }
        return true;
    }

    // too dangerous to swim here: the drowned within drownedRange, and those of them with a trident
    public static boolean unsafe(int drowned, int tridents) {
        return tridents > 0 || drowned >= DROWNED_PACK;
    }

    // how good a way out of the water to x, z is, from px, pz (the least is the best): the way, dearer the nearer its end and the
    // way itself come to a drowned (x, z pairs)
    public static double leaveCost(double px, double pz, double x, double z, List<double[]> drowned) {
        double way = Math.hypot(x - px, z - pz), cost = way;
        for (double[] d : drowned) {
            double end = Math.hypot(x - d[0], z - d[1]), here = Math.hypot(px - d[0], pz - d[1]);
            double along = way < 0.1 ? 0 : Math.max(0, Math.min(1, ((d[0] - px) * (x - px) + (d[1] - pz) * (z - pz)) / (way * way)));
            double pass = Math.hypot(px + (x - px) * along - d[0], pz + (z - pz) * along - d[1]);
            cost += 2 * Math.max(0, DROWNED + 2 - end) + 2 * Math.max(0, Math.min(here, 10) - pass);
        }
        return cost;
    }

    // the time for a walk and swim this far: half a minute and the way at under two blocks a second
    public static long walkTicks(double blocks) {
        return 600 + Math.round(blocks * 12);
    }

    // (Tuning fish_hop_height, a fault fix of 25 Dec 2026, on) feet this far under a water's top are in a cave below it and not at the
    // water. told by x and z alone, a squid hunt begun at y 33 arrived some thirty times in the caves under a river, 33 minutes
    // long (realfort-lichtgrijs3 run 1)
    public static final int UNDER = 8;

    public static boolean under(int feetY, int topY) {
        return Tuning.get("fish_hop_height", 0) > 0 && under(true, feetY, topY);
    }

    static boolean under(boolean on, int feetY, int topY) {
        return on && feetY < topY - UNDER;
    }

    // the time for the way up from there on top of walkTicks: two seconds a block, dug
    public static long climbTicks(int feetY, int topY) {
        return climbTicks(under(feetY, topY), feetY, topY);
    }

    static long climbTicks(boolean on, int feetY, int topY) {
        return under(on, feetY, topY) ? (topY - feetY) * 40L : 0;
    }

    // up for air now: from AIR_UP on until AIR_DOWN is back
    public static boolean rising(boolean was, int air) {
        return air < (was ? AIR_DOWN : AIR_UP);
    }

    // the fish chased and how it goes: best is the nearest the buddy got, bestAt when it last came a block nearer
    public static final class Chase {
        public final int id;
        private final long since;
        private double best;
        private long bestAt;
        private final long stall;
        private final long total;

        public Chase(int id, double distance, long now) {
            this(id, distance, now, false);
        }

        // hurt: one that bolted from a blow gets longer
        public Chase(int id, double distance, long now, boolean hurt) {
            this.id = id;
            stall = hurt ? HURT_STALL_TICKS : STALL_TICKS;
            total = hurt ? HURT_TICKS : FISH_TICKS;
            since = bestAt = now;
            best = distance;
        }

        // true when this one is let go
        public boolean lost(double distance, long now) {
            if (distance <= best - 1) {
                best = distance;
                bestAt = now;
            }
            return now - bestAt >= stall || now - since >= total;
        }

        public long ticks(long now) {
            return now - since;
        }
    }

    // the fish let go lately and the misses in a row
    public static final class Tally {
        private final Map<Integer, Long> skip = new HashMap<>();
        private int misses;
        private long sawAt = Long.MIN_VALUE / 2;

        public boolean skips(int id, long now) {
            Long at = skip.get(id);
            return at != null && now - at < SKIP_TICKS;
        }

        public void missed(int id, long now) {
            skip.values().removeIf(at -> now - at >= SKIP_TICKS);
            skip.put(id, now);
            misses++;
        }

        public void caught() {
            misses = 0;
        }

        // this water is left for good: on to other water at once
        public void left() {
            misses = MISSES;
        }

        // a fish to swim at (or a drop) is there this tick
        public void saw(long now) {
            sawAt = now;
        }

        public boolean moveOn(long now) {
            return misses >= MISSES || now - sawAt >= IDLE_TICKS;
        }

        // at new water: the count and the idle clock begin again
        public void arrived(long now) {
            misses = 0;
            sawAt = now;
        }
    }

    // the best of these waters to hunt next (x, z pairs, none nearer than HOP_APART to one hunted): the furthest from all of them
    // within the hop, so the hunt goes along the river and not to and fro. null with none
    public static int[] next(List<int[]> waters, List<int[]> hunted) {
        int[] best = null;
        double bestApart = HOP_APART;
        for (int[] w : waters) {
            double apart = Double.MAX_VALUE;
            for (int[] h : hunted) apart = Math.min(apart, Math.hypot(w[0] - h[0], w[1] - h[1]));
            if (apart >= bestApart && (best == null || apart > bestApart)) {
                best = w;
                bestApart = apart;
            }
        }
        return best;
    }
}
