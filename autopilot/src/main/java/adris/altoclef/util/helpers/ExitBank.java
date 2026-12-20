package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance;

/**
 * (the buddy's fork, Tuning exit_bank, off: 20 Dec 2026) a blaze rod order's way out of the nether fills the bag before a lava sea,
 * in numbers; CollectBlazeRodsTask.exitBank does the digging. exit_restock digs under 16 blocks and up to 32, however far the portal
 * is, and that moment came on the bridge over the sea, where there is nothing to dig: of 1171 ways out in five days 61 got stuck over
 * the sea, 13% of them dead with the rods, 461 s on average, against 2.3% and 158 s. Nearly all at one fortress (a2) with a sea of
 * some 110 blocks before the portal: of the ways out begun 160 to 219 blocks off, 46 of 96 with 32 to 95 blocks got stuck, 6 of 14 with
 * 96 to 127, none of 23 with 128 or more. The numbers are the critic's, 20 Dec 2026.
 */
public final class ExitBank {
    public static final String SWITCH = "exit_bank";
    // columns of the straight way to the portal over the sea or a deep drop, as far as the chunks are loaded, that make it a sea to
    // bridge and no gap
    public static final int SEA = 24;
    // filled when the bag holds fewer than LOW, up to TO: a clean crossing took 82 to 130 blocks, 113 by the median, and under 16 left
    // exit_restock begins on the bridge
    public static final int LOW = 128;
    public static final int TO = 144;
    // how far round the feet the dig goes, and how far from its start the feet may get: a run from a fight leaves the dig's place
    // behind, and the walk back to it would end at what was run from
    public static final int BAND = 16;
    public static final double AWAY = 24;
    // not begun this near the blaze spawner (it runs within 16) or a wither skeleton
    public static final double SPAWNER = 17;
    public static final double FOE = 16;
    // digs a way out, each this far from the one before
    public static final int TRIES = 3;
    public static final double APART = 16;
    // a floor this near the line's height is walked on, not bridged: the fortress's deck, the buddy's own bridge
    static final int DECK = 3;

    private int tries;
    private boolean full;
    private int[] last;

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // whether another look is worth it at x y z: not filled yet, tries left, and away from the dig that gave too little
    public boolean open(int x, int y, int z) {
        if (full || tries >= TRIES) return false;
        if (last == null) return true;
        double dx = x - last[0], dy = y - last[1], dz = z - last[2];
        return dx * dx + dy * dy + dz * dz >= APART * APART;
    }

    // firm: on the ground, not in lava, not over the sea. bag: the blocks the walk may place. sea: the columns seen over the sea
    public static boolean due(boolean firm, int bag, int sea) {
        return firm && bag < LOW && sea >= SEA;
    }

    // whether the dig may begin: spawner and foe are the distances to the blaze spawner and the nearest wither skeleton
    public static boolean quiet(double spawner, double foe) {
        return spawner >= SPAWNER && foe >= FOE;
    }

    // whether the feet, this far from where the dig began, are still at it
    public static boolean at(double fromStart) {
        return fromStart <= AWAY;
    }

    // the columns of the straight way that stand over the sea or a deep drop with no floor near the line, as far as the chunks are
    // loaded (an unloaded cell is solid). pure
    public static int sea(CliffAvoidance.Cells cells, int x0, int y0, int z0, int x1, int y1, int z1) {
        return CampRefill.columns((x, y, z) -> SeaStuck.overSea(cells, false, x, y, z, true) && !deck(cells, x, y, z),
                x0, y0, z0, x1, y1, z1);
    }

    private static boolean deck(CliffAvoidance.Cells cells, int x, int y, int z) {
        for (int d = -DECK; d <= DECK; d++) {
            if (cells.at(x, y - 1 + d, z) == CliffAvoidance.Cell.SOLID && cells.at(x, y + d, z) == CliffAvoidance.Cell.OPEN) return true;
        }
        return false;
    }

    // a dig ended at x y z with bag blocks
    public void ended(int bag, int x, int y, int z) {
        tries++;
        full = bag >= LOW;
        last = new int[]{x, y, z};
    }

    public int tries() {
        return tries;
    }
}
