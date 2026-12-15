package adris.altoclef.tasks.construction.compound;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// (salvage_cell_cap) a cell of a site given up that is still obsidian after 30 s is left: the 13 minutes by one block of
// realfort-portallava-mc2 run 15 (1 Dec 2026)
public class SalvageCellCapTest {
    @Test
    public void aCellMinedAtForThirtySecondsIsLeft() {
        assertFalse(ConstructNetherPortalBucketTask.salvageCellStuck(true, 0));
        assertFalse(ConstructNetherPortalBucketTask.salvageCellStuck(true, ConstructNetherPortalBucketTask.SALVAGE_CELL_TICKS - 1));
        assertTrue(ConstructNetherPortalBucketTask.salvageCellStuck(true, ConstructNetherPortalBucketTask.SALVAGE_CELL_TICKS));
        assertTrue(ConstructNetherPortalBucketTask.salvageCellStuck(true, 13 * 60 * 20));
    }

    @Test
    public void switchedOffNoCellIsEverLeft() {
        assertFalse(ConstructNetherPortalBucketTask.salvageCellStuck(false, 13 * 60 * 20));
    }
}
