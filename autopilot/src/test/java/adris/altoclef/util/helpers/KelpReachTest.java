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

    // a surface kelp whose chunk drops out of view keeps its verdict a while, so a pursuit at the edge is not dropped
    @Test
    public void outOfViewKeepsTheLastVerdictAWhile() {
        long pos = 1234567L;
        KelpReach.note(pos, true, 1_000);
        assertTrue(KelpReach.kept(pos, 1_000 + KelpReach.KEEP_MS));
        assertFalse(KelpReach.kept(pos, 1_001 + KelpReach.KEEP_MS));
        // seen again in view and gone (broken, or deeper than the rule): forgotten at once
        KelpReach.note(pos, false, 2_000);
        assertFalse(KelpReach.kept(pos, 2_001));
        // never seen: nothing kept
        assertFalse(KelpReach.kept(7654321L, 2_001));
    }
}
