package baritone.pathing.movement;

import adris.altoclef.util.helpers.CampRouteLevel;
import adris.altoclef.util.helpers.Tuning;
import baritone.pathing.movement.CliffAvoidance.Cell;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (Tuning camp_route_level) the sea's price by height: the lava sea at y 30 and below, a one-wide bridge (x 0 to 20, z 0)
// with its floor at every height a node is asked at, rock under x -10 and less. a blaze camp at y 50: sea nodes with the
// feet above y 56 are dear on the walk to it
public class CliffSeaCostTest {

    private static final int CAMP_Y = 50;

    private static final CliffAvoidance.Cells SEA = (x, y, z) -> {
        if (x <= -10) return Cell.SOLID;
        if (y <= 30) return Cell.LAVA;
        return Cell.OPEN;
    };

    // the floor of a node with the feet at y is the block at y - 1: it is solid where the node is asked, open below
    private static double price(int x, int y, boolean fortress, int dearAbove) {
        CliffAvoidance.Cells cells = (cx, cy, cz) -> cx == x && cy == y - 1 && cz == 0 ? Cell.SOLID : SEA.at(cx, cy, cz);
        return CliffAvoidance.seaPenalty(cells, fortress, x, y, 0, dearAbove);
    }

    @After
    public void tearDown() {
        CampRouteLevel.clear();
    }

    @Test
    public void theSwitchIsOffByDefault() {
        assertEquals(0.0, Tuning.DEFAULTS.get("camp_route_level"), 0);
    }

    @Test
    public void offEverySeaNodeCostsTheSame() {
        for (int y : new int[]{33, 50, 56, 57, 64, 94}) {
            assertEquals(CliffAvoidance.SEA_NODE_COST, price(5, y, false, Integer.MAX_VALUE), 0);
        }
    }

    @Test
    public void onTheSeaMoreThanSixAboveTheCampIsDear() {
        int dear = CampRouteLevel.dearAbove(CAMP_Y);
        assertEquals(CliffAvoidance.HIGH_SEA_NODE_COST, price(5, CAMP_Y + 7, false, dear), 0);
        assertEquals(CliffAvoidance.HIGH_SEA_NODE_COST, price(5, 64, false, dear), 0);
        assertEquals(CliffAvoidance.HIGH_SEA_NODE_COST, price(5, 94, false, dear), 0);
        assertEquals(10 * CliffAvoidance.SEA_NODE_COST, CliffAvoidance.HIGH_SEA_NODE_COST, 1e-9);
    }

    @Test
    public void onTheSeaAtOrBelowSixAboveTheCampIsThePlainPrice() {
        int dear = CampRouteLevel.dearAbove(CAMP_Y);
        assertEquals(CliffAvoidance.SEA_NODE_COST, price(5, CAMP_Y + 6, false, dear), 0);
        assertEquals(CliffAvoidance.SEA_NODE_COST, price(5, CAMP_Y, false, dear), 0);
        assertEquals(CliffAvoidance.SEA_NODE_COST, price(5, CAMP_Y - 10, false, dear), 0);
    }

    // fortress brick is the floor the sea is crossed on: it never pays the sea's price, high or not (penalty gives it the
    // fortress cliff cost)
    @Test
    public void fortressBrickIsNoSeaNodeEitherWay() {
        assertEquals(0, price(5, 64, true, Integer.MAX_VALUE), 0);
        assertEquals(0, price(5, 64, true, CampRouteLevel.dearAbove(CAMP_Y)), 0);
    }

    @Test
    public void groundIsNoSeaNodeEitherWay() {
        assertEquals(0, price(-12, 64, false, CampRouteLevel.dearAbove(CAMP_Y)), 0);
    }

    @Test
    public void theWalkFarAboveItsCampAsks() {
        assertTrue(CampRouteLevel.high(true, CAMP_Y + 10, CAMP_Y));
        assertTrue(CampRouteLevel.high(true, 94, CAMP_Y));
        assertFalse(CampRouteLevel.high(true, CAMP_Y + 9, CAMP_Y));
        assertFalse(CampRouteLevel.high(false, 94, CAMP_Y));
        assertTrue(CampRouteLevel.dropOnRepeat(true, true, true));
        assertFalse(CampRouteLevel.dropOnRepeat(false, true, true));
        assertFalse(CampRouteLevel.dropOnRepeat(true, false, true));
        assertFalse(CampRouteLevel.dropOnRepeat(true, true, false));
    }

    // the holder a search's context reads: set at each tick of the walk, lapsed HOLD_TICKS after the last, cleared by a drop
    @Test
    public void theHolderHoldsWhileTheWalkTicks() {
        assertEquals(Integer.MAX_VALUE, CampRouteLevel.seaDearAbove(1000));
        CampRouteLevel.walking(56, 1000);
        assertEquals(56, CampRouteLevel.seaDearAbove(1000));
        assertEquals(56, CampRouteLevel.seaDearAbove(1000 + CampRouteLevel.HOLD_TICKS));
        assertEquals(Integer.MAX_VALUE, CampRouteLevel.seaDearAbove(1001 + CampRouteLevel.HOLD_TICKS));
        // a clock gone back: a new world
        assertEquals(Integer.MAX_VALUE, CampRouteLevel.seaDearAbove(999));
        CampRouteLevel.walking(56, 2000);
        CampRouteLevel.clear();
        assertEquals(Integer.MAX_VALUE, CampRouteLevel.seaDearAbove(2000));
    }
}
