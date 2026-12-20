package adris.altoclef.tasks.movement;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (pickless_way_out, food_climb_trail) when the walk back up the way down is over: done or stuck, or past its cap
public class TrailBackTaskTest {
    @Test
    public void theWalkEndsDoneOrPastItsCap() {
        assertFalse(TrailBackTask.over(false, 1000, 1000 + TrailBackTask.CAP));
        assertTrue(TrailBackTask.over(false, 1000, 1000 + TrailBackTask.CAP + 1));
        assertTrue(TrailBackTask.over(true, 1000, 1001));
        // a clock gone back (another world) ends it too
        assertTrue(TrailBackTask.over(false, 1000, 999));
    }

    // (trail_near_clock) a cell 70 blocks on is walked to for as long as the feet come nearer, up to the cap
    @Test
    public void aCellStillNearedIsNotMissed() {
        long s = 1000, stuck = TrailBackTask.CELL_STUCK, cap = TrailBackTask.CELL_CAP;
        assertFalse(TrailBackTask.missed(s + stuck + 200, s, s + 400, true));
        assertFalse(TrailBackTask.missed(s + 400 + stuck, s, s + 400, true));
        assertTrue(TrailBackTask.missed(s + 401 + stuck, s, s + 400, true));
        assertTrue(TrailBackTask.missed(s + cap + 1, s, s + cap, true));
        // off, or never nearer: the old clock
        assertTrue(TrailBackTask.missed(s + stuck + 1, s, s + 400, false));
        assertTrue(TrailBackTask.missed(s + stuck + 1, s, s, true));
        assertTrue(TrailBackTask.missed(s - 1, s, s, true));
    }
}
