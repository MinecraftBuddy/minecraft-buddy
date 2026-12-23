package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;
import org.junit.Test;

import static org.junit.Assert.*;

// (camp_whole_way) when the camp walk's clocks stand still
public class CampWholeWayTest {
    private static final BlockPos CAMP = new BlockPos(3486, 77, 1239);
    private final CampWholeWay way = new CampWholeWay();
    private final Object path = new Object();

    // ticks of a walk that takes a cell every 5 ticks; how many of them were held
    private long walk(Object path, boolean whole, long from, long ticks) {
        long held = 0;
        for (long t = from; t < from + ticks; t++) if (way.hold(CAMP, path, whole, (int) (t / 5), t, 1)) held++;
        return held;
    }

    @Test
    public void aWholePathWalkedHoldsThem() {
        assertTrue(walk(path, true, 0, 1000) > 980);
    }

    @Test
    public void aPartPathOrNoneDoesNot() {
        assertEquals(0, walk(path, false, 0, 1000));
        assertEquals(0, walk(null, true, 1000, 1000));
    }

    @Test
    public void standingOnThePathCountsAfterThreeSeconds() {
        way.hold(CAMP, path, true, 1, 0, 1);
        assertTrue(way.hold(CAMP, path, true, 2, 1, 1));
        assertTrue(way.hold(CAMP, path, true, 2, 1 + CampWholeWay.PACE, 1));
        assertFalse(way.hold(CAMP, path, true, 2, 2 + CampWholeWay.PACE, 1));
    }

    @Test
    public void newPathsWithNoStepAreNoHeadway() {
        for (int t = 0; t < 200; t++) assertFalse(way.hold(CAMP, new Object(), true, t, t, 1));
    }

    @Test
    public void aGapHeldBySomethingElseCounts() {
        way.hold(CAMP, path, true, 1, 0, 1);
        assertFalse(way.hold(CAMP, path, true, 5, 400, 400));
    }

    @Test
    public void atMostTwoMinutesUntilTheWalkComesCloser() {
        assertEquals(CampWholeWay.HELD_MAX, walk(path, true, 0, 4000));
        way.closer();
        assertTrue(walk(path, true, 4000, 100) > 90);
    }
}
