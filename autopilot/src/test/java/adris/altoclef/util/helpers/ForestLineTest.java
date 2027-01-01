package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class ForestLineTest {

    private final ForestLine line = new ForestLine();
    private long now = 1000;

    // wanders at a place for so many ticks
    private int[] at(double x, double z, long ticks) {
        int[] t = null;
        for (long i = 0; i < ticks; i++) {
            now++;
            line.want("warped", now, x, z);
            t = line.tick(now, x, z);
        }
        return t;
    }

    @Test
    public void ringsFirstThenOneWayOut() {
        assertNull(at(0, 0, 100));
        assertNull(at(0, 100, ForestLine.RINGS_TICKS - 200));
        assertArrayEquals(new int[]{0, 1124}, at(0, 100, 200));
        assertNotNull(line.log());
        assertNull(line.log());
    }

    @Test
    public void aFightCountsForNothingAndTheWayStays() {
        at(0, 0, 100);
        int[] t = at(0, 100, ForestLine.RINGS_TICKS);
        now += 5000;
        // flung back by the fight, the same point after it
        assertSame(t, at(40, 60, 10));
    }

    @Test
    public void theRingsTimeIsWanderingOnly() {
        at(0, 0, 100);
        now += ForestLine.RINGS_TICKS * 2;
        assertNull(at(0, 100, 100));
    }

    @Test
    public void aTurnAfterTheLeg() {
        at(0, 0, 100);
        at(0, 100, ForestLine.RINGS_TICKS);
        assertArrayEquals(new int[]{-1024, 1010}, at(0, 1010, 1));
    }

    @Test
    public void aTurnWhenItGetsNoFurther() {
        at(0, 0, 100);
        int[] t = at(0, 100, ForestLine.RINGS_TICKS);
        assertSame(t, at(0, 300, ForestLine.STUCK_TICKS - 10));
        assertArrayEquals(new int[]{-1024, 300}, at(0, 300, 20));
    }

    @Test
    public void aShutSideGivesTheOtherSideAndThenTheWayBack() {
        at(0, 0, 100);
        at(0, 100, ForestLine.RINGS_TICKS);
        at(0, 300, 10);
        assertArrayEquals(new int[]{-1024, 300}, at(0, 300, ForestLine.STUCK_TICKS + 5));
        assertArrayEquals(new int[]{1024, 300}, at(0, 300, ForestLine.STUCK_TICKS + 5));
        assertArrayEquals(new int[]{0, -724}, at(0, 300, ForestLine.STUCK_TICKS + 5));
        // the way back shut too: its own side next, not the same round again
        assertArrayEquals(new int[]{1024, 300}, at(0, 300, ForestLine.STUCK_TICKS + 5));
    }

    @Test
    public void aSideThatLedSomewhereIsTheWayItTurnsFrom() {
        at(0, 0, 100);
        at(0, 100, ForestLine.RINGS_TICKS);
        at(0, 300, ForestLine.STUCK_TICKS + 5);
        at(-400, 300, 10);
        assertArrayEquals(new int[]{-400, -724}, at(-400, 300, ForestLine.STUCK_TICKS + 5));
    }

    @Test
    public void staleWantIsNoLine() {
        at(0, 0, 100);
        at(0, 100, ForestLine.RINGS_TICKS);
        now += ForestLine.FRESH_TICKS + 1;
        assertNull(line.tick(now, 0, 100));
    }

    @Test
    public void anotherForestBeginsAnew() {
        at(0, 0, 100);
        at(0, 100, ForestLine.RINGS_TICKS);
        now++;
        line.want("crimson", now, 0, 100);
        assertNull(line.tick(now, 0, 100));
    }
}
