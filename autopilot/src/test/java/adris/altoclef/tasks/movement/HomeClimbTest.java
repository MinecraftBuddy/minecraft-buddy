package adris.altoclef.tasks.movement;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HomeClimbTest {
    @Test
    public void aClimbAsksABlockAStepAndAMargin() {
        assertEquals(17 + HomeClimb.MARGIN, HomeClimb.need(134, 151));
        assertEquals(65 + HomeClimb.MARGIN, HomeClimb.need(86, 151));
    }

    // level with the bed, above it, or within the walk's own end: no climb, so never short
    @Test
    public void noClimbAsksNothing() {
        assertEquals(0, HomeClimb.need(151, 151));
        assertEquals(0, HomeClimb.need(148, 151));
        assertEquals(0, HomeClimb.need(160, 151));
        assertFalse(HomeClimb.isShort(151, 151, 0));
    }

    @Test
    public void shortOnlyUnderTheHeightLeft() {
        assertTrue(HomeClimb.isShort(134, 151, 0));
        assertTrue(HomeClimb.isShort(134, 151, 24));
        assertFalse(HomeClimb.isShort(134, 151, 25));
    }

    // a pillar dug down again: each block gained is a block lower, so it stays short until the ground gives more
    @Test
    public void thePillarsOwnBlocksNeverSuffice() {
        for (int dug = 0; dug <= 36; dug++) {
            assertTrue(HomeClimb.isShort(134 - dug, 151, dug));
        }
    }
}
