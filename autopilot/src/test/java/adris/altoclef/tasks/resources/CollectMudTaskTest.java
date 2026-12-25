package adris.altoclef.tasks.resources;

import static adris.altoclef.tasks.resources.CollectMudTask.POUR_WAIT_TICKS;
import static adris.altoclef.tasks.resources.CollectMudTask.Step.*;
import static adris.altoclef.tasks.resources.CollectMudTask.step;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.TaskCatalogue;
import adris.altoclef.util.helpers.ItemFixture;
import org.junit.BeforeClass;
import org.junit.Test;

public class CollectMudTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void pourWaitBreak() {
        assertEquals(POUR, step(true, false, 0));
        // the bottle is empty and the block not yet mud: no second bottle, which would be drunk
        assertEquals(WAIT, step(true, false, POUR_WAIT_TICKS));
        assertEquals(BREAK, step(false, true, POUR_WAIT_TICKS));
        assertEquals(NONE, step(false, false, 0));
    }

    // modderplant run 14: feet at y 89 on a slope, the dirt at 91
    @Test
    public void theDirtGoesNoHigherThanTheFeet() {
        assertTrue(CollectMudTask.topInReach(89, 89));
        assertTrue(CollectMudTask.topInReach(88, 89));
        assertFalse(CollectMudTask.topInReach(90, 89));
        assertFalse(CollectMudTask.topInReach(91, 89));
        assertFalse(CollectMudTask.topInReach(86, 89));
    }

    @Test
    public void mudSnowAndWildPlants() {
        for (String id : new String[]{"mud", "packed_mud", "mud_bricks", "mud_brick_slab", "mud_brick_stairs", "mud_brick_wall", "mangrove_roots",
                "muddy_mangrove_roots", "snowball", "snow_block", "snow", "wildflowers", "pink_petals", "cactus_flower", "firefly_bush",
                "red_shrub", "sweet_berries", "bush", "short_dry_grass", "tall_dry_grass"}) {
            assertTrue(id, TaskCatalogue.taskExists(id));
        }
    }
}
