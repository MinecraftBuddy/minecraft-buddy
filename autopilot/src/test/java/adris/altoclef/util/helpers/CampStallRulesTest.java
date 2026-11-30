package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (camp_stall) a walk to the blaze camp that comes no closer gives its spawner up for the run (look 235)
public class CampStallRulesTest {

    private static final long STALL = Math.round(CampStallRules.STALL_S * 20);

    @Test
    public void aWalkStalledFarFromTheCampGivesTheSpawnerUp() {
        assertTrue(CampStallRules.giveUp(true, STALL, 75.0));
        assertTrue(CampStallRules.giveUp(true, STALL * 10, CampStallRules.NEAR + 0.5));
    }

    @Test
    public void notBeforeTheClockRunsOut() {
        assertFalse(CampStallRules.giveUp(true, STALL - 1, 75.0));
        assertFalse("a walk just begun", CampStallRules.giveUp(true, 0, 75.0));
    }

    @Test
    public void notByTheCampNorWithNoDistanceNorWithTheSwitchOff() {
        assertFalse("by the camp: the near walk and the fight go on", CampStallRules.giveUp(true, STALL * 10, CampStallRules.NEAR));
        assertFalse("no distance read yet", CampStallRules.giveUp(true, STALL * 10, null));
        assertFalse("the switch off", CampStallRules.giveUp(false, STALL * 10, 75.0));
    }

    @Test
    public void aNearStallBansForTheRunAFarOneOnlyTheSecondTime() {
        assertTrue("look 235: 76 blocks off", CampStallRules.forRun(76, false));
        assertTrue(CampStallRules.forRun(CampStallRules.RUN_RANGE, false));
        assertFalse("heel-234 r4: 183 blocks off, the first time", CampStallRules.forRun(183, false));
        assertTrue("the same spawner dropped so before", CampStallRules.forRun(183, true));
    }

    // (camp_stall_gaps) the give-up's clock counts a gap between two of the walk's ticks, up to a minute, with the gaps on;
    // off, as the walk's own clock: a gap counts nothing
    @Test
    public void theGapsBetweenTheWalksTicksCountWithTheSwitch() {
        assertEquals(0, CampStallRules.clockTicks(true, -1, 100));
        assertEquals(5, CampStallRules.clockTicks(true, 100, 105));
        assertEquals(5, CampStallRules.clockTicks(false, 100, 105));
        assertEquals(400, CampStallRules.clockTicks(true, 100, 500));
        assertEquals(0, CampStallRules.clockTicks(false, 100, 500));
        assertEquals(CampStallRules.GAP_MAX, CampStallRules.clockTicks(true, 100, 100 + 6000));
        assertEquals(0, CampStallRules.clockTicks(true, 500, 100));
    }

    // (camp_left) look 244: the camp reached (best about 1), the buddy then 25 blocks off: the best starts again from there
    @Test
    public void aCampReachedAndLeftStartsItsBestAgain() {
        assertTrue(CampStallRules.leftAgain(true, 1.0, 25));
        assertTrue(CampStallRules.leftAgain(true, CampStallRules.NEAR, CampStallRules.LEFT + 0.1));
        assertFalse("still close: a chase by the camp", CampStallRules.leftAgain(true, 1.0, CampStallRules.LEFT));
        assertFalse("never reached: the walk's own clock goes on", CampStallRules.leftAgain(true, 30.0, 40));
        assertFalse("no distance read yet", CampStallRules.leftAgain(true, null, 40));
        assertFalse("the switch off", CampStallRules.leftAgain(false, 1.0, 25));
        // after the start again the give-up can fire: 25 off is beyond NEAR
        assertTrue(CampStallRules.giveUp(true, STALL, 25.0));
    }

    @Test
    public void aChaseFarFromTheCampRunsTheClock() {
        assertTrue(CampStallRules.chaseCounts(true, true, 25));
        assertFalse("by the camp", CampStallRules.chaseCounts(true, true, CampStallRules.LEFT));
        assertFalse("no walk under way", CampStallRules.chaseCounts(true, false, 25));
        assertFalse("the switch off", CampStallRules.chaseCounts(false, true, 25));
    }
}
