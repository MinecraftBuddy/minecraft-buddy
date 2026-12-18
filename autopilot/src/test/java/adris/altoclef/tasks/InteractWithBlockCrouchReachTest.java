package adris.altoclef.tasks;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// a click that works only crouched (an axe with a shield in the off hand) is measured from the crouched eye and goes out
// once the sneak is down. every other click measures and clicks as before
public class InteractWithBlockCrouchReachTest {

    @Test
    public void aCrouchedClickIsMeasuredCrouched() {
        assertTrue(InteractWithBlockTask.reachesCrouched(true, true, false));
    }

    @Test
    public void everyOtherClickIsMeasuredStanding() {
        // the default, sneak after the click or not
        assertFalse(InteractWithBlockTask.reachesCrouched(false, true, false));
        assertFalse(InteractWithBlockTask.reachesCrouched(false, false, false));
        // a click that never sneaks has no crouch to measure
        assertFalse(InteractWithBlockTask.reachesCrouched(true, false, false));
        // nor has a scoop, which never sneaks
        assertFalse(InteractWithBlockTask.reachesCrouched(true, true, true));
    }

    @Test
    public void theSneakGoesDownBeforeTheClick() {
        // not sneaking yet: wait a tick with the sneak held, so the server knows of it when the click comes
        assertTrue(InteractWithBlockTask.crouchesFirst(true, false));
        // sneaking: click
        assertFalse(InteractWithBlockTask.crouchesFirst(true, true));
        // a click measured standing never waits for a sneak
        assertFalse(InteractWithBlockTask.crouchesFirst(false, false));
    }
}
