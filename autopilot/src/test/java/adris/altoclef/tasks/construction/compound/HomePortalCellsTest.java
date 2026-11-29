package adris.altoclef.tasks.construction.compound;

import adris.altoclef.util.helpers.HomePortal;
import adris.altoclef.util.helpers.ItemFixture;
import java.util.ArrayList;
import java.util.List;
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
}
