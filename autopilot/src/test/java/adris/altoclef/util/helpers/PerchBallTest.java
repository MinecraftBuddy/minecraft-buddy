package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class PerchBallTest {

    // a lava sea at y 30 and under, open air above, solid where the set says
    private static Cells sea(Set<String> solid) {
        return (x, y, z) -> solid.contains(x + " " + y + " " + z) ? Cell.SOLID : y <= 30 ? Cell.LAVA : Cell.OPEN;
    }

    private static Set<String> pillar(int x, int z, int top) {
        Set<String> s = new HashSet<>();
        for (int y = 31; y <= top; y++) s.add(x + " " + y + " " + z);
        return s;
    }

    @Test
    public void ownPillarOverTheSeaIsAPerch() {
        // realfort-t2d r44: a one-wide pillar up to y 93, the feet at 94
        Cells cells = sea(pillar(0, 0, 93));
        assertTrue(PerchBall.narrow(cells, 0, 94, 0));
        assertTrue(PerchBall.perch(cells, 0, 94, 0));
        // mid-jump a block above the top: the same stand
        assertEquals(94, PerchBall.standY(cells, 0, 95, 0));
        assertTrue(PerchBall.perch(cells, 0, 95, 0));
    }

    @Test
    public void wideFloorOverTheSeaIsNoPerch() {
        // a 3x3 platform: the middle has four solid cells beside its floor
        Set<String> s = new HashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) s.addAll(pillar(dx, dz, 60));
        }
        Cells cells = sea(s);
        assertFalse(PerchBall.narrow(cells, 0, 61, 0));
        assertFalse(PerchBall.perch(cells, 0, 61, 0));
        // a one-wide bridge (along x) is narrow: two beside its floor
        Set<String> bridge = new HashSet<>();
        for (int x = -3; x <= 3; x++) bridge.add(x + " 60 0");
        assertTrue(PerchBall.narrow(sea(bridge), 0, 61, 0));
    }

    @Test
    public void noFloorWithinTwoIsNoStand() {
        Cells cells = sea(pillar(0, 0, 60));
        assertEquals(Integer.MIN_VALUE, PerchBall.standY(cells, 0, 64, 0));
        assertFalse(PerchBall.perch(cells, 0, 64, 0));
    }

    @Test
    public void theClimbGoesOnOnlyWhenShorterAndClose() {
        // r44: the portal 16 up, the shelter's ground 55 down
        assertTrue(PerchBall.climbShorter(16, 94, 39));
        // r57: a portal 39 up is past the cap
        assertFalse(PerchBall.climbShorter(39, 70, 20));
        // the ground closer than the goal: down it is
        assertFalse(PerchBall.climbShorter(10, 50, 45));
        // no goal above
        assertFalse(PerchBall.climbShorter(0, 94, 39));
        assertEquals(16, PerchBall.goalUp(dy -> dy >= 16));
        assertEquals(0, PerchBall.goalUp(dy -> false));
    }

    // a ball that jumps the punch's window is nobody's on a narrow stand, where no shield goes up: there it is punched at any
    // distance, elsewhere the shield keeps it
    @Test
    public void everyBallIsPunchedOnANarrowStand() {
        double min = 3.3, reach = 4.0, lead = 10;
        for (double gap = 6.0; gap < 9.6; gap += 0.1) {
            assertFalse(GhastBallPlan.shield(gap, 1.3, 1.3, PerchBall.punchMin(true, min), reach, lead));
        }
        assertTrue(GhastBallPlan.shield(9.6, 1.3, 1.3, PerchBall.punchMin(false, min), reach, lead));
        assertEquals(min, PerchBall.punchMin(false, min), 0);
    }
}
