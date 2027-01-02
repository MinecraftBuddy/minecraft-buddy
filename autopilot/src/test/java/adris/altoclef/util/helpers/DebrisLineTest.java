package adris.altoclef.util.helpers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.DebrisLine.Cell;
import org.junit.Test;

public class DebrisLineTest {

    private final DebrisLine line = new DebrisLine();
    private long now = 1000;
    private DebrisLine.Cells rock = (x, y, z) -> Cell.SOLID;

    private int[] at(int x, int y, int z, long ticks) {
        int[] t = null;
        for (long i = 0; i < ticks; i++) t = line.tick(++now, x, y, z, rock);
        return t;
    }

    @Test
    public void aStairDownThenLegsAtItsHeight() {
        assertArrayEquals(new int[]{8, 52, 0}, at(0, 60, 0, 1));
        assertNotNull(line.log());
        assertNull(line.log());
        assertArrayEquals(new int[]{16, 44, 0}, at(8, 52, 0, 1));
        assertArrayEquals(new int[]{8, 15, 0}, new DebrisLine().tick(1, 0, 20, 0, rock));
        assertArrayEquals(new int[]{24, 15, 0}, new DebrisLine().tick(1, 0, 15, 0, rock));
        // fallen under it: back up to it
        assertArrayEquals(new int[]{8, 15, 0}, new DebrisLine().tick(1, 0, 10, 0, rock));
    }

    @Test
    public void aShutLegStepsAsideTwiceThenTurns() {
        at(0, 15, 0, 1);
        int[] t = at(5, 15, 0, 10);
        assertSame(t, at(5, 15, 0, DebrisLine.STUCK_TICKS - 20));
        assertArrayEquals(new int[]{29, 15, 3}, at(5, 15, 0, 20));
        assertArrayEquals(new int[]{29, 15, -3}, at(5, 15, 0, DebrisLine.STUCK_TICKS + 2));
        assertArrayEquals(new int[]{5, 15, 24}, at(5, 15, 0, DebrisLine.STUCK_TICKS + 2));
    }

    @Test
    public void aFightCountsForNothingAndTheTunnelStays() {
        at(0, 15, 0, 1);
        int[] t = at(5, 15, 0, 10);
        now += 4000;
        assertSame(t, at(5, 15, 0, 10));
        // carried off by it: on from there, the same heading
        assertArrayEquals(new int[]{64, 15, 30}, at(40, 15, 30, 1));
    }

    @Test
    public void aShutEndIsNotTriedAgainAfterAStair() {
        at(0, 15, 0, 1);
        // the way round led up and back, a stair down again, and not the same leg
        assertArrayEquals(new int[]{-2, 15, 0}, at(-10, 23, 0, 1));
        assertArrayEquals(new int[]{22, 15, 3}, at(-2, 15, 0, 1));
    }

    @Test
    public void noLegEndsByLava() {
        rock = (x, y, z) -> x == 25 && y == 16 ? Cell.LAVA : Cell.SOLID;
        line.tick(++now, 0, 15, 0, rock);
        assertEquals(20, line.tick(++now, 0, 15, 0, rock)[0]);
    }

    @Test
    public void overACaveTheStairAimsAtItsFloor() {
        rock = (x, y, z) -> y >= 40 ? Cell.OPEN : Cell.SOLID;
        int[] t = at(0, 70, 0, 1);
        assertEquals(40, t[1]);
    }

    @Test
    public void overTheSeaTheWanderAndThenAgain() {
        DebrisLine.Cells sea = (x, y, z) -> y <= 31 ? Cell.LAVA : Cell.OPEN;
        rock = sea;
        assertNull(at(0, 33, 0, 1));
        assertNotNull(line.log());
        rock = (x, y, z) -> Cell.SOLID;
        assertNull(at(0, 33, 0, DebrisLine.REST_TICKS - 5));
        assertNotNull(at(0, 33, 0, 10));
    }

    @Test
    public void theFirstHeadingIsTheDriest() {
        rock = (x, y, z) -> x > 10 || z > 10 ? Cell.LAVA : Cell.SOLID;
        assertArrayEquals(new int[]{-24, 15, 0}, at(0, 15, 0, 1));
    }

    @Test
    public void notAlongAnOldTunnel() {
        rock = (x, y, z) -> x > 0 && z == 2 && (y == 15 || y == 16) ? Cell.OPEN : Cell.SOLID;
        assertArrayEquals(new int[]{0, 15, 24}, at(0, 15, 0, 1));
    }

    @Test
    public void aFreshFaceIsNoDebrisYet() {
        assertFalse(line.settled(7, 100));
        assertFalse(line.settled(7, 104));
        assertTrue(line.settled(7, 105));
    }

    // the tunnel east, a turn south, and the next turn is not back west beside it but east
    @Test
    public void noTurnBackAlongItsOwnTunnel() {
        for (int x = 0; x <= 120; x++) at(x, 15, 0, 1);
        // shut ahead and to both sides: a quarter turn
        at(120, 15, 0, 3 * DebrisLine.STUCK_TICKS + 10);
        int[] t = at(120, 15, 0, 1);
        assertArrayEquals(new int[]{120, 15, 24}, t);
        for (int z = 1; z <= 6; z++) at(120, 15, z, 1);
        line.log();
        t = at(120, 15, 6, 3 * DebrisLine.STUCK_TICKS + 10);
        assertArrayEquals(new int[]{144, 15, 6}, t);
        assertTrue(line.log().contains("off the old tunnel"));
    }

    @Test
    public void neverBackAlsoWithNothingElseOpen() {
        for (int x = 0; x <= 120; x++) at(x, 15, 0, 1);
        rock = (x, y, z) -> x > 121 || z > 8 || z < -8 ? Cell.LAVA : Cell.SOLID;
        int[] t = null;
        for (int z = 1; z <= 6; z++) t = at(120, 15, z, 1);
        for (int i = 0; i < 40 && t != null; i++) t = at(120, 15, 6, 50);
        // never back is the rule still: with nothing left the wander takes over
        assertNull(t);
    }
}
