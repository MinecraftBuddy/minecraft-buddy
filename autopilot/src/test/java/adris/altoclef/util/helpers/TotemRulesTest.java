package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// a totem in the main hand while a run goes wrong (totem_hand)
public class TotemRulesTest {

    @Test
    public void inARunAtTenAndForFireOrPoisonAtEight() {
        assertTrue(TotemRules.wants(true, false, 10, false));
        assertFalse(TotemRules.wants(true, false, 10.5f, true));
        assertTrue(TotemRules.wants(false, false, 8, true));
        assertFalse(TotemRules.wants(false, false, 8.5f, true));
        assertFalse(TotemRules.wants(false, false, 3, false));
    }

    // a fight keeps its sword, and the dead hold nothing
    @Test
    public void notInAFight() {
        assertFalse(TotemRules.wants(false, true, 2, true));
        assertFalse(TotemRules.wants(true, false, 0, true));
    }

    @Test
    public void theHandIsWhoeverUsesIt() {
        assertTrue(TotemRules.yields(true, false, false, -1));
        assertTrue(TotemRules.yields(false, true, false, -1));
        assertTrue(TotemRules.yields(false, false, true, -1));
        assertTrue(TotemRules.yields(false, false, false, TotemRules.YIELD_TICKS - 1));
        assertFalse(TotemRules.yields(false, false, false, TotemRules.YIELD_TICKS));
        assertFalse(TotemRules.yields(false, false, false, -1));
    }

    @Test
    public void oneFewerFromTheHandAtOneHpWentOff() {
        assertTrue(TotemRules.popped(1, 0, true, 1));
        assertFalse(TotemRules.popped(1, 0, false, 1));
        assertFalse(TotemRules.popped(1, 1, true, 1));
        // thrown away or put in a chest at full health
        assertFalse(TotemRules.popped(1, 0, true, 20));
    }

    @Test
    public void beforeADigWhenTheNextBlowKills() {
        assertTrue(TotemRules.overDig(true, true, false, false, 1.1F, 4.4, false, 0));
        // in at 4.5, and held until 6
        assertFalse(TotemRules.overDig(true, true, false, false, 1.1F, 5.5, false, 0));
        assertTrue(TotemRules.overDig(true, true, false, false, 1.1F, 5.5, true, 5));
        assertFalse(TotemRules.overDig(true, true, false, false, 1.1F, 6.5, true, 5));
        // two blows away from death the dig goes on
        assertFalse(TotemRules.overDig(true, true, false, false, 9F, 2.0, false, 0));
        // a block put down or food, a dig out of lava or a wall, outside a run, no dig, past its time
        assertFalse(TotemRules.overDig(true, true, true, false, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(true, true, false, true, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(false, true, false, false, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(true, false, false, false, 1.1F, 2.0, false, 0));
        assertFalse(TotemRules.overDig(true, true, false, false, 1.1F, 2.0, true, TotemRules.OVER_DIG_TICKS));
    }
}
