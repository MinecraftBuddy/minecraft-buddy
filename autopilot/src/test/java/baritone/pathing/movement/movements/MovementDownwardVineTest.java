package baritone.pathing.movement.movements;

import adris.altoclef.util.helpers.Tuning;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (vine_down) the way down a hanging vine: the cells of the case it was written for, a vine from y 90 to 73 on a floor at 72
public class MovementDownwardVineTest {

    private static boolean down(int y, int top, int bottom, int floor) {
        return MovementDownward.climbsDown(y, at -> at <= top && at >= bottom, at -> at == floor);
    }

    @Test
    public void downToTheFloorFromAnywhereInTheVine() {
        for (int y = 90; y >= 75; y--) assertTrue("from " + y, down(y, 90, 73, 72));
    }

    @Test
    public void notFromBesideOrUnderTheVine() {
        assertFalse(down(91, 90, 73, 72));
        // the last cell of the vine: what is below is no vine
        assertFalse(down(73, 90, 73, 72));
    }

    @Test
    public void notWhereTheVineEndsInTheAir() {
        assertFalse(down(87, 90, 73, 64));
    }

    @Test
    public void notFartherThanTheLook() {
        assertTrue(down(100, 100, 60, 59));
        assertFalse(down(140, 140, 60, 59));
    }

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("vine_down"), 0);
    }
}
