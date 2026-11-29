package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
}
