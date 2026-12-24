package adris.altoclef.chains;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DrownBreatheTest {

    @Test
    public void staysOutUntilTheAirIsNearlyFull() {
        assertFalse(WorldSurvivalChain.breathed(true, 120, false, 0));
        assertFalse(WorldSurvivalChain.breathed(true, 279, false, 40));
        assertTrue(WorldSurvivalChain.breathed(true, 280, false, 40));
    }

    @Test
    public void landAHitOrTheClockEndsIt() {
        assertTrue(WorldSurvivalChain.breathed(false, 130, false, 5));
        assertTrue(WorldSurvivalChain.breathed(true, 130, true, 5));
        assertTrue(WorldSurvivalChain.breathed(true, 130, false, WorldSurvivalChain.BREATHE_MAX + 1));
        assertTrue(WorldSurvivalChain.breathed(true, 130, false, -1));
    }
}
