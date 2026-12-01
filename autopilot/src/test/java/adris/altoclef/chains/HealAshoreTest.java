package adris.altoclef.chains;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (heal_ashore) the heal stand never begins afloat: a heal began in the water among four drowned (akker2 A run 5, 1 Dec 2026)
public class HealAshoreTest {
    @Test
    public void afloatGoesAshoreFirst() {
        assertTrue(CombatBrain.healAshore(true, true, false));
    }

    @Test
    public void wadingOnTheBottomOrOnLandStandsAsBefore() {
        assertFalse(CombatBrain.healAshore(true, true, true));
        assertFalse(CombatBrain.healAshore(true, false, true));
        assertFalse(CombatBrain.healAshore(true, false, false));
    }

    @Test
    public void switchedOffNeverAshore() {
        assertFalse(CombatBrain.healAshore(false, true, false));
    }
}
