package baritone.pathing.movement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

// the place cell against where the server last put a mob (Tuning place_late_box): realfort-t2d r93's medium magma cube,
// drawn at y 78.86 while the server had it at 79.52, under the next bridge cell at y 80
public class PlaceLateBoxTest {

    private static final AABB CELL = new AABB(4567, 80, -1138, 4568, 81, -1137);

    private static AABB cube(double y) {
        return new AABB(4566.61, y, -1138.81, 4567.65, y + 1.04, -1137.77);
    }

    @Test
    public void theDrawnCubeIsUnderTheCell() {
        assertFalse(cube(78.86).intersects(CELL));
    }

    @Test
    public void whereTheServerHasItItFillsTheCell() {
        AABB late = MovementHelper.lateBox(cube(78.86), new Vec3(4567.13, 78.86, -1138.29), new Vec3(4567.13, 79.52, -1138.29), false);
        assertTrue(late.intersects(CELL));
        assertEquals(79.52, late.minY, 1e-9);
    }

    @Test
    public void aHopCountsHigher() {
        AABB low = MovementHelper.lateBox(cube(78.3), new Vec3(4567.13, 78.3, -1138.29), new Vec3(4567.13, 78.4, -1138.29), false);
        assertFalse(low.intersects(CELL));
        AABB hop = MovementHelper.lateBox(cube(78.3), new Vec3(4567.13, 78.3, -1138.29), new Vec3(4567.13, 78.4, -1138.29), true);
        assertTrue(hop.intersects(CELL));
    }

    @Test
    public void noLagNoChange() {
        Vec3 at = new Vec3(4567.13, 78.86, -1138.29);
        assertEquals(cube(78.86), MovementHelper.lateBox(cube(78.86), at, at, false));
    }
}
