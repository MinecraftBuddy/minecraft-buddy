package adris.altoclef;

import adris.altoclef.util.helpers.ItemFixture;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// the blocks a schematic build can now gather. "has an entry" is what makes a build try for a block, so the colours with
// no dye source must have none or the build waits forever on something nothing can make
public class TaskCatalogueSchematicTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void terracottaAndWoodBlocksAreGettable() {
        for (String name : new String[]{"terracotta", "oak_wood", "stripped_oak_wood", "crimson_hyphae",
                "red_terracotta", "red_glazed_terracotta", "yellow_dye", "white_dye", "purple_dye"}) {
            assertTrue(name, TaskCatalogue.taskExists(name));
        }
        assertTrue(TaskCatalogue.isObtainable(net.minecraft.world.item.Items.TERRACOTTA));
        assertTrue(TaskCatalogue.isObtainable(net.minecraft.world.item.Items.OAK_WOOD));
    }

    @Test
    public void sourcedColoursGetGlassCarpetAndPanes() {
        for (String name : new String[]{"blue_stained_glass", "blue_stained_glass_pane", "lime_carpet", "orange_terracotta"}) {
            assertTrue(name, TaskCatalogue.taskExists(name));
        }
    }

    // (25 Dec 2026) black from ink, brown from cocoa, gray mixed: every colour has its dye and what is dyed with it
    @Test
    public void everyColourGetsWhatIsDyedWithIt() {
        for (net.minecraft.world.item.DyeColor colour : net.minecraft.world.item.DyeColor.values()) {
            String c = colour.getName();
            for (String what : new String[]{"_dye", "_terracotta", "_glazed_terracotta", "_stained_glass", "_stained_glass_pane", "_candle",
                    "_concrete_powder", "_banner", "_wool_slab", "_cushion", "_harness"}) {
                assertTrue(c + what, TaskCatalogue.taskExists(c + what));
            }
        }
    }

    // black, gray and brown wool keep coming from their sheep, not from a squid or a cocoa pod
    @Test
    public void newDyesDoNotTurnTheWool() {
        assertFalse(adris.altoclef.tasks.resources.CollectWoolTaskAccess.dyed(net.minecraft.world.item.DyeColor.BLACK));
        assertFalse(adris.altoclef.tasks.resources.CollectWoolTaskAccess.dyed(net.minecraft.world.item.DyeColor.GRAY));
        assertFalse(adris.altoclef.tasks.resources.CollectWoolTaskAccess.dyed(net.minecraft.world.item.DyeColor.BROWN));
        assertTrue(adris.altoclef.tasks.resources.CollectWoolTaskAccess.dyed(net.minecraft.world.item.DyeColor.LIME));
    }

    // the wide draw's dye stalls (1 Dec 2026): orange, pink, light blue and magenta mixed from the common dyes, as a player
    // does, not looked for as a flower of one biome
    @Test
    public void theRareFlowerDyesAreMixedFromCommonOnes() {
        String[][] mixes = {{"orange_dye", "red_dye", "yellow_dye"}, {"pink_dye", "red_dye", "white_dye"},
                {"light_blue_dye", "blue_dye", "white_dye"}, {"magenta_dye", "purple_dye", "pink_dye"}};
        for (String[] m : mixes) {
            var recipe = TaskCatalogue.recipeOf(m[0]);
            assertTrue(m[0] + " has a recipe", recipe != null);
            java.util.Set<String> parts = new java.util.TreeSet<>();
            for (var slot : recipe.getRecipe().getSlots()) {
                if (slot != null && !slot.isEmpty()) parts.add(slot.getCatalogueName());
            }
            assertTrue(m[0] + " from " + parts, parts.equals(new java.util.TreeSet<>(java.util.List.of(m[1], m[2]))));
            assertTrue(m[0] + " makes two", recipe.getRecipe().outputCount() == 2);
        }
    }

    @Test
    public void strippedNetherWoodIsLeftOut() {
        assertFalse(TaskCatalogue.taskExists("stripped_crimson_hyphae"));
        assertFalse(TaskCatalogue.taskExists("stripped_warped_hyphae"));
    }

    @Test
    public void bambooHasNoWoodBlock() {
        assertFalse(TaskCatalogue.taskExists("bamboo_wood"));
    }
}
