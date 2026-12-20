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
    public void theStandIsTheBlockThatCarriesTheBody() {
        // realfort-t2j r48: the bridge's last block 4542 72 -1178, the body's middle pushed to x 4541.91, over air
        Set<String> bridge = new HashSet<>();
        for (int x = 4542; x <= 4550; x++) bridge.add(x + " 72 -1178");
        Cells cells = sea(bridge);
        assertFalse(PerchBall.perch(cells, 4541, 73, -1178));
        int[] col = PerchBall.column(cells, 4541.91, 73, -1177.5);
        assertEquals(4542, col[0]);
        assertEquals(-1178, col[1]);
        assertTrue(PerchBall.perch(cells, col[0], 73, col[1]));
        // the middle over a floor: that one
        assertEquals(4543, PerchBall.column(cells, 4543.1, 73, -1177.5)[0]);
        // past the edge with the whole body: the column under the middle, and no stand
        col = PerchBall.column(cells, 4541.6, 73, -1177.5);
        assertEquals(4541, col[0]);
        assertFalse(PerchBall.perch(cells, col[0], 73, col[1]));
        // the body flush against the block's side is not over it
        assertEquals(4541, PerchBall.column(cells, 4541.7, 73, -1177.5)[0]);
    }

    @Test
    public void onTheStandOnlyAPiglinCloseInTheWayBackKeepsThePunch() {
        // the ball at the buddy's eyes, its ghast 44 off along x: a piglin 48 along it is past the look, one 3 ahead is in it
        assertFalse(PunchLine.near(0, 75, 0, 1, 0, 0, PerchBall.ZP_LENGTH, PerchBall.ZP_RADIUS, 48, 75, 0));
        assertTrue(PunchLine.near(0, 75, 0, 1, 0, 0, PerchBall.ZP_LENGTH, PerchBall.ZP_RADIUS, 3, 74.5, 0.5));
        // one 5 off beside the line
        assertFalse(PunchLine.near(0, 75, 0, 1, 0, 0, PerchBall.ZP_LENGTH, PerchBall.ZP_RADIUS, 3, 74.5, 4));
    }

    // brugbal r5: a drink on the buddy's own bridge as the ball came
    @Test
    public void aBallComingAtTheStandKeepsTheHandsFree() {
        assertTrue(PerchBall.keepsHandFree(true, true, 23.9, 24));
        assertTrue(PerchBall.keepsHandFree(true, true, 2, 24));
        // far off still, on broad ground (the shield's call ends the bite there), or switched off
        assertFalse(PerchBall.keepsHandFree(true, true, 24.1, 24));
        assertFalse(PerchBall.keepsHandFree(true, false, 5, 24));
        assertFalse(PerchBall.keepsHandFree(false, true, 5, 24));
        // the call holds the food chain off this tick and the next, and then no more
        assertTrue(BiteRules.dodgeHolds(101, 100));
        assertFalse(BiteRules.dodgeHolds(102, 100));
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

    @Test
    public void theHeadStartsAsEarlyAsTheTurnNeeds() {
        // realfort-brugbal2-proef r3: 105 degrees, begun at 12, the punch went out at 3.0
        assertTrue(PerchBall.aimFrom(true, true, false, 105, 12, 24) > 20);
        // a ball at its fastest leaves the turn's ticks before it is at 4
        for (int deg = 0; deg <= 180; deg += 5) {
            double from = PerchBall.aimFrom(true, true, false, deg, 12, 24);
            assertTrue(from >= 12 && from <= 24);
            if (from < 24) assertTrue((from - 4) / 1.9 >= PerchBall.turnTicks(deg) + 1 - 1e-9);
        }
        // the look on the ghast already: no earlier than elsewhere
        assertEquals(12, PerchBall.aimFrom(true, true, false, 5, 12, 24), 0);
        // a turn begun is not given back to the path on the way
        assertEquals(24, PerchBall.aimFrom(true, true, true, 2, 12, 24), 0);
        // elsewhere, and with the switch off, as it was
        assertEquals(12, PerchBall.aimFrom(true, false, false, 170, 12, 24), 0);
        assertEquals(12, PerchBall.aimFrom(false, true, false, 170, 12, 24), 0);
    }
}
