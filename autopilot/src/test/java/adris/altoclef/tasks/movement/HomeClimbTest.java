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
        assertFalse(isShort(151, 151, 0, 0));
    }

    @Test
    public void shortOnlyUnderTheHeightLeft() {
        assertTrue(isShort(134, 151, 0, 0));
        assertTrue(isShort(134, 151, 0, 40));
        assertFalse(isShort(134, 151, 0, 41));
    }

    // a pillar dug down again: each block gained is a block lower, so it stays short until the ground gives more
    @Test
    public void thePillarsOwnBlocksNeverSuffice() {
        for (int dug = 0; dug <= 36; dug++) {
            assertTrue(isShort(134 - dug, 151, 0, dug));
        }
    }

    // the way took more than the last gather allowed for: the next one asks for more
    @Test
    public void eachGatherAsksMore() {
        assertEquals(HomeClimb.MORE, HomeClimb.need(134, 151, 1) - HomeClimb.need(134, 151, 0));
        assertTrue(isShort(106, 110 + HomeClimb.NEAR, 1, 50));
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

    // under the base the way out and back in counts, most under the bed; beside the box and in the base nothing
    @Test
    public void straightUpUnderTheBedIsTheLongWay() {
        assertEquals(34, HomeClimb.aside(0, -40, 0, 16));
        assertEquals(2, HomeClimb.aside(16, -40, 3, 16));
        assertEquals(2, HomeClimb.aside(-3, -17, -16, 16));
        assertEquals(0, HomeClimb.aside(17, -40, 0, 16));
        assertEquals(0, HomeClimb.aside(0, -4, 0, 16));
        assertEquals(34, HomeClimb.aside(0, -16, 0, 16));
        // a step out is always nearer: one block farther by distance, two off the way round
        for (int dx = 0; dx <= 16; dx++) {
            assertTrue(dx + 1 + HomeClimb.aside(dx + 1, -30, 0, 16) < dx + HomeClimb.aside(dx, -30, 0, 16));
        }
    }

    // on its pillar under the base's floor the buddy is within three blocks of the bed, and not home
    @Test
    public void underTheFloorIsNotHome() {
        HomeClimbGoal goal = new HomeClimbGoal(new net.minecraft.core.BlockPos(100, 122, -40), HomeClimb.NEAR, 16);
        assertFalse(goal.isInGoal(100, 119, -40));
        assertFalse(goal.isInGoal(101, 120, -40));
        assertTrue(goal.isInGoal(101, 121, -40));
        assertTrue(goal.isInGoal(102, 122, -39));
        assertFalse(goal.isInGoal(104, 122, -40));
    }

    // the bed at 0, the guard's box 16 round it, the feet 18 under it: fifteen seconds about there and no nearer
    @Test
    public void standingUnderTheBaseEndsAfterFifteenSeconds() {
        HomeClimb.Under u = new HomeClimb.Under();
        for (int t = 0; t < HomeClimb.UNDER_TICKS; t++) {
            int dx = t % 5;
            assertFalse(u.tick(dx, -18, 0, 16, Math.sqrt(dx * dx + 18 * 18)));
        }
        assertTrue(u.tick(0, -18, 0, 16, 18));
    }

    // on the way up it gets nearer all the time, however slow the dig
    @Test
    public void aClimbUnderTheBaseGoesOn() {
        HomeClimb.Under u = new HomeClimb.Under();
        for (int y = -60; y < -4; y++) {
            for (int t = 0; t < 80; t++) assertFalse(u.tick(3, y, 0, 16, Math.sqrt(9 + y * y)));
        }
    }

    // beside the box, or level with the bed, no time counts; back under it the time before still does
    @Test
    public void onlyTheTimeUnderTheBaseCounts() {
        HomeClimb.Under u = new HomeClimb.Under();
        u.tick(0, -18, 0, 16, 18);
        for (int t = 0; t < 2 * HomeClimb.UNDER_TICKS; t++) {
            assertFalse(u.tick(20, -18, 0, 16, 27));
            assertFalse(u.tick(10, 0, 15, 16, 18));
        }
        boolean over = false;
        for (int t = 0; t < HomeClimb.UNDER_TICKS && !over; t++) over = u.tick(0, -18, 0, 16, 18);
        assertTrue(over);
    }

    // at the top outside the base's box with the gap in still open: blocks for that, none on the base's own floor
    @Test
    public void theGapBesideTheBaseAsksBlocksToo() {
        assertEquals(HomeClimb.MARGIN, HomeClimb.needBeside(120, 122, 0, 1));
        assertEquals(0, HomeClimb.needBeside(120, 122, 0, 0));
        assertEquals(HomeClimb.need(100, 122, 1), HomeClimb.needBeside(100, 122, 1, 5));
    }

    private static boolean isShort(int feetY, int bedY, int gathers, int spare) {
        return spare < HomeClimb.need(feetY, bedY, gathers);
    }
}
