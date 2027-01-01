package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UnderSeaTest {

    @Test
    public void aMobInACaveUnderTheSeaBedIsLeftOutFromTheBoat() {
        // the sea's top at 62, the bed at 46, the cave at 16
        assertTrue(UnderSea.skips(16, 62, 62, 46));
    }

    @Test
    public void onTheBedOrInTheWaterItCounts() {
        assertFalse(UnderSea.skips(47, 62, 62, 46));
        assertFalse(UnderSea.skips(60, 62, 62, 46));
    }

    @Test
    public void fromTheCavesItselfItCounts() {
        assertFalse(UnderSea.skips(16, 20, 62, 46));
    }

    @Test
    public void shallowWaterIsNoSea() {
        assertFalse(UnderSea.skips(16, 62, 62, 61));
    }
}
