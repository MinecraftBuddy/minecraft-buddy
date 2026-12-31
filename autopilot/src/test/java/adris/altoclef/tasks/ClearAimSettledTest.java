package adris.altoclef.tasks;

import adris.altoclef.util.helpers.Tuning;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (clear_aim_settled, diagonal_door_z) the pitches a look may settle at after the aim processor's nudge, and both on by default
public class ClearAimSettledTest {

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("clear_aim_settled"), 0);
        assertEquals(1.0, Tuning.DEFAULTS.get("diagonal_door_z"), 0);
    }

    @Test
    public void aLookDownSettlesADegreeTowardLevel() {
        float[] p = ClearAim.settledPitches(11f);
        assertEquals(2, p.length);
        assertEquals(10f, p[0], 1e-4);
        assertEquals(9.85f, p[1], 1e-4);
    }

    @Test
    public void aLookUpSettlesADegreeTowardLevel() {
        float[] p = ClearAim.settledPitches(-30f);
        assertEquals(-29f, p[0], 1e-4);
        assertEquals(-28.85f, p[1], 1e-4);
    }

    @Test
    public void nearLevelNoNudge() {
        assertEquals(0, ClearAim.settledPitches(5f).length);
        assertEquals(0, ClearAim.settledPitches(-20f).length);
        assertEquals(0, ClearAim.settledPitches(10f).length);
    }

    // realfort-terugweg-anker-proef run 2: the ray went past the brewing stand and the same aim came back every tick
    @Test
    public void thePlainAimIsLeftOnceItsRayWentPast() {
        assertTrue(ClearAim.stockAlone(false, false, false));
        assertFalse(ClearAim.stockAlone(false, false, true));
        assertFalse(ClearAim.stockAlone(false, true, false));
        assertFalse(ClearAim.stockAlone(true, false, false));
    }
}
