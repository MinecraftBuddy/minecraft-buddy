package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import java.util.List;
import org.junit.Test;

// a walk back from a rim with no path: a step to firm ground near by, else blocks on the drop side (rim_retreat_firm)
public class RimFirmTest {

    // a sea of lava at y -3 and open air over it; a floor (solid under y 0) where floor says so
    private interface Floor {
        boolean at(int x, int z);
    }

    private static Cells sea(Floor floor) {
        return (x, y, z) -> {
            if (floor.at(x, z)) return y < 0 ? Cell.SOLID : Cell.OPEN;
            return y <= -3 ? Cell.LAVA : Cell.OPEN;
        };
    }

    @Test
    public void searchesThatComeBackEmptyWithTheFeetStillAreNoPath() {
        assertTrue(RimFirm.noPath(2, 0, 0.2));
        assertTrue(RimFirm.noPath(0, RimFirm.NOPATH_TICKS, 0.2));
        assertFalse(RimFirm.noPath(1, 40, 0.2));
    }

    @Test
    public void feetThatGotSomewhereAreNoStall() {
        assertFalse(RimFirm.noPath(3, RimFirm.NOPATH_TICKS * 2, 2.0));
    }

    @Test
    public void stepsToTheNearestCellNoKnockThrowsOff() {
        // a single block stand at x 0, the shore's floor from x 1 on: x 1 and 2 are within a knock of the sea, x 3 is not
        Cells world = sea((x, z) -> x >= 1 || (x == 0 && z == 0));
        assertTrue(SafeStand.unsafe(world, 0, 0, 0));
        assertArrayEquals(new int[]{3, 0, 0}, RimFirm.nearest(world, 0, 0, 0, null));
    }

    @Test
    public void aCellTriedAlreadyIsPassedOver() {
        Cells world = sea((x, z) -> x >= 1 || (x == 0 && z == 0));
        int[] next = RimFirm.nearest(world, 0, 0, 0, c -> c[0] == 3 && c[2] == 0);
        assertEquals(3, next[0]);
        assertEquals(1, Math.abs(next[2]));
    }

    @Test
    public void aLoneStandHasNoFirmGroundNear() {
        assertNull(RimFirm.nearest(sea((x, z) -> x == 0 && z == 0), 0, 0, 0, null));
        // the shore further off than RimFirm.NEAR
        assertNull(RimFirm.nearest(sea((x, z) -> x >= 5 || (x == 0 && z == 0)), 0, 0, 0, null));
    }

    @Test
    public void theGuardGoesOnTheDropSideFirstThenItsFloor() {
        // a floor two wide (x 0 and 1): the knock west leaves it soonest
        Cells world = sea((x, z) -> x == 0 || x == 1);
        List<int[]> cells = RimFirm.guardCells(world, 0, 0, 0);
        assertArrayEquals(new int[]{-1, 0, 0}, cells.get(0));
        assertArrayEquals(new int[]{-1, -1, 0}, cells.get(1));
    }

    @Test
    public void aSafeStandNeedsNoGuard() {
        assertTrue(RimFirm.guardCells(sea((x, z) -> true), 0, 0, 0).isEmpty());
    }

    @Test
    public void aCellFilledAlreadyIsLeftOut() {
        Cells world = sea((x, z) -> x == 0 || x == 1);
        Cells walled = (x, y, z) -> x == -1 && y == 0 && z == 0 ? Cell.SOLID : world.at(x, y, z);
        for (int[] c : RimFirm.guardCells(walled, 0, 0, 0)) {
            assertFalse(c[0] == -1 && c[1] == 0 && c[2] == 0);
            assertFalse(c[0] == -1 && c[1] == -1 && c[2] == 0);
        }
    }
}
