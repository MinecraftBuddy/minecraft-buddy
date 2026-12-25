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

    @Test
    public void theClockRunsOnThroughAnInterruption() {
        var c = new CollectLightGrayDyeTask.SearchClock();
        for (int i = 0; i < 100; i++) c.tick(1000 + i, 4, 10, 10);
        // a fight of twenty seconds, twenty blocks off: on from where it was
        assertEquals(101, c.tick(1500, 4, 30, 10));
        // another count, a long break, a respawn far off, a done order: anew
        assertEquals(1, c.tick(1501, 8, 30, 10));
        c.tick(1502, 8, 30, 10);
        assertEquals(1, c.tick(1502 + CollectLightGrayDyeTask.SearchClock.GAP + 1, 8, 30, 10));
        c.tick(9000, 8, 30, 10);
        assertEquals(1, c.tick(9001, 8, 300, 10));
        c.reset();
        org.junit.Assert.assertFalse(c.running());
        assertEquals(1, c.tick(9002, 8, 300, 10));
        org.junit.Assert.assertTrue(c.running());
    }
}
