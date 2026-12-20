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

    // (knock_blast_arm) a one-wide rim along x at z 0, its top at 70, nothing under it for 30 blocks
    private static final KnockSteer.Cells RIM = new KnockSteer.Cells() {
        public boolean solid(int x, int y, int z) {
            return z == 0 && y < 70 && y >= 60 || y < 40;
        }

        public boolean lava(int x, int y, int z) {
            return false;
        }
    };

    // a blocked ghast ball's push (realfort-t2f r63: velocity +0.23 +0.28 -0.31, hurt 0) off the rim: holding nothing lands
    // off it over the drop, and a key brings the feet back down on it
    @Test
    public void aBlockedBallsPushOffARimCallsForTheSteer() {
        assertTrue(KnockSteer.offTheStand(0.5, 70, 0.5, 0.23, 0.28, -0.31, true, 0f, 70, RIM));
        int pick = KnockSteer.best(0.5, 70, 0.5, 0.23, 0.28, -0.31, true, 0f, 70, 0.5, 0.5, RIM);
        assertTrue(pick > 0);
        double[] land = KnockSteer.landing(0.5, 70, 0.5, 0.23, 0.28, -0.31, true, KnockSteer.INPUTS[pick][0], KnockSteer.INPUTS[pick][1], 0f, 70);
        assertNotNull(land);
        assertTrue(KnockSteer.supported(land[0], land[1], 70, RIM));
    }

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

    // (knock_arm_late) the bridge end of splits r4: one block under the body at z 1104, the body hanging over z 1103 at 1103.80,
    // a drop below; the arrow's knock (0.04, 0.275, -0.215) carries it off, and the window now reaches the tick it came in
    @Test
    public void aKnockTwoTicksLateIsStillLookedFor() {
        KnockSteer.Cells bridgeEnd = new KnockSteer.Cells() {
            public boolean solid(int x, int y, int z) {
                return x == 11460 && y == 66 && z >= 1104;
            }

            public boolean lava(int x, int y, int z) {
                return y <= 30;
            }
        };
        assertTrue(KnockSteer.offTheStand(11460.50, 67.0, 1103.80, 0.04, 0.275, -0.215, true, 0f, 67, bridgeEnd));
        assertEquals(1.0, adris.altoclef.util.helpers.Tuning.DEFAULTS.get("knock_arm_late"), 0);
        assertEquals(4, KnockSteer.armTicks());
        assertFalse(KnockSteer.lateJump(2, true));
        assertTrue(KnockSteer.lateJump(3, true));
        assertFalse(KnockSteer.lateJump(3, false));
    }

    @Test
    public void aCrouchOnTheGroundIsNoKnock() {
        // realfort-wrat2 r18: crouched 0.01 onto a 1x1 top after a blocked ball's push, velocity 0.06 -0.08 -0.05, a fire tick's
        // hurt armed the steer: the sneak holds, no steer
        assertEquals(1.0, adris.altoclef.util.helpers.Tuning.DEFAULTS.get("knock_steer_lifted"), 0);
        assertTrue(KnockSteer.liftedOn());
        assertTrue(KnockSteer.sneakHolds(true, -0.08, true));
        // a knock lifts the body: the sneak no longer holds
        assertFalse(KnockSteer.sneakHolds(true, 0.36, true));
        // not crouched, or in the air: the steer's call
        assertFalse(KnockSteer.sneakHolds(true, -0.08, false));
        assertFalse(KnockSteer.sneakHolds(false, -0.2, true));
    }

    // (knock_steer_exact) the body goes down before it goes sideways: a landing that is over the stand only after its last step
    // runs into the stand's side
    @Test
    public void theLastStepOntoTheStandComesTooLate() {
        assertEquals(1.0, adris.altoclef.util.helpers.Tuning.DEFAULTS.get("knock_steer_exact"), 0);
        double[] late = {1.25, 0.5, 1.35, 0.5};
        assertTrue(KnockSteer.onIt(late, 70, PILLAR, false));
        assertFalse(KnockSteer.onIt(late, 70, PILLAR, true));
        assertEquals(0.85, KnockSteer.offCentre(late, 0.5, 0.5, true), 1.0E-9);
        // the position the landing's tick began at is the one before its step
        double[] land = KnockSteer.landing(0.5, 70, 0.5, 0, 0.4, 0.4, true, 0, 0, 0f, 70);
        assertNotNull(land);
        assertTrue(land[3] < land[1]);
    }

    // a knock from the front: forward is the way back, and the sprint key brings it further
    @Test
    public void forwardGoesWithTheSprint() {
        double[] walk = KnockSteer.landing(0.5, 70, 0.5, 0, 0.4, -0.4, true, 0, 1, 0f, 70, KnockSteer.scale(1, false));
        double[] sprint = KnockSteer.landing(0.5, 70, 0.5, 0, 0.4, -0.4, true, 0, 1, 0f, 70, KnockSteer.scale(1, true));
        assertNotNull(walk);
        assertNotNull(sprint);
        assertTrue(sprint[1] - walk[1] > 0.15);
        // back and sideways get nothing from it
        assertEquals(KnockSteer.INPUT_SCALE, KnockSteer.scale(2, true), 0);
        assertEquals(KnockSteer.INPUT_SCALE, KnockSteer.scale(3, true), 0);
    }

    // the body out over the edge, its middle over air: the stand is the block that still carries it
    @Test
    public void theStandIsTheBlockThatCarriesTheBody() {
        org.junit.Assert.assertArrayEquals(new int[]{0, 0}, KnockSteer.standColumn(1.2, 0.5, 70, PILLAR));
        org.junit.Assert.assertArrayEquals(new int[]{0, 0}, KnockSteer.standColumn(0.5, 0.5, 70, PILLAR));
        org.junit.Assert.assertArrayEquals(new int[]{0, 0}, KnockSteer.standColumn(-0.2, 1.1, 70, PILLAR));
    }

    // (knock_steer_free) the fall as it went, dag1223b-proef r6: a bite of beef under way, forward and forward-right by turns from
    // 0.27 -0.61 off the stand's centre. with a fifth of the push the body comes down where the trace had it, 1.27 off; with the
    // hands free forward alone has it over the stand
    @Test
    public void aBiteTakesTheSteersPush() {
        assertEquals(1.0, adris.altoclef.util.helpers.Tuning.DEFAULTS.get("knock_steer_free"), 0);
        double use = KnockSteer.INPUT_SCALE * KnockSteer.USE_SCALE;
        double[] bite = KnockSteer.landing(0.77, 70, -0.11, 0.075, 0.275, -0.213, true, 0, 1, -2.5f, 70, use);
        assertNotNull(bite);
        assertEquals(-0.77, bite[1], 0.06);
        assertFalse(KnockSteer.onIt(bite, 70, PILLAR, true));
        double[] free = KnockSteer.landing(0.77, 70, -0.11, 0.075, 0.275, -0.213, true, 0, 1, -2.5f, 70, KnockSteer.scale(1, true));
        assertNotNull(free);
        assertTrue(KnockSteer.onIt(free, 70, PILLAR, true));
    }

    // the knock's own tick goes at the last tick's keys: crouched, 0.3 of the push and no sprint, a diagonal stretched
    @Test
    public void theFirstTickOfACrouchedBodyIsSlow() {
        assertEquals(0.98 * 1.3, KnockSteer.firstScale(1, true, false), 1.0E-9);
        assertEquals(0.98 * 0.3, KnockSteer.firstScale(1, true, true), 1.0E-9);
        assertEquals(0.98 * 0.3 * Math.sqrt(2), KnockSteer.firstScale(5, true, true), 1.0E-9);
        // dag1223b-proef r2 as measured: 0.126 0.373 at yaw -167, forward-left, crouched: 0.1044 0.337 after the tick's push
        double[] one = KnockSteer.landing(0, 70, 0, 0.126, -0.5, 0.373, true, KnockSteer.INPUTS[5][0], KnockSteer.INPUTS[5][1], -167f, 70,
                KnockSteer.scale(5, true), KnockSteer.firstScale(5, true, true));
        assertNotNull(one);
        assertEquals(0.1044, one[0], 0.002);
        assertEquals(0.337, one[1], 0.002);
    }

    @Test
    public void theSettleWaitsForTheSteersWindowAndLooksForThreeSeconds() {
        assertFalse(KnockSteer.settleWindow(100, Long.MIN_VALUE));
        assertFalse(KnockSteer.settleWindow(100, 100));
        assertFalse(KnockSteer.settleWindow(104, 100));
        assertTrue(KnockSteer.settleWindow(105, 100));
        assertTrue(KnockSteer.settleWindow(160, 100));
        assertFalse(KnockSteer.settleWindow(161, 100));
        // another world's clock, behind the knock's
        assertFalse(KnockSteer.settleWindow(50, 100));
    }
}
