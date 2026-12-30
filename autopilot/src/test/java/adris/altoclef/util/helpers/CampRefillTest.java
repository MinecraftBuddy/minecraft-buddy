package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// the camp walk's way back for blocks (camp_refill)
public class CampRefillTest {

    // the tip of realfort-voorraad.B run 5: 4485 67 -1147 to the spawner at 4476 67 -1199
    @Test
    public void theWayLeftIsSquareAndUp() {
        assertEquals(61, CampRefill.left(-9, 0, -52));
        assertEquals(66, CampRefill.left(-9, 5, -52));
        assertEquals(61, CampRefill.left(-9, -20, -52));
    }

    @Test
    public void theBagIsFilledToTheWayAndSomeOver() {
        assertEquals(93, CampRefill.want(61));
        assertEquals(CampRefill.LEAST, CampRefill.want(5));
        assertEquals(CampRefill.MOST, CampRefill.want(200));
    }

    @Test
    public void backFromTheBridgeWithTheLastBlocks() {
        assertTrue(CampRefill.due(true, false, 8, 61, 0, 0));
        assertFalse(CampRefill.due(true, false, 9, 61, 0, 0));
        assertFalse(CampRefill.due(true, false, 8, 8, 0, 0));
        // on firm ground with a thin bag the walk goes on: the bridge may never come
        assertFalse(CampRefill.due(false, false, 0, 61, 0, 0));
    }

    // at a camp that was reached the bridge stands: the last three blocks in a blaze fight there are no reason to leave
    // (realfort-bijvul5-proef run 3), far off it again they are
    @Test
    public void notFromACampThatWasReached() {
        assertFalse(CampRefill.due(true, false, 3, 11, -3, 0, true));
        assertFalse(CampRefill.due(false, true, 3, 11, -3, 0, true));
        assertTrue(CampRefill.due(true, false, 3, 11, -3, 0, false));
        assertTrue(CampRefill.due(true, false, 3, 61, 0, 0, true));
    }

    @Test
    public void backAfterASeaStuckWithTooFew() {
        assertTrue(CampRefill.due(false, true, 33, 61, 0, 0));
        assertFalse(CampRefill.due(false, true, 70, 61, 0, 0));
        assertFalse(CampRefill.due(false, true, 100, 200, 0, 0));
    }

    // a bridge 19 over the spawner is too high, not too short (site b4), and two refills are all a fortress gets
    @Test
    public void notFromAboveNorAThirdTime() {
        assertFalse(CampRefill.due(true, false, 0, 61, 19, 0));
        assertTrue(CampRefill.due(true, false, 0, 61, CampRefill.TOO_HIGH, 1));
        assertFalse(CampRefill.due(true, false, 0, 61, 0, CampRefill.MAX));
    }

    // the dig is at the last place far enough from the shore's edge, none with no such place
    @Test
    public void digsInlandOfTheEdge() {
        double[] fromLast = {40, 31, 25, 12, 9, 3, 0};
        assertEquals(4, CampRefill.inland(fromLast, CampRefill.INLAND));
        assertEquals(2, CampRefill.inland(fromLast, CampRefill.FURTHER));
        assertEquals(-1, CampRefill.inland(new double[]{12, 0}, CampRefill.FURTHER));
    }

    // a place with room on all sides goes before a nearer one on the rim, not when it is too far back, and the rim when there is none
    @Test
    public void digsWhereThereIsRoom() {
        double[] fromLast = {95, 60, 25, 12, 9, 3, 0};
        assertEquals(1, CampRefill.inland(fromLast, new boolean[]{true, true, false, false, false, true, false}, CampRefill.INLAND));
        assertEquals(3, CampRefill.inland(fromLast, new boolean[]{false, true, false, true, false, false, false}, CampRefill.INLAND));
        assertEquals(1, CampRefill.inland(fromLast, new boolean[]{false, true, false, true, false, false, false}, CampRefill.FURTHER));
        assertEquals(4, CampRefill.inland(fromLast, new boolean[]{true, false, false, false, false, true, true}, CampRefill.INLAND));
        assertEquals(-1, CampRefill.inland(new double[]{3, 0}, new boolean[]{true, true}, CampRefill.INLAND));
    }

    // the check before the sea: a path placing 93 with 64 in the bag digs first (t2i run 10: a bridge of 60 at y 97 ran dry with
    // 62 cobblestone), one placing 50 goes on, and only on firm ground, once a fortress, not with the bag near full nor from high up
    @Test
    public void theCheckBeforeTheSea() {
        assertTrue(CampRefill.gate(true, 64, 93, 1, 0, false, false));
        assertTrue(CampRefill.gate(true, 64, 57, 1, 0, false, false));
        assertFalse(CampRefill.gate(true, 64, 56, 1, 0, false, false));
        assertFalse(CampRefill.gate(false, 64, 93, 1, 0, false, false));
        assertFalse(CampRefill.gate(true, 64, 93, 1, 0, true, false));
        assertFalse(CampRefill.gate(true, 64, 93, 1, 0, false, true));
        assertFalse(CampRefill.gate(true, 64, 93, 19, 0, false, false));
        assertFalse(CampRefill.gate(true, 64, 93, 1, CampRefill.MAX, false, false));
        assertFalse(CampRefill.gate(true, CampRefill.MOST - CampRefill.OVER, 200, 1, 0, false, false));
        assertFalse(CampRefill.gate(true, 0, 0, 1, 0, false, false));
        assertEquals(125, CampRefill.want(93));
    }

    // the crossing read off the ground: a shore at x <= 0 (floor y 63), the lava sea at y 30 and under beyond it, a deck again from
    // x 41 on; the feet at y 64 on the shore, the camp at y 64 on the deck 45 out
    @Test
    public void theCrossingIsReadOffTheGround() {
        baritone.pathing.movement.CliffAvoidance.Cells cells = (x, y, z) -> {
            if (x <= 0 || x >= 41) return y <= 63 ? baritone.pathing.movement.CliffAvoidance.Cell.SOLID : baritone.pathing.movement.CliffAvoidance.Cell.OPEN;
            return y <= 30 ? baritone.pathing.movement.CliffAvoidance.Cell.LAVA : baritone.pathing.movement.CliffAvoidance.Cell.OPEN;
        };
        assertEquals(40, CampRefill.crossing(cells, 0, 64, 0, 45, 64, 0));
        // a diagonal line steps along x and z: 40 open columns along x, and the z steps over the sea besides
        int diag = CampRefill.crossing(cells, 0, 64, 0, 45, 64, 20);
        assertTrue(String.valueOf(diag), diag >= 40 && diag <= 60);
        // the climb up counts too; on the shore alone nothing
        assertEquals(43, CampRefill.crossing(cells, 0, 64, 0, 45, 67, 0));
        assertEquals(0, CampRefill.crossing(cells, 0, 64, 0, -10, 64, 5));
    }

    // a walk that begins high over the spawner waits for its path before the check before the sea
    @Test
    public void theGateWaitsForAPathFromHighUp() {
        assertTrue(CampRefill.gateWaits(CampRefill.TOO_HIGH + 1));
        assertFalse(CampRefill.gateWaits(CampRefill.TOO_HIGH));
        assertFalse(CampRefill.gateWaits(-20));
    }

    // (camp_gate_across) the far land's edge of 30 Dec 2026: the last ground with room is the shore, the sea between; the buddy's own
    // bridge on it, one block thick at y 63, is no ground
    @Test
    public void aPlaceToDigBackOverTheSeaIsAcross() {
        baritone.pathing.movement.CliffAvoidance.Cells cells = (x, y, z) -> {
            if (x <= 0 || x >= 51) return y <= 63 ? baritone.pathing.movement.CliffAvoidance.Cell.SOLID : baritone.pathing.movement.CliffAvoidance.Cell.OPEN;
            if (y == 63 && z == 0) return baritone.pathing.movement.CliffAvoidance.Cell.SOLID;
            return y <= 30 ? baritone.pathing.movement.CliffAvoidance.Cell.LAVA : baritone.pathing.movement.CliffAvoidance.Cell.OPEN;
        };
        assertEquals(50, CampRefill.sea(cells, 52, 64, 0, -6, 64, 0));
        // up two blocks to the shore: where the line is a block or two over the bridge, its block is in the way of the sea under it
        int back = CampRefill.sea(cells, 52, 64, 0, -6, 66, 0);
        assertTrue(String.valueOf(back), back >= 30 && CampRefill.across(back));
        // further in on the same land, over a gap of a few blocks too
        assertFalse(CampRefill.across(CampRefill.sea(cells, 52, 64, 0, 70, 70, 12)));
        assertFalse(CampRefill.across(CampRefill.LAST));
    }
}
