package adris.altoclef.util.helpers;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (leaf_loot_hand) an order for an apple or a sapling breaks leaves without shears, an order for the leaves with them
public class ToolPickLeafTest {

    @BeforeClass
    public static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static boolean wants(Item wanted, Block... blocks) {
        return ToolPick.wantsLeafLoot(blocks, Set.of(wanted));
    }

    @Test
    public void onByDefault() {
        assertTrue(ToolPick.leafLootOn());
    }

    @Test
    public void appleAndSaplingFallOutOfLeaves() {
        assertTrue(wants(Items.APPLE, Blocks.OAK_LEAVES));
        assertTrue(wants(Items.BIRCH_SAPLING, Blocks.BIRCH_LEAVES));
    }

    @Test
    public void leavesThemselvesAndOtherBlocksDoNot() {
        assertFalse(wants(Items.OAK_LEAVES, Blocks.OAK_LEAVES));
        assertFalse(wants(Items.OAK_LEAVES, Blocks.BIRCH_LEAVES, Blocks.OAK_LEAVES));
        assertFalse(wants(Items.SHORT_GRASS, Blocks.SHORT_GRASS));
        assertFalse(wants(Items.COAL, Blocks.COAL_ORE));
    }

    @Test
    public void aHoeIsMadeOnlyFromTheBag() {
        assertEquals("iron_hoe", ToolPick.leafHoeToMake(false, 2, 64, 2, true));
        // the iron is gone, or there was none
        assertEquals("stone_hoe", ToolPick.leafHoeToMake(false, 1, 2, 2, true));
        assertNull(ToolPick.leafHoeToMake(false, 1, 1, 2, true));
        assertNull(ToolPick.leafHoeToMake(true, 2, 64, 2, true));
        assertNull(ToolPick.leafHoeToMake(false, 2, 64, 1, true));
        assertNull(ToolPick.leafHoeToMake(false, 2, 64, 2, false));
    }

    @Test
    public void shearsAreNoToolForALeafOnlyWhileTheOrderMines() {
        net.minecraft.world.item.ItemStack shears;
        try {
            shears = new net.minecraft.world.item.ItemStack(Items.SHEARS);
        } catch (RuntimeException | Error e) {
            org.junit.Assume.assumeNoException("item components are not bound in this test run", e);
            return;
        }
        ToolPick.leafLoot(System.currentTimeMillis() + 60_000);
        try {
            assertTrue(ToolPick.leafKeptOff(shears, Blocks.OAK_LEAVES.defaultBlockState()));
            assertFalse(ToolPick.leafKeptOff(shears, Blocks.COBWEB.defaultBlockState()));
            ToolPick.leafLoot(0);
            assertFalse(ToolPick.leafKeptOff(shears, Blocks.OAK_LEAVES.defaultBlockState()));
        } finally {
            ToolPick.leafLoot(0);
        }
    }
}
