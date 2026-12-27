package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.FleeWay.Cell;
import adris.altoclef.util.helpers.FleeWay.Cells;
import adris.altoclef.util.helpers.PackWayOut.Answer;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

// (zp_pack_run) a walk away from the pack that the buddy wins, from firm ground, or none
public class PackWayOutTest {

    private static final List<double[]> EAST = List.of(new double[]{6.5, 0.5}, new double[]{7, 1.5}, new double[]{7, -1});

    // a floor at y 63 (feet at 64), and what the test puts on it
    private static Cells floor(Cells over) {
        return (x, y, z) -> {
            Cell c = over.at(x, y, z);
            return c != null ? c : y <= 63 ? Cell.SOLID : Cell.OPEN;
        };
    }

    private static Answer from(Cells cells, List<double[]> pack) {
        return PackWayOut.find(cells, 0, 64, 0, pack);
    }

    @Test
    public void openGroundIsAWayOut() {
        assertEquals(Answer.OPEN, from(floor((x, y, z) -> null), EAST));
    }

    @Test
    public void withThemAtTheBuddyThereIsNoWayOut() {
        assertEquals(Answer.SHUT, from(floor((x, y, z) -> null), List.of(new double[]{1.8, 0.5}, new double[]{2.5, 1.5})));
        assertEquals(Answer.SHUT, from(floor((x, y, z) -> null), List.of(new double[]{4, 0.5})));
    }

    // (zp_pack_others) the only side left leads to calm ones: a way out from the pack alone, none with them in it
    @Test
    public void calmOnesDownACorridorShutIt() {
        Cells corridor = floor((x, y, z) -> y >= 64 && y <= 66 && Math.abs(z) == 3 ? Cell.SOLID : null);
        assertEquals(Answer.OPEN, from(corridor, EAST));
        List<double[]> all = new java.util.ArrayList<>(EAST);
        all.add(new double[]{-10.5, 0.5});
        all.add(new double[]{-11.5, 1.5});
        assertEquals(Answer.SHUT, from(corridor, all));
    }

    @Test
    public void aWallStraightAwayIsWalkedRound() {
        // two high, six wide, five blocks to the west: the straight line stops there
        Cells wall = floor((x, y, z) -> x == -5 && Math.abs(z) <= 3 && (y == 64 || y == 65) ? Cell.SOLID : null);
        assertEquals(Answer.OPEN, from(wall, EAST));
    }

    @Test
    public void aRoomWithThePackInItsDoorIsNone() {
        // walls all round but to the east, where they come from
        Cells room = floor((x, y, z) -> y >= 64 && y <= 66 && (x == -4 || Math.abs(z) == 4 && x < 6) ? Cell.SOLID : null);
        assertEquals(Answer.SHUT, from(room, EAST));
    }

    @Test
    public void aRoundOfThemIsNone() {
        assertEquals(Answer.SHUT, from(floor((x, y, z) -> null), List.of(new double[]{2.5, 0.5}, new double[]{-1.5, 0.5},
                new double[]{0.5, 2.5}, new double[]{0.5, -1.5})));
    }

    @Test
    public void onAnEdgeTheShieldStaysUp() {
        // lava two blocks off, and a drop two blocks off
        assertEquals(Answer.EDGE, from(floor((x, y, z) -> x == -2 && y <= 63 ? Cell.LAVA : null), EAST));
        assertEquals(Answer.EDGE, from(floor((x, y, z) -> z >= 2 && y <= 63 ? Cell.OPEN : null), EAST));
        // a step down of one is none
        assertEquals(Answer.OPEN, from(floor((x, y, z) -> z >= 2 && y == 63 ? Cell.OPEN : null), EAST));
    }

    @Test
    public void aBridgeOverLavaIsNoWay() {
        // firm for three round the feet, then one block wide with lava beside it
        Cells bridge = floor((x, y, z) -> y <= 63 && Math.max(Math.abs(x), Math.abs(z)) > 3 && z != 0 ? Cell.LAVA : null);
        assertEquals(Answer.SHUT, from(bridge, EAST));
    }
}
