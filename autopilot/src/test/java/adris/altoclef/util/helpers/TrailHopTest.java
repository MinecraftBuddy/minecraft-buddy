package adris.altoclef.util.helpers;

import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

// (trail_hop) the way back over the way in, cut short over ground that is there
public class TrailHopTest {
    // out 30 to the east, 12 to the south, 30 back: its last point is 12 blocks from the feet at 0, 64, 0
    private static final List<int[]> ROUND = List.of(new int[]{6, 64, 0, 0}, new int[]{30, 64, 0, 0}, new int[]{30, 64, 12, 0}, new int[]{0, 64, 12, 0},
            new int[]{-60, 64, 12, 0});

    private static Cells ground(Cells over) {
        return (x, y, z) -> {
            Cell c = over.at(x, y, z);
            return c != null ? c : y <= 63 ? Cell.SOLID : Cell.OPEN;
        };
    }

    private static TrailHop.Hop from(Cells cells, TrailHop.Floor floor, Set<Integer> not) {
        return TrailHop.find(cells, (x, y, z) -> floor, ROUND, 0, not, 0, 64, 0);
    }

    @Test
    public void overOpenGroundTheRoundIsCut() {
        TrailHop.Hop hop = from(ground((x, y, z) -> null), TrailHop.Floor.FIRM, Set.of());
        assertNotNull(hop);
        assertEquals(3, hop.to());
        // 72 along the way, 11 steps to within a block of the point
        assertEquals(61, hop.saves());
    }

    @Test
    public void notOverASeaADropLavaOrFire() {
        // a trench across, z 5 to 7, wider than the search
        assertNull(from(ground((x, y, z) -> z >= 5 && z <= 7 && y > 40 && y <= 63 ? Cell.OPEN : null), TrailHop.Floor.FIRM, Set.of()));
        assertNull(from(ground((x, y, z) -> z >= 5 && z <= 7 && y == 63 ? Cell.LAVA : null), TrailHop.Floor.FIRM, Set.of()));
        // a crust one thick over the lava sea; fortress brick carries over it
        Cells crust = ground((x, y, z) -> z >= 5 && z <= 7 && y < 63 ? (y < 50 ? Cell.LAVA : Cell.OPEN) : null);
        assertNull(from(crust, TrailHop.Floor.FIRM, Set.of()));
        assertNotNull(from(crust, TrailHop.Floor.BRICK, Set.of()));
        assertNull(from(ground((x, y, z) -> null), TrailHop.Floor.NONE, Set.of()));
    }

    @Test
    public void aWallIsWalkedRoundOrEndsIt() {
        assertNotNull(from(ground((x, y, z) -> z == 6 && Math.abs(x) <= 4 && y <= 66 ? Cell.SOLID : null), TrailHop.Floor.FIRM, Set.of()));
        assertNull(from(ground((x, y, z) -> z == 6 && y <= 66 ? Cell.SOLID : null), TrailHop.Floor.FIRM, Set.of()));
    }

    @Test
    public void aPointThatFailedOrThatSavesLittleIsLeft() {
        assertNull(from(ground((x, y, z) -> null), TrailHop.Floor.FIRM, Set.of(3)));
        assertNull(TrailHop.find(ground((x, y, z) -> null), (x, y, z) -> TrailHop.Floor.FIRM,
                List.of(new int[]{6, 64, 0, 0}, new int[]{12, 64, 0, 0}, new int[]{18, 64, 0, 0}), 0, Set.of(), 0, 64, 0));
    }

    @Test
    public void aStepIsUpOneOrDownThree() {
        Cells up = ground((x, y, z) -> x == 1 && y == 64 ? Cell.SOLID : null);
        assertEquals(65, TrailHop.step(up, 1, 64, 0));
        assertEquals(TrailHop.NO_STEP, TrailHop.step(up, 1, 63, 0));
        Cells down = ground((x, y, z) -> x == 1 && y > 60 && y <= 63 ? Cell.OPEN : null);
        assertEquals(61, TrailHop.step(down, 1, 64, 0));
        assertEquals(TrailHop.NO_STEP, TrailHop.step(down, 1, 65, 0));
    }
}
