package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (Tuning drink_shield_rising, 10 Dec 2026) the drink and the meals wait from the shield's first rising tick, not from the
// fifth when it blocks: dag1212-proef r3 fell off a2's rim while the edge drink and the aura's shield took turns
public class FireResShieldRisingTest {

    @Test
    public void aRisingShieldHoldsTheMeal() {
        // raised, not blocking yet (the four ticks of blockDelaySeconds 0.25)
        assertTrue(FireResRules.shieldHoldsMeal(false, true));
    }

    @Test
    public void aBlockingShieldHoldsTheMeal() {
        assertTrue(FireResRules.shieldHoldsMeal(true, true));
    }

    @Test
    public void noShieldLetsTheMealGo() {
        assertFalse(FireResRules.shieldHoldsMeal(false, false));
    }
}
