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

    // (camp_stall_rods) a rod picked up or a blaze killed near the spawner holds the give-up's clock at nought for STALL_S,
    // then it runs
    @Test
    public void aRodOrAKillHoldsTheClockForAWhileThenItRuns() {
        assertEquals("no rod nor kill yet: the clock runs as before", STALL, CampStallRules.rodsClock(STALL - 20, 20, -1, 5000));
        assertEquals("a rod just now: nought, whatever the clock stood at", 0, CampStallRules.rodsClock(STALL - 20, 20, 1000, 1020));
        assertEquals("a minute's gap still inside the window", 0, CampStallRules.rodsClock(0, CampStallRules.GAP_MAX, 1000, 1000 + STALL));
        assertEquals("a gap over the window's end: only its part past the end", 400,
                CampStallRules.rodsClock(0, CampStallRules.GAP_MAX, 1000, 1000 + STALL + 400));
        assertEquals("past the window: the whole step", 500, CampStallRules.rodsClock(480, 20, 1000, 1000 + STALL + 500));
        assertEquals("a game clock gone back (another world): as with none", 30, CampStallRules.rodsClock(10, 20, 9000, 100));
    }

    // the second fortress of 10 Dec: the sixth rod at t during the chase, 16 blocks from the camp it had left, then no rod:
    // the plain clock gives the spawner up at t + STALL_S, the held one at t + 2 x STALL_S; a kill near the spawner on the
    // way holds it again from there
    @Test
    public void aChaseThatTookARodKeepsItsSpawnerAWindowLonger() {
        long rod = 10_000;
        assertEquals(rod + STALL, giveUpAt(rod, -1));
        assertEquals(rod + 2 * STALL, giveUpAt(rod, rod));
        long kill = rod + STALL + 200;
        assertEquals(kill + 2 * STALL, giveUpAt(rod, kill));
    }

    // (camp_takeback) t2b r21 of 11 Dec: rods 1-7 picked up standing on the spawner dropped for the run (d about 1); r18: rods
    // 1-2 just under it. A rod far from it takes nothing back, nor anything with the switch off, nor a third time
    @Test
    public void aRodOrAKillNearADroppedSpawnerTakesItBack() {
        assertTrue("a rod on the dropped spawner", CampStallRules.takeBack(true, 1, 0));
        assertTrue("a kill at the reach's edge", CampStallRules.takeBack(true, CampStallRules.PROGRESS_REACH, 0));
        assertFalse("beyond the reach", CampStallRules.takeBack(true, CampStallRules.PROGRESS_REACH + 0.5, 0));
        assertFalse("the switch off", CampStallRules.takeBack(false, 1, 0));
        assertTrue("taken back once before", CampStallRules.takeBack(true, 1, CampStallRules.TAKEBACK_MAX - 1));
        assertFalse("taken back twice before: it stays dropped", CampStallRules.takeBack(true, 1, CampStallRules.TAKEBACK_MAX));
    }

    // the tick the chase's give-up fires, in steps of 20 ticks from the rod on with the best 16 blocks off: the plain clock
    // (camp_stall_gaps, started again by the rod) with held < 0, else the held one with its last rod or kill at held
    private static long giveUpAt(long rod, long held) {
        long clock = 0;
        long at = rod;
        for (long now = rod + 20; now <= rod + 10 * STALL; now += 20) {
            long step = CampStallRules.clockTicks(true, at, now);
            at = now;
            long progress = held < 0 ? -1 : (held <= now ? held : rod);
            clock = held < 0 ? clock + step : CampStallRules.rodsClock(clock, step, progress, now);
            if (CampStallRules.giveUp(true, clock, 16.0)) return now;
        }
        return -1;
    }

    // (camp_takeback_bag) dropped with under 48 blocks, taken back with 96 within 256, twice at most
    @Test
    public void aSpawnerDroppedWithAShortBagIsTakenBackWithAFullOne() {
        assertTrue(CampStallRules.shortDrop(0));
        assertTrue(CampStallRules.shortDrop(47));
        assertFalse(CampStallRules.shortDrop(48));
        assertTrue(CampStallRules.takeBackBag(96, 170, 0));
        assertFalse(CampStallRules.takeBackBag(95, 170, 0));
        assertFalse(CampStallRules.takeBackBag(150, 257, 0));
        assertFalse(CampStallRules.takeBackBag(150, 20, CampStallRules.TAKEBACK_MAX));
    }

    // (last_camp_back) omwegkamp r5: 8 of 9 rods, both spawners dropped, both camps reached, 213 blocks, one potion
    @Test
    public void theLastReachedCampIsTakenBack() {
        assertTrue(CampStallRules.lastBackNow(true, 8, 9, 100, -1, 213, true, 12, false));
        assertFalse(CampStallRules.lastBackNow(false, 8, 9, 100, -1, 213, true, 12, false));
        assertFalse(CampStallRules.lastBackNow(true, 0, 9, 100, -1, 213, true, 12, false));
        assertFalse(CampStallRules.lastBackNow(true, 9, 9, 100, -1, 213, true, 12, false));
        assertFalse(CampStallRules.lastBackNow(true, 8, 9, 99, -1, 213, true, 12, false));
        assertFalse(CampStallRules.lastBackNow(true, 8, 9, 100, 5999, 213, true, 12, false));
        assertTrue(CampStallRules.lastBackNow(true, 8, 9, 100, 6000, 213, true, 12, false));
        assertFalse(CampStallRules.lastBackNow(true, 8, 9, 100, -1, 47, true, 12, false));
        // with no fire resistance only healthy and behind a shield
        assertTrue(CampStallRules.lastBackNow(true, 8, 9, 100, -1, 213, false, 16, true));
        assertFalse(CampStallRules.lastBackNow(true, 8, 9, 100, -1, 213, false, 15, true));
        assertFalse(CampStallRules.lastBackNow(true, 8, 9, 100, -1, 213, false, 20, false));
    }

    @Test
    public void whichCampAndHowLong() {
        assertTrue(CampStallRules.lastBackOf(31, 0, true, false, false));
        assertTrue(CampStallRules.lastBackOf(128, 1, true, false, false));
        assertFalse(CampStallRules.lastBackOf(129, 0, true, false, false));
        assertFalse(CampStallRules.lastBackOf(31, 2, true, false, false));
        assertFalse(CampStallRules.lastBackOf(31, 0, false, false, false));
        assertFalse(CampStallRules.lastBackOf(31, 0, true, true, false));
        assertFalse(CampStallRules.lastBackOf(31, 0, true, false, true));
        assertTrue(CampStallRules.lastBackBetter(5, 100, 3, 10));
        assertFalse(CampStallRules.lastBackBetter(3, 10, 5, 100));
        assertTrue(CampStallRules.lastBackBetter(3, 10, 3, 20));
        assertFalse(CampStallRules.lastBackOver(2399, false));
        assertTrue(CampStallRules.lastBackOver(2400, false));
        assertFalse(CampStallRules.lastBackOver(5000, true));
    }

    // (camp_stall_shelter) a wait for a ghast is no failing walk, until two minutes of it are gone
    @Test
    public void theSheltersWaitComesOffTheClockTwoMinutesAtMost() {
        assertEquals(800, CampStallRules.shelterOff(true, 820, 800, 0));
        assertEquals("never more than the step", 820, CampStallRules.shelterOff(true, 820, 5000, 0));
        assertEquals(100, CampStallRules.shelterOff(true, 820, 800, 2300));
        assertEquals(0, CampStallRules.shelterOff(true, 820, 800, 2400));
        assertEquals("none in it", 0, CampStallRules.shelterOff(true, 20, 0, 0));
        assertEquals("off", 0, CampStallRules.shelterOff(false, 820, 800, 0));
    }
}
