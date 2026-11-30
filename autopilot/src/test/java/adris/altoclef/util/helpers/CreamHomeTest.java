package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// an order of magma cream crafts its cream at home (cream_order_home): what it takes from the known containers, and how many
// it crafts from the bag
public class CreamHomeTest {

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("cream_order_home"), 0);
        assertTrue(CreamHome.on());
    }

    @Test
    public void theBagAloneCraftsWhatItMakes() {
        assertEquals(new CreamHome.Plan(0, 0, 4), CreamHome.plan(4, 5, 4, 0, 0));
        // at most what the order lacks
        assertEquals(new CreamHome.Plan(0, 0, 2), CreamHome.plan(2, 16, 32, 0, 0));
        // short of the need: what the bag makes, the rest left to the nether's hunt
        assertEquals(new CreamHome.Plan(0, 0, 1), CreamHome.plan(4, 1, 3, 0, 0));
    }

    @Test
    public void theBaseOfTheMaintainersRule() {
        // 16 slime balls and 32 blaze powder in the base's chests, an empty bag, four creams wanted: four of each taken
        CreamHome.Plan p = CreamHome.plan(4, 0, 0, 16, 32);
        assertEquals(new CreamHome.Plan(4, 4, 0), p);
        assertTrue(p.takes());
        // taken: the four crafted
        assertEquals(new CreamHome.Plan(0, 0, 4), CreamHome.plan(4, 4, 4, 12, 28));
    }

    @Test
    public void onlyWhatTheBagLacksIsTaken() {
        // the pass's slime ball in the bag: three more balls, four powder
        assertEquals(new CreamHome.Plan(3, 4, 0), CreamHome.plan(4, 1, 0, 16, 32));
        // the balls in: the powder still to take, nothing crafted before it
        assertEquals(new CreamHome.Plan(0, 4, 0), CreamHome.plan(4, 16, 0, 1, 32));
        // a whole stack taken (the click lifts it all): no more balls asked
        assertEquals(new CreamHome.Plan(0, 0, 4), CreamHome.plan(4, 17, 32, 0, 0));
    }

    @Test
    public void containersShortTakeWhatTheyHold() {
        // two balls in all: two creams, the rest left to the nether's hunt
        assertEquals(new CreamHome.Plan(2, 2, 0), CreamHome.plan(4, 0, 0, 2, 32));
        assertEquals(new CreamHome.Plan(1, 0, 0), CreamHome.plan(4, 1, 5, 1, 0));
    }

    @Test
    public void nothingWithoutBothMakings() {
        // balls and no powder anywhere, or powder and no ball: nothing taken, nothing crafted
        assertTrue(CreamHome.plan(4, 3, 0, 16, 0).none());
        assertTrue(CreamHome.plan(4, 0, 32, 0, 0).none());
        assertTrue(CreamHome.plan(4, 0, 0, 0, 32).none());
        assertTrue(CreamHome.plan(4, 0, 0, 0, 0).none());
    }

    @Test
    public void nothingOnceTheCreamIsIn() {
        assertTrue(CreamHome.plan(0, 16, 32, 16, 32).none());
        assertTrue(CreamHome.plan(-1, 16, 32, 16, 32).none());
    }

    @Test
    public void dangerHoldsHalfAMinute() {
        assertTrue(CreamHome.dangerWaits(0));
        assertTrue(CreamHome.dangerWaits(CreamHome.DANGER_WAIT_TICKS));
        assertFalse(CreamHome.dangerWaits(CreamHome.DANGER_WAIT_TICKS + 1));
    }

    @Test
    public void aTakeStallsAfterTwoMinutes() {
        assertFalse(CreamHome.takeStalled(CreamHome.TAKE_STALL_TICKS));
        assertTrue(CreamHome.takeStalled(CreamHome.TAKE_STALL_TICKS + 1));
    }
}
