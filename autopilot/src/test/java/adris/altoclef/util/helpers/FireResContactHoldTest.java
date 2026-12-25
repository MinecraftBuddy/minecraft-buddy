package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (drink_hold_contact) the fire resistance drink waits with a melee foe on us: within 6 with a line, or within 12 during a
// committed run. in lava, burning, or at an edge in a blaze's sight it goes down whatever is close
public class FireResContactHoldTest {

    private static final double NONE = Double.POSITIVE_INFINITY;

    // on, not in lava, not burning, not exposed
    private static boolean holds(boolean running, double melee, boolean sees) {
        return FireResRules.contactHolds(true, false, false, false, running, melee, sees);
    }

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get(FireResRules.CONTACT_SWITCH), 0);
    }

    @Test
    public void aMeleeFoeWithALineWithinSixHoldsTheDrink() {
        // the anchor: a wither skeleton at 0.9
        assertTrue(holds(false, 0.9, true));
        assertTrue(holds(false, FireResRules.CONTACT_HOLD, true));
        assertFalse(holds(false, 6.1, true));
        // behind a wall (a shut box): the drink goes down
        assertFalse(holds(false, 3, false));
        assertFalse(holds(false, NONE, false));
    }

    @Test
    public void duringARunOneWithinTwelveHoldsItLineOrNot() {
        assertTrue(holds(true, 11, false));
        assertTrue(holds(true, FireResRules.RUN_HOLD, false));
        assertTrue(holds(true, 2, true));
        assertFalse(holds(true, 12.5, false));
        assertFalse(holds(true, NONE, false));
    }

    @Test
    public void lavaBurningOrAnExposedEdgeDrinkWhateverIsClose() {
        assertFalse(FireResRules.contactHolds(true, true, false, false, false, 0.9, true));
        assertFalse(FireResRules.contactHolds(true, false, true, false, false, 0.9, true));
        assertFalse(FireResRules.contactHolds(true, false, false, true, false, 0.9, true));
        assertFalse(FireResRules.contactHolds(true, false, true, false, true, 3, false));
        assertFalse(FireResRules.contactHolds(true, true, true, true, true, 0.5, true));
    }

    @Test
    public void theKeyOffHoldsNothing() {
        assertFalse(FireResRules.contactHolds(false, false, false, false, false, 0.9, true));
        assertFalse(FireResRules.contactHolds(false, false, false, false, true, 3, false));
    }

    @Test
    public void aBurnUnderARunningEffectDoesNotPressTheDrink() {
        assertEquals(1.0, Tuning.DEFAULTS.get(FireResRules.EFFECT_SWITCH), 0);
        // the anchor: 88 ticks left, two wither skeletons 4.2 off, a run on
        assertFalse(FireResRules.burnPresses(true, true, 88));
        assertTrue(FireResRules.contactHolds(true, false, FireResRules.burnPresses(true, true, 88), false, true, 4.2, true));
        // about to end, or none: the burn hurts, the drink goes down as before
        assertTrue(FireResRules.burnPresses(true, true, FireResRules.EFFECT_COVERS));
        assertTrue(FireResRules.burnPresses(true, true, 0));
        assertFalse(FireResRules.burnPresses(true, false, 0));
        // off: any burn
        assertTrue(FireResRules.burnPresses(false, true, 88));
    }
}
