package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.BiteFinish.Biter;
import adris.altoclef.util.helpers.CombatCommit.Bite;
import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

// (bite_finish, perch_waits_bite) hekseten7 r6, 23 Dec 2026: three bites dropped at 2.2 hp for a zombie whose blow takes 0.7
public class BiteFinishTest {
    // full diamond: armour 20, toughness 8
    private static double blow(double raw, int difficulty) {
        return TotemRules.blowRaw(raw, difficulty, 20, 8);
    }

    private static Biter zombie(double off, double blow) {
        return new Biter(true, off, off, BiteFinish.WALKER_GAIN, blow);
    }

    private static Biter other(double off) {
        return new Biter(false, off, off, BiteFinish.WALKER_GAIN, 0);
    }

    private static boolean keep(double hp, int left, Biter... biters) {
        return BiteFinish.keep(hp, 18, 8, left, 0, 0, List.of(biters), 0);
    }

    private static final double N = blow(3, 2), H = blow(3, 3);

    @Test
    public void theBlowsThroughDiamond() {
        assertEquals(0.69, N, 0.02);
        assertEquals(1.10, H, 0.02);
        assertEquals(2.24, blow(8, 2), 0.03);
    }

    @Test
    public void aBareZombieEndsNoBite() {
        assertTrue(keep(2.2, 6, zombie(2.9, N)));
        assertTrue(keep(2.2, 18, zombie(1, N)));
        // the whole bite in contact is two blows
        assertFalse(keep(2.2, 32, zombie(1, N)));
        // two in contact in the last ticks: the second blow does nothing
        assertTrue(keep(2.2, 6, zombie(1, N), zombie(1.2, N)));
    }

    @Test
    public void aBlowThatKillsEndsItAlsoInTheLastTicks() {
        double sword = blow(8, 2);
        assertFalse(keep(2.2, 18, zombie(1, sword)));
        assertFalse(keep(2.2, 3, zombie(1, sword)));
    }

    // (bite_baby) hekseten9b run 2: a baby 2.8 off with 13 ticks to go
    @Test
    public void aBabyInArmourEndsNoBite() {
        assertTrue(keep(7.7, 13, new Biter(true, 2.8, 2.8, BiteFinish.BABY_GAIN, N)));
        assertTrue(keep(6.7, 11, new Biter(true, 2.7, 2.7, BiteFinish.BABY_GAIN, N)));
        // in a bare kit its blow is the end
        assertFalse(keep(3.5, 13, new Biter(true, 2.8, 2.8, BiteFinish.BABY_GAIN, 3)));
        assertEquals(6.2, BiteFinish.arrival(2.8, BiteFinish.BABY_GAIN), 0.1);
    }

    @Test
    public void hard() {
        assertTrue(keep(2.2, 18, zombie(1, H)));
        assertFalse(keep(2.0, 18, zombie(1, H)));
        assertTrue(keep(2.0, 6, zombie(1, H)));
    }

    @Test
    public void whatTheSumDoesNotKnowKeepsTheOldLine() {
        assertFalse(keep(6, 3, other(2.9)));
        assertTrue(keep(6, 3, other(3.1)));
    }

    @Test
    public void poisonArrowsAndTheBar() {
        // a tick of poison and a blow: 0.5 left
        assertFalse(BiteFinish.keep(2.2, 18, 8, 18, 50, 0, List.of(zombie(1, N)), 0));
        assertTrue(BiteFinish.keep(2.2, 18, 8, 6, 50, 0, List.of(zombie(1, N)), 0));
        assertFalse(BiteFinish.keep(2.2, 18, 8, 18, 0, 0, List.of(zombie(1, N)), 1));
        assertFalse(BiteFinish.keep(2.2, 11, 8, 6, 0, 0, List.of(zombie(1, N)), 0));
        assertFalse(keep(8, 6));
        assertEquals(1, BiteFinish.poison(18, 50, 0, 5), 1e-9);
        assertEquals(1, BiteFinish.poison(18, 40, 0, 5), 1e-9);
        assertEquals(0, BiteFinish.poison(10, 40, 0, 5), 1e-9);
        assertEquals(0.2, BiteFinish.poison(32, 100, 0, 1.2), 1e-9);
    }

    @Test
    public void theClientsCountRunsPastTheEnd() {
        assertTrue(keep(2.2, -3, zombie(1, N)));
        assertFalse(keep(2.2, -9, zombie(1, N)));
    }

    @Test
    public void theCaseHoldsToTheEndAndACutStartsTheWindowAgainTwice() {
        BiteFinish.Watch w = new BiteFinish.Watch();
        w.bite(true, true, 18, 30);
        assertFalse(w.before(true, 18, false, 101));
        w.bite(true, false, 18, 29);
        assertTrue(w.latched());
        assertTrue(w.before(false, 18, false, 102));
        assertEquals(102, w.since(0));
        w.bite(false, true, 18, 0);
        assertFalse(w.latched());
        w.bite(true, true, 18, 30);
        assertTrue(w.before(false, 18, false, 150));
        w.bite(true, true, 18, 30);
        assertFalse(w.before(false, 18, false, 200));
        assertEquals(150, w.since(0));
    }

    @Test
    public void aSwallowIsNoCutAndANewPoisonStartsOver() {
        BiteFinish.Watch w = new BiteFinish.Watch();
        w.bite(true, true, 18, 1);
        assertFalse(w.before(false, 20, false, 10));
        assertEquals(5, w.since(5));
        w.bite(true, true, 18, 20);
        assertTrue(w.before(false, 18, false, 20));
        assertFalse(w.before(false, 18, true, 30));
        assertEquals(5, w.since(5));
        w.bite(true, false, 18, 20);
        assertFalse(w.latched());
    }

    private static CombatRules.Stance stance(Mode mode, boolean keep, boolean creeper, boolean witch, boolean shot) {
        return CombatCommit.stance(mode, 2.2f, 1.5, creeper, false,
                new Bite(shot, Double.POSITIVE_INFINITY, true, 1.5, true, Double.POSITIVE_INFINITY, true, witch, true, keep));
    }

    @Test
    public void theStance() {
        for (Mode mode : new Mode[]{Mode.RUN, Mode.NONE, Mode.FIGHT}) {
            assertEquals(CombatRules.Stance.CALM, stance(mode, true, false, false, true));
            assertNotEquals(CombatRules.Stance.CALM, stance(mode, false, false, false, true));
            assertNotEquals(CombatRules.Stance.CALM, stance(mode, true, true, false, false));
            assertNotEquals(CombatRules.Stance.CALM, stance(mode, true, false, true, false));
        }
    }

    private static Foe foe(double off, boolean fast) {
        return new Foe(1, off, false, false, 1000, Kind.NORMAL, 0, true, 1000, fast, "", false, off, 0, 0, false, false, false, false);
    }

    @Test
    public void noPillarOverABiteThatEndsFirst() {
        assertTrue(CombatCommit.biteBeforePerch(24, List.of(foe(9.5, false))));
        assertFalse(CombatCommit.biteBeforePerch(24, List.of(foe(3, false))));
        assertFalse(CombatCommit.biteBeforePerch(24, List.of(foe(5, true))));
        assertFalse(CombatCommit.biteBeforePerch(-1, List.of(foe(9.5, false))));
    }
}
