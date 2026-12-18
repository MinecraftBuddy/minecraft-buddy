package adris.altoclef.tasks.resources;

import adris.altoclef.util.helpers.ItemFixture;
import adris.altoclef.util.helpers.MineStick;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// a log the strip never takes on is given up, and the drops of the logs broken already never wait till they despawn
public class CollectStrippedLogTaskTest {

    @BeforeClass
    public static void boot() {
        ItemFixture.boot();
    }

    @Test
    public void aStripThatTakesIsNeverGivenUp() {
        assertFalse(CollectStrippedLogTask.logGivenUp(0, 0));
        // the first click without the server knowing of the sneak, the second strips, a lagging answer a few more
        assertFalse(CollectStrippedLogTask.logGivenUp(5, 0));
        // one wander of the click task (a stalled walk) is no verdict yet
        assertFalse(CollectStrippedLogTask.logGivenUp(CollectStrippedLogTask.STRIP_CLICKS - 1, CollectStrippedLogTask.STRIP_GIVE_UPS - 1));
    }

    @Test
    public void aLogTheClicksNeverStripIsGivenUp() {
        // the warped stem clicked 17,661 times in 30 minutes, the bark still on it
        assertTrue(CollectStrippedLogTask.logGivenUp(17661, 0));
        assertTrue(CollectStrippedLogTask.logGivenUp(CollectStrippedLogTask.STRIP_CLICKS, 0));
    }

    @Test
    public void aLogTheClickTaskKeepsGivingUpOnIsGivenUp() {
        // no way there from here, a walk that stalls: each time it came back to the same log after its wander
        assertTrue(CollectStrippedLogTask.logGivenUp(0, CollectStrippedLogTask.STRIP_GIVE_UPS));
        assertTrue(CollectStrippedLogTask.logGivenUp(0, 3));
    }

    @Test
    public void theDropsWaitAMinuteAtMost() {
        assertTrue(CollectStrippedLogTask.dropsMayWait(0));
        assertTrue(CollectStrippedLogTask.dropsMayWait(CollectStrippedLogTask.DROP_WAIT_TICKS - 1));
        assertFalse(CollectStrippedLogTask.dropsMayWait(CollectStrippedLogTask.DROP_WAIT_TICKS));
        // 30 minutes of clicking: long gone
        assertFalse(CollectStrippedLogTask.dropsMayWait(36000));
        // and the wait ends with minutes to spare before the drops go
        assertTrue(CollectStrippedLogTask.DROP_WAIT_TICKS * 3 < MineStick.DESPAWN_SOON_AGE);
    }
}
