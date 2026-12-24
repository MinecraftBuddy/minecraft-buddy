package adris.altoclef.tasks.resources;

import adris.altoclef.TaskCatalogue;
import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.ItemHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class CraftWithMatchingPlanksTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void everyPlankHasItsWood() {
        for (Item planks : ItemHelper.PLANKS) {
            ItemHelper.WoodItems wood = CraftWithMatchingPlanksTask.woodOf(planks);
            assertNotNull(planks.toString(), wood);
            assertNotNull(planks.toString(), wood.sign);
        }
        assertSame(Items.OAK_SIGN, CraftWithMatchingPlanksTask.woodOf(Items.OAK_PLANKS).sign);
        assertSame(Items.BAMBOO_SIGN, CraftWithMatchingPlanksTask.woodOf(Items.BAMBOO_PLANKS).sign);
        assertSame(Items.BAMBOO_RAFT, CraftWithMatchingPlanksTask.woodOf(Items.BAMBOO_PLANKS).boat);
        assertNull(CraftWithMatchingPlanksTask.woodOf(null));
        assertNull(CraftWithMatchingPlanksTask.woodOf(Items.DIRT));
    }

    @Test
    public void onlyBambooPlanksAreCountedWhole() {
        for (Item planks : ItemHelper.PLANKS) {
            boolean bamboo = planks == Items.BAMBOO_PLANKS;
            assertTrue(planks.toString(), bamboo == CraftWithMatchingPlanksTask.countedWhole(new Item[]{planks}));
        }
        // any planks will do: the logs in the bag end the gathering as before
        assertFalse(CraftWithMatchingPlanksTask.countedWhole(ItemHelper.PLANKS));
        assertTrue(TaskCatalogue.taskExists(Items.BAMBOO_PLANKS));
    }
}
