package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import adris.altoclef.util.helpers.IceHole.Cell;
import org.junit.Test;

// a frozen sea: ice at 62, water under it, air over it, with a hole blown in the ice
public class IceHoleTest {

    // the hole: x and z from -1 to 1
    private static Cell sea(int x, int y, int z) {
        if (y > 62) return Cell.OPEN;
        if (y < 62) return Cell.WATER;
        return Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Cell.OPEN : Cell.ICE;
    }

    @Test
    public void theNearestRimIsBrokenAndTheIceBehindItClimbed() {
        IceHole.Way way = IceHole.find(IceHoleTest::sea, 1, 61, 0);
        assertEquals(new IceHole.Way(2, 0, 3, 0, 62), way);
        // afloat a cell lower or with the feet over the water it is the same way
        assertEquals(way, IceHole.find(IceHoleTest::sea, 1, 60, 0));
        assertEquals(way, IceHole.find(IceHoleTest::sea, 1, 62, 0));
    }

    @Test
    public void fromTheMiddleARimTwoOffIsInReach() {
        assertNotNull(IceHole.find(IceHoleTest::sea, 0, 61, 0));
    }

    @Test
    public void noneWithTheWaterLevelWithTheRimOrOnTheIce() {
        assertNull(IceHole.find((x, y, z) -> y == 62 && sea(x, y, z) == Cell.OPEN ? Cell.WATER : sea(x, y, z), 0, 62, 0));
        assertNull(IceHole.find(IceHoleTest::sea, 5, 63, 0));
    }

    // stone round the hole, or ice on the sea floor's stone: nothing there turns into water
    @Test
    public void noneWithoutIceOverWater() {
        assertNull(IceHole.find((x, y, z) -> sea(x, y, z) == Cell.ICE ? Cell.SOLID : sea(x, y, z), 0, 61, 0));
    }
}
