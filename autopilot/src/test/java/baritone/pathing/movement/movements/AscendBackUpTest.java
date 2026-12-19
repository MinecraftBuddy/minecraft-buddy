package baritone.pathing.movement.movements;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.Test;

public class AscendBackUpTest {

    @Test
    public void backsUpOnlyWhileInTheCellAndAwayFromTheEdge() {
        assertTrue(AscendBackUp.mayBack(11, true, 0.5));
        assertTrue(AscendBackUp.mayBack(11, true, AscendBackUp.EDGE_MARGIN));
        // patience first, same ten ticks as before
        assertFalse(AscendBackUp.mayBack(10, true, 0.5));
        // a mob in the cell isn't fixed by us walking away
        assertFalse(AscendBackUp.mayBack(11, false, 0.5));
        // centre close to the back edge, one more step and we hang off it
        assertFalse(AscendBackUp.mayBack(11, true, 0.14));
        assertFalse(AscendBackUp.mayBack(11, true, -0.3));
    }

    @Test
    public void backEdgeIsTheSideAwayFromDest() {
        // src 11,_,5
        assertEquals(0.71, AscendBackUp.centreToBackEdge(11.71, 5.5, 11, 5, 1, 0), 1e-9);
        assertEquals(-0.29, AscendBackUp.centreToBackEdge(10.71, 5.5, 11, 5, 1, 0), 1e-9);
        assertEquals(0.29, AscendBackUp.centreToBackEdge(11.71, 5.5, 11, 5, -1, 0), 1e-9);
        assertEquals(0.3, AscendBackUp.centreToBackEdge(11.5, 5.3, 11, 5, 0, 1), 1e-9);
        assertEquals(0.7, AscendBackUp.centreToBackEdge(11.5, 5.3, 11, 5, 0, -1), 1e-9);
    }

    @Test
    public void boxInCellIsARealOverlap() {
        BlockPos cell = new BlockPos(12, 60, 5);
        assertTrue(AscendBackUp.boxInCell(new AABB(11.5, 60, 5.2, 12.1, 61.8, 5.8), cell));
        assertFalse(AscendBackUp.boxInCell(new AABB(10.41, 60, 5.2, 11.01, 61.8, 5.8), cell));
        // flush against the face is not in it
        assertFalse(AscendBackUp.boxInCell(new AABB(11.4, 60, 5.2, 12.0, 61.8, 5.8), cell));
    }

    // (ascend_beside) the look is on the face the block goes against, 26 degrees off the step's line: back and right together
    @Test
    public void backGoesAlongTheStepWhateverTheLook() {
        assertEquals(1.0, adris.altoclef.util.helpers.Tuning.DEFAULTS.get("ascend_beside"), 0);
        // realfort-dag1223b-proef r2: source 10857,-461, the step west, the look at 153.68
        assertEquals(new AscendBackUp.Keys(-1, -1), AscendBackUp.back(153.68, 10856.75, -460.5, 10857, -461, -1, 0));
        // straight on: back alone
        assertEquals(new AscendBackUp.Keys(-1, 0), AscendBackUp.back(90, 10856.75, -460.5, 10857, -461, -1, 0));
        // south, west, north, east ahead
        assertEquals(new AscendBackUp.Keys(1, 0), AscendBackUp.keysToward(0, 0, 1));
        assertEquals(new AscendBackUp.Keys(1, 0), AscendBackUp.keysToward(90, -1, 0));
        assertEquals(new AscendBackUp.Keys(1, 0), AscendBackUp.keysToward(180, 0, -1));
        assertEquals(new AscendBackUp.Keys(1, 0), AscendBackUp.keysToward(-90, 1, 0));
        // looking south, east is to the left
        assertEquals(new AscendBackUp.Keys(0, 1), AscendBackUp.keysToward(0, 1, 0));
        assertEquals(new AscendBackUp.Keys(0, -1), AscendBackUp.keysToward(0, -1, 0));
    }

    @Test
    public void theWholeWayBackStaysOnTheLine() {
        for (double yaw = 0; yaw < 360; yaw += 7) {
            double x = 10856.75, z = -460.5;
            int ticks = 0;
            while (AscendBackUp.boxInCell(new AABB(x - 0.3, 69, z - 0.3, x + 0.3, 70.8, z + 0.3), new BlockPos(10856, 69, -461))) {
                AscendBackUp.Keys k = AscendBackUp.back(yaw, x, z, 10857, -461, -1, 0);
                double r = Math.toRadians(yaw), n = Math.hypot(k.forward(), k.left());
                x += 0.036 * (k.forward() * -Math.sin(r) + k.left() * Math.cos(r)) / n;
                z += 0.036 * (k.forward() * Math.cos(r) + k.left() * Math.sin(r)) / n;
                assertTrue("yaw " + yaw, ticks++ < 40);
                assertTrue("yaw " + yaw + " off the line at " + z, Math.abs(z + 460.5) < 0.25);
            }
        }
    }

    @Test
    public void besideTheStepIsPastItsSide() {
        // the fall: 0.80 off the line, its body against the side of the block just placed
        assertTrue(AscendBackUp.passesBeside(0.65, 0.84));
        assertTrue(AscendBackUp.passesBeside(0.49, 0.80));
        // on the line, up against the front, or coming at it from the side with room to get onto the line
        assertFalse(AscendBackUp.passesBeside(1.0, 0.0));
        assertFalse(AscendBackUp.passesBeside(0.8, 0.5));
        assertFalse(AscendBackUp.passesBeside(1.2, 0.8));
        assertFalse(AscendBackUp.passesBeside(1.5, 1.0));
    }
}
