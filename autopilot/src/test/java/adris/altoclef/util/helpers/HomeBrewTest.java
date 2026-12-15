package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// the brew at home of an order from a stocked base (base_brew_home): what the pass takes for it, when it begins, what one round
// of the stand brews, and where the bucket's water may be poured
public class HomeBrewTest {

    @Test
    public void onByDefault() {
        assertTrue(HomeBrew.on());
    }

    // ---- the makings the pass takes

    @Test
    public void makingsWithNoBottles() {
        List<BasePack.Line> m = HomeBrew.makings(0, false);
        assertEquals(List.of("magma cream", "nether wart", "blaze powder", "redstone for the brew", "glass bottles"),
                m.stream().map(BasePack.Line::name).toList());
        assertEquals(3, m.get(4).count());
        assertEquals(List.of("glass_bottle"), m.get(4).any());
    }

    // ---- base_cream_home: the cream crafted at home from a slime ball

    @Test
    public void creamAtHomeOnByDefault() {
        assertTrue(HomeBrew.creamOn());
        assertEquals(HomeBrew.makings(0, true), HomeBrew.makings(0));
    }

    @Test
    public void makingsWithTheCreamAtHome() {
        List<BasePack.Line> m = HomeBrew.makings(3, true);
        assertEquals(List.of("magma cream", "slime ball for the cream", "nether wart", "blaze powder", "blaze powder for the cream",
                "redstone for the brew"), m.stream().map(BasePack.Line::name).toList());
        assertEquals(List.of("slime_ball"), m.get(1).any());
        assertEquals(List.of("magma_cream"), m.get(1).counts());
        assertEquals(2, m.get(4).count());
        assertEquals(List.of("blaze_powder"), m.get(4).any());
    }

    private static BasePack.Take take(List<BasePack.Line> lines, Map<String, Integer> bag, Map<String, Integer> base) {
        return BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), new HashSet<>(), 30);
    }

    // the pass taken to its end from one chest: the bag as it ends
    private static Map<String, Integer> packAll(List<BasePack.Line> lines, Map<String, Integer> bag0, Map<String, Integer> base0) {
        Map<String, Integer> bag = new HashMap<>(bag0), base = new HashMap<>(base0);
        for (int i = 0; i < 20; i++) {
            BasePack.Take t = take(lines, bag, base);
            if (t == null) return bag;
            bag.merge(t.id(), t.count(), Integer::sum);
            base.merge(t.id(), -t.count(), Integer::sum);
        }
        throw new AssertionError("the pass did not end");
    }

    // the rig's base: no cream, a ball, two powders. the pass takes the ball and both powders
    @Test
    public void noCreamInTheBaseTakesTheBallAndASecondPowder() {
        Map<String, Integer> base = Map.of("slime_ball", 1, "blaze_powder", 2, "nether_wart", 4, "redstone", 4);
        Map<String, Integer> bag = packAll(HomeBrew.makings(3, true), Map.of(), base);
        assertEquals(1, (int) bag.get("slime_ball"));
        assertEquals(2, (int) bag.get("blaze_powder"));
        assertEquals(0, (int) bag.getOrDefault("magma_cream", 0));
        // the nether loadout's slime ball already in the bag: the second powder all the same, no second ball
        bag = packAll(HomeBrew.makings(3, true), Map.of("slime_ball", 1), base);
        assertEquals(1, (int) bag.get("slime_ball"));
        assertEquals(2, (int) bag.get("blaze_powder"));
    }

    // a cream in the base: taken, and neither the ball nor the second powder
    @Test
    public void aCreamInTheBaseTakesNoBallAndOnePowder() {
        Map<String, Integer> base = Map.of("magma_cream", 2, "slime_ball", 1, "blaze_powder", 2, "nether_wart", 4, "redstone", 4);
        Map<String, Integer> bag = packAll(HomeBrew.makings(3, true), Map.of(), base);
        assertEquals(1, (int) bag.get("magma_cream"));
        assertEquals(0, (int) bag.getOrDefault("slime_ball", 0));
        assertEquals(1, (int) bag.get("blaze_powder"));
    }

    // the switch off: the pass as before, one powder and no ball
    @Test
    public void creamAtHomeOffTakesAsBefore() {
        Map<String, Integer> base = Map.of("slime_ball", 1, "blaze_powder", 2, "nether_wart", 4, "redstone", 4);
        Map<String, Integer> bag = packAll(HomeBrew.makings(3, false), Map.of(), base);
        assertEquals(0, (int) bag.getOrDefault("slime_ball", 0));
        assertEquals(1, (int) bag.get("blaze_powder"));
    }

    // a ball and a powder count as the round's cream, with the switch on; a cream in the bag is the cream
    @Test
    public void creamsFromABall() {
        assertEquals(1, HomeBrew.creams(0, 1, 2, true));
        assertEquals(1, HomeBrew.creams(0, 1, 1, true));
        assertEquals(0, HomeBrew.creams(0, 1, 0, true));
        assertEquals(0, HomeBrew.creams(0, 0, 2, true));
        assertEquals(0, HomeBrew.creams(0, 1, 2, false));
        assertEquals(2, HomeBrew.creams(2, 0, 0, false));
        // the gate then lets the brew begin
        assertEquals(new HomeBrew.Batch(3, null), HomeBrew.batch(3, 0, 0, false, 1, HomeBrew.creams(0, 1, 2, true)));
        assertEquals(new HomeBrew.Batch(0, "no magma cream"), HomeBrew.batch(3, 0, 0, false, 1, HomeBrew.creams(0, 1, 2, false)));
    }

    // the craft at the stand's ask: a powder beyond what the stand's fuel still wants
    @Test
    public void theCreamsCraftLeavesTheStandItsFuel() {
        assertNull(HomeBrew.craftCream(1, 1, false));
        assertNull(HomeBrew.craftCream(1, 2, true));
        assertEquals("no blaze powder for the cream", HomeBrew.craftCream(1, 1, true));
        assertEquals("no blaze powder for the cream", HomeBrew.craftCream(1, 0, false));
        assertEquals("no slime ball for the cream", HomeBrew.craftCream(0, 2, false));
    }

    // the route's slime ball: not asked once the bag's fire resistance covers route_base_fire, with the switch on
    @Test
    public void theRouteAsksNoBallUnderEnoughFireResistance() {
        int target = 900 * 20;
        // three long potions (eight minutes each)
        assertTrue(HomeBrew.routeNeedsNoBall(true, 3 * 9600, target));
        // three short ones (three minutes each) do not cover it
        assertFalse(HomeBrew.routeNeedsNoBall(true, 3 * 3600, target));
        assertFalse(HomeBrew.routeNeedsNoBall(false, 3 * 9600, target));
        // route_base_fire off
        assertFalse(HomeBrew.routeNeedsNoBall(true, 3 * 9600, 0));
    }

    // water bottles the loadout's potion lines took leave fewer glass ones to take, none for a whole round
    @Test
    public void glassBottlesForWhatTheBagLacks() {
        assertEquals(1, HomeBrew.makings(2).stream().filter(l -> l.name().equals("glass bottles")).findFirst().orElseThrow().count());
        assertTrue(HomeBrew.makings(3).stream().noneMatch(l -> l.name().equals("glass bottles")));
    }

    // the loadout's redstone (one, for the route's kit) meets one of the two: the pass takes one more for the long potion
    @Test
    public void redstoneForTheBrewAndTheRoute() {
        List<BasePack.Line> lines = new java.util.ArrayList<>(List.of(new BasePack.Line("redstone", List.of("redstone"), 1)));
        lines.addAll(HomeBrew.makings(3));
        Map<String, Integer> bag = new HashMap<>(Map.of("redstone", 1, "magma_cream", 1, "nether_wart", 1, "blaze_powder", 1));
        Map<String, Integer> base = Map.of("redstone", 4);
        BasePack.Take t = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), new HashSet<>(), 30);
        assertEquals(new BasePack.Take("redstone for the brew", "redstone", 1), t);
    }

    // ---- one round of the stand

    @Test
    public void noCreamNoBrew() {
        assertEquals(new HomeBrew.Batch(0, "no magma cream"), HomeBrew.batch(3, 0, 0, false, 1, 0));
    }

    @Test
    public void waterBottlesAWartAndACream() {
        assertEquals(new HomeBrew.Batch(3, null), HomeBrew.batch(3, 0, 0, false, 1, 1));
        // one round is three bottles
        assertEquals(new HomeBrew.Batch(3, null), HomeBrew.batch(5, 0, 0, false, 1, 1));
        assertEquals(new HomeBrew.Batch(1, null), HomeBrew.batch(1, 0, 0, false, 1, 1));
    }

    // glass bottles count only with water to fill them at
    @Test
    public void glassBottlesWantWater() {
        assertEquals(new HomeBrew.Batch(3, null), HomeBrew.batch(0, 0, 3, true, 1, 1));
        assertEquals(new HomeBrew.Batch(0, "no water near"), HomeBrew.batch(0, 0, 3, false, 1, 1));
        assertEquals(new HomeBrew.Batch(2, null), HomeBrew.batch(1, 0, 1, true, 1, 1));
        assertEquals(new HomeBrew.Batch(1, null), HomeBrew.batch(1, 0, 2, false, 1, 1));
    }

    // awkward bottles need no wart; water ones do
    @Test
    public void theWartIsForWaterBottles() {
        assertEquals(new HomeBrew.Batch(2, null), HomeBrew.batch(0, 2, 0, false, 0, 1));
        assertEquals(new HomeBrew.Batch(0, "no nether wart"), HomeBrew.batch(3, 0, 0, false, 0, 1));
        assertEquals(new HomeBrew.Batch(0, "no bottles"), HomeBrew.batch(0, 0, 0, true, 1, 1));
    }

    // ---- whether the brew begins

    @Test
    public void whenToBrewAtHome() {
        HomeBrew.Batch three = new HomeBrew.Batch(3, null);
        assertNull(HomeBrew.skip(true, true, 0, true, three));
        assertEquals("the order stays out of the nether", HomeBrew.skip(true, false, 0, true, three));
        assertEquals("base_brew_home is off", HomeBrew.skip(false, true, 0, true, three));
        // the base's ready potions packed: nothing to brew
        assertEquals("fire resistance in the bag", HomeBrew.skip(true, true, 1, true, three));
        assertEquals("no brewing stand within 16 blocks of the bed", HomeBrew.skip(true, true, 0, false, three));
        assertEquals("no magma cream", HomeBrew.skip(true, true, 0, true, new HomeBrew.Batch(0, "no magma cream")));
    }

    // ---- the bucket's water

    // a flat floor at y -1 within 20 blocks, open above; past it not loaded
    private static HomeBrew.Cells flat(Map<String, HomeBrew.Cell> marks) {
        return (x, y, z) -> {
            HomeBrew.Cell m = marks.get(x + "," + y + "," + z);
            if (m != null) return m;
            if (Math.abs(x) > 20 || Math.abs(z) > 20 || y < -12) return HomeBrew.Cell.UNKNOWN;
            return y <= -1 ? HomeBrew.Cell.STOP : HomeBrew.Cell.OPEN;
        };
    }

    // on level ground the water covers the cells within seven steps of the source: 2 * 7 * 7 + 2 * 7 + 1
    @Test
    public void levelGroundSpreadsSeven() {
        assertEquals(113, HomeBrew.flow(flat(Map.of()), 0, 0, 0));
    }

    // a torch seven steps off is washed away; eight steps off the water never gets there
    @Test
    public void somethingWashedAwayRefusesThePour() {
        assertEquals(-1, HomeBrew.flow(flat(Map.of("7,0,0", HomeBrew.Cell.HARM)), 0, 0, 0));
        assertEquals(113, HomeBrew.flow(flat(Map.of("8,0,0", HomeBrew.Cell.HARM)), 0, 0, 0));
    }

    // a cell walled in on four sides keeps the water in it
    @Test
    public void aHoleHoldsIt() {
        Map<String, HomeBrew.Cell> walls = Map.of("1,0,0", HomeBrew.Cell.STOP, "-1,0,0", HomeBrew.Cell.STOP, "0,0,1", HomeBrew.Cell.STOP,
                "0,0,-1", HomeBrew.Cell.STOP);
        assertEquals(1, HomeBrew.flow(flat(walls), 0, 0, 0));
    }

    // a corridor closed behind the source: the source and seven cells on
    @Test
    public void aCorridorRunsSeven() {
        HomeBrew.Cells corridor = (x, y, z) -> {
            if (y <= -1) return HomeBrew.Cell.STOP;
            if (z != 0 || x < 0) return HomeBrew.Cell.STOP;
            return x > 30 ? HomeBrew.Cell.UNKNOWN : HomeBrew.Cell.OPEN;
        };
        assertEquals(8, HomeBrew.flow(corridor, 0, 0, 0));
    }

    // the bucket pours onto a block's top, into an open cell
    @Test
    public void noFloorOrNoRoomIsNoPlace() {
        assertEquals(-1, HomeBrew.flow(flat(Map.of("0,-1,0", HomeBrew.Cell.OPEN)), 0, 0, 0));
        assertEquals(-1, HomeBrew.flow(flat(Map.of("0,0,0", HomeBrew.Cell.STOP)), 0, 0, 0));
        assertEquals(-1, HomeBrew.flow(flat(Map.of("0,0,0", HomeBrew.Cell.WATER)), 0, 0, 0));
    }

    // a step down three cells off: the water falls and spreads seven again from where it lands
    @Test
    public void aStepDownSpreadsAgain() {
        HomeBrew.Cells step = (x, y, z) -> {
            if (Math.abs(x) > 40 || Math.abs(z) > 40) return HomeBrew.Cell.UNKNOWN;
            int floor = x >= 3 ? -2 : -1;
            return y <= floor ? HomeBrew.Cell.STOP : HomeBrew.Cell.OPEN;
        };
        int n = HomeBrew.flow(step, 0, 0, 0);
        assertTrue("more than level ground: " + n, n > 113);
        assertTrue("not past the cap: " + n, n <= HomeBrew.FLOW_MAX);
    }

    // a fall deeper than FALL_MAX, lava under the flow, or a cell not loaded: no pour
    @Test
    public void deepFallsLavaAndUnknownRefuse() {
        HomeBrew.Cells cliff = (x, y, z) -> {
            if (Math.abs(x) > 40 || Math.abs(z) > 40) return HomeBrew.Cell.UNKNOWN;
            int floor = x >= 3 ? -20 : -1;
            return y <= floor ? HomeBrew.Cell.STOP : HomeBrew.Cell.OPEN;
        };
        assertEquals(-1, HomeBrew.flow(cliff, 0, 0, 0));
        Map<String, HomeBrew.Cell> lava = new HashMap<>(Map.of("3,-1,0", HomeBrew.Cell.HARM));
        assertEquals(-1, HomeBrew.flow(flat(lava), 0, 0, 0));
        HomeBrew.Cells small = (x, y, z) -> Math.abs(x) > 5 ? HomeBrew.Cell.UNKNOWN : y <= -1 ? HomeBrew.Cell.STOP : HomeBrew.Cell.OPEN;
        assertEquals(-1, HomeBrew.flow(small, 0, 0, 0));
    }

    // water already there is flowed through, not counted as harm
    @Test
    public void waterIsPassedThrough() {
        assertEquals(113, HomeBrew.flow(flat(Map.of("2,0,0", HomeBrew.Cell.WATER)), 0, 0, 0));
    }

    // ---- a turn home in the middle of an order (brew_home_topup)

    @Test
    public void topUpBrewsBelowOneRound() {
        assertTrue(HomeBrew.topUpOn());
        HomeBrew.Batch three = new HomeBrew.Batch(3, null);
        // one potion left after the gold turn: brewed at home
        assertEquals(0, HomeBrew.topUpFireRes(true, true, 1));
        assertNull(HomeBrew.skip(true, true, HomeBrew.topUpFireRes(true, true, 2), true, three));
        // a round in the bag: no brew
        assertEquals(3, HomeBrew.topUpFireRes(true, true, 3));
        assertEquals("fire resistance in the bag", HomeBrew.skip(true, true, HomeBrew.topUpFireRes(true, true, 3), true, three));
        // at the order's start, or with the switch off: any potion skips it, as before
        assertEquals(1, HomeBrew.topUpFireRes(false, true, 1));
        assertEquals(1, HomeBrew.topUpFireRes(true, false, 1));
    }
}
