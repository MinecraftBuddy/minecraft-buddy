package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

// the shield for a magma cube coming down on a buddy at an edge (cube_land_guard)
public class CubeLandingTest {
    private static final long NEVER = Long.MAX_VALUE / 4;

    private static CubeLanding.Cube cube(int size, double up, double flat, boolean onGround) {
        return new CubeLanding.Cube(7, size, up, flat, 81 + up, onGround, NEVER);
    }

    private static int step(CubeLanding guard, long now, CubeLanding.Cube cube) {
        return guard.step(now, List.of(cube), true);
    }

    // realfort-brug2.A r4: on a ledge 8 up for ten seconds, then a jump to 12 and down onto the bridge
    @Test
    public void theCubeOffTheLedgeGetsTheShieldLongBeforeItsBlow() {
        CubeLanding guard = new CubeLanding();
        for (int t = 0; t < 200; t++) assertEquals(-1, step(guard, t, cube(4, 8, 4.5, true)));
        assertEquals(-1, step(guard, 200, cube(4, 10, 3.5, false)));
        assertEquals(-1, step(guard, 203, cube(4, 12.1, 2.5, false)));
        assertEquals(7, step(guard, 206, cube(4, 11.6, 2.3, false)));
        // the same height twice between two of the server's updates is still the fall
        assertEquals(7, step(guard, 207, cube(4, 11.6, 2.3, false)));
        // its blow came 22 ticks after the jump's top
        assertEquals(7, step(guard, 213, cube(4, 9.1, 2.0, false)));
        assertEquals(7, step(guard, 222, cube(4, 1.8, 2.0, false)));
        assertEquals(-1, step(guard, 226, cube(4, 0, 2.0, true)));
        assertEquals(CubeLanding.End.LANDED, guard.ended());
        assertEquals(20, guard.held(226));
    }

    @Test
    public void aCubeSittingOrRisingOrFarOffIsLetBe() {
        assertFalse(CubeLanding.comes(cube(4, 8, 3, true), true));
        assertFalse(CubeLanding.comes(cube(4, 8, 3, false), false));
        assertTrue(CubeLanding.comes(cube(4, 8, 5, false), true));
        assertFalse(CubeLanding.comes(cube(4, 8, 5.1, false), true));
        // the small ones reach less far
        assertTrue(CubeLanding.comes(cube(2, 4, 3, false), true));
        assertFalse(CubeLanding.comes(cube(2, 4, 3.1, false), true));
        assertFalse(CubeLanding.comes(cube(1, 4, 2.1, false), true));
        // a hop at our own height is the fight's
        assertFalse(CubeLanding.comes(cube(4, 1.9, 2, false), true));
    }

    @Test
    public void aCubeThatFallsPastLetsGo() {
        CubeLanding guard = new CubeLanding();
        step(guard, 0, cube(4, 9, 3, false));
        assertEquals(7, step(guard, 3, cube(4, 7, 3, false)));
        assertEquals(7, step(guard, 12, cube(4, -2, 3, false)));
        assertEquals(-1, step(guard, 13, cube(4, -2.2, 3, false)));
        assertEquals(CubeLanding.End.PAST, guard.ended());
        assertEquals(-1, step(guard, 14, cube(4, -4, 3, false)));
        assertEquals(CubeLanding.End.NONE, guard.ended());
    }

    @Test
    public void itNeverStandsLongerThanTheHold() {
        CubeLanding guard = new CubeLanding();
        step(guard, 0, cube(4, 9, 3, false));
        assertEquals(7, step(guard, 1, cube(4, 8.9, 3, false)));
        assertEquals(7, step(guard, CubeLanding.HOLD, cube(4, 8.5, 3, false)));
        assertEquals(-1, step(guard, 1 + CubeLanding.HOLD, cube(4, 8.5, 3, false)));
        assertEquals(CubeLanding.End.TIME, guard.ended());
    }

    // one hopping up and down beside the bridge: two guards, then the walk goes on for a while
    @Test
    public void afterTwoForNothingTheCubeIsLetBe() {
        CubeLanding guard = new CubeLanding();
        long now = 0;
        int guards = 0;
        for (int hop = 0; hop < 5; hop++) {
            step(guard, now, cube(4, 3, 3, true));
            step(guard, now + 3, cube(4, 6, 3, false));
            if (step(guard, now + 6, cube(4, 5, 3, false)) == 7) guards++;
            step(guard, now + 12, cube(4, 3, 3, true));
            now += 30;
        }
        assertEquals(CubeLanding.TRIES, guards);
        now += CubeLanding.REST;
        step(guard, now, cube(4, 6, 3, false));
        assertEquals(7, step(guard, now + 3, cube(4, 5, 3, false)));
    }

    @Test
    public void aBlowTakenOnTheShieldIsNoTryForNothing() {
        CubeLanding guard = new CubeLanding();
        long now = 0;
        for (int hop = 0; hop < 4; hop++) {
            step(guard, now, cube(4, 6, 3, false));
            assertEquals(7, step(guard, now + 3, cube(4, 5, 3, false)));
            guard.step(now + 12, List.of(new CubeLanding.Cube(7, 4, 0, 2, 81, true, 2)), true);
            now += 30;
        }
    }

    @Test
    public void aFightOrLavaClosesIt() {
        CubeLanding guard = new CubeLanding();
        guard.step(0, List.of(cube(4, 9, 3, false)), false);
        assertEquals(-1, guard.step(3, List.of(cube(4, 8, 3, false)), false));
        assertEquals(7, step(guard, 4, cube(4, 8, 3, false)));
        assertEquals(-1, guard.step(5, List.of(cube(4, 7, 3, false)), false));
        assertEquals(CubeLanding.End.CLOSED, guard.ended());
        assertEquals(-1, guard.step(6, List.of(), true));
    }

    // the bridge's step asks in the same tick or the one after: no longer, or a guard that stopped would hold the bridge
    @Test
    public void theBridgeStandsStillOnlyWhileTheShieldHolds() {
        assertFalse(CubeLanding.braced(0, true));
        CubeLanding.brace(100);
        assertTrue(CubeLanding.braced(100, true));
        assertTrue(CubeLanding.braced(101, true));
        assertFalse(CubeLanding.braced(102, true));
        // in the air there is nothing to stand still on
        assertFalse(CubeLanding.braced(100, false));
        // a new life counts its ticks from nothing again
        assertFalse(CubeLanding.braced(5, true));
    }
}
