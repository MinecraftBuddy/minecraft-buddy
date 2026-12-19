package baritone.pathing.movement.movements;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// a sneak bridge hanging still over a drop gives up after a second instead of riding the clamp into the movement timeout
public class TraverseBridgeStallTest {

    // the place answer is not an input on purpose: ready, attempting and no option all count the same
    private static int run(int ticks, boolean overDrop, boolean moved, int start) {
        int n = start;
        for (int i = 0; i < ticks; i++) {
            n = MovementTraverse.stallTicks(n, overDrop, moved);
        }
        return n;
    }

    @Test
    public void aSecondStillOverTheDropGivesUp() {
        int n = run(MovementTraverse.STALL_TICKS - 1, true, false, 0);
        assertFalse(MovementTraverse.bridgeGivesUp(n));
        n = MovementTraverse.stallTicks(n, true, false);
        assertTrue(MovementTraverse.bridgeGivesUp(n));
    }

    @Test
    public void movingStartsOver() {
        int n = run(15, true, false, 0);
        assertEquals(15, n);
        assertEquals(0, MovementTraverse.stallTicks(n, true, true));
        assertFalse(MovementTraverse.bridgeGivesUp(run(MovementTraverse.STALL_TICKS - 1, true, false, 0)));
    }

    @Test
    public void notOverTheDropStartsOver() {
        // a block that showed up or a small drop under dest is not a stall
        assertEquals(0, MovementTraverse.stallTicks(19, false, false));
        assertEquals(0, run(100, false, false, 0));
    }

    @Test
    public void aWaitForTheSwapMayBePausedOnceTheBodyIsStill() {
        assertTrue(MovementTraverse.swapMayPause(true, 0, 0));
        assertTrue(MovementTraverse.swapMayPause(true, 0.005, -0.005));
        // still sliding on from the last block: not yet, the pause lets go of sneak
        assertFalse(MovementTraverse.swapMayPause(true, 0.06, 0));
        assertFalse(MovementTraverse.swapMayPause(true, 0, -0.011));
    }

    @Test
    public void withoutAWaitTheBridgeKeepsItsOwnAnswer() {
        assertFalse(MovementTraverse.swapMayPause(false, 0, 0));
    }

    @Test
    public void theWaitEndsBeforeTheMovementsTimeout() {
        // and outlasts one run of pauses with the free run after it
        assertTrue(MovementTraverse.SWAP_TICKS < 100);
        assertTrue(MovementTraverse.SWAP_TICKS > baritone.process.PauseCap.FREE_TICKS);
    }

    @Test
    public void theBridgeWaitsForADrinkAndNoLonger() {
        assertTrue(MovementTraverse.waitsForHands(true, true, true, 0));
        // a drink or a bite takes 32 ticks, and one may follow another
        assertTrue(MovementTraverse.waitsForHands(true, true, true, 64));
        assertFalse(MovementTraverse.waitsForHands(true, true, true, MovementTraverse.HANDS_TICKS));
        assertFalse(MovementTraverse.waitsForHands(true, false, true, 3));
    }

    @Test
    public void inTheAirOrSwitchedOffItDoesNotWait() {
        assertFalse(MovementTraverse.waitsForHands(true, true, false, 0));
        assertFalse(MovementTraverse.waitsForHands(false, true, true, 0));
    }

    @Test
    public void theWaitForTheHandsEndsBeforeTheTimeoutToo() {
        assertTrue(MovementTraverse.HANDS_TICKS < 100);
    }
}
