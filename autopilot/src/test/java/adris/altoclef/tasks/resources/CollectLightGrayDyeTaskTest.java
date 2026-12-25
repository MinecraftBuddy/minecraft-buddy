package adris.altoclef.tasks.resources;

import static adris.altoclef.tasks.resources.CollectLightGrayDyeTask.FLOWER_TICKS;
import static adris.altoclef.tasks.resources.CollectLightGrayDyeTask.Source.*;
import static adris.altoclef.tasks.resources.CollectLightGrayDyeTask.choose;
import static org.junit.Assert.assertEquals;

import adris.altoclef.util.helpers.ItemFixture;
import org.junit.BeforeClass;
import org.junit.Test;

public class CollectLightGrayDyeTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void aFlowerInTheBagOrInSightGoesFirst() {
        assertEquals(FLOWER_CRAFT, choose(1, 1, 0, false, true, FLOWER_TICKS));
        assertEquals(FLOWER, choose(4, 1, 0, true, true, FLOWER_TICKS));
        assertEquals(FLOWER, choose(1, 0, 0, false, true, FLOWER_TICKS - 1));
    }

    // nieuw6 r31: no flower in 36 minutes, squid in view
    @Test
    public void aSquidAfterFiveMinutesWithoutAFlower() {
        assertEquals(INK, choose(1, 0, 0, false, true, FLOWER_TICKS));
        assertEquals(FLOWER, choose(1, 0, 0, false, false, FLOWER_TICKS));
        // the squid out of sight once its ink is in the bag: on to the bone meal
        assertEquals(INK, choose(4, 0, 1, false, false, 0));
        assertEquals(INK, choose(3, 0, 1, true, false, 0));
    }
}
