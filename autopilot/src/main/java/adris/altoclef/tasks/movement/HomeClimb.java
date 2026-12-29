package adris.altoclef.tasks.movement;

// (Tuning home_climb_blocks) when the walk home to a bed above the buddy needs blocks first (HomeWalkTask), in numbers
public final class HomeClimb {
    public static final String SWITCH = "home_climb_blocks";
    // the walk ends within this of the bed, so a bed no higher than it asks for no climb
    public static final int NEAR = 3;
    // blocks over the height left: the way from under the base to beside it, 16 at the most (the cells round the bed that the
    // base's guard keeps whole), and a corner. realfort-klim-proef r2 came up straight under the bed, went 17 aside and ran
    // out of its 50 blocks four under the platform's edge
    public static final int MARGIN = 24;
    // and this many more for each gather before it: the way took more than the one before allowed for
    public static final int MORE = 32;
    // ticks after the last block was placed in which the walk may still get nearer without any (it may be past the climb)
    public static final int EMPTY_TICKS = 60;
    // gathers in one walk home: a base that cannot be reached is no endless dig
    public static final int MAX_GATHERS = 4;
    // ticks one gather may take (eight minutes), and how long without a block more (a minute): three minutes cut off a gather
    // that was still getting them, 45 of 70
    public static final int MAX_TICKS = 8 * 60 * 20;
    public static final int NO_MORE_TICKS = 60 * 20;
    // a gather mines nothing higher over the feet than this: the rest of its own pillar hangs there, and it climbed 28 blocks
    // back up for that
    public static final int TOO_HIGH = 6;
    // the cells that count as under or beside the base's floor: lower than its cellar's
    private static final int BELOW = 4;

    private HomeClimb() {
    }

    // (a fault fix of 18 Dec 2026) a block the gather leaves alone: too high over the feet, in the column under the body, or one
    // the buddy placed itself. the nearest cobblestone to a buddy on its pillar is the pillar: the gather mined it from the top,
    // the scaffold beside it next, and went down with it to a 1x1 perch 18 above the ground with no block left to place
    public static boolean refusesBlock(int feetY, int y, boolean underBody, boolean placedByUs) {
        return y > feetY + TOO_HIGH || underBody || placedByUs;
    }

    // (Tuning home_climb_wood) planks a log is cut into
    public static final int PLANKS_PER_LOG = 4;
    // the ticks one walk home may spend cutting logs (a full inventory, a craft that never ends)
    public static final int CUT_TICKS = 30 * 20;

    // (home_climb_wood) the logs of one kind that may be cut for the climb: what the bag holds above what is kept of it (an
    // order's own logs are kept, all of a kind kept without a number is MAX_VALUE)
    public static int cuttable(int held, int kept) {
        return (int) Math.max(0L, (long) held - kept);
    }

    // (home_climb_wood) whether the walk cuts logs into planks now: with fewer blocks to place than the climb left may take, as
    // long as this walk has not given cutting up
    public static boolean cutsLogs(boolean on, boolean gaveUp, int spare, int need, int logs) {
        return on && !gaveUp && logs > 0 && spare < need;
    }

    // the blocks a climb from these feet to the bed's height takes at the most, after this many gathers: one a block up, and
    // the margins. 0 without a climb
    public static int need(int feetY, int bedY, int gathers) {
        int up = bedY - feetY;
        return up <= NEAR ? 0 : up + MARGIN + MORE * Math.max(0, gathers);
    }

    // the same for a walk that goes up beside the base: off cells outside the guard's box the gap in to the floor is still to be
    // bridged at the bed's height too. counted as 0 there, an empty bag at the top was "blocks enough" for four minutes, up and
    // down the pillar (realfort-vis2-proef run 1)
    public static int needBeside(int feetY, int bedY, int gathers, int off) {
        int need = need(feetY, bedY, gathers);
        return need > 0 || off <= 0 ? need : MARGIN;
    }

    // the blocks ran out this long ago at that distance from the bed, and the walk is no nearer: it goes back down its own
    // pillar for blocks and comes up as far again, always on the move, so no stall ever shows it
    public static boolean ranOut(long ticksSince, double distThen, double distNow) {
        return ticksSince >= EMPTY_TICKS && distNow > distThen - 1;
    }

    // whether a climb that went up beside the base ends dy blocks over the bed: the floor the bed stands on or over it
    public static boolean onLevel(int dy) {
        return dy >= -1;
    }

    // the blocks out from under the base and back in again, for a cell dx, dy, dz from the bed, r the box its guard keeps whole.
    // straight up under the bed is the shortest by distance and a dead end: no block may be put into the box. the search went
    // there first, stood under the floor and found no way on in its time. 0 beside the box and at the bed's height
    public static int aside(int dx, int dy, int dz, int r) {
        int off = Math.max(Math.abs(dx), Math.abs(dz));
        if (dy >= -BELOW || off > r) return 0;
        return 2 * (r + 1 - off);
    }

    // (Tuning home_climb_under, a fault fix of 29 Dec 2026, on) the same for the climb's search, up to the bed's level: from BELOW
    // cells under the bed the way out and in again fell out of the sum, so the top of a vine right under the floor looked
    // nearer than the way up beside the base. mobs41 run 84 went up and down that vine a hundred times, 38 minutes, with the
    // order's goods in the bag. aside itself stays: a cellar is not under the base
    public static final String CLIMB_UNDER = "home_climb_under";

    public static int detour(int dx, int dy, int dz, int r, boolean toLevel) {
        return toLevel && !onLevel(dy) ? aside(dx, Math.min(dy, -BELOW - 1), dz, r) : aside(dx, dy, dz, r);
    }

    // (Tuning home_under_base) ticks under the base that bring the walk home no nearer to the bed, all together, before it goes
    // up beside the base, and how much nearer counts
    public static final String UNDER_SWITCH = "home_under_base";
    public static final int UNDER_TICKS = 15 * 20;
    public static final double UNDER_NEARER = 2;

    // (Tuning home_surface_first, off: a test of 20 Dec 2026) a long walk home that begins deep under the ground goes up to the
    // open sky first. with the bed's chunk not loaded the path's goal is its column, so a walk begun in a cave stayed in the
    // caves all the way: 26 of 95 walks of 150 blocks or more, at 1.0 blocks a second, one of them 34 minutes for 1889 blocks
    // at y -54 to 20. under the open sky the walk is a sprint, and a flight where the bag holds an elytra (the buddy's FlyHome)
    public static final String FIRST_SWITCH = "home_surface_first";
    // feet this low or lower, and this deep under the surface over the column: in the caves, not in a ditch or inside a mountain
    public static final int FIRST_LOW = 50;
    public static final int FIRST_DEEP = 20;
    // blocks across to the bed from which the climb pays, and as many times the depth: a stair of 45 blocks takes some two
    // minutes to dig, 180 blocks across at the difference of the two speeds
    public static final int FIRST_FAR = 200;
    public static final int FIRST_RATIO = 4;

    // whether a walk home from feet this deep goes up first, the bed this far across. not to a bed that lies as deep itself
    public static boolean surfaceFirst(double across, int feetY, int surfaceY, int bedY) {
        int deep = surfaceY - feetY;
        return feetY <= FIRST_LOW && deep >= FIRST_DEEP && bedY - feetY >= FIRST_DEEP && across >= Math.max(FIRST_FAR, FIRST_RATIO * deep);
    }

    // the climb's sky counts from this far under the surface or the bed, the lower of the two. at the bottom of an open pit the
    // sky is in view as well, and the shortest way to the bed's column went back down into the caves from there: the three
    // climbs of thirteen that ended lower than this (y 39, 48 and 58) all did, none of the ten others
    public static final int FIRST_PIT = 8;

    // the lowest feet at which the sky in view ends the climb, top the height the climb aims at from its start
    public static int skyFrom(int top, int bedY) {
        return Math.min(top, bedY) - FIRST_PIT;
    }

    // the walk home's time under the base. out of a mine the shortest way ends right under the base's floor, where the guard
    // lets no block be broken or placed, and the buddy is never still there: a search that ends a step further, a wander of five
    // blocks, the same again. the walk's own stall came after minutes of that or never (154 of 1285 walks home, three minutes
    // each, twenty-one the longest). on the way up it gets nearer all the time, on a player's stairs too
    public static final class Under {
        private double _best = Double.MAX_VALUE;
        private int _ticks;

        // a tick of the walk with the feet dx, dy, dz from the bed, dist the distance, r the guard's box: true once the time is up
        public boolean tick(int dx, int dy, int dz, int r, double dist) {
            if (dist < _best - UNDER_NEARER) {
                _best = dist;
                _ticks = 0;
            } else if (aside(dx, dy, dz, r) > 0) {
                _ticks++;
            }
            return _ticks >= UNDER_TICKS;
        }
    }
}
