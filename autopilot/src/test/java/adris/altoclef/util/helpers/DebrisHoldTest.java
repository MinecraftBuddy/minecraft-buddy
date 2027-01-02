package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.*;

public class DebrisHoldTest {
    private static DebrisHold.View see(boolean drop, boolean blocked, boolean reach, boolean lavaIn, int had) {
        return new DebrisHold.View(drop, blocked, reach, 15.2, lavaIn, false, false, had);
    }

    private static DebrisHold begun() {
        DebrisHold h = new DebrisHold();
        h.begin(100, 1, "1 15 2");
        return h;
    }

    @Test
    public void nothingMinedNoHold() {
        assertFalse(new DebrisHold().hold(5, see(true, true, true, false, 0)));
    }

    @Test
    public void standsTillItIsInTheBag() {
        DebrisHold h = begun();
        assertTrue(h.hold(100, see(false, false, false, false, 1)));
        for (int t = 102; t < 112; t++) assertTrue(h.hold(t, see(true, true, true, false, 1)));
        assertFalse(h.hold(112, see(false, false, false, false, 2)));
        assertTrue(h.log().contains("picked up after 12 ticks"));
        assertNull(h.log());
    }

    @Test
    public void aDropTheTrackerTakesIsNotOurs() {
        DebrisHold h = begun();
        assertFalse(h.hold(102, see(true, false, true, false, 1)));
        assertTrue(h.hold(105, see(true, true, true, true, 1)));
        assertFalse(h.hold(120, see(true, false, true, false, 1)));
        assertFalse(h.isLive());
        assertNull(h.log());
    }

    @Test
    public void aSecondAtMostAndLessWithLavaInTheCell() {
        DebrisHold h = begun();
        assertTrue(h.hold(119, see(true, true, true, false, 1)));
        assertFalse(h.hold(120, see(true, true, true, false, 1)));
        h = begun();
        assertTrue(h.hold(114, see(true, true, true, true, 1)));
        assertFalse(h.hold(115, see(true, true, true, true, 1)));
        assertTrue(h.log().contains("lava in the emptied cell"));
    }

    @Test
    public void outOfReachCountsFromThePickupDelay() {
        DebrisHold h = begun();
        assertTrue(h.hold(109, see(true, true, false, false, 1)));
        assertFalse(h.hold(110, see(true, true, false, false, 1)));
        assertTrue(h.log().contains("out of reach"));
    }

    @Test
    public void dangerAndLavaAtUsEndIt() {
        DebrisHold h = begun();
        assertTrue(h.hold(102, see(true, true, true, false, 1)));
        assertFalse(h.hold(103, new DebrisHold.View(true, true, true, 15, false, true, false, 1)));
        h = begun();
        assertFalse(h.hold(103, new DebrisHold.View(true, true, true, 15, false, false, true, 1)));
    }

    @Test
    public void noDropNoLongWait() {
        DebrisHold h = begun();
        assertTrue(h.hold(105, see(false, false, false, false, 1)));
        assertFalse(h.hold(106, see(false, false, false, false, 1)));
        assertNull(h.log());
    }
}
