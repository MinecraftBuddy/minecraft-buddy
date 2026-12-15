package adris.altoclef.tasks.movement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

// the entry goal is a GoalBlock, so only a cell the feet can be in is a real target
public class EnterNetherPortalTaskTest {

    // 2 wide, 3 tall interior at x 0..1, y 64..66
    private static Set<BlockPos> interior() {
        Set<BlockPos> cells = new HashSet<>();
        for (int x = 0; x <= 1; x++) {
            for (int y = 64; y <= 66; y++) {
                cells.add(new BlockPos(x, y, 0));
            }
        }
        return cells;
    }

    @Test
    public void bottomRowIsAFeetCell() {
        Predicate<BlockPos> portal = interior()::contains;
        assertTrue(EnterNetherPortalTask.isFeetCell(new BlockPos(0, 64, 0), portal));
        assertTrue(EnterNetherPortalTask.isFeetCell(new BlockPos(1, 64, 0), portal));
    }

    @Test
    public void everythingAboveTheBottomRowIsNot() {
        Predicate<BlockPos> portal = interior()::contains;
        for (int x = 0; x <= 1; x++) {
            assertFalse(EnterNetherPortalTask.isFeetCell(new BlockPos(x, 65, 0), portal));
            assertFalse(EnterNetherPortalTask.isFeetCell(new BlockPos(x, 66, 0), portal));
        }
    }

    @Test
    public void aLonePortalBlockOnTheGroundCountsAsFeet() {
        // a one cell tall bit of portal (half broken frame) still has to be walkable into
        Predicate<BlockPos> portal = new BlockPos(5, 70, 5)::equals;
        assertTrue(EnterNetherPortalTask.isFeetCell(new BlockPos(5, 70, 5), portal));
    }

    @Test
    public void theMiddleAndTopCellsWalkDownToTheBottom() {
        Predicate<BlockPos> portal = interior()::contains;
        for (int x = 0; x <= 1; x++) {
            assertEquals(new BlockPos(x, 64, 0), EnterNetherPortalTask.feetCell(new BlockPos(x, 65, 0), portal));
            assertEquals(new BlockPos(x, 64, 0), EnterNetherPortalTask.feetCell(new BlockPos(x, 66, 0), portal));
            assertEquals(new BlockPos(x, 64, 0), EnterNetherPortalTask.feetCell(new BlockPos(x, 64, 0), portal));
        }
    }

    @Test
    public void aLoneCellIsItsOwnBottom() {
        BlockPos lone = new BlockPos(5, 70, 5);
        assertEquals(lone, EnterNetherPortalTask.feetCell(lone, lone::equals));
    }

    @Test
    public void anEndlessColumnStopsAtTheTallestPortal() {
        BlockPos top = new BlockPos(0, 200, 0);
        // the tallest interior is 21 cells, so 21 steps down and no further
        assertEquals(top.below(21), EnterNetherPortalTask.feetCell(top, p -> true));
    }

    // what standablePortal says about a live portal cell, for pickUsable. a cell that's not portal stands in for a stale
    // tracker entry: `stale` says whether it would still pass on solid ground
    private static Predicate<BlockPos> standable(Predicate<BlockPos> portal, Set<BlockPos> stale) {
        return p -> portal.test(p) ? EnterNetherPortalTask.isFeetCell(p, portal) : stale.contains(p);
    }

    @Test
    public void aTrackedMiddleCellPicksTheBottomOne() {
        Predicate<BlockPos> portal = interior()::contains;
        Optional<BlockPos> pick = EnterNetherPortalTask.pickUsable(List.of(new BlockPos(0, 65, 0)), portal,
                standable(portal, Set.of()), p -> false, new Vec3(0.5, 64, -3));
        assertEquals(Optional.of(new BlockPos(0, 64, 0)), pick);
    }

    @Test
    public void aStaleCellThatIsNotPortalIsNotWalkedDown() {
        Predicate<BlockPos> portal = p -> false;
        assertEquals(Optional.empty(), EnterNetherPortalTask.pickUsable(List.of(new BlockPos(0, 65, 0)), portal,
                standable(portal, Set.of()), p -> false, Vec3.ZERO));
    }

    @Test
    public void theNearestColumnWins() {
        Set<BlockPos> cells = interior();
        for (int y = 64; y <= 66; y++) {
            cells.add(new BlockPos(40, y, 0));
        }
        Predicate<BlockPos> portal = cells::contains;
        List<BlockPos> tracked = List.of(new BlockPos(0, 66, 0), new BlockPos(40, 65, 0));
        assertEquals(Optional.of(new BlockPos(40, 64, 0)), EnterNetherPortalTask.pickUsable(tracked, portal,
                standable(portal, Set.of()), p -> false, new Vec3(38, 64, 0)));
        assertEquals(Optional.of(new BlockPos(0, 64, 0)), EnterNetherPortalTask.pickUsable(tracked, portal,
                standable(portal, Set.of()), p -> false, new Vec3(2, 64, 0)));
    }

    @Test
    public void aBannedBottomIsSkippedSoWeBuildInstead() {
        Predicate<BlockPos> portal = interior()::contains;
        List<BlockPos> tracked = List.of(new BlockPos(0, 65, 0), new BlockPos(1, 66, 0));
        // one bottom banned: the other one
        assertEquals(Optional.of(new BlockPos(1, 64, 0)), EnterNetherPortalTask.pickUsable(tracked, portal,
                standable(portal, Set.of()), new BlockPos(0, 64, 0)::equals, new Vec3(0.5, 64, -3)));
        // both banned: nothing, and the enter task goes and builds
        Set<BlockPos> banned = Set.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0));
        assertEquals(Optional.empty(), EnterNetherPortalTask.pickUsable(tracked, portal,
                standable(portal, Set.of()), banned::contains, new Vec3(0.5, 64, -3)));
    }

    @Test
    public void aCellThatStandsAsItIsIsTakenAsItIs() {
        // an unloaded chunk is "assume fine" in standablePortal, so it never gets walked down
        BlockPos far = new BlockPos(500, 70, 500);
        Predicate<BlockPos> portal = p -> false;
        assertEquals(Optional.of(far), EnterNetherPortalTask.pickUsable(List.of(far), portal,
                standable(portal, Set.of(far)), p -> false, Vec3.ZERO));
    }

    @Test
    public void feetOnTheFrameTopCountAsOnTheFrame() {
        // frame top obsidian is y 67 for a bottom cell at 64, so feet stand at 68
        BlockPos bottom = new BlockPos(0, 64, 0);
        assertTrue(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 68, -0.5), bottom));
        assertTrue(EnterNetherPortalTask.onTopOfFrame(new Vec3(1.5, 68, 0.5), bottom));
    }

    @Test
    public void groundNextToThePortalIsNotTheFrame() {
        BlockPos bottom = new BlockPos(0, 64, 0);
        assertFalse(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 64, -2.5), bottom));
        assertFalse(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 66, -1.5), bottom));
    }

    @Test
    public void aHillFarFromThePortalIsNotTheFrame() {
        assertFalse(EnterNetherPortalTask.onTopOfFrame(new Vec3(12.5, 70, 0.5), new BlockPos(0, 64, 0)));
    }

    @Test
    public void theEdgesOfTheFrameTest() {
        BlockPos bottom = new BlockPos(0, 64, 0);
        // one block under the frame top is a 3 drop, which baritone does by itself
        assertFalse(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 67, 0.5), bottom));
        assertTrue(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 68, 0.5), bottom));
        assertTrue(EnterNetherPortalTask.onTopOfFrame(new Vec3(3.9, 68, 0.5), bottom));
        assertFalse(EnterNetherPortalTask.onTopOfFrame(new Vec3(4.2, 68, 0.5), bottom));
    }

    // (exit_own_portal) the caller's goodPortal is asked of a live cell and of one in an unloaded chunk too, not only of a stale
    // one on loaded ground
    @Test
    public void goodPortalIsAskedOfEveryKindOfCell() {
        Predicate<BlockPos> notWanted = p -> false;
        BlockPos c = new BlockPos(0, 64, 0);
        assertTrue(EnterNetherPortalTask.standableCell(true, true, true, false, notWanted, c, false));
        assertFalse(EnterNetherPortalTask.standableCell(true, true, true, false, notWanted, c, true));
        assertTrue(EnterNetherPortalTask.standableCell(false, false, false, false, notWanted, c, false));
        assertFalse(EnterNetherPortalTask.standableCell(false, false, false, false, notWanted, c, true));
        assertFalse(EnterNetherPortalTask.standableCell(false, false, true, true, notWanted, c, false));
        // a live cell above the bottom of its column is none, wanted or not
        assertFalse(EnterNetherPortalTask.standableCell(true, false, true, false, p -> true, c, true));
    }

    // (exit_own_portal) the near frame passed over, the far one is the pick; before, the near one was picked again
    @Test
    public void aFramePassedOverIsNotPickedAgain() {
        Set<BlockPos> cells = interior();
        for (int y = 64; y <= 66; y++) {
            cells.add(new BlockPos(40, y, 0));
        }
        Predicate<BlockPos> portal = cells::contains;
        Predicate<BlockPos> notPassed = p -> p.getX() > 20;
        List<BlockPos> tracked = List.of(new BlockPos(0, 64, 0), new BlockPos(40, 65, 0));
        Predicate<BlockPos> before = p -> EnterNetherPortalTask.standableCell(portal.test(p),
                portal.test(p) && EnterNetherPortalTask.isFeetCell(p, portal), true, false, notPassed, p, false);
        Predicate<BlockPos> now = p -> EnterNetherPortalTask.standableCell(portal.test(p),
                portal.test(p) && EnterNetherPortalTask.isFeetCell(p, portal), true, false, notPassed, p, true);
        assertEquals(Optional.of(new BlockPos(0, 64, 0)), EnterNetherPortalTask.pickUsable(tracked, portal, before, p -> false, new Vec3(2, 64, 0)));
        assertEquals(Optional.of(new BlockPos(40, 64, 0)), EnterNetherPortalTask.pickUsable(tracked, portal, now, p -> false, new Vec3(2, 64, 0)));
    }

    // (look 247) 24 blocks straight above the portal on a bridge is not the frame
    @Test
    public void farAboveThePortalIsNotTheFrame() {
        BlockPos bottom = new BlockPos(0, 64, 0);
        assertTrue(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 68, 0.5), bottom));
        assertFalse(EnterNetherPortalTask.onTopOfFrame(new Vec3(0.5, 88, 0.5), bottom));
    }

    // (portal_passed_skip) a passed portal and the cells round it count as passed, others do not
    @Test
    public void aPassedPortalCoversItsOwnCells() {
        EnterNetherPortalTask.forgetPassed();
        assertFalse(EnterNetherPortalTask.passedOver(new BlockPos(10, 41, 10)));
        EnterNetherPortalTask.passedOverForTest(new BlockPos(10, 41, 10));
        assertTrue(EnterNetherPortalTask.passedOver(new BlockPos(11, 42, 10)));
        assertFalse(EnterNetherPortalTask.passedOver(new BlockPos(10, 41, 30)));
        EnterNetherPortalTask.forgetPassed();
        assertFalse(EnterNetherPortalTask.passedOver(new BlockPos(10, 41, 10)));
    }

    @Test
    public void aPassedOverLastUsedPortalIsNoWayHome() {
        // realfort-t1z run 115 (10 Dec 2026): the way home walked at the portal the exit had passed over, 97 blocks across the sea
        EnterNetherPortalTask.forgetPassed();
        assertTrue(EnterNetherPortalTask.lastUsedTaken(new BlockPos(14186, 56, 912)));
        EnterNetherPortalTask.passedOverForTest(new BlockPos(14186, 56, 912));
        assertFalse(EnterNetherPortalTask.lastUsedTaken(new BlockPos(14186, 57, 912)));
        assertTrue(EnterNetherPortalTask.lastUsedTaken(new BlockPos(14100, 60, 840)));
        EnterNetherPortalTask.forgetPassed();
    }

    // (portal_pass_clear, look 270) the trail home brought the feet 2 blocks from the passed portal: its mark goes, so the pick
    // takes it again; a passed portal further off keeps its mark
    @Test
    public void aPassedPortalIsFreeOnceTheFeetAreAtIt() {
        EnterNetherPortalTask.forgetPassed();
        BlockPos portal = new BlockPos(11473, 70, 987), other = new BlockPos(11300, 70, 900);
        EnterNetherPortalTask.passedOverForTest(portal);
        EnterNetherPortalTask.passedOverForTest(other);
        Vec3 far = new Vec3(11459.5, 70, 1037.5);
        assertFalse(EnterNetherPortalTask.clearPassedNear(far, List.of(portal.above())));
        assertTrue(EnterNetherPortalTask.passedOver(portal));
        Vec3 at = new Vec3(11473.5, 69, 986.5);
        assertTrue(EnterNetherPortalTask.clearPassedNear(at, List.of(portal, other)));
        assertFalse(EnterNetherPortalTask.passedOver(portal));
        assertTrue(EnterNetherPortalTask.passedOver(other));
        assertEquals(1, EnterNetherPortalTask.passedCount());
        EnterNetherPortalTask.passedOverForTest(portal);
        assertTrue(EnterNetherPortalTask.passedOver(portal));
        EnterNetherPortalTask.forgetPassed();
    }
}
