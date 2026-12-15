package adris.altoclef.chains;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// the walk to air from under water (Tuning drown_swim_straight): the swim by hand once the walk got no closer
public class DrownSwimStraightTest {

    @Test
    public void underWaterAndNoCloserSwims() {
        assertTrue(WorldSurvivalChain.swimStraight(true, true, false, WorldSurvivalChain.SWIM_AFTER, false, true));
    }

    @Test
    public void theWalkGetsItsHalfSecondFirst() {
        assertFalse(WorldSurvivalChain.swimStraight(true, true, false, WorldSurvivalChain.SWIM_AFTER - 1, false, true));
    }

    @Test
    public void aLaterCellOfTheSameEscapeSwimsAtOnce() {
        assertTrue(WorldSurvivalChain.swimStraight(true, true, false, 0, true, true));
    }

    @Test
    public void theHeadInAirLeavesTheWalk() {
        assertFalse(WorldSurvivalChain.swimStraight(true, false, false, 40, false, true));
    }

    @Test
    public void aWalkThatGetsCloserIsLeft() {
        assertFalse(WorldSurvivalChain.swimStraight(true, true, false, 40, false, false));
    }

    @Test
    public void aSwimUnderWayIsNotBegunAgain() {
        assertFalse(WorldSurvivalChain.swimStraight(true, true, true, 40, true, true));
    }

    @Test
    public void offNeverSwims() {
        assertFalse(WorldSurvivalChain.swimStraight(false, true, false, 40, true, true));
    }
}
