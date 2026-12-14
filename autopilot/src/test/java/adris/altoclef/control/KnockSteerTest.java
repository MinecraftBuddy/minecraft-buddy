package adris.altoclef.control;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (knock_air_steer) the landing the keys aim for: a 1x1 pillar over the lava sea, its top at y 70
public class KnockSteerTest {

    // one column of stone under 70 at 0 0, lava far below
    private static final KnockSteer.Cells PILLAR = new KnockSteer.Cells() {
        public boolean solid(int x, int y, int z) {
            return x == 0 && z == 0 && y < 70;
        }

        public boolean lava(int x, int y, int z) {
            return y <= 31;
        }
    };

    // a floor wide enough that nothing lands off it
    private static final KnockSteer.Cells FLOOR = new KnockSteer.Cells() {
        public boolean solid(int x, int y, int z) {
            return y < 70;
        }

        public boolean lava(int x, int y, int z) {
            return false;
        }
    };

    // a melee knock of 0.4 sideways (+z) from the pillar's centre, the feet still down: holding nothing lands off
    @Test
    public void aKnockOffAPillarCallsForTheSteer() {
        assertTrue(KnockSteer.offTheStand(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0f, 70, PILLAR));
    }

    // facing +z (yaw 0), the back key pulls against the knock and lands the feet on the pillar
    @Test
    public void theBackKeyLandsItOnThePillar() {
        int pick = KnockSteer.best(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0f, 70, 0.5, 0.5, PILLAR);
        assertEquals(2, pick);
        double[] land = KnockSteer.landing(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0, -1, 0f, 70);
        assertNotNull(land);
        assertTrue(KnockSteer.supported(land[0], land[1], 70, PILLAR));
    }

    // the same back key with the shield raised (the input at a fifth) comes down off the pillar: the steer lowers it first
    @Test
    public void aRaisedShieldLeavesTooLittleSteer() {
        double[] land = KnockSteer.landing(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0, -1, 0f, 70,
                KnockSteer.INPUT_SCALE * KnockSteer.USE_SCALE);
        assertNotNull(land);
        assertFalse(KnockSteer.supported(land[0], land[1], 70, PILLAR));
    }

    // no steer under way: the shield raises are free
    @Test
    public void noSteerNoHoldOnTheShield() {
        assertFalse(KnockSteer.steering());
    }

    // facing -x (yaw 90), the same knock wants the left key (left of facing -x is -z)
    @Test
    public void theKeyFollowsTheYawWithNoTurn() {
        int pick = KnockSteer.best(0.5, 70, 0.5, 0, 0.4, 0.4, true, 90f, 70, 0.5, 0.5, PILLAR);
        double[] land = KnockSteer.landing(0.5, 70, 0.5, 0, 0.4, 0.4, true, KnockSteer.INPUTS[pick][0], KnockSteer.INPUTS[pick][1], 90f, 70);
        assertTrue(KnockSteer.supported(land[0], land[1], 70, PILLAR));
    }

    // a plain jump on the pillar lands on it: no steer (a pillar-up or a hop never sets it off)
    @Test
    public void aJumpInPlaceCallsForNothing() {
        assertFalse(KnockSteer.offTheStand(0.5, 70, 0.5, 0, 0.42, 0, true, 0f, 70, PILLAR));
    }

    // knocked off a wide floor's middle: it lands on the floor, no steer
    @Test
    public void aKnockOnAWideFloorCallsForNothing() {
        assertFalse(KnockSteer.offTheStand(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0f, 70, FLOOR));
    }

    // a step down of one block is no drop: holding nothing lands off the pillar but on ground just below
    @Test
    public void aShallowStepIsNoDrop() {
        KnockSteer.Cells step = new KnockSteer.Cells() {
            public boolean solid(int x, int y, int z) {
                return (x == 0 && z == 0 && y < 70) || y < 69;
            }

            public boolean lava(int x, int y, int z) {
                return false;
            }
        };
        assertFalse(KnockSteer.offTheStand(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0f, 70, step));
    }
}
