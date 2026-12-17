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

    @Test
    public void onLandThreeSecondsThenThePathGoesOn() {
        int stood = 0;
        long at = Long.MIN_VALUE / 2;
        int first = 0;
        // a trident up for a minute with a path waiting: 60 ticks stood, 200 walked, 60 stood
        int total = 0;
        for (long t = 0; t < 1200; t++) {
            if (WaterShield.landTridentSkipped(true, true, false, true, stood, t - at)) continue;
            stood = WaterShield.stood(stood, t - at);
            at = t;
            total++;
            if (t < 260) first++;
        }
        assertTrue("first stand " + first, first == WaterShield.LAND_STAND_TICKS);
        assertTrue("stood " + total, total <= 5 * WaterShield.LAND_STAND_TICKS);
    }

    @Test
    public void theLandLimitLeavesTheRest() {
        assertFalse(WaterShield.landTridentSkipped(false, true, false, true, 100, 1));
        assertFalse(WaterShield.landTridentSkipped(true, false, false, true, 100, 1));
        assertFalse(WaterShield.landTridentSkipped(true, true, true, true, 100, 1));
        assertFalse(WaterShield.landTridentSkipped(true, true, false, false, 100, 1));
        assertFalse(WaterShield.landTridentSkipped(true, true, false, true, 59, 1));
    }
}
