package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.BeeNest.Step;
import net.minecraft.world.level.block.Blocks;
import org.junit.Before;
import org.junit.Test;

// (nest_known) the nest an order of honeycomb shears: kept by the scan, and what is done about it in which order
public class BeeNestTest {

    @Before
    public void setUp() {
        ItemFixture.boot();
    }

    @Test
    public void theScanKeepsANestForAltoclefOnly() {
        assertTrue(BeeNest.kept(Blocks.BEE_NEST.defaultBlockState(), true));
        assertFalse(BeeNest.kept(Blocks.BEE_NEST.defaultBlockState(), false));
        // a hive is somebody's
        assertFalse(BeeNest.kept(Blocks.BEEHIVE.defaultBlockState(), true));
        assertFalse(BeeNest.kept(Blocks.OAK_LOG.defaultBlockState(), true));
    }

    // a nest in view, peacefully: campfire, shears, honey, in that order
    @Test
    public void inView() {
        assertEquals(Step.GET_FIRE, BeeNest.step(true, true, true, false, false, false, 0, true));
        assertEquals(Step.PLACE_FIRE, BeeNest.step(true, true, true, false, true, false, 5, true));
        assertEquals(Step.GET_SHEARS, BeeNest.step(true, true, true, true, false, false, 5, true));
        assertEquals(Step.WAIT, BeeNest.step(true, true, true, true, false, true, 4, true));
        assertEquals(Step.GO, BeeNest.step(true, true, true, true, false, true, 4, false));
        assertEquals(Step.SHEAR, BeeNest.step(true, true, true, true, false, true, 5, false));
    }

    // out of view every block reads as air: the nest is not forgotten and its honey not read, the buddy goes back to it
    @Test
    public void outOfView() {
        assertEquals(Step.GET_SHEARS, BeeNest.step(false, false, true, true, false, false, 0, false));
        assertEquals(Step.GO, BeeNest.step(false, false, true, true, false, true, 0, false));
        assertEquals(Step.GO, BeeNest.step(false, false, true, false, true, true, 0, false));
    }

    @Test
    public void aNestThatIsGoneIsForgotten() {
        assertEquals(Step.FORGET, BeeNest.step(true, false, true, true, false, true, 0, true));
    }

    @Test
    public void withoutACampfireWanted() {
        assertEquals(Step.SHEAR, BeeNest.step(true, true, false, false, false, true, 5, true));
    }
}
