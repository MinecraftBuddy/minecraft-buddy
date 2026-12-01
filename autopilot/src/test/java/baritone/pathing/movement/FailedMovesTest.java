/*
 * This file is part of Soprano.
 *
 * Soprano is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Soprano is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Soprano.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.pathing.movement;

import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.Tuning;
import baritone.api.utils.BetterBlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class FailedMovesTest {

    private static final BetterBlockPos SRC = new BetterBlockPos(-2, 74, -6);
    private static final BetterBlockPos DEST = new BetterBlockPos(-3, 74, -6);
    private static final BetterBlockPos OTHER = new BetterBlockPos(-2, 74, -5);
    private static final Object OVERWORLD = new Object();
    private static final Object NETHER = new Object();

    @BeforeClass
    public static void boot() {
        ItemFixture.boot(); // climbable asks real blocks
    }

    private static double penalty(FailedMoves.Snapshot s, BetterBlockPos from, BetterBlockPos to) {
        return s.penalty(from.x, from.y, from.z, to.x, to.y, to.z);
    }

    @Test
    public void nothingRecordedCostsNothing() {
        FailedMoves fails = new FailedMoves();
        FailedMoves.Snapshot s = fails.snapshot(OVERWORLD, 0);
        assertSame(FailedMoves.Snapshot.NONE, s);
        assertEquals(0, penalty(s, SRC, DEST), 0);
    }

    @Test
    public void failingAgainCostsMoreEachTime() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        assertEquals(FailedMoves.FIRST, penalty(fails.snapshot(OVERWORLD, 0), SRC, DEST), 0);
        fails.record(SRC, DEST, OVERWORLD, 100);
        assertEquals(FailedMoves.SECOND, penalty(fails.snapshot(OVERWORLD, 100), SRC, DEST), 0);
        fails.record(SRC, DEST, OVERWORLD, 200);
        assertEquals(FailedMoves.THIRD, penalty(fails.snapshot(OVERWORLD, 200), SRC, DEST), 0);
        // and it stops climbing there, it's a penalty not a wall
        fails.record(SRC, DEST, OVERWORLD, 300);
        assertEquals(FailedMoves.THIRD, penalty(fails.snapshot(OVERWORLD, 300), SRC, DEST), 0);
    }

    @Test
    public void thirtySecondsAfterTheLastFailureItsForgotten() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, DEST, OVERWORLD, 20_000);
        assertEquals(FailedMoves.SECOND, penalty(fails.snapshot(OVERWORLD, 49_999), SRC, DEST), 0);
        assertSame(FailedMoves.Snapshot.NONE, fails.snapshot(OVERWORLD, 50_000));
        // a fresh failure after that is a first failure again
        fails.record(SRC, DEST, OVERWORLD, 60_000);
        assertEquals(FailedMoves.FIRST, penalty(fails.snapshot(OVERWORLD, 60_000), SRC, DEST), 0);
    }

    @Test
    public void anExpiredEntryNobodySnapshottedStillStartsOver() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, DEST, OVERWORLD, 40_000);
        assertEquals(FailedMoves.FIRST, penalty(fails.snapshot(OVERWORLD, 40_000), SRC, DEST), 0);
    }

    @Test
    public void onlyThatMoveAndOnlyThatWay() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        FailedMoves.Snapshot s = fails.snapshot(OVERWORLD, 0);
        assertEquals(0, penalty(s, SRC, OTHER), 0);
        assertEquals(0, penalty(s, DEST, SRC), 0);
        assertEquals(0, penalty(s, SRC.above(), DEST.above()), 0);
    }

    @Test
    public void eachMoveCountsOnItsOwn() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, OTHER, OVERWORLD, 0);
        FailedMoves.Snapshot s = fails.snapshot(OVERWORLD, 0);
        assertEquals(FailedMoves.SECOND, penalty(s, SRC, DEST), 0);
        assertEquals(FailedMoves.FIRST, penalty(s, SRC, OTHER), 0);
    }

    @Test
    public void changingDimensionForgetsEverything() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        assertSame(FailedMoves.Snapshot.NONE, fails.snapshot(NETHER, 0));
        assertSame(FailedMoves.Snapshot.NONE, fails.snapshot(OVERWORLD, 0));
    }

    @Test
    public void aSnapshotDoesntChangeUnderTheSearch() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        FailedMoves.Snapshot before = fails.snapshot(OVERWORLD, 0);
        fails.record(SRC, DEST, OVERWORLD, 0);
        assertEquals(FailedMoves.FIRST, penalty(before, SRC, DEST), 0);
    }

    // a timed out climb is sway on the rungs, PathExecutor doesn't hold it against the edge
    @Test
    public void everythingYouClimbCounts() {
        assertTrue(FailedMoves.climbable(Blocks.LADDER));
        assertTrue(FailedMoves.climbable(Blocks.VINE));
        assertTrue(FailedMoves.climbable(Blocks.SCAFFOLDING));
        assertTrue(FailedMoves.climbable(Blocks.TWISTING_VINES_PLANT));
        assertTrue(FailedMoves.climbable(Blocks.CAVE_VINES));
        assertFalse(FailedMoves.climbable(Blocks.AIR));
        assertFalse(FailedMoves.climbable(Blocks.STONE));
        assertFalse(FailedMoves.climbable(Blocks.OAK_STAIRS));
    }

    // the timeout is the only failure a climb gets let off for
    @Test
    public void onlyATimedOutClimbIsForgiven() {
        assertTrue(FailedMoves.forgives(true, true));
        assertFalse(FailedMoves.forgives(false, true));
        assertFalse(FailedMoves.forgives(true, false));
        assertFalse(FailedMoves.forgives(false, false));
    }

    // (climb_timeout_cap) two timed out climbs out of a cell are sway, the third is the cell: an ascend from a twisting vine
    // that never saw a face to place on timed out 78 times in 20 minutes, every one let off
    @Test
    public void aCellIsLetOffTwiceThenNoMore() {
        FailedMoves fails = new FailedMoves();
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 0));
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 7_000));
        assertFalse(fails.forgiveClimb(SRC, OVERWORLD, 14_000));
        assertFalse(fails.forgiveClimb(SRC, OVERWORLD, 21_000));
        assertEquals(2, FailedMoves.CLIMB_FORGIVEN);
        // a fix, so on in the code
        assertEquals(1.0, Tuning.DEFAULTS.get("climb_timeout_cap"), 0);
    }

    // the log's loop took turns between two ascends out of the one cell: the count is the cell's, not the edge's
    @Test
    public void theCountIsTheCellsWhicheverWayOut() {
        FailedMoves fails = new FailedMoves();
        // the dest plays no part: the caller says which cell it climbed out of
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 0));
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 7_000));
        assertFalse(fails.forgiveClimb(SRC, OVERWORLD, 16_000));
        // another rung is sway of its own
        assertTrue(fails.forgiveClimb(SRC.above(), OVERWORLD, 16_000));
        assertTrue(fails.forgiveClimb(OTHER, OVERWORLD, 16_000));
    }

    // a ladder wobbled on now and then is let off again: 30 s after the cell's last timed out climb it starts over
    @Test
    public void thirtySecondsAfterTheCellsLastClimbItsLetOffAgain() {
        FailedMoves fails = new FailedMoves();
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 0));
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 20_000));
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 50_000));
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, 60_000));
        assertFalse(fails.forgiveClimb(SRC, OVERWORLD, 70_000));
    }

    // a cell that keeps timing out stays refused: each refusal keeps it warm, as the loop did every 16 s
    @Test
    public void aRefusedCellStaysRefusedWhileItKeepsFailing() {
        FailedMoves fails = new FailedMoves();
        fails.forgiveClimb(SRC, OVERWORLD, 0);
        fails.forgiveClimb(SRC, OVERWORLD, 16_000);
        long t = 32_000;
        for (int i = 0; i < 10; i++, t += 16_000) {
            assertFalse(fails.forgiveClimb(SRC, OVERWORLD, t));
        }
        assertTrue(fails.forgiveClimb(SRC, OVERWORLD, t + FailedMoves.MEMORY_MS));
    }

    @Test
    public void changingDimensionForgetsTheClimbsToo() {
        FailedMoves fails = new FailedMoves();
        fails.forgiveClimb(SRC, OVERWORLD, 0);
        fails.forgiveClimb(SRC, OVERWORLD, 0);
        assertTrue(fails.forgiveClimb(SRC, NETHER, 0));
        assertTrue(fails.forgiveClimb(SRC, NETHER, 0));
        assertFalse(fails.forgiveClimb(SRC, NETHER, 0));
    }

    // past its let off a climb counts as a third failure at once: the next path goes round it
    @Test
    public void aStalledClimbCountsAsAThirdFailure() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0, FailedMoves.CLIMB_STALL_COUNT);
        assertEquals(FailedMoves.THIRD, penalty(fails.snapshot(OVERWORLD, 0), SRC, DEST), 0);
        // an edge already failing goes there too, never lower
        fails.record(SRC, OTHER, OVERWORLD, 0);
        fails.record(SRC, OTHER, OVERWORLD, 0, FailedMoves.CLIMB_STALL_COUNT);
        assertEquals(FailedMoves.THIRD, penalty(fails.snapshot(OVERWORLD, 0), SRC, OTHER), 0);
        fails.record(SRC, DEST, OVERWORLD, 100);
        assertEquals(FailedMoves.THIRD, penalty(fails.snapshot(OVERWORLD, 100), SRC, DEST), 0);
        // and it is still a penalty with the memory's 30 s, not a wall
        assertSame(FailedMoves.Snapshot.NONE, fails.snapshot(OVERWORLD, 100 + FailedMoves.MEMORY_MS));
    }

    // the plain record is the old one: a first failure costs FIRST
    @Test
    public void aPlainRecordStillStartsAtTheFirst() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0, 1);
        assertEquals(FailedMoves.FIRST, penalty(fails.snapshot(OVERWORLD, 0), SRC, DEST), 0);
    }

    @Test
    public void aFailingCellKeepsAllItsExitsWarm() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, OTHER, OVERWORLD, 20_000);
        // DEST was due to expire at 30s, but its sibling failing at 20s keeps it (and its count) alive
        assertEquals(FailedMoves.FIRST, penalty(fails.snapshot(OVERWORLD, 40_000), SRC, DEST), 0);
        assertEquals(2, fails.exitsFrom(SRC, OVERWORLD, 40_000));
        fails.record(SRC, DEST, OVERWORLD, 45_000);
        assertEquals(FailedMoves.SECOND, penalty(fails.snapshot(OVERWORLD, 45_000), SRC, DEST), 0);
    }

    @Test
    public void anExpiredSiblingStaysDead() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(SRC, OTHER, OVERWORLD, 40_000);
        assertEquals(0, penalty(fails.snapshot(OVERWORLD, 40_000), SRC, DEST), 0);
        assertEquals(1, fails.exitsFrom(SRC, OVERWORLD, 40_000));
    }

    @Test
    public void exitsAreCountedPerCell() {
        FailedMoves fails = new FailedMoves();
        fails.record(SRC, DEST, OVERWORLD, 0);
        fails.record(DEST, SRC, OVERWORLD, 0);
        assertEquals(1, fails.exitsFrom(SRC, OVERWORLD, 0));
        assertEquals(0, fails.exitsFrom(SRC, NETHER, 0));
    }
}
