package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.world.phys.AABB;
import org.junit.Test;

// (Tuning boat_board_sink) the board in the water, the hits that take a boat back, and a boat over the feet
public class BoatSinkTest {
    private static final int MAX_AIR = 300;

    // a player standing at x 10.5, z 20.5 with the feet at y
    private static AABB body(double y) {
        return new AABB(10.2, y, 20.2, 10.8, y + 1.8, 20.8);
    }

    // a boat's box (1.375 wide, 0.5625 high) with its middle at x, z and its bottom at y
    private static AABB boat(double x, double y, double z) {
        return new AABB(x - 0.6875, y, z - 0.6875, x + 0.6875, y + 0.5625, z + 0.6875);
    }

    @Test
    public void outOfTheWaterTheBoardIsAsItWas() {
        assertEquals(BoatSink.Board.DRY, BoatSink.board(true, false, false, MAX_AIR, MAX_AIR));
    }

    @Test
    public void offTheBoardIsAsItWasInTheWaterToo() {
        assertEquals(BoatSink.Board.DRY, BoatSink.board(false, true, true, 10, MAX_AIR));
    }

    @Test
    public void inTheWaterWithTheHeadOutTheBuddySwimsUp() {
        assertEquals(BoatSink.Board.SWIM, BoatSink.board(true, true, false, MAX_AIR, MAX_AIR));
        // the head out: the air is not the board's business
        assertEquals(BoatSink.Board.SWIM, BoatSink.board(true, true, false, 20, MAX_AIR));
    }

    @Test
    public void theEyesUnderBoardAtOnce() {
        assertEquals(BoatSink.Board.SWIM_NOW, BoatSink.board(true, true, true, MAX_AIR, MAX_AIR));
        assertEquals(BoatSink.Board.SWIM_NOW, BoatSink.board(true, true, true, MAX_AIR / 2, MAX_AIR));
    }

    @Test
    public void halfTheAirGoneUnderTheWaterEndsTheBoard() {
        assertEquals(BoatSink.Board.ABORT, BoatSink.board(true, true, true, MAX_AIR / 2 - 1, MAX_AIR));
        assertEquals(BoatSink.Board.ABORT, BoatSink.board(true, true, true, 0, MAX_AIR));
    }

    @Test
    public void aHitOnlyAtFullChargeAndApart() {
        assertFalse(BoatSink.hitDue(0.9f, 100));
        assertFalse(BoatSink.hitDue(1f, BoatSink.HIT_GAP - 1));
        assertTrue(BoatSink.hitDue(1f, BoatSink.HIT_GAP));
        // never more than 6 a second at 20 ticks a second
        assertTrue(20.0 / BoatSink.HIT_GAP <= 6);
    }

    @Test
    public void theBoatRightOverTheHeadIsOverTheFeet() {
        // the drowning of 10 Dec 2026: the boat on the surface at y 62, the buddy sunk under it
        assertTrue(BoatSink.overFeet(body(59.5), boat(10.5, 62, 20.5), 8));
        // the head against the hull
        assertTrue(BoatSink.overFeet(body(60.2), boat(10.5, 62, 20.5), 8));
    }

    @Test
    public void aBoatOffToTheSideByTheMarginStillCounts() {
        // the hull's edge 0.2 short of the body sideways: within the 0.3 the walk to air grows its lids by
        assertTrue(BoatSink.overFeet(body(59.5), boat(10.2 - 0.2 - 0.6875, 62, 20.5), 8));
    }

    @Test
    public void aBoatTwoBlocksAsideIsNotOverTheFeet() {
        assertFalse(BoatSink.overFeet(body(59.5), boat(12.5, 62, 20.5), 8));
        assertFalse(BoatSink.overFeet(body(59.5), boat(10.5, 62, 22.5), 8));
    }

    @Test
    public void aBoatBelowTheFeetOrFarUpIsNot() {
        assertFalse(BoatSink.overFeet(body(62), boat(10.5, 61, 20.5), 8));
        // more than 8 over the head (the walk to air's height)
        assertFalse(BoatSink.overFeet(body(50), boat(10.5, 60, 20.5), 8));
        assertTrue(BoatSink.overFeet(body(50), boat(10.5, 59.5, 20.5), 8));
    }
}
