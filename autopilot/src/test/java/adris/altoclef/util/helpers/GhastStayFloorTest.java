package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import baritone.pathing.movement.CliffAvoidance.Cell;
import baritone.pathing.movement.CliffAvoidance.Cells;
import org.junit.Test;

// a stay in a ghast's sight only on a floor its balls do not break (Tuning ghast_stay_floor): realfort-t2d r96 stood on
// netherrack one or two blocks over a 28-deep cavity, and nine balls on the shield took the floor
public class GhastStayFloorTest {

    private static final float NETHERRACK = 0.4f, BASALT = 4.2f, NETHER_BRICKS = 6f, QUARTZ_ORE = 3f;

    // a yard at y 81, thick floors under x <= 0 (solid down to y 60), a crust of `crust` blocks over air elsewhere
    private static Cells yard(int crust) {
        return (x, y, z) -> {
            if (Math.abs(x) > 30 || Math.abs(z) > 30) return y <= 40 ? Cell.LAVA : Cell.OPEN;
            if (y >= 81) return Cell.OPEN;
            if (x <= 0) return y >= 60 ? Cell.SOLID : Cell.LAVA;
            return y >= 81 - crust ? Cell.SOLID : (y <= 40 ? Cell.LAVA : Cell.OPEN);
        };
    }

    @Test
    public void aThinNetherrackCrustDoesNotHold() {
        Cells c = yard(2);
        assertFalse(GhastCover.floorHolds(NETHERRACK, c, 10, 81, 0));
    }

    @Test
    public void threeSolidUnderHold() {
        Cells c = yard(3);
        assertTrue(GhastCover.floorHolds(NETHERRACK, c, 10, 81, 0));
    }

    @Test
    public void aBlastProofBlockHoldsOnItsOwn() {
        Cells c = yard(1);
        assertTrue(GhastCover.floorHolds(BASALT, c, 10, 81, 0));
        assertTrue(GhastCover.floorHolds(NETHER_BRICKS, c, 10, 81, 0));
        assertFalse(GhastCover.floorHolds(QUARTZ_ORE, c, 10, 81, 0));
    }

    @Test
    public void theStayEndsOnTheLastBlockOfACrust() {
        // r96: one ball took the top block, one block of netherrack left over the cavity
        Cells c = yard(1);
        assertFalse(GhastCover.stayHolds(c, c, NETHERRACK, 10, 81, 0));
    }

    @Test
    public void aCraterOnThickGroundStillHolds() {
        Cells c = (x, y, z) -> y >= 80 || Math.abs(x) > 30 || Math.abs(z) > 30 ? (y <= 40 ? Cell.LAVA : Cell.OPEN) : (y >= 60 ? Cell.SOLID : Cell.LAVA);
        assertTrue(GhastCover.stayHolds(c, c, NETHERRACK, -10, 80, 0));
    }

    @Test
    public void theWalkBackPicksOnlyAFloorThatHolds() {
        Cells c = yard(2);
        int[] got = GhastCover.ground(c, c, 10, 81, 0, null, 32, 12, 64, (x, y, z) -> GhastCover.floorHolds(NETHERRACK, c, x, y, z));
        assertTrue(got != null && got[0] <= 0);
        assertArrayEquals(new int[]{0, 81, 0}, got);
    }

    @Test
    public void theLastGroundOnACrustIsNotTaken() {
        Cells c = yard(2);
        assertNull(GhastCover.ground(c, c, 20, 81, 0, new int[]{15, 81, 0}, 32, 3, 64, (x, y, z) -> GhastCover.floorHolds(NETHERRACK, c, x, y, z)));
    }
}
