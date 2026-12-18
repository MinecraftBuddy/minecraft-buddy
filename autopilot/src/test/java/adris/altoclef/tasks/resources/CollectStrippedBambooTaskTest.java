package adris.altoclef.tasks.resources;

import adris.altoclef.TaskCatalogue;
import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.ItemHelper;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class CollectStrippedBambooTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void strippedBambooGoesThePlacedBlockWay() {
        assertTrue(CollectStrippedBambooTask.isFor(Items.STRIPPED_BAMBOO_BLOCK));
        assertSame(Items.BAMBOO_BLOCK, ItemHelper.strippedToLogs(Items.STRIPPED_BAMBOO_BLOCK));
        // the catalogue knows it under the wood name, and the hanging sign asks for that name
        assertArrayEquals(new Object[]{Items.STRIPPED_BAMBOO_BLOCK}, TaskCatalogue.getItemMatches("bamboo_stripped_logs"));
        assertTrue(TaskCatalogue.taskExists(Items.STRIPPED_BAMBOO_BLOCK));
        assertTrue(TaskCatalogue.taskExists(Items.BAMBOO_BLOCK));
        assertFalse(TaskCatalogue.needsNether(Items.STRIPPED_BAMBOO_BLOCK));
        assertFalse(TaskCatalogue.needsNether(Items.BAMBOO_HANGING_SIGN));
    }

    @Test
    public void everyOtherStrippedLogKeepsItsLog() {
        for (ItemHelper.WoodItems wood : ItemHelper.getWoodItems()) {
            if (wood.strippedLog == null || wood.strippedLog == Items.STRIPPED_BAMBOO_BLOCK) {
                continue;
            }
            assertFalse(wood.prefix, CollectStrippedBambooTask.isFor(wood.strippedLog));
            assertSame(wood.prefix, wood.log, ItemHelper.strippedToLogs(wood.strippedLog));
        }
        assertSame(Items.OAK_LOG, ItemHelper.strippedToLogs(Items.STRIPPED_OAK_LOG));
        assertSame(Items.WARPED_STEM, ItemHelper.strippedToLogs(Items.STRIPPED_WARPED_STEM));
        // the generic "any stripped log" lists stay without bamboo: no bamboo block stands in the world to strip
        for (int i = 0; i < ItemHelper.STRIPPED_LOGS.length; i++) {
            assertFalse(CollectStrippedBambooTask.isFor(ItemHelper.STRIPPED_LOGS[i]));
        }
    }

    @Test
    public void aHangingSignFetchesItsSixBlocksInOneGo() {
        // one hanging sign craft is six stripped blocks: six bamboo blocks, then place, strip and break each
        assertEquals(6, CollectStrippedBambooTask.blocksToHold(6, 0, 0, false));
        // blocks left over from before are topped up in the same trip
        assertEquals(6, CollectStrippedBambooTask.blocksToHold(6, 0, 2, false));
        assertEquals(4, CollectStrippedBambooTask.blocksToHold(6, 2, 1, false));
    }

    @Test
    public void noFetchWhileBlocksAreLeft() {
        // mid batch: one stripped, five blocks to go
        assertEquals(0, CollectStrippedBambooTask.blocksToHold(6, 1, 5, true));
        // a drop that never came back: the blocks in the bag go first, the last one is fetched when they are out
        assertEquals(0, CollectStrippedBambooTask.blocksToHold(6, 1, 4, true));
        assertEquals(1, CollectStrippedBambooTask.blocksToHold(6, 5, 0, true));
        // done
        assertEquals(0, CollectStrippedBambooTask.blocksToHold(6, 6, 0, true));
        assertEquals(0, CollectStrippedBambooTask.blocksToHold(6, 7, 0, true));
    }

    @Test
    public void noPlacerRunsWithoutABambooBlock() {
        assertFalse(CollectStrippedBambooTask.placerMayRun(0));
        assertTrue(CollectStrippedBambooTask.placerMayRun(1));
        // the bag ran dry mid batch: three stripped, the other three put down by the placer's own click and left standing.
        // the placer is dropped and the next step fetches the three still owed
        assertEquals(3, CollectStrippedBambooTask.blocksToHold(6, 3, 0, true));
    }

    @Test
    public void aHugeCountFetchesAStackAtATime() {
        int huge = 999999;
        assertEquals(CollectStrippedBambooTask.MAX_BATCH, CollectStrippedBambooTask.blocksToHold(huge, 0, 0, false));
        // and none between strips, or every strip would craft one more block
        assertEquals(0, CollectStrippedBambooTask.blocksToHold(huge, 1, 63, true));
        assertEquals(CollectStrippedBambooTask.MAX_BATCH, CollectStrippedBambooTask.blocksToHold(huge, 64, 0, true));
    }
}
