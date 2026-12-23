package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.*;

// (wet_run_swing) one charged blow in the water, the path paused for it
public class WetSwingTest {
    private static final double SWORD = 12.5;

    @Test
    public void thePauseWaitsForTheCharge() {
        WetSwing s = new WetSwing();
        assertFalse(s.tick(0, true, 0.2, SWORD));
        assertFalse(s.tick(1, true, 0.6, SWORD));
        assertTrue(s.tick(2, true, 0.7, SWORD));
    }

    @Test
    public void theBlowEndsIt() {
        WetSwing s = new WetSwing();
        assertTrue(s.tick(0, true, 1, SWORD));
        assertTrue(s.tick(1, true, 1, SWORD));
        assertFalse(s.tick(2, true, 0.08, SWORD));
        assertEquals("a blow after 2 ticks", s.said());
        // the next one with the next charge, no rest between
        assertFalse(s.tick(3, true, 0.16, SWORD));
        assertNull(s.said());
        assertTrue(s.tick(12, true, 0.9, SWORD));
    }

    @Test
    public void noBlowIsAShortPauseAndARest() {
        WetSwing s = new WetSwing();
        for (int t = 0; t < WetSwing.PAUSE; t++) assertTrue(s.tick(t, true, 1, SWORD));
        assertFalse(s.tick(WetSwing.PAUSE, true, 1, SWORD));
        assertEquals("no blow in 10 ticks", s.said());
        assertFalse(s.tick(WetSwing.PAUSE + WetSwing.REST - 1, true, 1, SWORD));
        assertTrue(s.tick(WetSwing.PAUSE + WetSwing.REST, true, 1, SWORD));
    }

    @Test
    public void outOfReachLetsThePathGo() {
        WetSwing s = new WetSwing();
        assertTrue(s.tick(0, true, 1, SWORD));
        assertFalse(s.tick(1, false, 1, SWORD));
        assertFalse(s.tick(5, true, 1, SWORD));
    }

    @Test
    public void aClockThatWentBackStartsAnew() {
        WetSwing s = new WetSwing();
        assertTrue(s.tick(1000, true, 1, SWORD));
        assertFalse(s.tick(1001, false, 1, SWORD));
        assertTrue(s.tick(5, true, 1, SWORD));
    }
}
