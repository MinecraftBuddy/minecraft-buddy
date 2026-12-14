package adris.altoclef.tasks.resources;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.core.BlockPos;
import org.junit.Test;

// the floor under the feet as a fortress sighting (Tuning fortress_floor_sighting): a fortress's floor is a crowd of its
// blocks, the buddy's own one-wide bridge is not
public class FortressFloorSightingTest {

    private static final BlockPos FLOOR = new BlockPos(3600, 64, 700);

    @Test
    public void aCorridorFloorIsACrowd() {
        // a 5-wide floor of bricks along x, walls of bricks two high on both sides
        int n = ObtainSweep.floorCrowd(FLOOR, p -> {
            int dz = p.getZ() - FLOOR.getZ(), dy = p.getY() - FLOOR.getY();
            return (dy == 0 && Math.abs(dz) <= 2) || (Math.abs(dz) == 3 && dy >= 1 && dy <= 2);
        });
        assertTrue(n >= ObtainSweep.FLOOR_CROWD);
    }

    @Test
    public void aOneWideBridgeIsNone() {
        // the buddy's own bridge of nether bricks: one row along x at the floor's height
        int n = ObtainSweep.floorCrowd(FLOOR, p -> p.getY() == FLOOR.getY() && p.getZ() == FLOOR.getZ());
        assertFalse(n >= ObtainSweep.FLOOR_CROWD);
    }

    @Test
    public void aTwoWideBridgeIsNone() {
        int n = ObtainSweep.floorCrowd(FLOOR, p -> p.getY() == FLOOR.getY() && (p.getZ() == FLOOR.getZ() || p.getZ() == FLOOR.getZ() + 1));
        assertFalse(n >= ObtainSweep.FLOOR_CROWD);
    }

    @Test
    public void twoCrossingOneWideBridgesAreNone() {
        int n = ObtainSweep.floorCrowd(FLOOR, p -> p.getY() == FLOOR.getY() && (p.getZ() == FLOOR.getZ() || p.getX() == FLOOR.getX()));
        assertFalse(n >= ObtainSweep.FLOOR_CROWD);
    }
}
