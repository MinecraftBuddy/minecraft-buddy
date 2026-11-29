package adris.altoclef.util.helpers;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

// a resource task leaves a container alone once it is out of reach or its open was given up on (container_given_up_skip)
public class ContainerSkipTest {
    private static final long CHEST = 12345L, OTHER = 678L;

    @Before
    public void fresh() {
        ContainerSkip.forget();
    }

    @Test
    public void onByDefault() {
        assertTrue(ContainerSkip.on());
    }

    @Test
    public void bannedAsOutOfReachIsSkipped() {
        assertTrue(ContainerSkip.skips(CHEST, 100, true));
        assertFalse(ContainerSkip.skips(CHEST, 100, false));
    }

    @Test
    public void twoGiveUpsSkipIt() {
        ContainerSkip.gaveUp(CHEST, 100);
        assertFalse(ContainerSkip.skips(CHEST, 110, false));
        ContainerSkip.gaveUp(CHEST, 400);
        assertTrue(ContainerSkip.skips(CHEST, 410, false));
        // another container is not touched
        assertFalse(ContainerSkip.skips(OTHER, 410, false));
    }

    @Test
    public void theSkipEndsAfterItsHold() {
        ContainerSkip.gaveUp(CHEST, 100);
        ContainerSkip.gaveUp(CHEST, 200);
        assertTrue(ContainerSkip.skips(CHEST, 200 + ContainerSkip.HOLD_TICKS - 1, false));
        assertFalse(ContainerSkip.skips(CHEST, 200 + ContainerSkip.HOLD_TICKS, false));
    }

    @Test
    public void anOldGiveUpCountsNoMore() {
        ContainerSkip.gaveUp(CHEST, 100);
        // the second long after the first: it counts as the first of a new run
        ContainerSkip.gaveUp(CHEST, 100 + ContainerSkip.HOLD_TICKS + 5);
        assertFalse(ContainerSkip.skips(CHEST, 100 + ContainerSkip.HOLD_TICKS + 10, false));
    }

    @Test
    public void aClockThatWentBackCountsNot() {
        ContainerSkip.gaveUp(CHEST, 5000);
        ContainerSkip.gaveUp(CHEST, 5100);
        // another world's clock, earlier than the give-ups
        assertFalse(ContainerSkip.skips(CHEST, 50, false));
    }
}
