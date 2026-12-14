package adris.altoclef.chains;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.SeaStuck;
import org.junit.Test;

// (sea_stuck_no_chase) the failed searches of a chase do not count towards a retreat from the sea
public class SeaStuckNoChaseTest {

    @Test
    public void chaseFailuresAreLeftOut() {
        assertEquals(2, WorldSurvivalChain.walkFails(5, 3));
        assertEquals(0, WorldSurvivalChain.walkFails(3, 3));
        assertEquals(0, WorldSurvivalChain.walkFails(1, 3));
    }

    // three chase timeouts over the sea: with them left out the count never rises, so no retreat
    @Test
    public void threeChaseTimeoutsSendNoRetreat() {
        SeaStuck stuck = new SeaStuck();
        int fails = 0, chase = 0;
        boolean retreat = false;
        for (long t = 0; t < 400; t++) {
            if (t == 50 || t == 90 || t == 130) {
                fails++;
                chase++;
            }
            retreat |= stuck.tick(t, true, WorldSurvivalChain.walkFails(fails, chase));
        }
        assertFalse(retreat);
    }

    // the walk's own failures still send it back
    @Test
    public void theWalksOwnFailuresStillCount() {
        SeaStuck stuck = new SeaStuck();
        int fails = 0;
        boolean retreat = false;
        for (long t = 0; t < 400; t++) {
            if (t == 50 || t == 90 || t == 130) fails++;
            retreat |= stuck.tick(t, true, WorldSurvivalChain.walkFails(fails, 0));
        }
        assertTrue(retreat);
    }
}
