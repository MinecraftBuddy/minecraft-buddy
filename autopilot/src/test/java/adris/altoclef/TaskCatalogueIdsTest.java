package adris.altoclef;

import adris.altoclef.util.helpers.ItemFixture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// an order goes by the item's own id: the catalogue answers to it as well as to its own names (TaskCatalogue.itemIdAliases)
public class TaskCatalogueIdsTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(path));
    }

    @Test
    public void theWoodsAnswerToTheirIds() {
        // the nether's stems went by crimson_log and warped_log only (realfort-bos-proef r3)
        assertTrue(TaskCatalogue.taskExists("crimson_stem"));
        assertTrue(TaskCatalogue.taskExists("warped_stem"));
        assertTrue(TaskCatalogue.taskExists("stripped_crimson_stem"));
        assertTrue(TaskCatalogue.taskExists("stripped_oak_log"));
        // the old names stay
        assertTrue(TaskCatalogue.taskExists("crimson_log"));
        assertTrue(TaskCatalogue.taskExists("oak_log"));
        // and an id that was a name already keeps its own entry, no alias
        assertFalse(TaskCatalogue.isAlias("oak_log"));
    }

    @Test
    public void anAliasOnlyForAFreeIdOfOneItem() {
        Map<String, Item[]> names = new HashMap<>();
        names.put("crimson_log", new Item[]{item("crimson_stem")});
        // the id is a name already: none
        names.put("oak_log", new Item[]{item("oak_log")});
        names.put("oak_other", new Item[]{item("oak_log")});
        // two items: none
        names.put("wool", new Item[]{item("white_wool"), item("red_wool")});
        // two names of one free id: the first in sorted order
        names.put("b_name", new Item[]{item("warped_stem")});
        names.put("a_name", new Item[]{item("warped_stem")});
        Map<String, String> out = TaskCatalogue.itemIdAliasesOf(names);
        assertEquals("crimson_log", out.get("crimson_stem"));
        assertEquals("a_name", out.get("warped_stem"));
        assertEquals(2, out.size());
    }
}
