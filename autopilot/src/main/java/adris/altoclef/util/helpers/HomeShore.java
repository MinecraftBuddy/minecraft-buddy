package adris.altoclef.util.helpers;

/**
 * (Tuning home_climb_shore, a fix of 22 Dec 2026, on) The way home up out of the deep when the sea is over the cave: the nearest
 * land to come up through. No path breaks a block under water or under sand, so below a base on a pad in the sea every search up
 * beside it ended two blocks off in the same cell: 48 minutes with the goods in the bag (realfort-dag31mobs-proef r15), and
 * another walk got out only when a wander went to the island by chance (realfort-herkans r45). From the land the walk home goes on
 * as before.
 */
public final class HomeShore {
    public static final String SWITCH = "home_climb_shore";
    // columns are looked at this far across, every STEP blocks
    public static final int RADIUS = 96;
    static final int STEP = 2;
    // land and not a pier, a floe or the base's own pad: no fluid this far down from the top
    static final int GROUND = 8;
    // (Tuning home_shore_solid, a fix of 25 Dec 2026, on) and none this far under the sea's level, nor air between the top and that level:
    // a base's pad 9 over the open sea passed for land, and three legs of four minutes each went there or to a cell beside it
    static final int UNDER_SEA = 12;
    // a leg takes this long at most, and a walk makes so many (the ones that got there took 92, 121, 133 and 227 s)
    public static final int LEG_TICKS = 4 * 1200;
    public static final int MAX_LEGS = 3;
    // a place tried before is not near the next
    static final int APART = 24;

    private HomeShore() {
    }

    /** What the world says of a column. top: the y over its highest block or fluid, MIN_VALUE when not loaded. */
    public interface Columns {
        int top(int x, int z);

        boolean fluid(int x, int y, int z);

        default boolean air(int x, int y, int z) {
            return false;
        }

        // ice of any kind
        default boolean ice(int x, int y, int z) {
            return false;
        }

        // the block is one no way up from under it may break (home_shore_ground)
        default boolean shut(int x, int y, int z) {
            return false;
        }
    }

    /** The columns of the game's own world, box the guard's box round the base (null for none). */
    public static Columns columns(net.minecraft.world.level.Level world, BaseGuard.Box box) {
        return new Columns() {
            @Override
            public int top(int x, int z) {
                if (!world.hasChunk(x >> 4, z >> 4)) return Integer.MIN_VALUE;
                return world.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            }

            @Override
            public boolean fluid(int x, int y, int z) {
                return !world.getFluidState(new net.minecraft.core.BlockPos(x, y, z)).isEmpty();
            }

            @Override
            public boolean air(int x, int y, int z) {
                return world.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).isAir();
            }

            @Override
            public boolean ice(int x, int y, int z) {
                return world.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).is(net.minecraft.tags.BlockTags.ICE);
            }

            @Override
            public boolean shut(int x, int y, int z) {
                return box != null && BaseGuard.shutsWayUp(box, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(
                        world.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).getBlock()).getPath(), x, y, z);
            }
        };
    }

    // (Tuning home_trail_first, 27 Dec 2026, on) a base in the sea: RINGS this far outside the guard's box, SIDE points to a side of
    // each, and SEA_SHARE of the columns in view with water at the sea's level (or under its ice), KNOWN of them at least
    static final int[] RINGS = {8, 24};
    static final int SIDE = 4;
    static final int KNOWN = 24;
    static final double SEA_SHARE = 0.75;

    /** Whether the base at the bed stands in the sea; null when too little of it is in view to say. */
    public static Boolean inSea(int bedX, int bedZ, int r, int seaLevel, Columns columns) {
        int known = 0, wet = 0;
        for (int ring : RINGS) {
            int d = r + ring;
            for (int i = 0; i < SIDE; i++) {
                int along = -d + 2 * d * i / SIDE;
                for (int[] c : new int[][]{{along, -d}, {d, along}, {-along, d}, {-d, -along}}) {
                    int x = bedX + c[0], z = bedZ + c[1];
                    if (columns.top(x, z) == Integer.MIN_VALUE) continue;
                    known++;
                    int y = seaLevel - 1;
                    while (y > seaLevel - UNDER_SEA && columns.ice(x, y, z)) y--;
                    if (columns.fluid(x, y, z)) wet++;
                }
            }
        }
        return known < KNOWN ? null : wet >= SEA_SHARE * known;
    }

    // the bed whose surroundings were looked at while the buddy stood by it, and whether it stands in the sea
    private static volatile net.minecraft.core.BlockPos _seaBed;
    private static volatile boolean _sea;
    static final int LOOK_NEAR = 48;

    // (BaseGuard.watch, each tick of an order from a base) looked at once a bed, from close by; the walk home begins out of sight
    public static void look(net.minecraft.world.level.Level world, net.minecraft.core.BlockPos feet, BaseGuard.Box box) {
        if (Tuning.get("home_trail_first", 0) <= 0 || world.getGameTime() % 20 != 0) return;
        net.minecraft.core.BlockPos bed = new net.minecraft.core.BlockPos(box.x(), box.y(), box.z());
        if (bed.equals(_seaBed) || world.dimension() != net.minecraft.world.level.Level.OVERWORLD || feet.distSqr(bed) > LOOK_NEAR * LOOK_NEAR) return;
        Boolean sea = inSea(box.x(), box.z(), box.r(), world.getSeaLevel(), columns(world, box));
        if (sea == null) return;
        _sea = sea;
        _seaBed = bed;
        if (sea) adris.altoclef.Debug.logInternal("home climb: the base at " + bed.toShortString() + " stands in the sea (home_trail_first)");
    }

    public static boolean seaBase(net.minecraft.core.BlockPos bed) {
        return _sea && bed.equals(_seaBed);
    }

    // the way back up first: from FIRST_DEEP under the bed and under the ground overhead, FIRST_ACROSS or more from the bed, by a
    // trail of FIRST_CELLS at most whose open end is no more than FIRST_LOW under the sea's level, and within FIRST_ACROSS of the
    // feet or nearer the bed than they are (a mine entered beside the base and followed away from it: realfort-ijszee4 run 1); FIRST_TICKS at most.
    // (31 Dec 2026: FIRST_CELLS was 120, and 10 of 18 walks that climbed under the base first had a way of 125 to 162 cells: 630 s home at
    // the median against 140 with the way back first. a cell takes about 1.5 s. FIRST_LOW was 2: an open end has the sky over it, never
    // water, and three ways walked late to a dip at y 58 stood on the land at 65 half a minute later)
    static final int FIRST_DEEP = 20;
    static final int FIRST_ACROSS = 48;
    static final int FIRST_CELLS = 180;
    static final int FIRST_LOW = 6;
    public static final int FIRST_TICKS = 6 * 1200;

    public static boolean trailFirst(int[] feet, int[] bed, int surface, int seaLevel, java.util.List<int[]> way) {
        return firstRefused(feet, bed, surface, seaLevel, way) == null;
    }

    /** Why the way back up is not taken first, in a few words for the log; null when it is. */
    public static String firstRefused(int[] feet, int[] bed, int surface, int seaLevel, java.util.List<int[]> way) {
        if (bed[1] - feet[1] < FIRST_DEEP || surface - feet[1] < FIRST_DEEP) return "not deep";
        if (way == null || way.isEmpty()) return "no way down known";
        double across = Math.hypot(feet[0] - bed[0], feet[2] - bed[2]);
        if (across < FIRST_ACROSS) return String.format(java.util.Locale.ROOT, "%.0f across to the bed", across);
        if (way.size() > FIRST_CELLS) return way.size() + " cells";
        int[] open = way.get(way.size() - 1);
        if (open[1] < seaLevel - FIRST_LOW) return "its open end at y " + open[1];
        return Math.hypot(open[0] - feet[0], open[2] - feet[2]) <= FIRST_ACROSS || Math.hypot(open[0] - bed[0], open[2] - bed[2]) < across
                ? null : "its open end farther off than the bed";
    }

    // (Tuning home_trail_dry, a fault fix of 28 Dec 2026, on) the walk beside the base stalled again within DRY_SAME of its last stall
    // (last, null before the first), DRY_DEEP or more under the ground: no water over it, but no way up either, and the way the buddy
    // came down is asked. A trial chamber's ceiling in the base's grounds, never broken, stopped the climb at one cell in twelve
    // rounds of ten minutes (cascade, realfort-honing7-kaars run 1)
    public static final String DRY_SWITCH = "home_trail_dry";

    // (Tuning home_trail_again, a fault fix of 30 Dec 2026, on) the way back up the way down, refused for a warden seen by it in the last
    // five minutes, counted as tried: the three legs to land ran out one after another, and the one dry way up was never asked
    // for again (realfort-trekzo5 run 2, 40 minutes under a base in a frozen sea with the goods). so a refusal does not spend it;
    // a walk on it given up for a warden does: six such walks were begun again and the warden sat there each time, the last one
    // killed the buddy (realfort-gangweer-proef r6 and r7, gangweer2 r7). its minute of quiet, after which it digs itself away, runs
    // only with a player near, so far from it nobody knows that it is gone
    public static final String AGAIN_SWITCH = "home_trail_again";
    static final int WARDEN_WALKS = 1;

    /** Whether the way back up may be asked for again after a warden kept the buddy off it, given up wardens times on the walk. */
    public static boolean askAgain(int wardens) {
        return Tuning.get(AGAIN_SWITCH, 0) > 0 && wardens < WARDEN_WALKS;
    }
    static final int DRY_SAME = 8;
    static final int DRY_DEEP = 12;

    // (31 Dec 2026) and DRY_SHALLOW or more under it from the DRY_TIMES'th stall at one place: two walks of 1,831 came back to one cell
    // 3 or 4 under the ground beside the base 8 and 19 times, 10 and 28 minutes (realfort-terugweg-mobs-proef run 6, wardenregels-proef run 9)
    static final int DRY_SHALLOW = 2;
    static final int DRY_TIMES = 3;

    /** The stalls in one place so far, this one counted: before the count up to the last stall (null: none yet). */
    public static int dryTimes(int[] last, int[] at, int before) {
        return last != null && samePlace(last, at) ? before + 1 : 1;
    }

    private static boolean samePlace(int[] a, int[] b) {
        return Math.max(Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1])), Math.abs(a[2] - b[2])) <= DRY_SAME;
    }

    public static boolean dryAgain(int times, int feetY, int surface) {
        return times >= 2 && surface - feetY >= DRY_DEEP || times >= DRY_TIMES && surface - feetY >= DRY_SHALLOW;
    }

    // the columns looked at for water this far round the feet
    static final int BESIDE = 2;

    /**
     * Water lies over the feet or right beside the way up: a column within BESIDE whose top is SurfaceWant.DEEP or more over the
     * feet, with a fluid on top or at the sea's own level. Under a base on a pad in the sea the top is the base's floor, with the
     * water below it, and an air pocket beside the water is no way up either: no path breaks a block next to a fluid
     * (realfort-zeegrot-proef r4, 23 minutes there with this leg never begun).
     */
    public static boolean waterOver(int x, int feetY, int z, int seaLevel, Columns columns) {
        for (int cx = x - BESIDE; cx <= x + BESIDE; cx++) {
            for (int cz = z - BESIDE; cz <= z + BESIDE; cz++) {
                int top = columns.top(cx, cz);
                if (top == Integer.MIN_VALUE || !SurfaceWant.deep(feetY, top)) continue;
                if (columns.fluid(cx, top - 1, cz) || feetY < seaLevel - 1 && columns.fluid(cx, seaLevel - 1, cz)
                        || underIce(cx, feetY, cz, seaLevel, columns)) return true;
            }
        }
        return false;
    }

    /**
     * (Tuning home_shore_ice, a fix of 27 Dec 2026, on) A frozen sea: ice at the sea's own level with water under it, over the feet.
     * Under a base in a frozen ocean all columns round the feet held ice there, so no water was seen and neither the way back up
     * the way down nor a leg to land began: 18 minutes under the floor with the goods in the bag (realfort-mobs39 r77).
     */
    private static boolean underIce(int x, int feetY, int z, int seaLevel, Columns columns) {
        if (Tuning.get("home_shore_ice", 0) <= 0) return false;
        int y = seaLevel - 1;
        while (y > feetY && columns.ice(x, y, z)) y--;
        return y < seaLevel - 1 && y > feetY && columns.fluid(x, y, z);
    }

    /**
     * The nearest land {x, y over it, z} to come up through, null when none is loaded: at the sea's level or higher, dry for GROUND
     * down, outside the guard's box (r round the bed), and not near a place tried before.
     */
    public static int[] nearest(int x, int z, int bedX, int bedZ, int r, int seaLevel, Iterable<int[]> tried, Columns columns) {
        int[] best = null;
        long bestD = (long) RADIUS * RADIUS + 1;
        for (int cx = x - RADIUS; cx <= x + RADIUS; cx += STEP) {
            for (int cz = z - RADIUS; cz <= z + RADIUS; cz += STEP) {
                long d = (long) (cx - x) * (cx - x) + (long) (cz - z) * (cz - z);
                if (d >= bestD || Math.max(Math.abs(cx - bedX), Math.abs(cz - bedZ)) <= r + 1 || near(tried, cx, cz)) continue;
                int top = columns.top(cx, cz);
                if (top == Integer.MIN_VALUE || top < seaLevel || !dry(cx, top, cz, seaLevel, columns)) continue;
                best = new int[]{cx, top, cz};
                bestD = d;
            }
        }
        return best;
    }

    // (Tuning home_shore_afloat, a fault fix of 31 Dec 2026, on) the walk beside the base stalled in the water at the sea's own level,
    // the bed AFLOAT_UNDER or more above: no pillar goes up out of deep water, and waterOver asks for water over the feet, so no leg
    // to land began. 13 minutes beside a pad 11 over the sea with the goods in the bag, until a wander came by chance to the land on
    // the base's other side, from where the walk went up at once (realfort-trekzo5 r45). so to the land nearest the bed: the
    // nearest to the feet was the shore the buddy had swum from
    public static final String AFLOAT_SWITCH = "home_shore_afloat";
    static final int AFLOAT_UNDER = 6;

    public static boolean afloat(boolean inWater, int feetY, int bedY, int seaLevel) {
        return Tuning.get(AFLOAT_SWITCH, 0) > 0 && inWater && feetY >= seaLevel - 3 && feetY <= seaLevel && bedY - feetY >= AFLOAT_UNDER;
    }

    // the sea's floor SHOAL_DEEP or less under the surface, under the open sky and SHOAL_NEAR or less from the bed: a pillar goes up from
    // there. The land nearest the bed came out on the side the buddy had swum from, and the walk went back into the same deep water
    // under the pad's edge (zeebasis2 run 3); the runs that got up did so from a shoal at the pad's other side
    static final int SHOAL_DEEP = 3;
    static final int SHOAL_NEAR = 40;

    /** The shoal nearest the bed {x, the surface's y, z}, not near a place tried before; null when none is loaded. */
    public static int[] shoal(int bedX, int bedZ, int seaLevel, Iterable<int[]> tried, Columns columns) {
        int[] best = null;
        long bestD = (long) SHOAL_NEAR * SHOAL_NEAR + 1;
        for (int x = bedX - SHOAL_NEAR; x <= bedX + SHOAL_NEAR; x++) {
            for (int z = bedZ - SHOAL_NEAR; z <= bedZ + SHOAL_NEAR; z++) {
                long d = (long) (x - bedX) * (x - bedX) + (long) (z - bedZ) * (z - bedZ);
                if (d >= bestD || near(tried, x, z) || columns.top(x, z) != seaLevel || !columns.fluid(x, seaLevel - 1, z)) continue;
                int y = seaLevel - 2;
                while (y >= seaLevel - 1 - SHOAL_DEEP && columns.fluid(x, y, z)) y--;
                if (y < seaLevel - 1 - SHOAL_DEEP) continue;
                best = new int[]{x, seaLevel - 1, z};
                bestD = d;
            }
        }
        return best;
    }

    private static boolean dry(int x, int top, int z, int seaLevel, Columns columns) {
        // (Tuning home_shore_ground, a fix of 26 Dec 2026, on) nor the base's own floor lying on an iceberg: three legs of four
        // minutes each went under that floor (realfort-ijszee-proef r3)
        if (Tuning.get("home_shore_ground", 0) > 0 && columns.shut(x, top - 1, z)) return false;
        boolean solid = Tuning.get("home_shore_solid", 0) > 0;
        int down = solid ? Math.min(top - GROUND, seaLevel - UNDER_SEA) : top - GROUND;
        for (int y = top - 1; y >= down; y--) {
            if (columns.fluid(x, y, z) || solid && y >= seaLevel && columns.air(x, y, z)) return false;
        }
        return true;
    }

    private static boolean near(Iterable<int[]> tried, int x, int z) {
        for (int[] t : tried) {
            if (Math.hypot(t[0] - x, t[2] - z) < APART) return true;
        }
        return false;
    }
}
