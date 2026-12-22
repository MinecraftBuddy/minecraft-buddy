package adris.altoclef.util.helpers;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WitchShoreTest {
    private static final List<double[]> ONE = List.of(new double[] {0, 65, 0});

    @Test
    public void landBesideTheWitchIsNoShore() {
        // heksweg r10: the witch 9.7 off, the nearest land 4 from it
        assertFalse(WitchShore.landOk(4, 0, 9.7, 0, ONE, false));
        assertFalse(WitchShore.landOk(15, 0, 9.7, 0, ONE, false));
        assertTrue(WitchShore.landOk(17, 0, 9.7, 0, ONE, false));
    }

    @Test
    public void noShoreNearerToTheWitchThanTheBuddyIs() {
        assertFalse(WitchShore.landOk(0, 18, 20, 0, ONE, false));
        assertTrue(WitchShore.landOk(0, 21, 20, 0, ONE, false));
    }

    @Test
    public void aPickHoldsWhileTheWitchComesALittleNearer() {
        assertTrue(WitchShore.landOk(13, 0, 20, 0, ONE, true));
        assertFalse(WitchShore.landOk(11, 0, 20, 0, ONE, true));
    }

    @Test
    public void everyWitchCounts() {
        assertFalse(WitchShore.landOk(20, 0, 10, 0, List.of(new double[] {0, 65, 0}, new double[] {30, 65, 0}), false));
    }

    @Test
    public void theSwimGoesAwayFromTheWitch() {
        double[] to = WitchShore.away(10, 0, ONE);
        assertEquals(10 + WitchShore.AWAY_STEP, to[0], 1e-9);
        assertEquals(0, to[1], 1e-9);
        // on top of it: still somewhere
        double[] any = WitchShore.away(0, 0, ONE);
        assertEquals(WitchShore.AWAY_STEP, Math.hypot(any[0], any[1]), 1e-9);
    }
}
