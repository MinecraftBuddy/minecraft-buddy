package baritone.pathing.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.Tuning;
import baritone.api.pathing.goals.Goal;
import baritone.pathing.movement.CliffAvoidance;
import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import org.junit.Test;

// (partial_path_firm) where a partial path that ends over the lava sea or a deep drop is cut back to: its newest firm node
// (AbstractNodeCostSearch.firmEnd, CliffAvoidance.firmStand), without a world or a search
public class PartialPathFirmTest {

    // a goal far off along +x that no node of these chains is in
    private static final Goal FAR = new Goal() {
        @Override
        public boolean isInGoal(int x, int y, int z) {
            return false;
        }

        @Override
        public double heuristic(int x, int y, int z) {
            return 100 - x;
        }
    };

    // ground solid from y 63 down for x up to 4; past it a one-wide bridge at y 63 along z 0 out to x 30, open under it down to
    // lava at y 30 from x 5 to 19 and to an island's top at y 34 from x 20 on
    private static final Cells WORLD = (x, y, z) -> {
        if (x <= 4) return y <= 63 ? Cell.SOLID : Cell.OPEN;
        if (y == 63 && z == 0 && x <= 30) return Cell.SOLID;
        if (x < 20) return y <= 30 ? Cell.LAVA : Cell.OPEN;
        return y <= 34 ? Cell.SOLID : Cell.OPEN;
    };

    private static boolean firm(int x, int y, int z) {
        return CliffAvoidance.firmStand(WORLD, false, x, y, z, AbstractNodeCostSearch.FIRM_DEPTH);
    }

    // the nodes (x, 64, 0) from x 0 to x to, each with the one before as its previous
    private static PathNode chain(int to) {
        PathNode prev = null;
        PathNode n = null;
        for (int x = 0; x <= to; x++) {
            n = new PathNode(x, 64, 0, FAR);
            n.previous = prev;
            prev = n;
        }
        return n;
    }

    @Test
    public void groundIsFirmAndTheBridgeOverLavaOrTheIslandIsNot() {
        assertTrue(firm(4, 64, 0));
        assertFalse(firm(10, 64, 0));
        assertFalse(firm(25, 64, 0));
        // no floor yet: a bridge step still to place
        assertFalse(firm(31, 64, 0));
    }

    @Test
    public void fortressBrickIsFirmOverTheSea() {
        assertTrue(CliffAvoidance.firmStand(WORLD, true, 10, 64, 0, AbstractNodeCostSearch.FIRM_DEPTH));
        // brick or not, no floor is no stand
        assertFalse(CliffAvoidance.firmStand(WORLD, true, 31, 64, 0, AbstractNodeCostSearch.FIRM_DEPTH));
    }

    @Test
    public void anEndOverTheSeaIsCutBackToTheLastGround() {
        PathNode end = chain(25);
        PathNode cut = AbstractNodeCostSearch.firmEnd(end, PartialPathFirmTest::firm);
        assertEquals(4, cut.x);
        assertEquals(64, cut.y);
    }

    @Test
    public void aFirmEndStaysWhereItIs() {
        PathNode end = chain(3);
        assertSame(end, AbstractNodeCostSearch.firmEnd(end, PartialPathFirmTest::firm));
    }

    @Test
    public void aChainWithNoFirmNodeHasNoEnd() {
        // a start out on the bridge already: nothing to cut back to, the tier is passed over
        PathNode start = new PathNode(12, 64, 0, FAR);
        PathNode a = new PathNode(13, 64, 0, FAR);
        a.previous = start;
        PathNode b = new PathNode(14, 64, 0, FAR);
        b.previous = a;
        assertNull(AbstractNodeCostSearch.firmEnd(b, PartialPathFirmTest::firm));
    }

    @Test
    public void theRuleIsOffByDefault() {
        assertEquals(0.0, Tuning.DEFAULTS.get("partial_path_firm"), 0);
    }
}
