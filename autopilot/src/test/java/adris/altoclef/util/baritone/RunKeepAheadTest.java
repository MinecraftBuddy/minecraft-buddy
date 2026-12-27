package adris.altoclef.util.baritone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CrowdRepulsion;
import adris.altoclef.util.helpers.RunKeepAhead;
import adris.altoclef.util.helpers.Tuning;
import baritone.api.pathing.movement.ActionCosts;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

// Tuning run_keep_ahead (on by default): a committed run in the nether with a melee chaser close keeps the ground it won. Its
// goal measures the crowd's distance flat, so a pit, a pillar or a drop is no way to it and the goal stays ahead of the
// chasers on the ground; its search prices a dig, a pillar, a drop of 3 or more and a cell within 3 of a chaser
public class RunKeepAheadTest {

    // a run from (0, 0) along +z on a floor at y 64: the buddy at z 29, past the run's 24, three wither skeletons 7 to 9 behind
    private static final double[] PACK_X = {0.5, 0.5, 0.5};
    private static final double[] PACK_Y = {64, 64, 64};
    private static final double[] PACK_Z = {20.5, 21.5, 22.5};
    private static final RunKeepAhead.Chase CHASE = RunKeepAhead.chase(PACK_X, PACK_Y, PACK_Z, 6.5);

    // the committed run's goal (CommittedRunTask: 24 from the origin, 17 from the crowd) with the pack as its crowd; chase
    // null is the rule not holding
    private static GoalCommittedRun run(RunKeepAhead.Chase chase) {
        GoalCommittedRun goal = new GoalCommittedRun(0, 0, 24, 17, List::of);
        goal.refresh();
        goal.crowdAt(new CrowdRepulsion.Crowd(PACK_X, PACK_Y, PACK_Z, new double[]{1, 1, 1}));
        goal.chaseAt(chase);
        return goal;
    }

    @Test
    public void onByDefault() {
        assertEquals(1.0, Tuning.DEFAULTS.get("run_keep_ahead"), 0);
    }

    // ---- who holds the rule

    @Test
    public void aMeleeFoeWithinTwelveWithALineHolds() {
        assertTrue(RunKeepAhead.chaser(true, 9.9, true));
        assertTrue(RunKeepAhead.chaser(true, 12, true));
        assertFalse(RunKeepAhead.chaser(true, 12.1, true));
        // (wither_run_shake) on the run's extra leg as far as the foe list goes
        assertTrue(RunKeepAhead.chaser(true, 15.9, true, true));
        assertFalse(RunKeepAhead.chaser(true, 16.1, true, true));
        assertFalse(RunKeepAhead.chaser(true, 15.9, false, true));
    }

    // a gap of 8 or more with the chasers out of sight is left as it was; closer, sight or not
    @Test
    public void outOfSightOnlyCloserThanEight() {
        assertFalse(RunKeepAhead.chaser(true, 8, false));
        assertFalse(RunKeepAhead.chaser(true, 10, false));
        assertTrue(RunKeepAhead.chaser(true, 7.9, false));
    }

    @Test
    public void aShooterOrACreeperIsNoChaser() {
        assertFalse(RunKeepAhead.chaser(false, 3, true));
    }

    @Test
    public void noChaserNoChase() {
        assertNull(RunKeepAhead.chase(new double[0], new double[0], new double[0], Double.POSITIVE_INFINITY));
    }

    // ---- the goal: ahead of them on the ground

    // the fault: past the 24, a pit 20 below the pack counted as 17 away from them
    @Test
    public void withoutTheRuleAPitCountsAsAway() {
        assertTrue(run(null).isInGoal(0, 44, 30));
    }

    @Test
    public void chasedAPitIsNoWayToTheGoal() {
        GoalCommittedRun goal = run(CHASE);
        assertFalse(goal.isInGoal(0, 44, 30));
        assertFalse(goal.isInGoal(0, 84, 30));
    }

    // past the run's 24 with them 7 behind the run goes on: the goal is 17 on along the floor from the nearest (the crowd's
    // half measures from the cell's corner, CrowdRepulsion as GoalRunAwayFromCrowd asks it)
    @Test
    public void chasedTheGoalStaysAheadOnTheGround() {
        GoalCommittedRun goal = run(CHASE);
        assertFalse(goal.isInGoal(0, 64, 29));
        assertFalse(goal.isInGoal(0, 64, 39));
        assertTrue(goal.isInGoal(0, 64, 40));
    }

    @Test
    public void chasedHeightDoesNotLowerTheEstimate() {
        GoalCommittedRun chased = run(CHASE);
        assertEquals(chased.heuristic(0, 64, 29), chased.heuristic(0, 44, 29), 1e-9);
        assertEquals(chased.heuristic(0, 64, 29), chased.heuristic(0, 67, 29), 1e-9);
        // without the rule the pit's estimate is lower than the floor's: the lure
        GoalCommittedRun plain = run(null);
        assertTrue(plain.heuristic(0, 44, 29) < plain.heuristic(0, 64, 29));
    }

    // every block on along the floor brings the goal closer, every block back toward them takes it further
    @Test
    public void chasedEveryBlockOnHelpsAndBackHurts() {
        GoalCommittedRun goal = run(CHASE);
        double last = Double.MAX_VALUE;
        for (int z = 29; z <= 40; z++) {
            double h = goal.heuristic(0, 64, z);
            assertTrue("z " + z, h < last);
            last = h;
        }
        assertEquals(0, goal.heuristic(0, 64, 40), 1e-9);
        assertTrue(goal.heuristic(0, 64, 25) > goal.heuristic(0, 64, 29));
    }

    // ---- the search's price of a move while chased

    @Test
    public void aWalkOnCostsNothing() {
        assertEquals(0, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 64, 30, false), 0);
        assertEquals(0, RunKeepAhead.price(CHASE, 0, 64, 29, 1, 65, 30, false), 0);
    }

    @Test
    public void aPillarCosts() {
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 65, 29, false), 1e-9);
        // a pillar that breaks the block over the head too is one price
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 65, 29, true), 1e-9);
    }

    @Test
    public void aDigCosts() {
        // down in place, through the floor
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 63, 29, true), 1e-9);
        // on through a wall
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 64, 30, true), 1e-9);
    }

    @Test
    public void aDropOfTwoIsFreeAndThreeCosts() {
        assertEquals(0, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 62, 30, false), 0);
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 64, 29, 0, 61, 30, false), 1e-9);
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 67, 29, 0, 49, 30, false), 1e-9);
    }

    @Test
    public void aCellWithinThreeOfAChaserCosts() {
        // 2 from the nearest's feet
        assertEquals(RunKeepAhead.COST, RunKeepAhead.price(CHASE, 0, 64, 25, 0, 64, 24, false), 1e-9);
        // 3 off is out
        assertEquals(0, RunKeepAhead.price(CHASE, 0, 64, 26, 0, 64, 25, false), 0);
    }

    // a way back past the pack costs several prices, the way on none
    @Test
    public void theWayBackPastThePackCostsTheWayOnDoesNot() {
        double back = 0, on = 0;
        for (int z = 29; z > 14; z--) back += RunKeepAhead.price(CHASE, 1, 64, z, 1, 64, z - 1, false);
        for (int z = 29; z < 44; z++) on += RunKeepAhead.price(CHASE, 1, 64, z, 1, 64, z + 1, false);
        assertTrue(back >= 3 * RunKeepAhead.COST);
        assertEquals(0, on, 0);
    }

    // a high cost, not a ban: a dead end still has its way out
    @Test
    public void aPriceIsNoBan() {
        // a drop of 3 through a block, to 1 from the nearest: all three prices
        double all = RunKeepAhead.price(CHASE, 0, 67, 24, 0, 64, 23, true);
        assertEquals(3 * RunKeepAhead.COST, all, 1e-9);
        assertTrue(all < ActionCosts.COST_INF);
        assertEquals(ActionCosts.WALK_ONE_BLOCK_COST * 20, RunKeepAhead.COST, 1e-9);
    }

    @Test
    public void notChasedNothingIsPriced() {
        assertEquals(0, RunKeepAhead.price(null, 0, 64, 24, 0, 60, 23, true), 0);
        assertEquals(0, RunKeepAhead.price(null, 0, 64, 29, 0, 65, 29, false), 0);
    }

    // ---- which moves break a block

    private static final class Solid implements RunKeepAhead.Open {
        final Set<Long> solid = new HashSet<>();

        Solid block(int x, int y, int z) {
            solid.add(GoalFlee.pack(x, y, z));
            return this;
        }

        @Override
        public boolean at(int x, int y, int z) {
            return !solid.contains(GoalFlee.pack(x, y, z));
        }
    }

    @Test
    public void breaksReadsTheCellsTheMovePassesThrough() {
        // the floor at y 63 everywhere asked
        Solid floor = new Solid();
        for (int x = -2; x <= 2; x++) for (int z = 27; z <= 32; z++) floor.block(x, 63, z);
        // a walk on over the floor
        assertFalse(RunKeepAhead.breaks(floor, 0, 64, 29, 0, 64, 30));
        // down through it
        assertTrue(RunKeepAhead.breaks(floor, 0, 64, 29, 0, 63, 29));
        // a wall at head height ahead
        assertTrue(RunKeepAhead.breaks(new Solid().block(0, 65, 30), 0, 64, 29, 0, 64, 30));
        // up a step with a block over the head it starts from
        assertTrue(RunKeepAhead.breaks(new Solid().block(0, 66, 29), 0, 64, 29, 0, 65, 30));
        assertFalse(RunKeepAhead.breaks(new Solid(), 0, 64, 29, 0, 65, 30));
        // a drop whose column is open, and one with a block at the head's height it starts from
        assertFalse(RunKeepAhead.breaks(new Solid(), 0, 64, 29, 0, 60, 30));
        assertTrue(RunKeepAhead.breaks(new Solid().block(0, 65, 30), 0, 64, 29, 0, 60, 30));
    }

    @Test
    public void theLineSaysWhatHolds() {
        assertTrue(RunKeepAhead.line(CHASE), RunKeepAhead.line(CHASE).startsWith("combat: run keep ahead: 3 chasers, nearest 6.5;"));
    }

    // (run_next_fresh) t2c r130, 13 Dec 2026: the planned next path turned back through two wither skeletons
    @Test
    public void aPlannedNextPathThroughAChaserIsStale() {
        RunKeepAhead.Chase two = RunKeepAhead.chase(new double[]{10.5, 12.5}, new double[]{64, 64}, new double[]{0.5, 0.5}, 8);
        int[] ys = {64, 64, 64, 64, 64};
        assertEquals(-1, RunKeepAhead.stale(two, new int[]{0, -1, -2, -3, -4}, ys, new int[]{0, 0, 0, 0, 0}));
        assertEquals(3, RunKeepAhead.stale(two, new int[]{4, 5, 6, 8, 9}, ys, new int[]{0, 0, 0, 0, 0}));
        assertEquals("none", -1, RunKeepAhead.stale(null, new int[]{10}, new int[]{64}, new int[]{0}));
        RunKeepAhead.Chase heels = RunKeepAhead.chase(new double[]{10.5}, new double[]{64}, new double[]{0.5}, 2);
        assertEquals("a chaser on the heels: the search prices it", -1, RunKeepAhead.stale(heels, new int[]{10}, new int[]{64}, new int[]{0}));
    }

    @Test
    public void onlyTheFirstCellsOfTheNextPathCount() {
        RunKeepAhead.Chase far = RunKeepAhead.chase(new double[]{30.5}, new double[]{64}, new double[]{0.5}, 20);
        int n = RunKeepAhead.NEXT_CELLS + 5;
        int[] xs = new int[n], ys = new int[n], zs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = 15 + i;
            ys[i] = 64;
        }
        assertEquals(-1, RunKeepAhead.stale(far, xs, ys, zs));
    }
    @Test
    public void theCheckBeginsWhereTheBuddyJoinsThePath() {
        // r116's next path: from 0 west of the buddy back east through the pack at 10-12; the buddy joins it at cell 9
        RunKeepAhead.Chase pack = RunKeepAhead.chase(new double[]{24.5, 25.5}, new double[]{64, 64}, new double[]{0.5, 0.5}, 8.6);
        int n = 40;
        int[] xs = new int[n], ys = new int[n], zs = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = i;
            ys[i] = 64;
        }
        // from the path's start the first twelve cells (0 to 11) are clear
        assertEquals(-1, RunKeepAhead.stale(pack, xs, ys, zs, 0));
        // from the cell the splice jumps to (9), cells 9 to 20: 22 is the first within three of the pack, out of the window
        assertEquals(-1, RunKeepAhead.stale(pack, xs, ys, zs, 9));
        // from cell 14 the window reaches 22
        assertEquals(22, RunKeepAhead.stale(pack, xs, ys, zs, 14));
        // a start past the end checks nothing
        assertEquals(-1, RunKeepAhead.stale(pack, xs, ys, zs, 50));
    }

    // ---- run_pack_no_back

    private static final java.util.List<double[]> PIGLINS = java.util.List.of(new double[]{0.5, 64, 20.5}, new double[]{0.5, 64, 22.5},
            new double[]{0.5, 64, 24.5});

    @Test
    public void aPackThatHasNotStruckIsChasersToo() {
        RunKeepAhead.Chase chase = RunKeepAhead.withPack(null, PIGLINS, 0.5, 64, 29.5);
        assertEquals(3, chase.size());
        assertEquals(5, chase.nearest(), 1e-9);
        assertTrue(chase.pack());
        // no pack: as it was
        assertEquals(CHASE, RunKeepAhead.withPack(CHASE, java.util.List.of(), 0.5, 64, 29.5));
        assertFalse(CHASE.pack());
    }

    @Test
    public void oneThatHasStruckCountsOnce() {
        RunKeepAhead.Chase chase = RunKeepAhead.withPack(CHASE, PIGLINS, 0.5, 64, 29.5);
        // 20.5 and 22.5 are in both, 21.5 only among the foes
        assertEquals(4, chase.size());
    }

    @Test
    public void theRunsGoalLooksFartherPastThePack() {
        // 19 past the nearest of the crowd at z 22.5, 41 from the origin
        assertTrue(run(CHASE).isInGoal(0, 64, 41));
        RunKeepAhead.Chase pack = RunKeepAhead.withPack(CHASE, PIGLINS, 0.5, 64, 29.5);
        assertFalse(run(pack).isInGoal(0, 64, 41));
        assertTrue(run(pack).isInGoal(0, 64, 47));
        assertTrue(run(pack).heuristic(0, 64, 41) > 0);
    }

    @Test
    public void onlyAPackPaysForTheBlowsForecast() {
        assertEquals(0, RunKeepAhead.meleeHp(null, 0), 0);
        assertEquals(0, RunKeepAhead.meleeHp(CHASE, 0), 0);
        assertEquals(RunKeepAhead.PACK_HP, RunKeepAhead.meleeHp(RunKeepAhead.withPack(CHASE, PIGLINS, 0.5, 64, 29.5), 0), 0);
    }
}
