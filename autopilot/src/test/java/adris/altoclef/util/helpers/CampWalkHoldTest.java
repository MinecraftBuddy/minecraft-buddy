package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

// (Tuning camp_walk_hold) blazes with no path let go on the way to the spawner's camp
public class CampWalkHoldTest {
    private static final int POTION = 400 * 20;
    private static final double BITE = 2.5;

    @Before
    @After
    public void clear() {
        CampWalkHold.clear();
    }

    // ticks from..to a second apart on the way to a camp, a ban every ten seconds; whether a hold began
    private static boolean chase(long from, long to, int potion) {
        boolean began = false;
        for (long t = from; t <= to; t += 20) {
            if (t > from && t % 200 == 0) CampWalkHold.banned();
            began |= CampWalkHold.tick(t, 0, true, potion, false);
        }
        return began;
    }

    // the walk's own ticks at one distance; whether the spawner is dropped
    private static boolean walk(long from, long to, double toCamp) {
        boolean drops = false;
        for (long t = from; t <= to; t += 20) {
            CampWalkHold.tick(t, 0, true, POTION, false);
            drops |= CampWalkHold.walked(t, toCamp);
        }
        return drops;
    }

    // brug2.B run 31: 9 blocks from the camp, blaze after blaze with no path
    @Test
    public void aMinuteOfBansOnTheWayLetsTheBlazesGo() {
        assertFalse(chase(0, 1180, POTION));
        assertFalse(CampWalkHold.skips(8, BITE));
        assertTrue(chase(1200, 1200, POTION));
        assertTrue("one at the buddy's own level too", CampWalkHold.skips(8, BITE));
        assertFalse("one in a bite stays a target", CampWalkHold.skips(2, BITE));
    }

    @Test
    public void itHoldsTillTheCampItselfAndNotNearIt() {
        chase(0, 1200, POTION);
        walk(1220, 1300, 7);
        walk(1320, 1400, 2.4);
        assertTrue("under CampStallRules' near, not there yet", CampWalkHold.holds());
        CampWalkHold.tick(1420, 0, false, POTION, false);
        assertFalse(CampWalkHold.holds());
    }

    @Test
    public void ninetySecondsOfWalkingWithNoStepCloserDropTheSpawner() {
        chase(0, 1200, POTION);
        assertFalse(walk(1220, 1220 + CampWalkHold.STALL - 20, 7));
        assertTrue(walk(1220 + CampWalkHold.STALL, 1220 + CampWalkHold.STALL, 7));
        assertFalse(CampWalkHold.holds());
    }

    @Test
    public void aStepCloserStartsTheClockAgainAndTimeAwayIsNotTheWalks() {
        chase(0, 1200, POTION);
        walk(1220, 2800, 12);
        assertFalse(walk(2820, 4400, 9));
        // two minutes of digging for blocks, or in the ghast's shelter: one step of the clock
        CampWalkHold.tick(6800, 0, true, POTION, false);
        assertFalse(CampWalkHold.walked(6800, 9));
        assertTrue(CampWalkHold.holds());
    }

    @Test
    public void notWithoutThePotionAndNotPastItsEnd() {
        assertFalse(chase(0, 3000, 0));
        assertFalse(CampWalkHold.tick(3020, 0, true, CampWalkHold.POTION_BEGIN - 1, false));
        assertTrue(CampWalkHold.tick(3040, 0, true, POTION, false));
        CampWalkHold.tick(3060, 0, true, CampWalkHold.POTION_ON - 1, false);
        assertFalse(CampWalkHold.holds());
    }

    @Test
    public void aRodABiteOrNoWalkEndsItAndStartsTheCountAgain() {
        chase(0, 1200, POTION);
        CampWalkHold.tick(1220, 1, true, POTION, false);
        assertFalse(CampWalkHold.holds());
        assertFalse("a burst of bans is no quiet minute", CampWalkHold.begins(9, CampWalkHold.QUIET - 1, POTION));
        CampWalkHold.clear();
        chase(0, 1200, POTION);
        CampWalkHold.tick(1220, 0, true, POTION, true);
        assertFalse(CampWalkHold.holds());
        for (int i = 0; i < 9; i++) CampWalkHold.banned();
        CampWalkHold.tick(3000, 0, false, POTION, false);
        assertFalse("the bans before the walk do not count", CampWalkHold.tick(4400, 0, true, POTION, false));
        assertFalse("no hold, no clock", CampWalkHold.walked(9000, 9));
    }

    // t2m run 80: a spawner taken back in a chase, no walk to it, 20 minutes under the floor
    private static long noWalk(long from, long to, int potion, boolean begun, boolean busy) {
        for (long t = from; t <= to; t += 20) {
            if (t > from && t % 200 == 0) CampWalkHold.banned();
            CampWalkHold.tick(t, 0, true, potion, false);
            if (CampWalkHold.noWalk(t, begun, false, busy)) return t;
        }
        return -1;
    }

    @Test
    public void withoutThePotionAVainChaseWithNoWalkDropsTheSpawner() {
        assertTrue(noWalk(0, 6000, 0, false, false) == CampWalkHold.VAIN);
        CampWalkHold.clear();
        assertTrue("a walk begun has clocks of its own", noWalk(0, 6000, 0, true, false) < 0);
        CampWalkHold.clear();
        assertTrue("a box going up is no chase", noWalk(0, 6000, 0, false, true) < 0);
    }

    @Test
    public void aHoldWhoseWalkNeverComesEndsToo() {
        long at = noWalk(0, 9000, POTION, false, false);
        assertTrue("" + at, at >= CampWalkHold.QUIET + CampWalkHold.IDLE - 20 && at <= CampWalkHold.QUIET + CampWalkHold.IDLE + 20);
        assertFalse(CampWalkHold.holds());
    }

    @Test
    public void aWalkWithTheWheelIsNoIdleHold() {
        chase(0, 1200, POTION);
        for (long t = 1220; t <= 9000; t += 20) {
            CampWalkHold.tick(t, 0, true, POTION, false);
            assertFalse(CampWalkHold.noWalk(t, true, true, false));
        }
        assertTrue(CampWalkHold.holds());
    }

    @Test
    public void aRodABiteOrAKillStartsTheVainClockAgain() {
        noWalk(0, 2200, 0, false, false);
        CampWalkHold.tick(2220, 0, true, 0, true);
        assertTrue(noWalk(2240, 2240 + CampWalkHold.VAIN - 40, 0, false, false) < 0);
        CampWalkHold.restart(4600);
        assertTrue(noWalk(4620, 4620 + CampWalkHold.VAIN - 40, 0, false, false) < 0);
    }
}
