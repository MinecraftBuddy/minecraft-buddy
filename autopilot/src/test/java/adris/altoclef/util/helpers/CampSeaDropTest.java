package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// a blaze camp walk stuck over the sea drops its spawner at the first sea stuck (camp_sea_drop)
public class CampSeaDropTest {

    @Test
    public void dropsOnACampWalkWithTheSwitchOn() {
        assertTrue(CampSeaDrop.drop(true, true));
    }

    @Test
    public void keepsTheSpawnerWithTheSwitchOff() {
        assertFalse(CampSeaDrop.drop(false, true));
    }

    @Test
    public void keepsTheSpawnerWhenNoCampWalkIsUnderWay() {
        // a sea stuck on a sweep or a chase is not the camp walk's: the walk back alone
        assertFalse(CampSeaDrop.drop(true, false));
    }

    @Test
    public void offByDefault() {
        assertEquals(0.0, Tuning.DEFAULTS.get(CampSeaDrop.SWITCH), 0);
    }
}
