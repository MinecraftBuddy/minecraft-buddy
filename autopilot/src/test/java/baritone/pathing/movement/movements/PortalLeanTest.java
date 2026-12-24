package baritone.pathing.movement.movements;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PortalLeanTest {
    // a sneak on the ground: 0.3 of the walk's push a tick, 0.546 of the speed kept
    @Test
    public void theEyeLeavesThePlateAndTheBodyStaysInItsCell() {
        for (double start : new double[]{-0.2, -0.05, 0, 0.08, 0.12}) {
            double at = start, v = 0;
            for (int i = 0; i < 60; i++) {
                if (PortalLean.push(at, v)) v += 0.0294;
                at += v;
                v *= 0.546;
            }
            assertTrue(start + " ends at " + at, at > PortalLean.PLATE && at < PortalLean.EDGE);
        }
    }

    @Test
    public void noPushOnceItIsThere() {
        assertFalse(PortalLean.push(0.15, 0));
        assertFalse(PortalLean.push(0.1, 0.02));
        assertTrue(PortalLean.push(0, 0));
        assertTrue(PortalLean.push(0.1, -0.05));
    }
}
