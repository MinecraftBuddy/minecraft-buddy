package adris.altoclef.tasks.resources;

import org.junit.Test;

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
}
