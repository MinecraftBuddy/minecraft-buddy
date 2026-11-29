package adris.altoclef.util.helpers;

import static adris.altoclef.util.helpers.LavaWorld.Cell.LAVA;
import static adris.altoclef.util.helpers.LavaWorld.Cell.STONE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

// the way out of the lava under fire resistance: no shore by a magma cube, none in a dead-end pocket (lava_exit_clear)
public class LavaShoreClearTest {

    // a lava sea over the whole top layer (y 63), a 3 by 3 pocket of stone at x 4..6, z 9..11, and the mainland from x 14 on
    private static LavaWorld sea() {
        return LavaWorld.flat(63).fill(-5, 63, -5, 25, 63, 25, LAVA)
                .fill(4, 63, 9, 6, 63, 11, STONE)
                .fill(14, 63, -5, 25, 63, 25, STONE);
    }

    @Test
    public void aPocketWithLavaAllRoundIsADeadEnd() {
        assertTrue(LavaShoreClear.deadEnd(5, 64, 10, sea()));
        assertTrue(LavaShoreClear.deadEnd(4, 64, 9, sea()));
    }

    @Test
    public void theMainlandIsAWayOn() {
        assertFalse(LavaShoreClear.deadEnd(14, 64, 10, sea()));
    }

    @Test
    public void aCellNoBodyStandsInIsNoPocket() {
        assertFalse(LavaShoreClear.deadEnd(9, 64, 10, sea()));
    }

    @Test
    public void aStepUpAndDownIsStillAWayOn() {
        // a strip one block wide out of the pocket to the mainland, with a step up and a step down on it
        LavaWorld w = sea().fill(7, 63, 10, 13, 63, 10, STONE).set(9, 64, 10, STONE);
        assertFalse(LavaShoreClear.deadEnd(5, 64, 10, w));
    }

    @Test
    public void aCubeWithinThreeBlocksMakesTheCellNoExit() {
        List<double[]> cubes = List.of(new double[]{16.5, 64, 10.5});
        assertTrue(LavaShoreClear.nearCube(14, 64, 10, cubes));
        assertFalse(LavaShoreClear.nearCube(14, 64, 14, cubes));
        assertFalse(LavaShoreClear.nearCube(14, 64, 10, List.of()));
    }

    @Test
    public void theExitPassesOverThePocketForTheMainland() {
        LavaWorld w = sea();
        // in the lava between the pocket (x 6 is two off) and the mainland (x 14 is six off)
        LavaExit.Cell plain = LavaExit.nearest(8, 63, 10, w, w);
        assertNotNull(plain);
        assertEquals(6, plain.x());
        LavaExit.Cell clear = LavaExit.nearest(8, 63, 10, w, w, (x, y, z) -> LavaShoreClear.bad(x, y, z, w, List.of()));
        assertNotNull(clear);
        assertEquals(14, clear.x());
    }

    @Test
    public void theExitPassesOverTheShoreByACube() {
        LavaWorld w = sea();
        List<double[]> cubes = List.of(new double[]{14.5, 64, 10.5});
        LavaExit.Cell clear = LavaExit.nearest(12, 63, 10, w, w, (x, y, z) -> LavaShoreClear.bad(x, y, z, w, cubes));
        assertNotNull(clear);
        assertTrue("the shore cell beside the cube is passed over", Math.hypot(clear.x() + 0.5 - 14.5, clear.z() + 0.5 - 10.5) > LavaShoreClear.CUBE_NEAR);
    }

    @Test
    public void noClearShoreInReachIsNoExit() {
        LavaWorld w = LavaWorld.flat(63).fill(-5, 63, -5, 25, 63, 25, LAVA).fill(4, 63, 9, 6, 63, 11, STONE);
        assertNull(LavaExit.nearest(8, 63, 10, w, w, (x, y, z) -> LavaShoreClear.bad(x, y, z, w, List.of())));
    }

    @Test
    public void theRuleHoldsOnlyUnderAPotionThatIsNotEnding() {
        assertTrue(LavaShoreClear.applies(true, true, false));
        assertFalse(LavaShoreClear.applies(true, true, true));
        assertFalse(LavaShoreClear.applies(true, false, false));
        assertFalse(LavaShoreClear.applies(false, true, false));
    }
}
