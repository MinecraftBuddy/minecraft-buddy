package adris.altoclef.util.baritone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import baritone.pathing.movement.CliffAvoidance;
import java.util.List;
import org.junit.Test;

// the goal of a committed run with nobody chasing: the only thing left is "far from where it started". the crowd half is
// CrowdRepulsion's and tested there
public class GoalCommittedRunTest {

    private static GoalCommittedRun quietRun() {
        GoalCommittedRun goal = new GoalCommittedRun(100, 200, 24, 14, List::of);
        goal.refresh();
        return goal;
    }

    @Test
    public void notDoneWhereItStarted() {
        assertFalse(quietRun().isInGoal(100, 64, 200));
    }

    @Test
    public void notDoneAtTwentyThreeBlocks() {
        assertFalse(quietRun().isInGoal(100, 64, 200 + 23));
    }

    @Test
    public void doneAtTwentyFourBlocksInAnyDirection() {
        GoalCommittedRun goal = quietRun();
        assertTrue(goal.isInGoal(100, 64, 200 - 25));
        assertTrue(goal.isInGoal(100 + 18, 64, 200 + 18));
    }

    // block centers, so an origin on a block center puts the line exactly on a whole number
    @Test
    public void exactlyTwentyFourIsDoneAndTwentyThreeIsNot() {
        GoalCommittedRun goal = new GoalCommittedRun(100.5, 200.5, 24, 14, List::of);
        goal.refresh();
        assertTrue(goal.isInGoal(100, 64, 224));
        assertFalse(goal.isInGoal(100, 64, 223));
        assertTrue(goal.isInGoal(124, 64, 200));
        assertFalse(goal.isInGoal(123, 64, 200));
    }

    // up a hill is not further away, the run is flat
    @Test
    public void heightDoesNotCount() {
        assertFalse(quietRun().isInGoal(100, 120, 200 + 20));
    }

    @Test
    public void everyBlockAwayFromTheOriginHelps() {
        GoalCommittedRun goal = quietRun();
        double last = Double.MAX_VALUE;
        for (int z = 200; z <= 224; z += 6) {
            double h = goal.heuristic(100, 64, z);
            assertTrue("z " + z, h < last);
            last = h;
        }
        assertEquals(0, goal.heuristic(100, 64, 225), 0.01);
    }

    // lava in the floor or any of the eight cells around the feet or floor spoils an otherwise finished run
    @Test
    public void lavaAroundTheEndSpotIsNotDone() {
        GoalCommittedRun goal = new GoalCommittedRun(100, 200, 24, 14, List::of, () -> lavaAt(100 + 30, 63, 200 + 1));
        goal.refresh();
        assertFalse(goal.isInGoal(130, 64, 200));
        // two cells off is clear again
        assertTrue(goal.isInGoal(130, 64, 198));
        assertTrue(goal.isInGoal(133, 64, 200));
    }

    @Test
    public void lavaAtFeetLevelAlsoCounts() {
        GoalCommittedRun goal = new GoalCommittedRun(100, 200, 24, 14, List::of, () -> lavaAt(129, 64, 199));
        goal.refresh();
        assertFalse(goal.isInGoal(130, 64, 200));
    }

    // a fortress bridge (five wide, z -231 to -227, floor at 66) with the sea far below: in the nether the run does not end on
    // a cell a knock from the edge, practice run 119 went off the dead end that way
    private static CliffAvoidance.Cells bridge() {
        return (x, y, z) -> {
            if (y == 66 && x <= -400 && x >= -469 && z >= -231 && z <= -227) return CliffAvoidance.Cell.SOLID;
            return y <= 31 ? CliffAvoidance.Cell.LAVA : CliffAvoidance.Cell.OPEN;
        };
    }

    @Test
    public void inTheNetherTheRimOfABridgeIsNotTheEnd() {
        GoalCommittedRun goal = new GoalCommittedRun(-420, -229, 24, 14, List::of, GoalCommittedRunTest::bridge, true);
        goal.refresh();
        assertFalse(goal.isInGoal(-460, 67, -231));
        assertFalse(goal.isInGoal(-468, 67, -229));
        assertTrue(goal.isInGoal(-460, 67, -229));
    }

    @Test
    public void outsideTheNetherTheRimStillCounts() {
        GoalCommittedRun goal = new GoalCommittedRun(-420, -229, 24, 14, List::of, GoalCommittedRunTest::bridge);
        goal.refresh();
        assertTrue(goal.isInGoal(-460, 67, -231));
    }

    private static CliffAvoidance.Cells lavaAt(int lx, int ly, int lz) {
        return (x, y, z) -> x == lx && y == ly && z == lz ? CliffAvoidance.Cell.LAVA : CliffAvoidance.Cell.OPEN;
    }

    @Test
    public void theSearchIsPulledToZeroExactlyWhereTheGoalSaysYes() {
        GoalCommittedRun goal = quietRun();
        assertEquals(0, goal.heuristic(100, 64, 234), 0);
        assertTrue(goal.isInGoal(100, 64, 234));
        assertTrue(goal.heuristic(100, 64, 210) > 0);
    }

    // (warden_boom_goal) with a warden after the buddy: done out of its boom's reach across or in height, wherever the run began
    @Test
    public void aRunFromAWardenEndsOutOfItsBoom() {
        GoalCommittedRun goal = quietRun();
        goal.boomAt(new double[][]{{100.5, 64, 200.5}});
        // still in reach: 14 across, 18 down
        assertFalse(goal.isInGoal(114, 64, 200));
        assertFalse(goal.isInGoal(100, 46, 200));
        assertTrue(goal.isInGoal(117, 64, 200));
        assertTrue(goal.isInGoal(100, 42, 200));
        // straight down gets nearer the end with each block
        assertTrue(goal.heuristic(100, 50, 200) < goal.heuristic(100, 51, 200));
        assertEquals(0, goal.heuristic(100, 42, 200), 0);
    }

    // (warden_run_far) the leg's end lay at 17 from an angry warden and the run's at 24: in between it stood (gangweer2 r1, r4, r9)
    @Test
    public void aRunsLegFromAnAngryWardenEndsFurtherOff() {
        GoalCommittedRun goal = quietRun();
        assertTrue(goal.isInGoal(100, 64, 234));
        goal.rousedAt(new double[][]{{100.5, 64, 210.5}});
        assertFalse(goal.isInGoal(100, 64, 234));
        assertTrue(goal.isInGoal(100, 64, 243));
        // no end in height, and each block further off is worth more
        assertFalse(goal.isInGoal(100, 30, 234));
        assertTrue(goal.heuristic(100, 64, 235) < goal.heuristic(100, 64, 234));
        assertEquals(0, goal.heuristic(100, 64, 243), 0);
    }
}
