package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// fire is danger (fire_is_danger): which hits are fire's, and when the survival chain steps out of the fire
public class FireDangerTest {

    @Test
    public void onByDefault() {
        assertTrue(FireDanger.on());
    }

    @Test
    public void hitsByFire() {
        assertTrue(FireDanger.fireHit("in_fire"));
        assertTrue(FireDanger.fireHit("on_fire"));
        assertTrue(FireDanger.fireHit("minecraft:lava"));
        assertTrue(FireDanger.fireHit("campfire"));
        assertFalse(FireDanger.fireHit("mob_attack"));
        assertFalse(FireDanger.fireHit("hot_floor"));
        assertFalse(FireDanger.fireHit(null));
    }

    @Test
    public void stepsOutOfFire() {
        // the head in a fire block, the feet on a chest: the body is in fire, whatever the last hit was
        assertTrue(FireDanger.stepOut(true, false, false, true, false, false));
        // a hit by fire with fire beside the body
        assertTrue(FireDanger.stepOut(true, false, false, false, true, true));
        // still burning with no fire about: no step, the dunk has it
        assertFalse(FireDanger.stepOut(true, false, false, false, true, false));
        // fire beside, no hit and not in it
        assertFalse(FireDanger.stepOut(true, false, false, false, false, true));
        // under fire resistance, in lava (the lava escape's), or the switch off
        assertFalse(FireDanger.stepOut(true, true, false, true, true, true));
        assertFalse(FireDanger.stepOut(true, false, true, true, true, true));
        assertFalse(FireDanger.stepOut(false, false, false, true, true, true));
    }

    // (fire_step_no_burn) the burning's own tick is no reason to step; fire, lava and a campfire still are
    @Test
    public void aBurnTickSendsNoStep() {
        assertFalse(FireDanger.stepHit("on_fire", true));
        assertFalse(FireDanger.stepHit("minecraft:on_fire", true));
        assertTrue(FireDanger.stepHit("on_fire", false));
        assertTrue(FireDanger.stepHit("in_fire", true));
        assertTrue(FireDanger.stepHit("lava", true));
        assertTrue(FireDanger.stepHit("campfire", true));
        assertFalse(FireDanger.stepHit("mob_attack", true));
        assertFalse(FireDanger.stepHit(null, true));
    }
}
