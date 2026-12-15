package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class BlazeAboveHoldTest {
    @After
    public void clear() {
        BlazeAboveHold.clear();
    }

    // a3 and a5 (3 and 12 Dec 2026): every spawner given up, blaze after blaze above with no path, no rod
    @Test
    public void fourBansAboveInAQuietMinuteWithNoSpawnerHold() {
        BlazeAboveHold.tick(0, 5, false, false);
        for (int i = 0; i < 4; i++) BlazeAboveHold.banned(300L * i + 300, 6);
        assertTrue(BlazeAboveHold.skips(1250, 6, 8, 2.5));
        assertFalse("a blaze at our level stays a target", BlazeAboveHold.skips(1250, 1, 8, 2.5));
        assertFalse("one in a bite stays a target", BlazeAboveHold.skips(1250, 6, 2, 2.5));
        assertFalse("five minutes at most", BlazeAboveHold.skips(1200 + BlazeAboveHold.HOLD + 1, 6, 8, 2.5));
    }

    @Test
    public void notWhileASpawnerIsHeld() {
        BlazeAboveHold.tick(0, 5, true, false);
        for (int i = 0; i < 6; i++) BlazeAboveHold.banned(300L * i + 300, 6);
        assertFalse(BlazeAboveHold.skips(2000, 6, 8, 2.5));
    }

    @Test
    public void bansAtOurLevelDoNotCount() {
        BlazeAboveHold.tick(0, 5, false, false);
        for (int i = 0; i < 6; i++) BlazeAboveHold.banned(300L * i + 300, 2);
        assertFalse(BlazeAboveHold.skips(2000, 6, 8, 2.5));
    }

    // a burst of bans in ten seconds is no proof the blazes above are out of reach: the minute must pass too
    @Test
    public void aBurstOfBansBeforeTheQuietMinuteDoesNotHold() {
        BlazeAboveHold.tick(0, 5, false, false);
        for (int i = 0; i < 4; i++) BlazeAboveHold.banned(40L * i + 20, 6);
        assertFalse(BlazeAboveHold.skips(200, 6, 8, 2.5));
        BlazeAboveHold.banned(1300, 6);
        assertTrue(BlazeAboveHold.skips(1310, 6, 8, 2.5));
    }

    @Test
    public void aRodEndsTheHoldAndStartsTheCountAgain() {
        BlazeAboveHold.tick(0, 5, false, false);
        for (int i = 0; i < 4; i++) BlazeAboveHold.banned(300L * i + 300, 6);
        assertTrue(BlazeAboveHold.skips(1250, 6, 8, 2.5));
        BlazeAboveHold.tick(1260, 6, false, false);
        assertFalse(BlazeAboveHold.skips(1270, 6, 8, 2.5));
        BlazeAboveHold.banned(1300, 6);
        assertFalse("the count began again at the rod", BlazeAboveHold.skips(1310, 6, 8, 2.5));
    }

    @Test
    public void aBlazeInABiteOrASpawnerEndsTheHold() {
        BlazeAboveHold.tick(0, 5, false, false);
        for (int i = 0; i < 4; i++) BlazeAboveHold.banned(300L * i + 300, 6);
        BlazeAboveHold.tick(1260, 5, false, true);
        assertFalse(BlazeAboveHold.skips(1270, 6, 8, 2.5));
        for (int i = 0; i < 4; i++) BlazeAboveHold.banned(1300L + 400 * i, 6);
        assertTrue(BlazeAboveHold.skips(2600, 6, 8, 2.5));
        BlazeAboveHold.tick(2610, 5, true, false);
        assertFalse(BlazeAboveHold.skips(2620, 6, 8, 2.5));
    }

    @Test
    public void theRulesArePure() {
        assertTrue(BlazeAboveHold.fires(4, BlazeAboveHold.QUIET, true));
        assertFalse(BlazeAboveHold.fires(3, BlazeAboveHold.QUIET, true));
        assertFalse(BlazeAboveHold.fires(4, BlazeAboveHold.QUIET - 1, true));
        assertFalse(BlazeAboveHold.fires(9, BlazeAboveHold.QUIET * 5, false));
        assertTrue(BlazeAboveHold.skipped(3.5, 3, 2.5));
        assertFalse(BlazeAboveHold.skipped(3.0, 8, 2.5));
    }
}
