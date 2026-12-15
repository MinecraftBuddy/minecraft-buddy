package adris.altoclef.tasks.construction.compound;

import adris.altoclef.util.helpers.HomePortal;
import adris.altoclef.util.helpers.ItemFixture;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (base_portal_cast) the site at home is read for the cells the frame tasks build in: the same frame, and every cell the cast
// stands in or clears inside the space the site keeps clear
public class HomePortalCellsTest {
    private static final BlockPos O = new BlockPos(40, 70, -12);

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void theSitesFrameIsTheFrameTasksFrameInTheirOrder() {
        List<BlockPos> obsidianTask = new ArrayList<>();
        for (var f : ConstructNetherPortalObsidianTask.PORTAL_FRAME) obsidianTask.add(O.offset(f));
        assertEquals(obsidianTask, HomePortal.frame(O));
        // the cast's frame cells lead its stray cells, in its own order
        assertEquals(HomePortal.frame(O), ConstructNetherPortalBucketTask.strayCells(O).subList(0, HomePortal.FRAME));
    }

    // the cast at home puts the bag's obsidian into the frame's first six cells: its two sides, each column bottom up
    @Test
    public void theSideCellsAreTheFirstSix() {
        for (int i = 0; i < HomePortal.FRAME; i++) {
            BlockPos c = HomePortal.frame(O).get(i);
            boolean side = c.getZ() == O.getZ() - 1 || c.getZ() == O.getZ() + 2;
            assertEquals(c.toShortString(), side, ConstructNetherPortalBucketTask.sideCell(i));
        }
    }

    // a block nobody may break in any cell the cast stands in or clears rules the site out: the site's space holds them all
    @Test
    public void everyCellTheCastStandsInIsInTheSitesSpace() {
        for (BlockPos cell : ConstructNetherPortalBucketTask.aroundCells(O)) {
            HomePortal.Grid g = (x, y, z) -> x == cell.getX() && y == cell.getY() && z == cell.getZ() ? HomePortal.Cell.HARD
                    : y < O.getY() ? HomePortal.Cell.FIRM : HomePortal.Cell.OPEN;
            assertEquals(cell.toShortString(), -1, HomePortal.dig(g, O));
        }
        HomePortal.Grid flat = (x, y, z) -> y < O.getY() ? HomePortal.Cell.FIRM : HomePortal.Cell.OPEN;
        assertEquals(0, HomePortal.dig(flat, O));
    }

    // lava or water anywhere in the cast's portalable region (with its buffer) rules the site out
    @Test
    public void wetInTheCastsRegionIsNoSite() {
        for (BlockPos cell : List.of(O.offset(-2, -1, -3), O.offset(3, 5, 4), O.offset(2, 0, 0), O.offset(0, 4, -3))) {
            HomePortal.Grid g = (x, y, z) -> x == cell.getX() && y == cell.getY() && z == cell.getZ() ? HomePortal.Cell.WET
                    : y < O.getY() ? HomePortal.Cell.FIRM : HomePortal.Cell.OPEN;
            assertEquals(cell.toShortString(), -1, HomePortal.dig(g, O));
        }
        HomePortal.Grid past = (x, y, z) -> x == O.getX() + 4 && y == O.getY() && z == O.getZ() ? HomePortal.Cell.WET
                : y < O.getY() ? HomePortal.Cell.FIRM : HomePortal.Cell.OPEN;
        assertFalse(HomePortal.dig(past, O) < 0);
        assertTrue(HomePortal.dig(past, O) == 0);
    }

    // what is left after the sides goes into the two bottom cells, in the floor; only the top two are always cast
    @Test
    public void theBottomCellsAreTheLastTwo() {
        for (int i = 0; i < HomePortal.FRAME; i++) {
            BlockPos c = HomePortal.frame(O).get(i);
            assertEquals(c.toShortString(), c.getY() == O.getY() - 1, ConstructNetherPortalBucketTask.bottomCell(i));
            assertFalse(ConstructNetherPortalBucketTask.sideCell(i) && ConstructNetherPortalBucketTask.bottomCell(i));
        }
    }

    // ---------- the cast at home keeps its site: the stands ----------

    // no stand in a frame cell to come (the cell being cast among them), the water cell over the cell being cast, or the
    // portal's inner space; the stands a cell failed from too
    @Test
    public void noStandInTheFrameToComeTheWaterCellOrThePortalsSpace() {
        Set<BlockPos> none = Set.of();
        for (BlockPos casting : HomePortal.frame(O)) {
            Set<BlockPos> out = ConstructNetherPortalBucketTask.keepOut(O, casting, c -> false, none);
            assertTrue(casting.toShortString(), out.contains(casting));
            assertTrue(casting.toShortString(), out.contains(casting.above()));
            for (BlockPos f : HomePortal.frame(O)) assertTrue(f.toShortString(), out.contains(f));
            for (int y = 0; y <= 2; y++) {
                for (int z = 0; z <= 1; z++) assertTrue(out.contains(O.offset(0, y, z)));
            }
            // the rows in front and behind are stood in (the bottom cells' own stands are there)
            assertFalse(out.contains(O.offset(-1, 0, 0)));
            assertFalse(out.contains(O.offset(1, 1, 1)));
        }
        // a frame cell cast already is solid, no stand rule needed for it
        BlockPos done = O.offset(0, 0, -1);
        assertFalse(ConstructNetherPortalBucketTask.keepOut(O, O.offset(0, 1, -1), done::equals, none).contains(done));
        // a stand that failed is left out from then on
        BlockPos bad = O.offset(-2, 1, 2);
        assertTrue(ConstructNetherPortalBucketTask.keepOut(O, O.offset(0, 1, 2), c -> false, Set.of(bad)).contains(bad));
    }

    // the cast's own stand for every cell (the ledge it pours from) is never kept out, whatever is cast already
    @Test
    public void theCastsOwnStandIsNeverKeptOut() {
        List<BlockPos> frame = HomePortal.frame(O);
        for (int done = 0; done < frame.size(); done++) {
            Set<BlockPos> cast = new HashSet<>(frame.subList(0, done));
            BlockPos casting = frame.get(done);
            Set<BlockPos> out = ConstructNetherPortalBucketTask.keepOut(O, casting, cast::contains, Set.of());
            BlockPos stand = ConstructNetherPortalBucketTask.castStand(casting);
            assertEquals(casting.offset(-1, 1, 0), stand);
            assertFalse(casting.toShortString(), out.contains(stand));
            assertFalse(casting.toShortString(), ConstructNetherPortalBucketTask.bodyIn(stand, out));
        }
    }

    // the smoke's case: the buddy stood in the top cell of the second column it was casting, the mould block beside it with
    // nothing to click on from there. the body is in a cell kept out, and the way out is the cast's own stand over that block
    @Test
    public void standingInTheCellBeingCastIsAStandKeptOut() {
        BlockPos casting = O.offset(0, 2, 2);
        Set<BlockPos> cast = new HashSet<>(List.of(O.offset(0, 0, -1), O.offset(0, 1, -1), O.offset(0, 2, -1), O.offset(0, 0, 2), O.offset(0, 1, 2)));
        Set<BlockPos> out = ConstructNetherPortalBucketTask.keepOut(O, casting, cast::contains, Set.of());
        assertTrue(ConstructNetherPortalBucketTask.bodyIn(casting, out));
        // the head in a cell kept out counts too (here a bottom cell to come, the feet under it)
        assertFalse(out.contains(O.offset(0, -2, 0)));
        assertTrue(ConstructNetherPortalBucketTask.bodyIn(O.offset(0, -2, 0), out));
        assertFalse(ConstructNetherPortalBucketTask.bodyIn(ConstructNetherPortalBucketTask.castStand(casting), out));
        assertEquals(O.offset(-1, 3, 2), ConstructNetherPortalBucketTask.castStand(casting));
    }

    // a stand failed is left out but for the cast's own; the site is kept till three stands failed
    @Test
    public void theSiteIsKeptTillThreeStandsFailed() {
        assertTrue(ConstructNetherPortalBucketTask.siteKept(0));
        assertTrue(ConstructNetherPortalBucketTask.siteKept(1));
        assertTrue(ConstructNetherPortalBucketTask.siteKept(ConstructNetherPortalBucketTask.SPOT_TRIES - 1));
        assertFalse(ConstructNetherPortalBucketTask.siteKept(ConstructNetherPortalBucketTask.SPOT_TRIES));
        assertEquals(3, ConstructNetherPortalBucketTask.SPOT_TRIES);
        BlockPos cell = O.offset(0, 2, 2);
        assertTrue(ConstructNetherPortalBucketTask.leaveStandOut(cell, cell));
        assertTrue(ConstructNetherPortalBucketTask.leaveStandOut(O.offset(1, 2, 2), cell));
        assertFalse(ConstructNetherPortalBucketTask.leaveStandOut(ConstructNetherPortalBucketTask.castStand(cell), cell));
    }

    // a site given up leaves its cast obsidian to mine and take along: the frame cells that hold it, nothing else
    @Test
    public void aSiteGivenUpTakesItsCastObsidianAlong() {
        List<BlockPos> frame = HomePortal.frame(O);
        Set<BlockPos> cast = new HashSet<>(frame.subList(0, 5));
        // an obsidian block beside the frame is no part of it
        cast.add(O.offset(-1, 0, 0));
        List<BlockPos> take = ConstructNetherPortalBucketTask.castObsidian(O, cast::contains);
        assertEquals(frame.subList(0, 5), take);
        assertEquals(List.of(), ConstructNetherPortalBucketTask.castObsidian(O, c -> false));
    }
}
