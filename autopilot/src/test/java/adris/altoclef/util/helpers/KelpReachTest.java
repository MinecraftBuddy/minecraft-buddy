package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (kelp_surface) the kelp the buddy breaks from the surface, and the drops it picks up at the water's top
public class KelpReachTest {

    // a column with water (kelp included) from floor to top and air over it; a lid over the top when iced (ice, not air)
    private static KelpReach.Column sea(int floor, int top, boolean iced) {
        return new KelpReach.Column() {
            @Override
            public boolean water(int y) {
                return y >= floor && y <= top;
            }

            @Override
            public boolean open(int y) {
                return y > top + (iced ? 1 : 0);
            }
        };
    }

    @Test
    public void kelpWithinTwoOfTheTopIsReached() {
        KelpReach.Column c = sea(40, 62, false);
        assertTrue(KelpReach.nearTop(c, 62));
        assertTrue(KelpReach.nearTop(c, 61));
        assertTrue(KelpReach.nearTop(c, 60));
        assertFalse(KelpReach.nearTop(c, 59));
        assertFalse(KelpReach.nearTop(c, 45));
    }

    @Test
    public void notUnderIceOrOutOfTheWater() {
        assertFalse(KelpReach.nearTop(sea(40, 62, true), 62));
        assertFalse(KelpReach.nearTop(sea(40, 62, true), 61));
        // a cell with no water is no kelp of the sea's
        assertFalse(KelpReach.nearTop(sea(40, 62, false), 63));
    }

    @Test
    public void dropsAtTheTopArePickedUp() {
        KelpReach.Column c = sea(40, 62, false);
        assertTrue(KelpReach.atTop(c, 62));
        assertTrue(KelpReach.atTop(c, 61));
        // bobbing just over the water
        assertTrue(KelpReach.atTop(c, 63));
        assertFalse(KelpReach.atTop(c, 60));
        assertFalse(KelpReach.atTop(c, 45));
        // on dry ground, no water under it: not the kelp rule's
        assertFalse(KelpReach.atTop(c, 70));
    }
}
