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

    // (fire_step_reset) a step out or a hold is the level's and the body's it began with: another level, a new body (a death)
    // or a clock gone back makes it stale; the same level, body and a later tick do not
    @Test
    public void stepResetStale() {
        assertTrue(FireDanger.stepResetOn());
        Object nether = new Object(), overworld = new Object(), body = new Object(), reborn = new Object();
        assertFalse(FireDanger.stepStale(nether, body, 1000, nether, body, 1001));
        assertFalse(FireDanger.stepStale(nether, body, 1000, nether, body, 1000));
        assertTrue(FireDanger.stepStale(nether, body, 1000, overworld, body, 1001));
        assertTrue(FireDanger.stepStale(nether, body, 1000, nether, reborn, 1001));
        // a new world whose clock is behind the old one's (the next run of a rig lane)
        assertTrue(FireDanger.stepStale(nether, body, 500000, nether, body, 12000));
    }

    // (fire_loop_punch) a path that comes back to its burning cell every 15 s is a loop at the third step out; one a minute is none
    @Test
    public void aFireMetEvery15SecondsIsALoop() {
        FireDanger.Loop loop = new FireDanger.Loop();
        loop.note(1000, 5142, 36, 236);
        assertFalse(loop.repeat(1300, 5142, 36, 236));
        loop.note(1300, 5142, 36, 236);
        assertTrue(loop.repeat(1600, 5142, 36, 236));

        FireDanger.Loop slow = new FireDanger.Loop();
        for (int i = 0; i < 5; i++) {
            assertFalse(slow.repeat(1000 + i * 1201, 5142, 36, 236));
            slow.note(1000 + i * 1201, 5142, 36, 236);
        }
    }
}
