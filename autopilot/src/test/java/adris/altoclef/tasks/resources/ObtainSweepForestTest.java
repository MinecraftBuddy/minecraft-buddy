package adris.altoclef.tasks.resources;

import adris.altoclef.tasks.speedrun.gamer.tasks.NetherSweepPlanner.Goal;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (forest_sweep) which nether forest an order's blocks send the forest sweep to
public class ObtainSweepForestTest {
    @Test
    public void aBlockOfTheCrimsonForestOnlyNamesIt() {
        for (String id : List.of("crimson_stem", "crimson_hyphae", "crimson_nylium", "crimson_fungus", "weeping_vines",
                "weeping_vines_plant", "nether_wart_block")) {
            assertEquals(id, Goal.CRIMSON, ObtainSweep.forestFor(List.of(id)));
        }
    }

    @Test
    public void aBlockOfTheWarpedForestOnlyNamesIt() {
        for (String id : List.of("warped_stem", "warped_hyphae", "warped_nylium", "warped_fungus", "warped_roots",
                "twisting_vines", "twisting_vines_plant", "warped_wart_block")) {
            assertEquals(id, Goal.WARPED, ObtainSweep.forestFor(List.of(id)));
        }
    }

    @Test
    public void shroomlightAloneIsTheCrimsonForestsAndGoesWithAWarpedBlock() {
        assertEquals(Goal.CRIMSON, ObtainSweep.forestFor(List.of("shroomlight")));
        assertEquals(Goal.WARPED, ObtainSweep.forestFor(List.of("shroomlight", "warped_wart_block")));
        assertEquals(Goal.CRIMSON, ObtainSweep.forestFor(List.of("nether_wart_block", "shroomlight")));
    }

    @Test
    public void crimsonRootsAndOtherBlocksNameNoForest() {
        // crimson roots grow in the soul sand valley too
        assertNull(ObtainSweep.forestFor(List.of("crimson_roots")));
        assertNull(ObtainSweep.forestFor(List.of("netherrack")));
        assertNull(ObtainSweep.forestFor(List.of("nether_wart")));
        assertNull(ObtainSweep.forestFor(List.of()));
        // a block of another forest beside one with no forest still names it
        assertEquals(Goal.WARPED, ObtainSweep.forestFor(List.of("netherrack", "warped_stem")));
    }

    @Test
    public void blocksOfBothForestsNameNeither() {
        assertNull(ObtainSweep.forestFor(List.of("crimson_stem", "warped_stem")));
        assertNull(ObtainSweep.forestFor(List.of("nether_wart_block", "warped_wart_block", "shroomlight")));
    }

    @Test
    public void aNamespacedIdIsTheSameBlock() {
        assertEquals(Goal.CRIMSON, ObtainSweep.forestFor(List.of("minecraft:crimson_stem")));
        assertEquals(Goal.WARPED, ObtainSweep.forestFor(List.of("minecraft:twisting_vines")));
    }

    @Test
    public void theTwoTablesShareNothing() {
        for (String id : ObtainSweep.CRIMSON_ONLY) {
            assertFalse(id, ObtainSweep.WARPED_ONLY.contains(id));
        }
        assertFalse(ObtainSweep.CRIMSON_ONLY.contains("crimson_roots"));
        assertFalse(ObtainSweep.CRIMSON_ONLY.contains("shroomlight"));
        assertTrue(ObtainSweep.WARPED_ONLY.contains("warped_roots"));
    }
}
