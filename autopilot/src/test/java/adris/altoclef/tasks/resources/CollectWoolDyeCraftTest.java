package adris.altoclef.tasks.resources;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (wool_dye_craft) one colour of wool crafted from white wool and its dye: light blue wool and pink carpet stalled 40 minutes
// killing white sheep (realfort-verf-proef-mc1, 2 Dec 2026)
public class CollectWoolDyeCraftTest {
    @Test
    public void aDyeableColourWithNoSheepOfItIsCrafted() {
        assertTrue(CollectWoolTask.dyeCraft(true, false, true, false));
    }

    @Test
    public void whiteASheepOfTheColourOrNoDyeGoesToTheSheep() {
        assertFalse(CollectWoolTask.dyeCraft(true, true, true, false));
        assertFalse(CollectWoolTask.dyeCraft(true, false, true, true));
        assertFalse(CollectWoolTask.dyeCraft(true, false, false, false));
    }

    @Test
    public void switchedOffAlwaysTheSheep() {
        assertFalse(CollectWoolTask.dyeCraft(false, false, true, false));
    }

    // (wool_dye_step) a bed's endless count (999999) is dyed three at a time, a real count as asked; off, as asked always
    @Test
    public void anEndlessCountIsDyedThreeAtATime() {
        assertEquals(3, CollectWoolTask.dyeTarget(true, 999999, 0));
        assertEquals(5, CollectWoolTask.dyeTarget(true, 999999, 2));
        assertEquals(16, CollectWoolTask.dyeTarget(true, 16, 4));
        assertEquals(999999, CollectWoolTask.dyeTarget(false, 999999, 0));
    }

    @Test
    public void theBedFixesAreOn() {
        assertTrue(adris.altoclef.util.helpers.Tuning.get("bed_own_colour", 0) > 0);
        assertTrue(adris.altoclef.util.helpers.Tuning.get("wool_dye_step", 0) > 0);
    }

    // (wool_dye_any) more wool while the other colours together fall short, then a held colour that is not the one asked for
    @Test
    public void woolOfAnyOtherColourIsDyed() {
        int own = 3;
        int[] held = new int[16];
        assertEquals(-1, CollectWoolTask.dyeFrom(held, own, 4));
        held[own] = 9;
        assertEquals(-1, CollectWoolTask.dyeFrom(held, own, 4));
        held[12] = 3;
        assertEquals(-1, CollectWoolTask.dyeFrom(held, own, 4));
        held[15] = 1;
        assertEquals(12, CollectWoolTask.dyeFrom(held, own, 4));
        // three dyed, one to go: the next colour
        held[12] = 0;
        assertEquals(15, CollectWoolTask.dyeFrom(held, own, 1));
        assertTrue(adris.altoclef.util.helpers.Tuning.get("wool_dye_any", 0) > 0);
    }

    // (wool_cactus_first) one cactus a green dye, one for two of lime or cyan, less the dyes held; no other colour asks for one
    @Test
    public void theCactusComesBeforeTheWool() {
        net.minecraft.world.item.DyeColor lime = net.minecraft.world.item.DyeColor.LIME, green = net.minecraft.world.item.DyeColor.GREEN;
        assertEquals(3, CollectWoolTask.cactusFirst(true, green, 3, 0, 0));
        assertEquals(1, CollectWoolTask.cactusFirst(true, green, 3, 2, 2));
        assertEquals(2, CollectWoolTask.cactusFirst(true, lime, 3, 0, 0));
        assertEquals(1, CollectWoolTask.cactusFirst(true, lime, 3, 0, 1));
        assertEquals(1, CollectWoolTask.cactusFirst(true, lime, 3, 1, 0));
        assertEquals(0, CollectWoolTask.cactusFirst(true, lime, 3, 3, 0));
        assertEquals(2, CollectWoolTask.cactusFirst(true, net.minecraft.world.item.DyeColor.CYAN, 4, 0, 0));
        assertEquals(0, CollectWoolTask.cactusFirst(true, net.minecraft.world.item.DyeColor.BLUE, 3, 0, 0));
        assertEquals(0, CollectWoolTask.cactusFirst(false, lime, 3, 0, 0));
        assertTrue(adris.altoclef.util.helpers.Tuning.get("wool_cactus_first", 0) > 0);
    }
}
