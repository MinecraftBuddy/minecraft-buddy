package adris.altoclef.tasks.misc;

import adris.altoclef.util.helpers.Tuning;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (order_end_places) the walk home takes back the buddy's own blocks in the base's box: a cell's give-up and the order's cap
public class OwnPlacesBackTest {

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("order_end_places"), 0);
    }

    @Test
    public void aCellIsLeftAfterItsTime() {
        assertFalse(OwnPlacesBack.gaveUp(100, Long.MIN_VALUE));
        assertFalse(OwnPlacesBack.gaveUp(100 + OwnPlacesBack.GIVE_UP_TICKS - 1, 100));
        assertTrue(OwnPlacesBack.gaveUp(100 + OwnPlacesBack.GIVE_UP_TICKS, 100));
        // a clock that went back starts it again
        assertFalse(OwnPlacesBack.gaveUp(50, 100));
    }

    @Test
    public void anOrderTakesBackAtMostItsCap() {
        assertTrue(OwnPlacesBack.withinCap(0));
        assertTrue(OwnPlacesBack.withinCap(OwnPlacesBack.MAX_TAKES - 1));
        assertFalse(OwnPlacesBack.withinCap(OwnPlacesBack.MAX_TAKES));
    }
}
