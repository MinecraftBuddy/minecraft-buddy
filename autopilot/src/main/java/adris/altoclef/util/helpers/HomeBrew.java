package adris.altoclef.util.helpers;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// the brew at home of an order from a stocked base (Tuning base_brew_home; steering 212, "all preparation at home"): an order
// whose way goes into the nether brews its fire resistance at the base's own stand before it sets out, from the makings the
// stocking pass took, so nothing is brewed on the way that could be brewed at home (BrewAtHomeTask). pure: what the pass takes
// for it, whether the brew begins, how many one round of the stand brews from the bag, and where the bucket's water may go
public final class HomeBrew {
    private HomeBrew() {}

    // how far from the base's bed its stand (and a water source) is looked for: the reach of the stocking pass
    public static final int STAND_NEAR = 16;
    // two game minutes with nothing changed (the bag's bottles and makings, the water, the stand's stage) give the brew up
    public static final long STALL_TICKS = 2 * 60 * 20;

    // (base_brew_home, on by default) off: the pass takes no makings, nothing is brewed at home, and the route brews (or
    // trades) on the way as before
    public static boolean on() {
        return Tuning.get("base_brew_home", 0) > 0;
    }

    // (base_cream_home, on by default; the maintainer's rule: all preparation at home) a base with no magma cream but a slime
    // ball: the pass takes the ball and a second blaze powder, and the cream is crafted at the base (slime ball and blaze
    // powder, shapeless, in the bag's own grid) when the stand asks for it. off: no cream, no brew at home, as before
    public static boolean creamOn() {
        return Tuning.get("base_cream_home", 0) > 0;
    }

    // what the stocking pass takes for the brew once the loadout is in the bag and no fire resistance is among it, with
    // base_cream_home as it is set
    public static List<BasePack.Line> makings(int bases) {
        return makings(bases, creamOn());
    }

    // what the stocking pass takes for the brew: a magma cream and a nether wart (each brews the whole round), a blaze powder
    // for the stand's fuel, two redstone (the long potion's and the route's own, which the kit still counts), and glass bottles
    // for the round's water bottles the bag lacks. cream (base_cream_home): also a slime ball and a second blaze powder for a
    // cream crafted at home, both lines met by a magma cream in the bag, so they take nothing where the base's cream came (the
    // nether loadout's own slime ball meets the ball's line). bases: the water and awkward bottles in the bag
    public static List<BasePack.Line> makings(int bases, boolean cream) {
        List<BasePack.Line> out = new ArrayList<>();
        out.add(new BasePack.Line("magma cream", List.of("magma_cream"), 1));
        if (cream) out.add(new BasePack.Line("slime ball for the cream", List.of("slime_ball"), 1, List.of("magma_cream")));
        out.add(new BasePack.Line("nether wart", List.of("nether_wart"), 1));
        out.add(new BasePack.Line("blaze powder", List.of("blaze_powder"), 1));
        // (the stand's powder and the cream's: two, or one with a cream in the bag)
        if (cream) out.add(new BasePack.Line("blaze powder for the cream", List.of("blaze_powder"), 2, List.of("magma_cream")));
        out.add(new BasePack.Line("redstone for the brew", List.of("redstone"), 2));
        if (bases < BrewRules.BATCH) out.add(new BasePack.Line("glass bottles", List.of("glass_bottle"), BrewRules.BATCH - bases));
        return out;
    }

    // the magma creams the round can count on: the bag's, or with base_cream_home one to craft at the base from a slime ball
    // and a blaze powder. one powder is enough here: the stand may hold fuel, which is known only once it is open, and the
    // cream is crafted only then (BrewFireResistanceTask), when the bag holds a powder beyond what the stand still needs
    public static int creams(int cream, int ball, int powder, boolean on) {
        if (cream > 0) return cream;
        return on && ball > 0 && powder > 0 ? 1 : 0;
    }

    // whether the cream is crafted now, at home, with no cream in the bag: the stand asked for it (awkward bottles in it,
    // nothing brewing), the bag holds a ball, and a blaze powder beyond the one the stand's fuel still wants. null: craft;
    // else why the brew ends ("no slime ball", "no blaze powder for the cream")
    public static String craftCream(int ball, int powder, boolean fuelWanted) {
        if (ball <= 0) return "no slime ball for the cream";
        if (powder < (fuelWanted ? 2 : 1)) return "no blaze powder for the cream";
        return null;
    }

    // (base_cream_home) the bag's fire resistance covers the route's own trade and brew (route_base_fire, RouteRules.baseFireDone):
    // the route asks no slime ball for a cream then, whose ball the brew at home may have crafted. fireTicks: the bag's fire
    // resistance as ticks of the effect; target: RouteRules.baseFireTicks
    public static boolean routeNeedsNoBall(boolean on, int fireTicks, int target) {
        return on && RouteRules.baseFireDone(fireTicks, target);
    }

    // one round of the stand from the bag: how many it brews, and why none
    public record Batch(int count, String why) {}

    // the bottles a round brews, up to three: the awkward ones, and with a wart the water ones and the glass ones there is water
    // for (a source near the bed, or the bag's water bucket). none without a magma cream (creams: a ball to craft one counts).
    // the fuel is not asked: the stand may hold some, and the brew gives up at the stand when it holds none and the bag no powder
    public static Batch batch(int water, int awkward, int glass, boolean waterAt, int wart, int cream) {
        if (cream <= 0) return new Batch(0, "no magma cream");
        int fromWater = water + (waterAt ? glass : 0);
        int n = Math.min(BrewRules.BATCH, awkward + (wart > 0 ? fromWater : 0));
        if (n > 0) return new Batch(n, null);
        if (water + awkward + glass <= 0) return new Batch(0, "no bottles");
        if (fromWater <= 0) return new Batch(0, "no water near");
        return new Batch(0, "no nether wart");
    }

    // (Tuning brew_home_topup, on) a turn home in the middle of an order brews too when the bag holds less than one round
    public static boolean topUpOn() {
        return Tuning.get("brew_home_topup", 1) > 0;
    }

    // the fire resistance the skip below counts: on a turn home in the middle of an order (topUp) less than one round counts
    // as none, so the round is brewed at home and not on the way; at the order's start any potion skips the brew, as before
    public static int topUpFireRes(boolean topUp, boolean on, int fireRes) {
        return topUp && on && fireRes < BrewRules.BATCH ? 0 : fireRes;
    }

    // why an order from a stocked base does not brew at home, null when it does: the switch off, a way that stays out of the
    // nether, fire resistance in the bag already, no stand near the bed, a round the bag's makings cannot fill
    public static String skip(boolean on, boolean nether, int fireRes, boolean stand, Batch batch) {
        if (!nether) return "the order stays out of the nether";
        if (!on) return "base_brew_home is off";
        if (fireRes > 0) return "fire resistance in the bag";
        if (!stand) return "no brewing stand within " + STAND_NEAR + " blocks of the bed";
        if (batch.count() <= 0) return batch.why();
        return null;
    }

    // ---- the bucket's water: where it may be poured for the bottles and scooped back

    // what a cell is to water flowing into it: open (air, or grass and the like it washes off, nothing anyone misses), water
    // already, a stop (a block it cannot enter), harm (something it would wash away, a torch, a flower, a crop, redstone, or
    // lava it would turn to stone), unknown (not loaded)
    public enum Cell { OPEN, WATER, STOP, HARM, UNKNOWN }

    public interface Cells {
        Cell at(int x, int y, int z);
    }

    // water spreads this many cells from a source on level ground (the overworld's)
    public static final int SPREAD = 7;
    // a pour whose water may reach more cells than this, or fall farther, is not made: too much of the base under water
    public static final int FLOW_MAX = 400;
    public static final int FALL_MAX = 6;

    // how many cells the water of a source poured at x, y, z may reach, itself included; -1 when it may wash something away,
    // reach a cell not loaded, fall more than FALL_MAX or cover more than FLOW_MAX, or when the cell is no place to pour (not
    // open, or no floor under it: the bucket pours onto a block's top). more than the game's flow, never less: the water
    // spreads SPREAD cells on every side (the game's only towards the nearest drop within four, when there is one), and falls
    // through any open cell below, spreading SPREAD again where it lands
    public static int flow(Cells cells, int x, int y, int z) {
        if (cells.at(x, y, z) != Cell.OPEN || cells.at(x, y - 1, z) != Cell.STOP) return -1;
        Map<Long, Integer> spread = new HashMap<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        spread.put(key(x, y, z), 0);
        queue.add(new int[]{x, y, z, 0});
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            if (spread.size() > FLOW_MAX || y - c[1] > FALL_MAX) return -1;
            Cell below = cells.at(c[0], c[1] - 1, c[2]);
            if (below == Cell.HARM || below == Cell.UNKNOWN) return -1;
            if (below == Cell.OPEN || below == Cell.WATER) reach(spread, queue, c[0], c[1] - 1, c[2], 0);
            if (c[3] >= SPREAD) continue;
            for (int[] s : sides) {
                int nx = c[0] + s[0], nz = c[2] + s[1];
                Cell n = cells.at(nx, c[1], nz);
                if (n == Cell.HARM || n == Cell.UNKNOWN) return -1;
                if (n == Cell.OPEN || n == Cell.WATER) reach(spread, queue, nx, c[1], nz, c[3] + 1);
            }
        }
        return spread.size();
    }

    // a cell the water gets to with this much spread behind it: looked at again only when it gets there with less
    private static void reach(Map<Long, Integer> spread, ArrayDeque<int[]> queue, int x, int y, int z, int d) {
        Integer was = spread.get(key(x, y, z));
        if (was != null && was <= d) return;
        spread.put(key(x, y, z), d);
        queue.add(new int[]{x, y, z, d});
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
