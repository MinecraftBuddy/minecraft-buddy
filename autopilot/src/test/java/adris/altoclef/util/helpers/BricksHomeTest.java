package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.BricksHome.Step;
import adris.altoclef.util.helpers.BricksHome.Where;
import org.junit.Test;

// (bricks_home) a nether bricks order from a base: the netherrack it needs, the blocks in view, where the smelt may run, and the
// step of the order from where the buddy is and what the bag and the base's furnaces hold
public class BricksHomeTest {

    @Test
    public void onByDefault() {
        assertTrue(BricksHome.on());
    }

    // ---- the netherrack from the count

    @Test
    public void thirtyTwoBlocksAreOneHundredTwentyEightNetherrack() {
        assertEquals(128, BricksHome.bricksNeed(32, 0));
        assertEquals(128, BricksHome.netherrackNeed(32, 0, 0, 0));
        assertEquals(128, BricksHome.netherrackShort(32, 0, 0, 0, 0));
        assertEquals(4, BricksHome.netherrackNeed(1, 0, 0, 0));
    }

    @Test
    public void blocksBricksAndTheFurnacesComeOff() {
        // 5 blocks in the bag: 27 to make, 108 bricks; 8 bricks in the bag and 20 in the base's furnaces
        assertEquals(108, BricksHome.bricksNeed(32, 5));
        assertEquals(80, BricksHome.netherrackNeed(32, 5, 8, 20));
        assertEquals(30, BricksHome.netherrackShort(32, 5, 8, 20, 50));
        // what the bag holds over the need is no shortage, nor a negative one
        assertEquals(0, BricksHome.netherrackShort(32, 5, 8, 20, 200));
        // all the blocks, or more bricks than needed: nothing
        assertEquals(0, BricksHome.bricksNeed(32, 32));
        assertEquals(0, BricksHome.bricksNeed(32, 40));
        assertEquals(0, BricksHome.netherrackNeed(32, 0, 130, 0));
        // the furnaces hold it all: none to dig
        assertEquals(0, BricksHome.netherrackNeed(32, 0, 0, 128));
    }

    // ---- in view

    @Test
    public void blocksWithinFiftySixAreInView() {
        assertTrue(BricksHome.inView(0));
        assertTrue(BricksHome.inView(56));
        assertFalse(BricksHome.inView(56.1));
        // the fortress across the lava sea
        assertFalse(BricksHome.inView(140));
    }

    // ---- where the smelt may run

    @Test
    public void theSmeltRunsInTheOverworldNearTheBedOnly() {
        assertTrue(BricksHome.smeltHere(true, 0, false, false));
        assertTrue(BricksHome.smeltHere(true, 24, false, false));
        assertFalse(BricksHome.smeltHere(true, 24.5, false, false));
        // never in the nether, however near
        assertFalse(BricksHome.smeltHere(false, 0, false, false));
        assertFalse(BricksHome.smeltHere(false, 0, true, false));
    }

    @Test
    public void aSmeltBegunGoesOnEightBlocksFarther() {
        assertTrue(BricksHome.smeltHere(true, 30, true, false));
        assertTrue(BricksHome.smeltHere(true, 32, true, false));
        assertFalse(BricksHome.smeltHere(true, 32.5, true, false));
        assertFalse(BricksHome.smeltHere(true, 30, false, false));
    }

    @Test
    public void withHoldASmeltBegunHoldsAnywhereInTheOverworld() {
        // the fuel trip to a coal ore 39 blocks from the bed: no walk home at 32, so no flip back at 24
        assertTrue(BricksHome.smeltHere(true, 39, true, true));
        assertTrue(BricksHome.smeltHere(true, 200, true, true));
        // not begun: the bed first, as before
        assertTrue(BricksHome.smeltHere(true, 24, false, true));
        assertFalse(BricksHome.smeltHere(true, 24.5, false, true));
        // never in the nether
        assertFalse(BricksHome.smeltHere(false, 0, true, true));
        assertEquals(BricksHome.SMELT_NEAR + BricksHome.SMELT_SLACK, BricksHome.furnaceReach(true), 1e-9);
        assertEquals(BricksHome.SMELT_NEAR, BricksHome.furnaceReach(false), 1e-9);
    }

    @Test
    public void withHoldTheStepStaysTheSmeltOnItsFuelTrip() {
        // 64 bricks made, the rest in the furnaces, the buddy 39 blocks out for fuel: the smelt, not the walk to the bed
        assertEquals(Step.SMELT, BricksHome.step(32, 0, 64, 0, 64, Where.OVERWORLD, 39, true, false, false, true));
        assertEquals(Step.TO_BED, BricksHome.step(32, 0, 64, 0, 64, Where.OVERWORLD, 39, true, false, false, false));
        // home from the nether, not begun: to the bed first
        assertEquals(Step.TO_BED, BricksHome.step(32, 0, 0, 128, 0, Where.OVERWORLD, 39, false, false, false, true));
    }

    // ---- the steps of an order of 32

    private static Step step(int blocks, int bricks, int rack, int inFurnaces, Where where, double bed, boolean smelting,
                             boolean inView, boolean stock) {
        return BricksHome.step(32, blocks, bricks, rack, inFurnaces, where, bed, smelting, inView, stock, false);
    }

    @Test
    public void theOrderFromTheBaseGoesThroughItsStepsInTurn() {
        double far = Double.POSITIVE_INFINITY;
        // at the bed with nothing: to the nether
        assertEquals(Step.TO_NETHER, step(0, 0, 0, 0, Where.OVERWORLD, 3, false, false, false));
        // in the nether, short: dig
        assertEquals(Step.DIG, step(0, 0, 60, 0, Where.NETHER, far, false, false, false));
        // all 128: home through the portal, with the netherrack
        assertEquals(Step.HOME, step(0, 0, 128, 0, Where.NETHER, far, false, false, false));
        // out of the portal 40 blocks from the bed: to the bed
        assertEquals(Step.TO_BED, step(0, 0, 128, 0, Where.OVERWORLD, 40, false, false, false));
        // by the bed: the smelt
        assertEquals(Step.SMELT, step(0, 0, 128, 0, Where.OVERWORLD, 3, false, false, false));
        // loaded into the furnaces, the bag empty of netherrack: still the smelt, not a trip for more
        assertEquals(Step.SMELT, step(0, 0, 0, 128, Where.OVERWORLD, 20, true, false, false));
        assertEquals(Step.SMELT, step(0, 64, 0, 64, Where.OVERWORLD, 20, true, false, false));
        // all 128 bricks: the craft; all 32 blocks: done
        assertEquals(Step.CRAFT, step(0, 128, 0, 0, Where.OVERWORLD, 3, true, false, false));
        assertEquals(Step.CRAFT, step(20, 48, 0, 0, Where.OVERWORLD, 3, false, false, false));
        assertEquals(Step.DONE, step(32, 0, 0, 0, Where.OVERWORLD, 3, false, false, false));
    }

    @Test
    public void theSmeltNeverRunsInTheNether() {
        for (int rack : new int[]{128, 200}) {
            assertEquals(Step.HOME, step(0, 0, rack, 0, Where.NETHER, 0, false, false, false));
            assertEquals(Step.HOME, step(0, 0, rack, 0, Where.NETHER, 0, true, false, false));
        }
        // the end: home as well, or to the nether when short
        assertEquals(Step.HOME, step(0, 0, 128, 0, Where.OTHER, Double.POSITIVE_INFINITY, false, false, false));
        assertEquals(Step.TO_NETHER, step(0, 0, 0, 0, Where.OTHER, Double.POSITIVE_INFINITY, false, false, false));
    }

    @Test
    public void aSmeltBegunHoldsAtTheEdgeAndGivesWayFarOut() {
        assertEquals(Step.TO_BED, step(0, 0, 128, 0, Where.OVERWORLD, 28, false, false, false));
        assertEquals(Step.SMELT, step(0, 0, 128, 0, Where.OVERWORLD, 28, true, false, false));
        assertEquals(Step.TO_BED, step(0, 0, 128, 0, Where.OVERWORLD, 40, true, false, false));
    }

    @Test
    public void blocksInViewAreMinedInTheNetherOnly() {
        assertEquals(Step.MINE_BLOCKS, step(0, 0, 0, 0, Where.NETHER, Double.POSITIVE_INFINITY, false, true, false));
        // with the netherrack in the bag too: the blocks in view first, as the order always did
        assertEquals(Step.MINE_BLOCKS, step(10, 0, 128, 0, Where.NETHER, Double.POSITIVE_INFINITY, false, true, false));
        // in the overworld a nether brick block is somebody's build
        assertEquals(Step.TO_NETHER, step(0, 0, 0, 0, Where.OVERWORLD, 3, false, true, false));
        assertEquals(Step.SMELT, step(0, 0, 128, 0, Where.OVERWORLD, 3, false, true, false));
        // the bricks for the rest beat the blocks in view: the craft is at once
        assertEquals(Step.CRAFT, step(0, 128, 0, 0, Where.NETHER, Double.POSITIVE_INFINITY, false, true, false));
    }

    @Test
    public void theBaseChestsComeBeforeTheNether() {
        assertEquals(Step.STOCK, step(0, 0, 0, 0, Where.OVERWORLD, 3, false, false, true));
        assertEquals(Step.STOCK, step(0, 0, 0, 0, Where.OVERWORLD, 60, false, false, true));
        // in the nether the chests at home are not walked to
        assertEquals(Step.DIG, step(0, 0, 0, 0, Where.NETHER, Double.POSITIVE_INFINITY, false, false, true));
        // nothing short: no take
        assertEquals(Step.SMELT, step(0, 0, 128, 0, Where.OVERWORLD, 3, false, false, true));
    }

    @Test
    public void whereFollowsTheDimension() {
        assertEquals(Where.OVERWORLD, BricksHome.where(true, false));
        assertEquals(Where.NETHER, BricksHome.where(false, true));
        assertEquals(Where.OTHER, BricksHome.where(false, false));
    }
}
