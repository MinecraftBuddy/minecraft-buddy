package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (hit_pick_cube_hitter) a run that hit through turns on a cube in contact only when that cube landed a counted hit
public class CombatCommitHitPickCubeTest {

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("hit_pick_cube_hitter"), 0);
    }

    @Test
    public void aCubeThatNeverHitIsNoContactPick() {
        assertFalse(CombatCommit.contactPick(true, true, false));
        // a cube that hit the run is the mob it is not shaking
        assertTrue(CombatCommit.contactPick(true, true, true));
    }

    @Test
    public void anyOtherFoeInContactStaysThePick() {
        assertTrue(CombatCommit.contactPick(true, false, false));
        // the rule off: as before
        assertTrue(CombatCommit.contactPick(false, true, false));
    }
}
