package adris.altoclef.tasks.movement;

// (Tuning home_climb_blocks) when the walk home to a bed above the buddy needs blocks first (HomeWalkTask), in numbers
public final class HomeClimb {
    public static final String SWITCH = "home_climb_blocks";
    // the walk ends within this of the bed, so a bed no higher than it asks for no climb
    public static final int NEAR = 3;
    // blocks over the height left: a corner round a ledge, a step across a gap
    public static final int MARGIN = 8;
    // gathers in one walk home: a base that cannot be reached is no endless dig
    public static final int MAX_GATHERS = 4;
    // ticks one gather may take (three minutes)
    public static final int MAX_TICKS = 3 * 60 * 20;

    private HomeClimb() {
    }

    // the blocks a climb from these feet to the bed's height takes at the most: one a block up, and the margin. 0 without a climb
    public static int need(int feetY, int bedY) {
        int up = bedY - feetY;
        return up <= NEAR ? 0 : up + MARGIN;
    }

    // a walk home that got nowhere, with fewer blocks to place than the climb left to it may take
    public static boolean isShort(int feetY, int bedY, int spare) {
        return spare < need(feetY, bedY);
    }
}
