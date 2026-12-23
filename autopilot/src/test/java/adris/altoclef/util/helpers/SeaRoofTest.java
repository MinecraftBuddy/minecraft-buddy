package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.*;

// (sea_roof_skip) which mobs are not hunted from the surface. the sea's top cell is 62, so the first one over it is 63
public class SeaRoofTest {
    @Test
    public void aCaveUnderTheSeaSeenFromTheSurface() {
        assertTrue(SeaRoof.refuses(62, 30, 63, 45));
        assertTrue(SeaRoof.refuses(74, -9, 63, 40));
        // swimming: the feet are in the top cell or the one under it
        assertTrue(SeaRoof.refuses(61.2, 30, 63, 45));
    }

    @Test
    public void fromACaveUnderTheWatersLevelItIsHunted() {
        assertFalse(SeaRoof.refuses(30, 28, 63, 45));
    }

    @Test
    public void aPondOrNoWaterIsNoSea() {
        assertFalse(SeaRoof.refuses(64, 30, 63, 59));
        assertFalse(SeaRoof.refuses(64, 30, 63, 62));
    }

    @Test
    public void aMobInTheWaterIsNotUnderTheFloor() {
        assertFalse(SeaRoof.refuses(62, 50, 63, 45));
    }
}
