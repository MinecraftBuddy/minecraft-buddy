package adris.altoclef.tasks.resources;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** When the flint task changes between mining the gravel near and putting one down ({@link CollectFlintTask#change}). */
public class CollectFlintTaskTest {

    @Test
    public void theGravelJustPutDownIsMinedAtOnce() {
        assertTrue(CollectFlintTask.change(true, false, 4, true));
    }

    @Test
    public void aFlickerOfTheCheckWaitsOutTheHold() {
        assertFalse(CollectFlintTask.change(true, false, 4, false));
        assertFalse(CollectFlintTask.change(false, true, 99, false));
        assertTrue(CollectFlintTask.change(false, true, 100, false));
    }

    @Test
    public void aPlacedBlockNeverEndsTheMiningEarly() {
        assertFalse(CollectFlintTask.change(false, true, 4, true));
    }

    @Test
    public void nothingChangesWhileTheChoiceStands() {
        assertFalse(CollectFlintTask.change(true, true, 500, true));
        assertFalse(CollectFlintTask.change(false, false, 500, false));
    }
}
