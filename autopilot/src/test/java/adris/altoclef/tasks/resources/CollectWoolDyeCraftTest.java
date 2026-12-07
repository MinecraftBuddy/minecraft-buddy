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
}
