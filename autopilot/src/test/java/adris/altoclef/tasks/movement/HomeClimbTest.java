package adris.altoclef.tasks.movement;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HomeClimbTest {
    @Test
    public void aClimbAsksABlockAStepAndAMargin() {
        assertEquals(17 + HomeClimb.MARGIN, HomeClimb.need(134, 151, 0));
        assertEquals(65 + HomeClimb.MARGIN, HomeClimb.need(86, 151, 0));
    }

    // level with the bed, above it, or within the walk's own end: no climb, so never short
    @Test
    public void noClimbAsksNothing() {
        assertEquals(0, HomeClimb.need(151, 151, 0));
        assertEquals(0, HomeClimb.need(148, 151, 0));
        assertEquals(0, HomeClimb.need(160, 151, 2));
        assertFalse(HomeClimb.isShort(151, 151, 0, 0));
    }

    @Test
    public void shortOnlyUnderTheHeightLeft() {
        assertTrue(HomeClimb.isShort(134, 151, 0, 0));
        assertTrue(HomeClimb.isShort(134, 151, 0, 40));
        assertFalse(HomeClimb.isShort(134, 151, 0, 41));
    }

    // a pillar dug down again: each block gained is a block lower, so it stays short until the ground gives more
    @Test
    public void thePillarsOwnBlocksNeverSuffice() {
        for (int dug = 0; dug <= 36; dug++) {
            assertTrue(HomeClimb.isShort(134 - dug, 151, 0, dug));
        }
    }

    // the way took more than the last gather allowed for: the next one asks for more
    @Test
    public void eachGatherAsksMore() {
        assertEquals(HomeClimb.MORE, HomeClimb.need(134, 151, 1) - HomeClimb.need(134, 151, 0));
        assertTrue(HomeClimb.isShort(106, 110 + HomeClimb.NEAR, 1, 50));
    }

    // out of blocks four under the platform's edge, then down its own pillar: no nearer, so more blocks first
    @Test
    public void outOfBlocksAndNoNearer() {
        assertFalse(HomeClimb.ranOut(59, 17.5, 19));
        assertTrue(HomeClimb.ranOut(60, 17.5, 19));
        assertTrue(HomeClimb.ranOut(60, 17.5, 17.5));
        // past the climb: the last block placed at the edge, the rest walked
        assertFalse(HomeClimb.ranOut(60, 17.5, 12));
    }
}
