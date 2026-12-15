package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// what a magma cube's jump reaches, in 26.3's numbers (small_cube_blow, cube_stalled_rim)
public class CubeReachTest {

    @Test
    public void theJumpRisesAsTheGameHasIt() {
        // 0.42 + 0.1 x size up, 0.08 gravity, 0.98 drag
        assertEquals(1.84, CubeReach.jumpRise(1), 0.01);
        assertEquals(2.52, CubeReach.jumpRise(2), 0.01);
        // the "about 4.1 up" of cube_vertical_reach
        assertEquals(4.15, CubeReach.jumpRise(4), 0.01);
    }

    @Test
    public void aSizeTwoCubeReachesAStandThreeUpASizeOneDoesNot() {
        assertTrue(CubeReach.reachUp(2) > 3);
        assertFalse(CubeReach.reachUp(1) > 3);
    }

    @Test
    public void aSmallCubeAStepOffIsAboutToHit() {
        assertTrue(CubeReach.aboutToHit(2, 1.5, 0, 64, 64));
        assertTrue(CubeReach.aboutToHit(1, 0, -1.2, 64, 64));
    }

    @Test
    public void farOffOrBigItIsNot() {
        assertFalse(CubeReach.aboutToHit(2, 4.5, 0, 64, 64));
        assertFalse(CubeReach.aboutToHit(3, 1.5, 0, 64, 64));
        assertFalse(CubeReach.aboutToHit(4, 1.5, 0, 64, 64));
    }

    @Test
    public void belowItCountsAsFarAsItsJumpBringsItsTopOverTheFeet() {
        // the run of 29 Nov 2026: a size-2 cube three below the stand
        assertTrue(CubeReach.aboutToHit(2, 1.0, 0.5, 61, 64));
        assertFalse(CubeReach.aboutToHit(2, 1.0, 0.5, 60, 64));
        assertFalse(CubeReach.aboutToHit(1, 1.0, 0.5, 61, 64));
    }

    @Test
    public void overTheHeadItIsNot() {
        assertFalse(CubeReach.aboutToHit(2, 1.0, 0, 66, 64));
    }

    @Test
    public void aStalledCubeByARimStandReachesItWithinItsJump() {
        assertTrue(CubeReach.stalledReaches(2, 1.5, 3));
        assertTrue(CubeReach.stalledReaches(2, 2.5, 0));
        assertTrue(CubeReach.stalledReaches(1, 2.0, 2));
    }

    @Test
    public void aStalledCubeOutOfItsJumpStaysStalled() {
        assertFalse(CubeReach.stalledReaches(2, 3.5, 2));
        assertFalse(CubeReach.stalledReaches(1, 1.0, 3));
        // past the cube's targeting band of 4, whatever its size
        assertFalse(CubeReach.stalledReaches(4, 1.0, 4.2));
        assertFalse(CubeReach.stalledReaches(2, 1.0, -2.5));
    }

    @Test
    public void theBlowHoldsTheHandsASecondThenRests() {
        CubeReach.Window w = new CubeReach.Window();
        for (long t = 0; t < CubeReach.BLOW_TICKS; t++) assertTrue(w.tick(t, true));
        assertFalse(w.tick(CubeReach.BLOW_TICKS, true));
        for (long t = CubeReach.BLOW_TICKS + 1; t < CubeReach.BLOW_TICKS + CubeReach.REST_TICKS; t++) assertFalse(w.tick(t, true));
        assertTrue(w.tick(CubeReach.BLOW_TICKS + CubeReach.REST_TICKS + 1, true));
    }

    @Test
    public void aCubeGoneAWhileEndsTheBlowWithNoRest() {
        CubeReach.Window w = new CubeReach.Window();
        for (long t = 0; t < 5; t++) assertTrue(w.tick(t, true));
        for (long t = 5; t < 5 + CubeReach.GAP_TICKS + 2; t++) assertFalse(w.tick(t, false));
        // a new cube: a fresh hold of BLOW_TICKS
        long t0 = 5 + CubeReach.GAP_TICKS + 2;
        for (long t = t0; t < t0 + CubeReach.BLOW_TICKS; t++) assertTrue(w.tick(t, true));
    }

    @Test
    public void aFlickeringCubeHoldsNoLongerThanOneBlow() {
        CubeReach.Window w = new CubeReach.Window();
        int held = 0;
        for (long t = 0; t < CubeReach.BLOW_TICKS * 2; t++) {
            if (w.tick(t, t % 3 != 0)) held++;
        }
        assertTrue(held < CubeReach.BLOW_TICKS);
    }

    @Test
    public void aClockThatWentBackStartsOver() {
        CubeReach.Window w = new CubeReach.Window();
        for (long t = 1000; t <= 1000 + CubeReach.BLOW_TICKS; t++) w.tick(t, true);
        assertTrue(w.tick(10, true));
    }
}
