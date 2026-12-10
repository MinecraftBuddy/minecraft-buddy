package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (water_shield_no_pause) in the water the shield never stands still, and a raised trident raises none while a path goes on:
// the stand held the buddy afloat 45 s under three drowned (t1z run 65, 9 Dec 2026)
public class WaterShieldTest {
    @Test
    public void inTheWaterNoStand() {
        assertFalse(WaterShield.standsStill(true, true));
    }

    @Test
    public void onLandTheStandAsBefore() {
        assertTrue(WaterShield.standsStill(true, false));
        assertFalse(WaterShield.standsStill(false, false));
    }

    @Test
    public void aRaisedTridentWhileSwimmingAPathRaisesNoShield() {
        assertTrue(WaterShield.tridentSkipped(true, true, true, true));
    }

    @Test
    public void bowsLandStillWaterAndSwitchedOffAsBefore() {
        assertFalse(WaterShield.tridentSkipped(true, false, true, true));
        assertFalse(WaterShield.tridentSkipped(true, true, false, true));
        assertFalse(WaterShield.tridentSkipped(true, true, true, false));
        assertFalse(WaterShield.tridentSkipped(false, true, true, true));
    }
}
