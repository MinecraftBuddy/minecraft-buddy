package baritone.process;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import baritone.api.pathing.goals.GoalYLevel;
import baritone.process.ExploreProcess.SurfaceAim;
import baritone.process.ExploreProcess.SurfaceGoal;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

// (surface_wander) the explore's heuristic aims at the surface over a node's column, not at y 64: above 64 the old rule
// rewarded going down, into the dripstone caves under high land (realfort-nooit r14)
public class ExploreSurfaceAimTest {

    private static final int UNKNOWN = SurfaceAim.UNKNOWN;

    @Test
    public void aColumnNotHeldKeepsTheOldRule() {
        assertEquals(GoalYLevel.calculate(64, 90), ExploreProcess.surfaceTerm(UNKNOWN, 90, 64), 1e-9);
        assertEquals(GoalYLevel.calculate(64, 30), ExploreProcess.surfaceTerm(UNKNOWN, 30, 64), 1e-9);
        assertEquals("exploreMaintainY off", 0, ExploreProcess.surfaceTerm(UNKNOWN, 30, -1), 1e-9);
    }

    @Test
    public void theSurfaceCountsTwice() {
        assertEquals(0, ExploreProcess.surfaceTerm(90, 90, 64), 1e-9);
        assertEquals(2 * GoalYLevel.calculate(90, 30), ExploreProcess.surfaceTerm(90, 30, 64), 1e-9);
        assertEquals(2 * GoalYLevel.calculate(90, 100), ExploreProcess.surfaceTerm(90, 100, 64), 1e-9);
    }

    // under land at y 90 the old rule liked a cave at 64 better than the surface; the new one the other way round
    @Test
    public void underHighLandTheSurfaceBeatsTheCave() {
        assertTrue(GoalYLevel.calculate(64, 64) < GoalYLevel.calculate(64, 90));
        assertTrue(ExploreProcess.surfaceTerm(90, 90, 64) < ExploreProcess.surfaceTerm(90, 64, 64));
        assertTrue(ExploreProcess.surfaceTerm(90, 64, 64) < ExploreProcess.surfaceTerm(90, 30, 64));
    }

    // the members of a composite ask one after the other for the same node: one read
    @Test
    public void theLastColumnIsReadOnce() {
        AtomicInteger reads = new AtomicInteger();
        SurfaceAim aim = new SurfaceAim((x, z) -> {
            reads.incrementAndGet();
            return x == 99 ? UNKNOWN : 70 + x;
        });
        assertEquals(71, aim.surfaceY(1, 5));
        assertEquals(71, aim.surfaceY(1, 5));
        assertEquals(1, reads.get());
        assertEquals(72, aim.surfaceY(2, 5));
        assertEquals(2, reads.get());
        // a chunk not held is asked again: it may arrive
        assertEquals(UNKNOWN, aim.surfaceY(99, 5));
        assertEquals(UNKNOWN, aim.surfaceY(99, 5));
        assertEquals(4, reads.get());
    }

    // a new batch at the same chunks is no new goal (GoalComposite compares by value), a batch with the 64 rule is
    @Test
    public void goalsAtTheSameColumnAreEqual() {
        SurfaceAim a = new SurfaceAim((x, z) -> 64);
        SurfaceAim b = new SurfaceAim((x, z) -> 80);
        assertEquals(new SurfaceGoal(10, 20, a), new SurfaceGoal(10, 20, b));
        assertNotEquals(new SurfaceGoal(10, 20, a), new SurfaceGoal(10, 21, a));
        assertNotEquals(new SurfaceGoal(10, 20, a), new baritone.api.pathing.goals.GoalXZ(10, 20));
    }
}
