package adris.altoclef.control;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (rim_hurt_replan) the rim test and the gates: a one-wide bridge over the lava sea, its top at y 65
public class RimHurtReplanTest {

    // a bridge along x at z 0, nether bricks under 65, lava at 31 and below
    private static final KnockSteer.Cells BRIDGE = new KnockSteer.Cells() {
        public boolean solid(int x, int y, int z) {
            return z == 0 && y < 65 && y > 60;
        }

        public boolean lava(int x, int y, int z) {
            return y <= 31;
        }
    };

    // a floor wide enough to have no rim
    private static final KnockSteer.Cells FLOOR = new KnockSteer.Cells() {
        public boolean solid(int x, int y, int z) {
            return y < 65;
        }

        public boolean lava(int x, int y, int z) {
            return false;
        }
    };

    // a step down of 2 beside the feet: no rim (a fall of 2 hurts nobody)
    private static final KnockSteer.Cells STEP = new KnockSteer.Cells() {
        public boolean solid(int x, int y, int z) {
            return z <= 0 ? y < 65 : y < 63;
        }

        public boolean lava(int x, int y, int z) {
            return false;
        }
    };

    @Test
    public void aBridgeOverTheLavaSeaIsARim() {
        assertTrue(RimHurtReplan.rimBeside(10.5, 0.5, 65, BRIDGE));
    }

    @Test
    public void aWideFloorIsNoRim() {
        assertFalse(RimHurtReplan.rimBeside(10.5, 0.5, 65, FLOOR));
    }

    @Test
    public void aStepOfTwoIsNoRim() {
        assertFalse(RimHurtReplan.rimBeside(10.5, 0.5, 65, STEP));
    }

    @Test
    public void everyGateHasToHold() {
        assertTrue(RimHurtReplan.decide(true, true, 9, true, true));
        assertFalse(RimHurtReplan.decide(false, true, 9, true, true));
        assertFalse(RimHurtReplan.decide(true, false, 9, true, true));
        assertFalse(RimHurtReplan.decide(true, true, 0, true, true));
        assertFalse(RimHurtReplan.decide(true, true, 9, false, true));
        assertFalse(RimHurtReplan.decide(true, true, 9, true, false));
    }

    @Test
    public void oneHurtCancelsOnceAndANewBlowAgain() {
        // nothing fired yet
        assertTrue(RimHurtReplan.fresh(9, 0, Long.MAX_VALUE / 2));
        // fired at hurtTime 9: the same hurt a tick later stands at 8, two ticks at 7
        assertFalse(RimHurtReplan.fresh(8, 9, 1));
        assertFalse(RimHurtReplan.fresh(7, 9, 2));
        // a new blow two ticks later sets it back to 10
        assertTrue(RimHurtReplan.fresh(10, 9, 2));
        // a hurt long after the last one
        assertTrue(RimHurtReplan.fresh(3, 9, 40));
    }
}
