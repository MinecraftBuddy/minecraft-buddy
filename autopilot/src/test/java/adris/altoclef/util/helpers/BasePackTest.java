package adris.altoclef.util.helpers;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// the stocking pass of an order from a stocked base (steering 212): the tier rank and the next take
public class BasePackTest {

    private static final List<String> SWORDS = List.of("stone_sword", "copper_sword", "iron_sword", "diamond_sword", "netherite_sword");
    // the kit's boots: iron and up, then the golden ones after netherite
    private static final List<String> BOOTS = List.of("iron_boots", "diamond_boots", "netherite_boots", "golden_boots");

    @Test
    public void onByDefault() {
        assertTrue(BasePack.on());
    }

    @Test
    public void tiersInOrder() {
        assertTrue(BasePack.tier("netherite_sword") > BasePack.tier("diamond_sword"));
        assertTrue(BasePack.tier("diamond_sword") > BasePack.tier("iron_sword"));
        assertTrue(BasePack.tier("iron_sword") > BasePack.tier("golden_sword"));
        assertEquals(BasePack.tier("golden_boots"), BasePack.tier("copper_boots"));
        assertTrue(BasePack.tier("copper_boots") > BasePack.tier("stone_sword"));
        assertTrue(BasePack.tier("stone_sword") > BasePack.tier("wooden_sword"));
        assertEquals(0, BasePack.tier("cooked_beef"));
        assertEquals(BasePack.tier("diamond_helmet"), BasePack.tier("minecraft:diamond_helmet"));
    }

    // golden boots come last in the kit's list, after netherite: the list's order would take them over diamond
    @Test
    public void rankedByTierNotListOrder() {
        assertEquals(List.of("netherite_boots", "diamond_boots", "iron_boots", "golden_boots"), BasePack.ranked(BOOTS));
        // no tier: the list's own order
        assertEquals(List.of("cooked_beef", "bread"), BasePack.ranked(List.of("cooked_beef", "bread")));
    }

    @Test
    public void takesTheBestTierTheBaseHolds() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("boots", BOOTS, 1));
        Map<String, Integer> base = Map.of("golden_boots", 1, "diamond_boots", 1, "iron_boots", 2);
        BasePack.Take t = BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 30);
        assertEquals(new BasePack.Take("boots", "diamond_boots", 1), t);
    }

    // one diamond sword meets every sword line after it: the bag is counted again before each take
    @Test
    public void oneSwordMeetsEverySwordLine() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("stone sword", SWORDS, 1),
                new BasePack.Line("good sword", SWORDS.subList(2, 5), 1), new BasePack.Line("nether sword", SWORDS.subList(3, 5), 1));
        Map<String, Integer> bag = new HashMap<>();
        Map<String, Integer> base = Map.of("diamond_sword", 1, "iron_sword", 1);
        Set<String> tried = new HashSet<>();
        BasePack.Take t = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), tried, 30);
        assertEquals("diamond_sword", t.id());
        bag.put("diamond_sword", 1);
        assertNull(BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), tried, 30));
        assertEquals(List.of(), BasePack.missing(lines, id -> bag.getOrDefault(id, 0)));
    }

    // two spare pickaxes: the diamond one, then an iron one for the second (the chests counted again after the take)
    @Test
    public void aLineTakesTheNextTierForTheRest() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("spare pickaxe", List.of("stone_pickaxe", "iron_pickaxe", "diamond_pickaxe"), 2));
        Map<String, Integer> bag = new HashMap<>();
        Map<String, Integer> base = new HashMap<>(Map.of("diamond_pickaxe", 1, "iron_pickaxe", 2));
        Set<String> tried = new HashSet<>();
        BasePack.Take first = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), tried, 30);
        assertEquals(new BasePack.Take("spare pickaxe", "diamond_pickaxe", 1), first);
        bag.put("diamond_pickaxe", 1);
        base.put("diamond_pickaxe", 0);
        BasePack.Take second = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), tried, 30);
        assertEquals(new BasePack.Take("spare pickaxe", "iron_pickaxe", 1), second);
    }

    // a stock split over two chests: after 16 beef of 32 from the first, the rest of the beef from the second, not bread
    @Test
    public void aSplitStockIsTakenFromBoth() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("food", List.of("cooked_beef", "bread"), 32));
        Map<String, Integer> base = new HashMap<>(Map.of("cooked_beef", 32, "bread", 16));
        Map<String, Integer> bag = new HashMap<>();
        Set<String> tried = new HashSet<>();
        assertEquals(new BasePack.Take("food", "cooked_beef", 32), BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), tried, 30));
        // the first chest held 16 of them
        bag.put("cooked_beef", 16);
        base.put("cooked_beef", 16);
        assertEquals(new BasePack.Take("food", "cooked_beef", 16), BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), tried, 30));
    }

    // the count asked is what the line lacks, no more than the base holds
    @Test
    public void countIsWhatTheLineLacks() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("food", List.of("cooked_beef", "bread"), 32));
        BasePack.Take t = BasePack.next(lines, id -> id.equals("bread") ? 10 : 0, id -> id.equals("cooked_beef") ? 64 : 0, new HashSet<>(), 30);
        assertEquals(new BasePack.Take("food", "cooked_beef", 22), t);
        BasePack.Take few = BasePack.next(lines, id -> 0, id -> id.equals("bread") ? 5 : 0, new HashSet<>(), 30);
        assertEquals(new BasePack.Take("food", "bread", 5), few);
    }

    // a pair whose take brought nothing (the caller marks it) is passed over: the next item, the next line, and the short
    // one missing at the end
    @Test
    public void aTakeThatBroughtNothingIsPassed() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("bow", List.of("bow"), 1), new BasePack.Line("arrows", List.of("arrow"), 32));
        Map<String, Integer> base = Map.of("bow", 1, "arrow", 64);
        Set<String> tried = new HashSet<>();
        assertEquals("bow", BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), tried, 30).id());
        // choosing marks nothing: asked again it is the same take
        assertEquals("bow", BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), tried, 30).id());
        tried.add(BasePack.key("bow", "minecraft:bow"));
        assertEquals("arrow", BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), tried, 30).id());
        tried.add(BasePack.key("arrows", "arrow"));
        assertNull(BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), tried, 30));
        assertEquals(List.of("bow", "arrows"), BasePack.missing(lines, id -> 0));
    }

    // nothing in the base of a line: passed, the next line goes on
    @Test
    public void aLineTheBaseLacksIsPassed() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("shield", List.of("shield"), 1), new BasePack.Line("bow", List.of("bow"), 1));
        BasePack.Take t = BasePack.next(lines, id -> 0, id -> id.equals("bow") ? 1 : 0, new HashSet<>(), 30);
        assertEquals("bow", t.id());
    }

    // a nearly full bag takes no more stocks, the single pieces still
    @Test
    public void noStocksWithSixSlotsFree() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("torches", List.of("torch"), 16), new BasePack.Line("shield", List.of("shield"), 1));
        Map<String, Integer> base = Map.of("torch", 32, "shield", 1);
        assertEquals("torch", BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 7).id());
        assertEquals("shield", BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 6).id());
    }

    // the bag's ids have no namespace; a line may carry one
    @Test
    public void namespacesCompareNormalised() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("obsidian", List.of("minecraft:obsidian"), 10));
        assertNull(BasePack.next(lines, id -> id.equals("obsidian") ? 10 : 0, id -> 12, new HashSet<>(), 30));
        assertEquals(new BasePack.Take("obsidian", "obsidian", 10),
                BasePack.next(lines, id -> 0, id -> id.equals("obsidian") ? 12 : 0, new HashSet<>(), 30));
    }

    // ---- as it goes (base_pack_as_it_goes): the takes from the container just looked into, and the pass over

    @Test
    public void asItGoesOnByDefault() {
        assertTrue(BasePack.asItGoes());
    }

    // a line met by the first chest's iron boots takes the diamond ones a later chest holds; never a worse pair
    @Test
    public void aBetterPieceLaterIsTaken() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("boots", BOOTS, 1));
        Map<String, Integer> here = Map.of("diamond_boots", 1);
        assertEquals(new BasePack.Take("boots", "diamond_boots", 1),
                BasePack.next(lines, id -> id.equals("iron_boots") ? 1 : 0, id -> here.getOrDefault(id, 0), new HashSet<>(), 30, true));
        // without upgrades, as the takes after the last look go: the line is met
        assertNull(BasePack.next(lines, id -> id.equals("iron_boots") ? 1 : 0, id -> here.getOrDefault(id, 0), new HashSet<>(), 30, false));
        // worse than the bag's: left
        Map<String, Integer> worse = Map.of("iron_boots", 1, "golden_boots", 1);
        assertNull(BasePack.next(lines, id -> id.equals("diamond_boots") ? 1 : 0, id -> worse.getOrDefault(id, 0), new HashSet<>(), 30, true));
        // an upgrade whose take brought nothing is not asked again
        assertNull(BasePack.next(lines, id -> id.equals("iron_boots") ? 1 : 0, id -> here.getOrDefault(id, 0),
                new HashSet<>(Set.of(BasePack.key("boots", "diamond_boots"))), 30, true));
    }

    // the stone sword line met by an iron sword: a diamond one here is taken for it, and it meets the sword lines after it
    @Test
    public void aBetterSwordMeetsTheLinesAfterIt() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("stone sword", SWORDS, 1),
                new BasePack.Line("nether sword", SWORDS.subList(3, 5), 1));
        Map<String, Integer> bag = new HashMap<>(Map.of("iron_sword", 1));
        Map<String, Integer> here = Map.of("diamond_sword", 1);
        BasePack.Take t = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> here.getOrDefault(id, 0), new HashSet<>(), 30, true);
        assertEquals(new BasePack.Take("stone sword", "diamond_sword", 1), t);
        bag.put("diamond_sword", 1);
        assertNull(BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> here.getOrDefault(id, 0) - bag.getOrDefault(id, 0), new HashSet<>(), 30, true));
    }

    // a stock and a line of no tier are never taken again once met
    @Test
    public void noUpgradeForStocksOrNoTier() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("food", List.of("cooked_beef", "bread"), 16),
                new BasePack.Line("shield", List.of("shield"), 1));
        Map<String, Integer> bag = Map.of("cooked_beef", 16, "shield", 1);
        Map<String, Integer> here = Map.of("bread", 32, "shield", 1);
        assertNull(BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> here.getOrDefault(id, 0), new HashSet<>(), 30, true));
    }

    // a container whose walk ran fifteen seconds without it opening, or whose walk gave up, is passed over
    @Test
    public void passOverAfterFifteenSecondsUnopened() {
        assertFalse(BasePack.passOver(15 * 20 - 1, false, false));
        assertTrue(BasePack.passOver(15 * 20, false, false));
        // open once: the look's and the take's own clocks go on as before
        assertFalse(BasePack.passOver(60 * 20, true, false));
        assertTrue(BasePack.passOver(1, false, true));
        assertTrue(BasePack.passOver(1, true, true));
    }

    // (pack_pass_again) a walk that comes closer never runs the clock out, however far the container
    @Test
    public void theClockCountsTheTicksThatComeNoCloser() {
        BasePack.WalkClock c = new BasePack.WalkClock();
        for (int t = 0; t < 400; t++) c.tick(t, 100 - t * 0.2, true);
        assertFalse(BasePack.passOver(c.ran(), false, false));
        // and one that stands before it does, in fifteen seconds
        for (int t = 400; t < 400 + 15 * 20 + 5; t++) c.tick(t, 20, true);
        assertTrue(BasePack.passOver(c.ran(), false, false));
    }

    // a flight takes the feet for a while and ends far off: the clock begins again
    @Test
    public void theClockStartsAgainAfterABreak() {
        BasePack.WalkClock c = new BasePack.WalkClock();
        for (int t = 0; t < 250; t++) c.tick(t, 5, true);
        assertTrue(c.ran() > 200);
        c.tick(450, 40, true);
        assertEquals(0, c.ran());
        // off: every tick counts, through the break
        BasePack.WalkClock old = new BasePack.WalkClock();
        for (int t = 0; t < 250; t++) old.tick(t, 5 - t * 0.01, false);
        old.tick(450, 40, false);
        assertEquals(251, old.ran());
    }

    @Test
    public void worthAnotherWalkWhenShortAndPossiblyThere() {
        assertTrue(BasePack.worthAgain(true, false, false));
        assertTrue(BasePack.worthAgain(true, true, true));
        assertFalse(BasePack.worthAgain(true, true, false));
        assertFalse(BasePack.worthAgain(false, false, true));
    }

    // a potion of a kind: the fire resistance line counts and takes only potions of fire resistance, never the bag's or the
    // chest's water bottles (the item alone, "potion", is both)
    @Test
    public void theFireResistanceLineTakesNoWaterBottles() {
        List<String> fire = List.of("potion{long_fire_resistance}", "potion{fire_resistance}", "splash_potion{fire_resistance}");
        List<BasePack.Line> lines = List.of(new BasePack.Line("fire resistance", fire, 4));
        Map<String, Integer> bag = Map.of("potion", 3, "potion{water}", 3);
        Map<String, Integer> here = Map.of("potion", 5, "potion{water}", 3, "potion{fire_resistance}", 2);
        BasePack.Take t = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> here.getOrDefault(id, 0), new HashSet<>(), 30);
        assertEquals(new BasePack.Take("fire resistance", "potion{fire_resistance}", 2), t);
        Map<String, Integer> waterOnly = Map.of("potion", 3, "potion{water}", 3);
        assertNull(BasePack.next(lines, id -> 0, id -> waterOnly.getOrDefault(id, 0), new HashSet<>(), 30));
    }

    @Test
    public void aKindIsTheItemAndItsPotionInBraces() {
        assertTrue(BasePack.kind("potion{fire_resistance}"));
        assertTrue(BasePack.kind("splash_potion{long_fire_resistance}"));
        assertFalse(BasePack.kind("potion"));
        assertFalse(BasePack.kind("{fire_resistance}"));
        assertEquals("potion", BasePack.kindItem("potion{fire_resistance}"));
        assertEquals("splash_potion", BasePack.kindItem("minecraft:splash_potion{fire_resistance}"));
        assertEquals("iron_sword", BasePack.kindItem("minecraft:iron_sword"));
    }

    // what only counts for a line meets it but is never taken for it: a magma cream meets the cream's second blaze powder
    @Test
    public void whatOnlyCountsMeetsTheLineAndIsNeverTaken() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("blaze powder for the cream", List.of("blaze_powder"), 2, List.of("magma_cream")));
        Map<String, Integer> base = Map.of("blaze_powder", 5, "magma_cream", 5);
        // a cream and a powder in the bag: met
        Map<String, Integer> withCream = Map.of("magma_cream", 1, "blaze_powder", 1);
        assertNull(BasePack.next(lines, id -> withCream.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), new HashSet<>(), 30));
        assertEquals(List.of(), BasePack.missing(lines, id -> withCream.getOrDefault(id, 0)));
        // no cream: two powders, never a cream for it
        assertEquals(new BasePack.Take("blaze powder for the cream", "blaze_powder", 2),
                BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 30));
        assertNull(BasePack.next(lines, id -> 0, id -> id.equals("magma_cream") ? 5 : 0, new HashSet<>(), 30));
        assertEquals(List.of("blaze powder for the cream"), BasePack.missing(lines, id -> 0));
        // a line of three makes one with the plain constructor: nothing else counts
        assertEquals(List.of(), new BasePack.Line("bow", List.of("bow"), 1).counts());
    }

    // (pack_order_makings) what the order's own recipe tree takes from the base: a line an item, met once the bag holds the
    // take on top of what it holds now, taken whole
    @Test
    public void theOrdersMakingsAreTakenAsTheRecipeNeedsThem() {
        assertTrue(BasePack.orderMakings());
        Map<String, Integer> base = Map.of("iron_ingot", 10, "cobblestone", 64);
        Map<String, Integer> takes = new java.util.LinkedHashMap<>();
        takes.put("minecraft:iron_ingot", 3);
        takes.put("cobblestone", 0);
        List<BasePack.Line> lines = BasePack.forOrder(takes, id -> 0);
        assertEquals(1, lines.size());
        assertEquals(BasePack.FOR_ORDER + "iron_ingot", lines.get(0).name());
        assertTrue(lines.get(0).whole());
        assertFalse(lines.get(0).stock());
        // three of the ten, and with a nearly full bag as well
        assertEquals(new BasePack.Take(BasePack.FOR_ORDER + "iron_ingot", "iron_ingot", 3),
                BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 1));
        // taken: met
        assertNull(BasePack.next(lines, id -> id.equals("iron_ingot") ? 3 : 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 30));
        assertEquals(List.of(), BasePack.missing(lines, id -> id.equals("iron_ingot") ? 3 : 0));
    }

    // the take is what the bag lacks (the planner used the bag first): an ingot in the bag and two to take make a line of three
    @Test
    public void theOrdersTakeComesOnTopOfTheBag() {
        Map<String, Integer> bag = Map.of("iron_ingot", 1);
        List<BasePack.Line> lines = BasePack.forOrder(Map.of("iron_ingot", 2), id -> bag.getOrDefault(id, 0));
        assertEquals(3, lines.get(0).count());
        assertEquals(new BasePack.Take(BasePack.FOR_ORDER + "iron_ingot", "iron_ingot", 2),
                BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> 10, new HashSet<>(), 30));
        // nothing to take, no line
        assertEquals(List.of(), BasePack.forOrder(Map.of(), id -> 0));
        assertEquals(List.of(), BasePack.forOrder(null, id -> 0));
    }

    // mobs38 run 22: dead with the set in the bag, between two chests
    @Test
    public void theArmourGoesOnBeforeTheNextChestWithAMonsterNear() {
        org.junit.Assert.assertTrue(BasePack.dressFirst(true, 3, 0));
        org.junit.Assert.assertFalse("nobody near", BasePack.dressFirst(false, 3, 0));
        org.junit.Assert.assertFalse("all on", BasePack.dressFirst(true, 0, 10));
        org.junit.Assert.assertFalse("it does not go on: the pass goes on", BasePack.dressFirst(true, 3, BasePack.DRESS_TICKS));
    }
}
