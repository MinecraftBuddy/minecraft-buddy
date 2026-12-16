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

    // wide3 r24 (12 Dec): 5 planks for a boat with 6 logs in the bag, the base's chest 462 blocks back: made on the spot
    @Test
    public void aFarChestIsNoSourceForWhatTheBagMakes() {
        assertTrue(ContainerSkip.farForCraft(462.0 * 462.0, true));
        assertTrue(ContainerSkip.farForCraft(30.0 * 30.0, true));
    }

    // within CRAFT_NEAR the chest is as quick as the craft, and what the bag cannot make is still fetched from afar
    @Test
    public void aNearChestOrAnItemTheBagCannotMakeKeepsTheChest() {
        assertFalse(ContainerSkip.farForCraft(20.0 * 20.0, true));
        assertFalse(ContainerSkip.farForCraft(462.0 * 462.0, false));
    }
    // (pair_give_up_other) a pair is skipped only when both halves are; a single container as before
    @Test
    public void aPairIsSkippedOnlyWhenBothHalvesAre() {
        assertFalse(ContainerSkip.skipsPair(true, true, false));
        assertTrue(ContainerSkip.skipsPair(true, true, true));
        assertTrue(ContainerSkip.skipsPair(true, false, false));
        assertFalse(ContainerSkip.skipsPair(false, true, true));
    }

    // one give-up is enough to try the other half, for HOLD_TICKS
    @Test
    public void oneGiveUpCountsLately() {
        ContainerSkip.forget();
        assertFalse(ContainerSkip.gaveUpLately(7L, 100));
        ContainerSkip.gaveUp(7L, 100);
        assertTrue(ContainerSkip.gaveUpLately(7L, 200));
        assertFalse(ContainerSkip.skips(7L, 200, false));
        assertFalse(ContainerSkip.gaveUpLately(7L, 100 + ContainerSkip.HOLD_TICKS + 1));
        ContainerSkip.forget();
    }
}
