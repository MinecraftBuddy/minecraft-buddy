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
    // ticks one gather may take (three minutes)
    public static final int MAX_TICKS = 3 * 60 * 20;

    private HomeClimb() {
    }

    // the blocks a climb from these feet to the bed's height takes at the most, after this many gathers: one a block up, and
    // the margins. 0 without a climb
    public static int need(int feetY, int bedY, int gathers) {
        int up = bedY - feetY;
        return up <= NEAR ? 0 : up + MARGIN + MORE * Math.max(0, gathers);
    }

    // a walk home that got nowhere, with fewer blocks to place than the climb left to it may take
    public static boolean isShort(int feetY, int bedY, int gathers, int spare) {
        return spare < need(feetY, bedY, gathers);
    }

    // the blocks ran out this long ago at that distance from the bed, and the walk is no nearer: it goes back down its own
    // pillar for blocks and comes up as far again, always on the move, so no stall ever shows it
    public static boolean ranOut(long ticksSince, double distThen, double distNow) {
        return ticksSince >= EMPTY_TICKS && distNow > distThen - 1;
    }
}
