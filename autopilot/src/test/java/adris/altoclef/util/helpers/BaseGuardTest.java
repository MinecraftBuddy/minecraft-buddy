package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// nothing of a player's base broken or built during an order from it (base_no_break): the base's box round the bed, and the
// ore of the ordered item, the one thing that may still be mined in it
public class BaseGuardTest {

    @Test
    public void onByDefault() {
        assertTrue(BaseGuard.on());
    }

    @Test
    public void boxHoldsSixteenEachWay() {
        BaseGuard.Box box = new BaseGuard.Box(100, 64, -200, 16);
        assertTrue(box.contains(100, 64, -200));
        assertTrue(box.contains(116, 48, -184));
        assertTrue(box.contains(84, 80, -216));
        assertFalse(box.contains(117, 64, -200));
        assertFalse(box.contains(100, 47, -200));
        assertFalse(box.contains(100, 64, -183));
        // a corner of the box is in it, where the chests' sphere of 16 is not
        assertTrue(box.contains(116, 80, -216));
    }

    @Test
    public void oreOfTheItem() {
        assertEquals("iron", BaseGuard.oreOf("raw_iron"));
        assertEquals("iron", BaseGuard.oreOf("iron_ingot"));
        assertEquals("gold", BaseGuard.oreOf("minecraft:gold_nugget"));
        assertEquals("diamond", BaseGuard.oreOf("diamond"));
        assertEquals("lapis", BaseGuard.oreOf("lapis_lazuli"));
        assertEquals("quartz", BaseGuard.oreOf("quartz"));
        assertEquals("ancient_debris", BaseGuard.oreOf("netherite_scrap"));
        assertEquals("coal", BaseGuard.oreOf("deepslate_coal_ore"));
        // mined from no ore: nothing of the box may be mined
        assertNull(BaseGuard.oreOf("blaze_rod"));
        assertNull(BaseGuard.oreOf("oak_log"));
        assertNull(BaseGuard.oreOf("cobblestone"));
        assertNull(BaseGuard.oreOf(null));
    }

    @Test
    public void onlyThatOreIsMined() {
        assertTrue(BaseGuard.mineable("iron", "iron_ore"));
        assertTrue(BaseGuard.mineable("iron", "deepslate_iron_ore"));
        assertTrue(BaseGuard.mineable("gold", "nether_gold_ore"));
        assertTrue(BaseGuard.mineable("quartz", "nether_quartz_ore"));
        assertTrue(BaseGuard.mineable("ancient_debris", "ancient_debris"));
        assertFalse(BaseGuard.mineable("iron", "gold_ore"));
        assertFalse(BaseGuard.mineable("iron", "iron_block"));
        assertFalse(BaseGuard.mineable("iron", "chest"));
        assertFalse(BaseGuard.mineable("iron", "oak_planks"));
        assertFalse(BaseGuard.mineable(null, "iron_ore"));
    }

    // (base_own_cells) the cells the buddy dug out or built in are the buddy's own, not the base's
    @Test
    public void ownCellsOnByDefault() {
        assertTrue(BaseGuard.ownOn());
    }

    @Test
    public void aCellOfTheBoxBecomesOwn() {
        BaseGuard.clear();
        BaseGuard.Box box = new BaseGuard.Box(100, 64, -200, 16);
        assertFalse(BaseGuard.ownCell(107, 65, -195));
        assertTrue(BaseGuard.own(box, 107, 65, -195));
        assertTrue(BaseGuard.ownCell(107, 65, -195));
        // its neighbours are not
        assertFalse(BaseGuard.ownCell(107, 66, -195));
        assertFalse(BaseGuard.ownCell(108, 65, -195));
        assertFalse(BaseGuard.ownCell(107, 65, -194));
        // outside the box nothing is taken in, and with no box neither
        assertFalse(BaseGuard.own(box, 117, 65, -195));
        assertFalse(BaseGuard.ownCell(117, 65, -195));
        assertFalse(BaseGuard.own(null, 107, 64, -195));
        // the order's end forgets them
        BaseGuard.clear();
        assertFalse(BaseGuard.ownCell(107, 65, -195));
    }

    @Test
    public void packKeepsCellsApart() {
        assertTrue(BaseGuard.pack(1, 2, 3) != BaseGuard.pack(1, 3, 2));
        assertTrue(BaseGuard.pack(-1, 64, -1) != BaseGuard.pack(1, 64, 1));
        assertTrue(BaseGuard.pack(30000, 92, 8000) != BaseGuard.pack(30000, 93, 8000));
        assertTrue(BaseGuard.pack(90000, -60, -4000) != BaseGuard.pack(90000, 60, -4000));
        assertEquals(BaseGuard.pack(90000, 72, -4000), BaseGuard.pack(90000, 72, -4000));
    }

    @Test
    public void aPlacementFillsAnOpenCell() {
        assertTrue(BaseGuard.placedIn(true, false));
        // a door that swings, a chest that opens: the cell held a block before
        assertFalse(BaseGuard.placedIn(false, false));
        // a bucket's water, or nothing put there
        assertFalse(BaseGuard.placedIn(true, true));
        assertFalse(BaseGuard.placedIn(false, true));
    }

    // (base_guard_give_way) the guard never leaves the buddy without a way out
    @Test
    public void giveWayOnByDefault() {
        assertTrue(BaseGuard.giveWayOn());
    }

    @Test
    public void aHitByLavaInTheBoxLetsThePlacesGo() {
        BaseGuard.GiveWay w = new BaseGuard.GiveWay();
        assertNull(w.tick(100, true, 5, 64, 5, 0, false));
        assertEquals(0, w.level());
        String line = w.tick(101, true, 5, 64, 5, 0, true);
        assertNotNull(line);
        assertTrue(line.contains("lava or fire"));
        assertEquals(1, w.level());
        // out of the box: the guard holds again at once
        assertNotNull(w.tick(102, false, 30, 64, 5, 0, false));
        assertEquals(0, w.level());
        // a hit outside the box changes nothing
        assertNull(w.tick(103, false, 30, 64, 5, 0, true));
        assertEquals(0, w.level());
    }

    @Test
    public void shutInItGivesWayInTwoSteps() {
        BaseGuard.GiveWay w = new BaseGuard.GiveWay();
        long t = 1000;
        int exhausted = 0;
        w.tick(t, true, 5, 64, 5, exhausted, false);
        // ten seconds at one spot, a search that searched all it could reach every two seconds
        String gave = null;
        for (int i = 1; i <= BaseGuard.GiveWay.STUCK_TICKS; i++) {
            if (i % 40 == 0) exhausted++;
            String line = w.tick(t + i, true, 5 + (i % 2), 64, 5, exhausted, false);
            if (line != null) gave = line;
        }
        assertNotNull(gave);
        assertTrue(gave.contains("no way"));
        assertEquals(1, w.level());
        t += BaseGuard.GiveWay.STUCK_TICKS;
        // still shut in: the breaks thirty seconds after the places
        String broke = null;
        for (int i = 1; i <= BaseGuard.GiveWay.BREAK_TICKS; i++) {
            if (i % 40 == 0) exhausted++;
            String line = w.tick(t + i, true, 5, 64, 5, exhausted, false);
            if (line != null) broke = line;
        }
        assertNotNull(broke);
        assertTrue(broke.contains("breaking natural blocks"));
        assertEquals(2, w.level());
        t += BaseGuard.GiveWay.BREAK_TICKS;
        // out: four blocks from the spot for ten seconds, and the guard holds again
        String held = null;
        for (int i = 1; i <= BaseGuard.GiveWay.CLEAR_TICKS + 1; i++) {
            String line = w.tick(t + i, true, 9, 64, 5, exhausted, false);
            if (line != null) held = line;
        }
        assertNotNull(held);
        assertTrue(held.contains("holds again"));
        assertEquals(0, w.level());
    }

    @Test
    public void walkingAboutOrSearchesThatRanOutAreNoTrap() {
        BaseGuard.GiveWay w = new BaseGuard.GiveWay();
        int exhausted = 0;
        // the feet move on every two seconds: the spot starts over, whatever the searches do
        for (int i = 0; i <= 2 * BaseGuard.GiveWay.STUCK_TICKS; i++) {
            if (i % 20 == 0) exhausted++;
            assertNull(w.tick(i, true, i / 40 * 3, 64, 5, exhausted, false));
        }
        assertEquals(0, w.level());
        // at one spot with only two exhausted searches in ten seconds: no trap either
        BaseGuard.GiveWay v = new BaseGuard.GiveWay();
        exhausted = 0;
        for (int i = 0; i <= 2 * BaseGuard.GiveWay.STUCK_TICKS; i++) {
            if (i % 120 == 60) exhausted++;
            assertNull(v.tick(i, true, 5, 64, 5, exhausted, false));
        }
        assertEquals(0, v.level());
    }

    // (base_under_give_way) under the base's ground with blocks in the bag, searches that run out of time every two seconds: the
    // places go after ten seconds at one spot; the same searches above the ground, or with the switch off, give nothing
    @Test
    public void underTheBaseTimedOutSearchesLetThePlacesGo() {
        for (boolean under : new boolean[]{true, false}) {
            BaseGuard.GiveWay w = new BaseGuard.GiveWay();
            long t = 1000;
            int failures = 0;
            String gave = null;
            for (int i = 0; i <= BaseGuard.GiveWay.STUCK_TICKS + 40; i++) {
                if (i % 40 == 20) failures++;
                String line = w.tick(t + i, true, 5 + (i % 2), 71, 5, 0, failures, false, under, false);
                if (line != null) gave = line;
            }
            if (under) {
                assertNotNull(gave);
                assertTrue(gave.contains("under the base's ground"));
                assertEquals(1, w.level());
            } else {
                assertEquals(null, gave);
                assertEquals(0, w.level());
            }
        }
    }

    // (base_portal_cast) in a pit under the base's ground with no block to place, searches that run out of time and never out
    // of cells: the breaks at once after thirty seconds at one spot, no exhausted search needed (smoke of 29 Nov 2026, t7)
    @Test
    public void aPitUnderTheBaseWithNoBlocksLetsTheBreaksGo() {
        BaseGuard.GiveWay w = new BaseGuard.GiveWay();
        long t = 1000;
        int failures = 0;
        String gave = null;
        for (int i = 0; i <= BaseGuard.GiveWay.PIT_TICKS; i++) {
            if (i % 100 == 50) failures++;
            String line = w.tick(t + i, true, 5 + (i % 2), 59, 5, 0, failures, true, false);
            if (line != null) gave = line;
        }
        assertNotNull(gave);
        assertTrue(gave.contains("under the base's ground"));
        assertEquals(2, w.level());
        // out of the pit, the guard holds again as after any give-way
        String held = null;
        for (int i = 1; i <= BaseGuard.GiveWay.CLEAR_TICKS + 1; i++) {
            String line = w.tick(t + BaseGuard.GiveWay.PIT_TICKS + i, true, 9, 64, 5, 0, failures, false, false);
            if (line != null) held = line;
        }
        assertNotNull(held);
        assertEquals(0, w.level());
    }

    // not in a pit (blocks in the bag, or level with the bed), or the feet moving, or too few failures: no breaks for it
    @Test
    public void noPitNoBreaks() {
        for (boolean pit : new boolean[]{false, true}) {
            BaseGuard.GiveWay w = new BaseGuard.GiveWay();
            int failures = 0;
            for (int i = 0; i <= 2 * BaseGuard.GiveWay.PIT_TICKS; i++) {
                if (i % 100 == 50) failures++;
                // the pit: the feet move on every five seconds
                int x = pit ? i / 100 * 3 : 5;
                assertNull(w.tick(i, true, x, 59, 5, 0, failures, pit, false));
            }
            assertEquals(0, w.level());
        }
        BaseGuard.GiveWay v = new BaseGuard.GiveWay();
        int failures = 0;
        for (int i = 0; i <= 2 * BaseGuard.GiveWay.PIT_TICKS; i++) {
            // one failed search in thirty seconds
            if (i % 600 == 300) failures++;
            assertNull(v.tick(i, true, 5, 59, 5, 0, failures, true, false));
        }
        assertEquals(0, v.level());
        // two below the bed is under its ground, one is not
        BaseGuard.Box box = new BaseGuard.Box(0, 64, 0, 16);
        assertTrue(BaseGuard.pitDepth(box, 62));
        assertTrue(BaseGuard.pitDepth(box, 59));
        assertFalse(BaseGuard.pitDepth(box, 63));
        assertFalse(BaseGuard.pitDepth(box, 64));
    }

    @Test
    public void whatTheGuardLetsGoAtEachLevel() {
        // nothing at level 0 but the order's ore
        assertFalse(BaseGuard.gives(0, false, null, "air"));
        assertFalse(BaseGuard.gives(0, false, null, "lava"));
        assertFalse(BaseGuard.gives(0, true, null, "stone"));
        assertTrue(BaseGuard.gives(0, true, "iron", "iron_ore"));
        // level 1: a block into lava, fire or air, no break
        assertTrue(BaseGuard.gives(1, false, null, "lava"));
        assertTrue(BaseGuard.gives(1, false, null, "minecraft:fire"));
        assertTrue(BaseGuard.gives(1, false, null, "air"));
        assertFalse(BaseGuard.gives(1, false, null, "water"));
        assertFalse(BaseGuard.gives(1, false, null, "chest"));
        assertFalse(BaseGuard.gives(1, true, null, "stone"));
        // level 2: natural blocks broken too, never the base's own
        assertTrue(BaseGuard.gives(2, true, null, "stone"));
        assertTrue(BaseGuard.gives(2, true, null, "dirt"));
        assertTrue(BaseGuard.gives(2, true, null, "deepslate"));
        assertTrue(BaseGuard.gives(2, true, null, "netherrack"));
        assertTrue(BaseGuard.gives(2, true, null, "deepslate_coal_ore"));
        for (String kept : new String[]{"chest", "barrel", "yellow_bed", "crafting_table", "furnace", "oak_door", "glass",
                "oak_planks", "cobblestone", "stone_bricks", "white_wool", "brewing_stand", "obsidian"}) {
            assertFalse(kept, BaseGuard.gives(2, true, null, kept));
        }
    }

    // (base_grounds) the grounds: a column of GROUNDS round the bed at every height, outside the box
    @Test
    public void theGroundsAreAColumnRoundTheBoxAtEveryHeight() {
        BaseGuard.Box box = new BaseGuard.Box(100, 110, 200, 16);
        assertFalse(box.inGrounds(100, 110, 200));
        assertFalse(box.inGrounds(116, 126, 216));
        assertTrue(box.inGrounds(117, 110, 200));
        assertTrue(box.inGrounds(100 - 53, 95, 200 - 40));
        assertTrue(box.inGrounds(100, 110 - 60, 200));
        assertTrue(box.inGrounds(100, 319, 200));
        assertTrue(box.inGrounds(100 + BaseGuard.GROUNDS, 70, 200 - BaseGuard.GROUNDS));
        assertFalse(box.inGrounds(100 + BaseGuard.GROUNDS + 1, 70, 200));
        assertFalse(box.inGrounds(100, 70, 200 - BaseGuard.GROUNDS - 1));
    }

    // (base_grounds) in the grounds only ground, small plants, a tree's leaves and the order's ore are broken
    @Test
    public void theGroundsKeepAPlayersBlocks() {
        for (String ground : new String[]{"stone", "dirt", "grass_block", "sand", "gravel", "deepslate", "coal_ore",
                "short_grass", "tall_grass", "dandelion", "snow", "vine"}) {
            assertTrue(ground, BaseGuard.groundsBreak(null, ground, false));
        }
        assertTrue(BaseGuard.groundsBreak("iron", "deepslate_iron_ore", false));
        for (String kept : new String[]{"white_wool", "oak_log", "oak_planks", "glass", "cobblestone", "stone_bricks", "wheat",
                "hay_block", "oak_fence", "oak_sapling", "chest", "crafting_table", "torch", "cocoa", "farmland"}) {
            assertFalse(kept, BaseGuard.groundsBreak(null, kept, false));
        }
        assertFalse(BaseGuard.groundsBreak(null, "oak_leaves", false));
        assertTrue(BaseGuard.groundsBreak(null, "oak_leaves", true));
    }

    // (base_hung_keep) an item frame on a wall facing north at (10, 64, 20): its own cell and the wall's cell behind it
    @Test
    public void aFramesCellAndItsWallAreKept() {
        java.util.Set<Long> cells = new java.util.HashSet<>();
        // a frame facing north hangs on the north face of the wall block at z 21: its box is the last 1/16 of cell z 20,
        // 12/16 wide and high
        net.minecraft.world.phys.AABB frame = new net.minecraft.world.phys.AABB(10.125, 64.125, 20.9375, 10.875, 64.875, 21.0);
        BaseGuard.hungCells(frame, net.minecraft.core.Direction.NORTH, cells);
        assertTrue(cells.contains(BaseGuard.pack(10, 64, 20)));
        assertTrue(cells.contains(BaseGuard.pack(10, 64, 21)));
        assertFalse(cells.contains(BaseGuard.pack(10, 64, 19)));
        assertFalse(cells.contains(BaseGuard.pack(11, 64, 20)));
        assertFalse(cells.contains(BaseGuard.pack(10, 65, 20)));
        assertEquals(2, cells.size());
    }
    // (order_end_places) a cell is the buddy's own block still while it holds the block put there
    @Test
    public void aPlacedBlockStillStandsOnlyAsItWasPut() {
        assertTrue(BaseGuard.stillPlaced("cobblestone", "cobblestone"));
        assertFalse(BaseGuard.stillPlaced("cobblestone", "air"));
        assertFalse(BaseGuard.stillPlaced("cobblestone", "oak_planks"));
        assertFalse(BaseGuard.stillPlaced(null, "cobblestone"));
    }

    @Test
    public void sandstoneIsALayerAndNotPlainGround() {
        for (String b : new String[]{"sandstone", "minecraft:sandstone", "red_sandstone", "terracotta", "orange_terracotta", "packed_ice", "blue_ice"}) {
            assertTrue(b, BaseGuard.layer(b));
            // in the base's box and wherever it shows a side it stays the base's
            assertFalse(b, BaseGuard.natural(b));
            assertFalse(b, BaseGuard.groundsBreak(null, b, false));
        }
        // what only a player makes
        for (String b : new String[]{"cut_sandstone", "smooth_sandstone", "chiseled_sandstone", "blue_terracotta",
                "white_glazed_terracotta", "stone_bricks", "cobblestone", "ice", null}) {
            assertFalse(String.valueOf(b), BaseGuard.layer(b));
        }
    }

    @Test
    public void aLayerIsBuriedBetweenGroundAndTheBuddysOwnDig() {
        assertTrue(BaseGuard.buriedSide("stone", false));
        assertTrue(BaseGuard.buriedSide("sandstone", false));
        assertTrue(BaseGuard.buriedSide("sand", false));
        assertTrue(BaseGuard.buriedSide("air", true));
        // a wall shows a side to the room, the garden or the window
        assertFalse(BaseGuard.buriedSide("air", false));
        assertFalse(BaseGuard.buriedSide("cave_air", false));
        assertFalse(BaseGuard.buriedSide("glass", false));
        assertFalse(BaseGuard.buriedSide("oak_planks", false));
        assertFalse(BaseGuard.buriedSide("water", false));
    }

    // dag15mobs run 10: a staircase begun 14 blocks from the bed, no step of it with a path
    @Test
    public void aStaircaseBeginsOffTheBase() {
        BaseGuard.Box box = new BaseGuard.Box(100, 64, -200, 16);
        org.junit.Assert.assertArrayEquals(new int[]{120, -197}, box.wayOff(105, 64, -197));
        org.junit.Assert.assertArrayEquals(new int[]{98, -220}, box.wayOff(98, 60, -210));
        org.junit.Assert.assertArrayEquals("at its edge", new int[]{120, -200}, box.wayOff(117, 64, -200));
        org.junit.Assert.assertNull("off it", box.wayOff(118, 64, -200));
        org.junit.Assert.assertNull("where it leads", box.wayOff(120, 64, -197));
        org.junit.Assert.assertNull("deep under it", box.wayOff(100, 40, -200));
    }

    // trapbasis runs 1 and 8: a cave turned the staircase round, back into the box it had just left
    @Test
    public void aStaircaseDoesNotTurnBackIntoTheBase() {
        BaseGuard.Box box = new BaseGuard.Box(100, 64, -200, 16);
        // just off its east side: the way on, a quarter right, half round (back in), a quarter left
        org.junit.Assert.assertArrayEquals(new boolean[]{false, false, true, false}, box.waysIn(118, 60, -200, 1, 0));
        org.junit.Assert.assertArrayEquals(new boolean[]{true, false, false, false}, box.waysIn(118, 60, -200, -1, 0));
        org.junit.Assert.assertArrayEquals("further off", new boolean[4], box.waysIn(119, 60, -200, -1, 0));
        org.junit.Assert.assertArrayEquals("under it", new boolean[4], box.waysIn(100, 46, -200, 1, 0));
    }
}
