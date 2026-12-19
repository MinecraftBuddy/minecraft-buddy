package adris.altoclef.tasks.construction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import net.minecraft.core.BlockPos;
import org.junit.Test;

/** Where a click left its block ({@link PlaceBlockNearbyTask#placedAt}): read from the world, so the first click, a tick before
 *  the sneak counts, is seen and no second block follows. */
public class PlaceBlockNearbyTaskTest {

    private static final BlockPos CLICKED = new BlockPos(10, 63, 10);
    private static final BlockPos TARGET = CLICKED.above();

    @Test
    public void theFirstClickIsSeenWithoutTheSneak() {
        assertEquals(TARGET, PlaceBlockNearbyTask.placedAt(TARGET::equals, TARGET, CLICKED, false, false));
    }

    @Test
    public void aBlockInTheGrassItselfIsTheCellClicked() {
        assertEquals(CLICKED, PlaceBlockNearbyTask.placedAt(CLICKED::equals, TARGET, CLICKED, false, false));
        assertEquals(CLICKED, PlaceBlockNearbyTask.placedAt(CLICKED::equals, TARGET, CLICKED, false, true));
    }

    @Test
    public void aClickThatOpenedSomethingPlacedNothing() {
        assertNull(PlaceBlockNearbyTask.placedAt(pos -> false, TARGET, CLICKED, false, false));
    }

    @Test
    public void aTableThatStoodThereAndOpenedIsNotANewOne() {
        assertNull(PlaceBlockNearbyTask.placedAt(CLICKED::equals, TARGET, CLICKED, true, false));
    }

    @Test
    public void aSneakingClickCountsBeforeTheWorldShowsIt() {
        assertEquals(TARGET, PlaceBlockNearbyTask.placedAt(pos -> false, TARGET, CLICKED, false, true));
    }
}
