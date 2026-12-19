package adris.altoclef.util.helpers;

import adris.altoclef.util.helpers.CombatCommit.Foe;
import adris.altoclef.util.helpers.CombatCommit.Kind;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

// (rim_wither_run) a run on a rim goes on past a wither skeleton that hit it, but for one blow whose knock leaves the rim
public class RimWitherTest {
    private static final long LONG_AGO = 1000;

    private static Foe foe(int id, double distance, boolean wither) {
        return new Foe(id, distance, false, false, 3, Kind.NORMAL, Double.POSITIVE_INFINITY, true, CombatCommit.NEVER).withWither(wither);
    }

    private static String why(double distance, double dy, float hp, boolean shield, boolean knockOver, boolean behind, long since) {
        return RimWither.whyNot(distance, dy, hp, shield, knockOver, behind, since);
    }

    @Test
    public void offUntilATestDecides() {
        assertFalse(RimWither.on());
    }

    @Test
    public void standsOnlyForABlowThatThrowsItOver() {
        assertNull(why(1.5, 0, 20, true, true, false, LONG_AGO));
        assertNotNull(why(1.5, 0, 20, true, false, false, LONG_AGO));
    }

    @Test
    public void goesWithAnotherBehindTheShield() {
        assertNotNull(why(1.5, 0, 20, true, true, true, LONG_AGO));
    }

    @Test
    public void goesOutOfReachOffTheFloorWithoutAShieldOrAtTheLastHp() {
        assertNotNull(why(WitherTurnHold.REACH + 0.1, 0, 20, true, true, false, LONG_AGO));
        assertNotNull(why(1.5, 2, 20, true, true, false, LONG_AGO));
        assertNotNull(why(1.5, 0, 20, false, true, false, LONG_AGO));
        assertNotNull(why(1.5, 0, WitherTurnHold.MIN_HP, true, true, false, LONG_AGO));
    }

    @Test
    public void noSecondStandRightAfterTheFirst() {
        assertNotNull(why(1.5, 0, 20, true, true, false, RimWither.REST - 1));
        assertNull(why(1.5, 0, 20, true, true, false, RimWither.REST));
    }

    @Test
    public void theOldGuardKeepsTheOthers() {
        Foe wither = foe(1, 1.2, true);
        Foe other = foe(2, 2, false);
        assertEquals(1, CombatRules.rimRunFoe(true, List.of(wither, other), false).id());
        assertEquals(2, CombatRules.rimRunFoe(true, List.of(wither, other), true).id());
        assertNull(CombatRules.rimRunFoe(true, List.of(wither), true));
        assertNull(CombatRules.rimRunFoe(false, List.of(wither, other), true));
    }
}
