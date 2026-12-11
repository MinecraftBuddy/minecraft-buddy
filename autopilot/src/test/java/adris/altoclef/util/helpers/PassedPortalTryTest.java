package adris.altoclef.util.helpers;

import net.minecraft.core.BlockPos;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PassedPortalTryTest {

    private static final BlockPos PORTAL = new BlockPos(5154, 41, 312);

    // realfort-t2a r145 (11 Dec): 93 blocks off, home in 7.5 game minutes; a steady walk gains on its best and goes on until
    // MAX_S, so it gets there
    @Test
    public void aWalkThatGainsGoesOnUntilItsCap() {
        PassedPortalTry.forget();
        List<String> said = new ArrayList<>();
        long t = 1000;
        double d = 93;
        assertTrue(PassedPortalTry.walk(PORTAL, d, t, said::add));
        for (int s = 1; s < 450; s++) {
            d = Math.max(1, d - 0.2);
            assertTrue("second " + s, PassedPortalTry.walk(PORTAL, d, t + s * 20L, said::add));
        }
        assertEquals("the start said once", 1, said.size());
        PassedPortalTry.forget();
    }

    // realfort-t1z r115 (10 Dec): 97 blocks short on a rim, no gain: given up after STALL_S, then for good this run
    @Test
    public void aRimStallGivesUpAfterTheStallClock() {
        PassedPortalTry.forget();
        List<String> said = new ArrayList<>();
        long t = 1000;
        long stall = Math.round(PassedPortalTry.STALL_S * 20);
        assertTrue(PassedPortalTry.walk(PORTAL, 97, t, said::add));
        long now = t;
        for (now = t + 20; now < t + stall; now += 20) assertTrue(PassedPortalTry.walk(PORTAL, 97, now, said::add));
        assertFalse(PassedPortalTry.walk(PORTAL, 97, now, said::add));
        assertFalse("given up for the run", PassedPortalTry.walk(PORTAL, 10, now + 20, said::add));
        assertEquals(2, said.size());
        PassedPortalTry.forget();
        assertTrue("a fresh run tries again", PassedPortalTry.walk(PORTAL, 97, now + 40, said::add));
        PassedPortalTry.forget();
    }

    // a fight took the wheel for a minute and a half: the stall clock starts again from where the walk goes on
    @Test
    public void aGapStartsTheStallClockAgain() {
        PassedPortalTry.forget();
        long t = 1000;
        long stall = Math.round(PassedPortalTry.STALL_S * 20);
        assertTrue(PassedPortalTry.walk(PORTAL, 60, t, s -> { }));
        assertTrue(PassedPortalTry.walk(PORTAL, 60, t + stall - 100, s -> { }));
        assertTrue(PassedPortalTry.walk(PORTAL, 60, t + stall + 1700, s -> { }));
        assertTrue(PassedPortalTry.walk(PORTAL, 60, t + stall + 1720, s -> { }));
        PassedPortalTry.forget();
    }

    @Test
    public void theCapEndsEvenAGainingWalk() {
        long max = Math.round(PassedPortalTry.MAX_S * 20);
        assertTrue(PassedPortalTry.goesOn(0, max - 40, max - 20));
        assertFalse(PassedPortalTry.goesOn(0, max - 20, max));
    }
}
