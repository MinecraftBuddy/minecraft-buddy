package adris.altoclef.tasks.container;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import net.minecraft.core.BlockPos;
import org.junit.After;
import org.junit.Test;

public class SmeltSplitTest {
    @After
    public void forget() {
        SmeltSplit.clear();
    }

    @Test
    public void smallBatchesStayInOneFurnace() {
        assertEquals(1, SmeltSplit.wanted(0));
        assertEquals(1, SmeltSplit.wanted(3));
        assertEquals(1, SmeltSplit.wanted(5));
        assertEquals(1, SmeltSplit.wanted(15));
        assertEquals(1, SmeltSplit.loads(15, 3, 3, 64));
    }

    @Test
    public void sixteenIsTwoAndThirtySevenIsThree() {
        assertEquals(2, SmeltSplit.wanted(16));
        assertEquals(2, SmeltSplit.wanted(26));
        assertEquals(3, SmeltSplit.wanted(27));
        assertEquals(3, SmeltSplit.wanted(37));
        // never a fourth
        assertEquals(3, SmeltSplit.wanted(200));
        assertEquals(2, SmeltSplit.loads(16, 0, 0, 64));
        assertEquals(3, SmeltSplit.loads(37, 0, 0, 64));
        assertArrayEquals(new int[]{13, 12, 12}, SmeltSplit.sizes(37, 3));
        assertArrayEquals(new int[]{8, 8}, SmeltSplit.sizes(16, 2));
        assertArrayEquals(new int[]{14, 13}, SmeltSplit.sizes(27, 2));
        assertEquals("13/12/12", SmeltSplit.words(SmeltSplit.sizes(37, 3)));
    }

    // every furnace we have to make is 8 cobble the tools are not owed, short cobble is fewer loads, never a cobble trip
    @Test
    public void cobbleLimitsTheLoads() {
        assertEquals(1, SmeltSplit.loads(37, 0, 0, 7));
        assertEquals(1, SmeltSplit.loads(37, 0, 0, 8));
        assertEquals(2, SmeltSplit.loads(37, 0, 0, 16));
        assertEquals(2, SmeltSplit.loads(37, 0, 0, 23));
        assertEquals(3, SmeltSplit.loads(37, 0, 0, 24));
        // owed cobble comes off before it gets here, a negative spare is no furnace
        assertEquals(1, SmeltSplit.loads(37, 0, 0, -5));
    }

    // idle ones of ours and the bag's are free, the cobble only pays for the rest
    @Test
    public void idleFurnacesAndTheBagGoFirst() {
        assertEquals(3, SmeltSplit.loads(37, 3, 0, 0));
        assertEquals(3, SmeltSplit.loads(37, 1, 2, 0));
        assertEquals(2, SmeltSplit.loads(37, 2, 0, 0));
        assertEquals(3, SmeltSplit.loads(37, 2, 0, 8));
        assertEquals(3, SmeltSplit.loads(37, 1, 0, 16));
        assertEquals(2, SmeltSplit.loads(37, 1, 0, 15));
        // more than we want is still three
        assertEquals(3, SmeltSplit.loads(37, 5, 4, 64));
        assertEquals(2, SmeltSplit.loads(20, 5, 4, 64));
    }

    @Test
    public void theLastLoadTakesWhatIsStillOwed() {
        int[] sizes = SmeltSplit.sizes(37, 3);
        assertEquals(13, SmeltSplit.nextLoad(sizes, 0, 37, 37, false));
        assertEquals(12, SmeltSplit.nextLoad(sizes, 1, 24, 24, false));
        assertEquals(12, SmeltSplit.nextLoad(sizes, 2, 12, 12, false));
        // a visit took output early and the count drifted: the last one sweeps it up, no fourth load
        assertEquals(14, SmeltSplit.nextLoad(sizes, 2, 14, 20, false));
        // a middle one never takes more than its share, nor more than is owed
        assertEquals(12, SmeltSplit.nextLoad(sizes, 1, 30, 30, false));
        assertEquals(5, SmeltSplit.nextLoad(sizes, 1, 5, 30, false));
        // nothing owed, or every load handed out
        assertEquals(0, SmeltSplit.nextLoad(sizes, 1, 0, 30, false));
        assertEquals(0, SmeltSplit.nextLoad(sizes, 3, 9, 30, false));
    }

    // lava ate some ore: the load takes what the bag has, an empty bag is the end of the batch
    @Test
    public void aShortBagShrinksTheLoad() {
        int[] sizes = SmeltSplit.sizes(37, 3);
        assertEquals(9, SmeltSplit.nextLoad(sizes, 1, 24, 9, false));
        assertEquals(0, SmeltSplit.nextLoad(sizes, 1, 24, 0, false));
        // a load we come back to finish has half its ore in the furnace already, the bag is not the whole of it
        assertEquals(12, SmeltSplit.nextLoad(sizes, 1, 24, 4, true));
    }

    @Test
    public void theDecisionIsHeldUntilEveryLoadIsIn() {
        assertNull(SmeltSplit.held(37));
        SmeltSplit.Batch b = SmeltSplit.start(37, SmeltSplit.sizes(37, 3));
        assertSame(b, SmeltSplit.held(37));
        assertSame(b, SmeltSplit.active());
        // a different need count is a different batch
        assertNull(SmeltSplit.held(40));
        assertTrue(b.splitting());
        assertEquals(3, b.loadsLeft());
        // half loaded and cut off: the fresh load task finishes it at its size, whatever the bag still holds
        b.loadingAt(new BlockPos(1, 64, 1));
        assertEquals(13, b.nextLoad(37, 3));
        b.loaded(0);
        assertNull(b.loadingAt());
        assertEquals(2, b.loadsLeft());
        // a second word about the same load, or a late one about an older load, moves nothing
        b.loaded(0);
        assertEquals(1, b.issued());
        assertEquals(12, b.nextLoad(24, 24));
        b.loaded(1);
        b.loaded(0);
        assertEquals(2, b.issued());
        // the last load closes the batch by itself, nobody has to tick the parent after it (the planner drops the need that tick)
        b.loaded(2);
        assertTrue(b.over());
        assertEquals(0, b.loadsLeft());
        assertEquals(0, b.nextLoad(5, 5));
        assertNull(SmeltSplit.held(37));
        assertNull(SmeltSplit.active());
    }

    @Test
    public void anEndedBatchLetsGo() {
        SmeltSplit.Batch b = SmeltSplit.start(37, SmeltSplit.sizes(37, 3));
        b.loaded(0);
        b.end();
        assertTrue(b.over());
        assertEquals(0, b.loadsLeft());
        assertNull(SmeltSplit.held(37));
    }

    @Test
    public void aNewRunForgetsTheBatch() {
        SmeltSplit.start(37, SmeltSplit.sizes(37, 3));
        SmeltSplit.watchSite(() -> true);
        AsyncSmelting.clear();
        assertNull(SmeltSplit.active());
        assertFalse(SmeltSplit.atSite());
    }

    // nobody saying where we are is not "at the site": only the iron phase knows we surfaced
    @Test
    public void theSiteIsOnlyWhatTheIronPhaseSays() {
        assertFalse(SmeltSplit.atSite());
        SmeltSplit.watchSite(() -> false);
        assertFalse(SmeltSplit.atSite());
        SmeltSplit.watchSite(() -> true);
        assertTrue(SmeltSplit.atSite());
        SmeltSplit.watchSite(null);
        assertFalse(SmeltSplit.atSite());
    }

    // ---- the loads as tasks

    // 13/12/12: loads 2 and 3 have the same target and the same cap. if they were equal the task system would keep ticking the
    // finished load 2 and load 3 never ran
    @Test
    public void twoLoadsWithTheSameCapAreNotTheSameTask() {
        // (a task can't be built without a game, the equality is this rule)
        SmeltSplit.Batch b = SmeltSplit.start(37, SmeltSplit.sizes(37, 3));
        assertFalse(SmeltInFurnaceTask.DoSmeltInFurnaceTask.sameLoad(b, 1, 12, b, 2, 12));
        assertTrue(SmeltInFurnaceTask.DoSmeltInFurnaceTask.sameLoad(b, 1, 12, b, 1, 12));
        // and a split load is never the plain smelt of the same target
        assertFalse(SmeltInFurnaceTask.DoSmeltInFurnaceTask.sameLoad(b, 1, 12, null, -1, Integer.MAX_VALUE));
        assertTrue(SmeltInFurnaceTask.DoSmeltInFurnaceTask.sameLoad(null, -1, Integer.MAX_VALUE, null, -1, Integer.MAX_VALUE));
    }

    // what goes in: the target less the bag, the output slot and every OTHER furnace's job, at most one load
    @Test
    public void owedCountsEveryFurnaceOnce() {
        // 37 cooking in the one we are topping up (its slots are read, its job is left out), 40 owed: 3 more
        assertEquals(3, SmeltInFurnaceTask.DoSmeltInFurnaceTask.owed(40, 0, 0, 0, Integer.MAX_VALUE) - 37);
        // three furnaces 13/12/12, topping up the 13 one: the other two are 24 elsewhere, 3 more
        assertEquals(3, SmeltInFurnaceTask.DoSmeltInFurnaceTask.owed(40, 24, 0, 0, Integer.MAX_VALUE) - 13);
        // load 2 of 37 with 13 cooking in load 1's: 24 owed, capped at its 12
        assertEquals(12, SmeltInFurnaceTask.DoSmeltInFurnaceTask.owed(37, 13, 0, 0, 12));
        // the last load sees what is left, ingots in the bag and the output slot included
        assertEquals(9, SmeltInFurnaceTask.DoSmeltInFurnaceTask.owed(37, 25, 2, 1, 12));
        // plain alto: no jobs, no cap, the old sum
        assertEquals(30, SmeltInFurnaceTask.DoSmeltInFurnaceTask.owed(37, 0, 5, 2, Integer.MAX_VALUE));
    }

    // ---- the pin

    // load 2 is never pinned to the nearest loaded furnace (that is load 1, cooking), only to its own or the one it half loaded
    @Test
    public void aSplitLoadIsNotPinnedToTheLoadedOne() {
        String loadOne = "load 1's furnace";
        assertNull(SmeltInFurnaceTask.DoSmeltInFurnaceTask.pin(null, false, true, null, false, () -> loadOne));
        // the plain smelt still finishes a cut off load wherever it is (StationMemory.ourLoaded)
        assertEquals(loadOne, SmeltInFurnaceTask.DoSmeltInFurnaceTask.pin(null, false, false, null, false, () -> loadOne));
        // its own furnace, once it put things in, stays its own
        assertEquals("mine", SmeltInFurnaceTask.DoSmeltInFurnaceTask.pin("mine", true, true, null, false, () -> loadOne));
        // the half load an interrupted load task left is finished there
        assertEquals("half", SmeltInFurnaceTask.DoSmeltInFurnaceTask.pin(null, false, true, "half", false, () -> loadOne));
        // unless it went in after all and is cooking: busy
        assertNull(SmeltInFurnaceTask.DoSmeltInFurnaceTask.pin(null, false, true, "half", true, () -> loadOne));
    }

    // ---- the whole batch's fuel before load 1

    @Test
    public void thirtySevenInThreeNeedsSixCoalBeforeLoadOne() {
        int[] sizes = SmeltSplit.sizes(37, 3);
        // 2 + 2 + 2 coal, the 37 alone would say 5 and the third furnace would go dry
        assertEquals(48, SmeltSplit.batchFuel(sizes, 0));
        assertEquals(6, SmeltSplit.batchFuel(sizes, 0) / SmeltSplit.SMELTS_PER_COAL);
        // two coal is not the batch: go get the rest before anything goes in
        assertEquals(SmeltSplit.FuelStep.FETCH, SmeltSplit.fuelStep(sizes, 16, 0));
        assertEquals(SmeltSplit.FuelStep.FETCH, SmeltSplit.fuelStep(sizes, 47.9, SmeltSplit.FUEL_FETCH_TICKS - 1));
        // the loads still to go, once some are in
        assertEquals(32, SmeltSplit.batchFuel(sizes, 1));
    }

    @Test
    public void aBagWithEnoughFuelLoadsStraightAway() {
        int[] sizes = SmeltSplit.sizes(37, 3);
        assertEquals(SmeltSplit.FuelStep.LOAD, SmeltSplit.fuelStep(sizes, 48, 0));
        // wood counts in smelts like the rest (a stack of planks is 96)
        assertEquals(SmeltSplit.FuelStep.LOAD, SmeltSplit.fuelStep(sizes, 96, 0));
        // even with the clock long out
        assertEquals(SmeltSplit.FuelStep.LOAD, SmeltSplit.fuelStep(sizes, 50, SmeltSplit.FUEL_FETCH_TICKS * 2));
    }

    @Test
    public void fuelThatCannotBeFoundShrinksTheSplit() {
        int[] sizes = SmeltSplit.sizes(37, 3);
        assertEquals(SmeltSplit.FuelStep.SHRINK, SmeltSplit.fuelStep(sizes, 40, SmeltSplit.FUEL_FETCH_TICKS));
        // 37 in two is 19/18 = 3 + 3 coal = 48 too, so 40 is not two either: one furnace
        assertEquals(1, SmeltSplit.loadsFuelCovers(37, 3, 40));
        // 30 in three is 10/10/10 = 6 coal, in two 15/15 = 4 coal: 32 smelts covers two, not three
        assertEquals(2, SmeltSplit.loadsFuelCovers(30, 3, 32));
        assertEquals(3, SmeltSplit.loadsFuelCovers(30, 3, 48));
        // never more loads than were asked for
        assertEquals(2, SmeltSplit.loadsFuelCovers(20, 2, 500));
    }

    @Test
    public void theFuelIsAskedOncePerBatch() {
        SmeltSplit.Batch b = SmeltSplit.start(37, SmeltSplit.sizes(37, 3));
        assertFalse(b.fuelReady());
        b.fuelReady(true);
        assertTrue(SmeltSplit.held(37).fuelReady());
        // a new batch asks again
        assertFalse(SmeltSplit.start(37, SmeltSplit.sizes(37, 2)).fuelReady());
    }

    // the clock and the give up outlive the task that started them, it gets rebuilt on every head change
    @Test
    public void theFetchClockAndTheGiveUpLiveOutsideTheTask() {
        SmeltSplit.Batch b = SmeltSplit.start(37, SmeltSplit.sizes(37, 3));
        b.fuelFetchTick();
        b.fuelFetchTick();
        assertEquals(2, SmeltSplit.held(37).fuelFetchTicks());
        assertFalse(SmeltSplit.fuelGaveUpFor(37));
        SmeltSplit.fuelGaveUp(37);
        assertTrue(SmeltSplit.fuelGaveUpFor(37));
        assertFalse(SmeltSplit.fuelGaveUpFor(40));
        // a new run forgets it
        SmeltSplit.clear();
        assertFalse(SmeltSplit.fuelGaveUpFor(37));
    }

    // ---- (bricks_home) the home smelt in the base's furnaces

    @Test
    public void thirtyTwoOrMoreGoInTwoOfTheBasesFurnaces() {
        // 32 nether bricks (the block) are 128 netherrack: 64 + 64
        assertEquals(2, SmeltSplit.homeLoads(128, 2));
        assertArrayEquals(new int[]{64, 64}, SmeltSplit.sizes(128, SmeltSplit.homeLoads(128, 2)));
        assertEquals(2, SmeltSplit.homeLoads(32, 2));
        // never a third, whatever the base has
        assertEquals(2, SmeltSplit.homeLoads(256, 5));
        assertArrayEquals(new int[]{128, 128}, SmeltSplit.sizes(256, SmeltSplit.homeLoads(256, 5)));
    }

    @Test
    public void aSmallBatchOrOneFurnaceIsOneLoad() {
        assertEquals(1, SmeltSplit.homeLoads(31, 2));
        assertEquals(1, SmeltSplit.homeLoads(4, 3));
        assertEquals(1, SmeltSplit.homeLoads(128, 1));
        assertEquals(1, SmeltSplit.homeLoads(0, 2));
    }

    @Test
    public void theFirstLoadsShareWhatNoFurnaceHoldsTheOddOneFirst() {
        assertEquals(64, SmeltSplit.homeShare(128, 2));
        // the second furnace, the first holding its 64: the rest
        assertEquals(64, SmeltSplit.homeShare(64, 1));
        // 129 (a count that came in odd): 65 then 64
        assertEquals(65, SmeltSplit.homeShare(129, 2));
        assertEquals(64, SmeltSplit.homeShare(64, 1));
        // 30 blocks: 60 and 60
        assertEquals(60, SmeltSplit.homeShare(120, 2));
        // nothing left: nothing
        assertEquals(0, SmeltSplit.homeShare(0, 2));
        assertEquals(0, SmeltSplit.homeShare(-5, 1));
    }

    @Test
    public void twoFurnacesHalveTheTime() {
        // a slot holds 64: one furnace cooks 128 in two loads one after the other, two cook 64 each at once
        long one = 128L * SmeltSplit.COOK_TICKS;
        long two = SmeltSplit.homeDue(0, 64);
        assertEquals(12800, two);
        assertEquals(one / 2, two);
        // 10.7 minutes against 21.3
        assertEquals(10.7, two / 20.0 / 60.0, 0.05);
        assertEquals(21.3, one / 20.0 / 60.0, 0.05);
        // the fuel for both loads is a whole coal each: 16 coal
        assertEquals(128, SmeltSplit.batchFuel(SmeltSplit.sizes(128, 2), 0));
        // 60 and 60 (30 blocks): a coal does not split between two furnaces, 8 coal each
        assertEquals(128, SmeltSplit.batchFuel(new int[]{60, 60}, 0));
        assertEquals(Long.MIN_VALUE, SmeltSplit.homeDue(Long.MIN_VALUE, 64));
    }

    @Test
    public void theHomeSmeltLoadsBothThenWaitsThenEmptiesEach() {
        long u = Long.MIN_VALUE;
        // fresh: the first furnace, then the second
        assertEquals(0, SmeltSplit.homeNext(2, new boolean[]{false, false}, new int[]{0, 0}, new int[]{0, 0}, new long[]{u, u}, 100, 128, 128));
        assertEquals(1, SmeltSplit.homeNext(2, new boolean[]{true, false}, new int[]{64, 0}, new int[]{64, 0}, new long[]{100, u}, 200, 64, 64));
        // both cooking: wait until the first is through
        boolean[] both = {true, true};
        int[] cooking = {64, 64};
        long[] left = {100, 300};
        assertEquals(-1, SmeltSplit.homeNext(2, both, cooking, cooking, left, 400, 0, 0));
        assertEquals(-1, SmeltSplit.homeNext(2, both, cooking, cooking, left, 100 + 12799, 0, 0));
        assertEquals(0, SmeltSplit.homeNext(2, both, cooking, cooking, left, 100 + 12800, 0, 0));
        // the first emptied (its last look: nothing), the second due later
        assertEquals(-1, SmeltSplit.homeNext(2, both, new int[]{0, 64}, new int[]{0, 64}, new long[]{12950, 300}, 13000, 0, 0));
        assertEquals(1, SmeltSplit.homeNext(2, both, new int[]{0, 64}, new int[]{0, 64}, new long[]{12950, 300}, 300 + 12800, 0, 0));
        // all out: nothing to do
        assertEquals(-1, SmeltSplit.homeNext(2, both, new int[]{0, 0}, new int[]{0, 0}, new long[]{12950, 13200}, 20000, 0, 0));
    }

    @Test
    public void aSmeltBegunAnewVisitsWhatHoldsOursAtOnce() {
        long u = Long.MIN_VALUE;
        // the order cut off and made anew: both furnaces hold ours by the last look, no visit of this smelt left them
        assertEquals(0, SmeltSplit.homeNext(2, new boolean[]{false, false}, new int[]{64, 64}, new int[]{30, 64}, new long[]{u, u}, 5, 0, 0));
        // with netherrack still in the bag the first loads come first all the same
        assertEquals(0, SmeltSplit.homeNext(2, new boolean[]{false, false}, new int[]{64, 0}, new int[]{20, 0}, new long[]{u, u}, 5, 64, 64));
        // a third furnace of the base with our bricks in it (not a load furnace): emptied when due
        assertEquals(2, SmeltSplit.homeNext(2, new boolean[]{true, true, false}, new int[]{0, 0, 12}, new int[]{0, 0, 0},
                new long[]{50, 60, u}, 100, 0, 0));
    }

    @Test
    public void netherrackLeftWithBothGivenTopsUpWhenDueOrGoesInAnEmptyOne() {
        // 256: both hold 64, 128 in the bag: wait for the first to be through, then it is topped up
        boolean[] both = {true, true};
        assertEquals(-1, SmeltSplit.homeNext(2, both, new int[]{64, 64}, new int[]{64, 64}, new long[]{0, 10}, 100, 128, 128));
        assertEquals(0, SmeltSplit.homeNext(2, both, new int[]{64, 64}, new int[]{64, 64}, new long[]{0, 10}, 12800, 128, 128));
        // a load furnace that holds none of ours takes the bag's netherrack at once
        assertEquals(1, SmeltSplit.homeNext(2, both, new int[]{64, 0}, new int[]{64, 0}, new long[]{0, 10}, 100, 40, 40));
        // one furnace: everything goes there
        assertEquals(0, SmeltSplit.homeNext(1, new boolean[]{false, false}, new int[]{0, 0}, new int[]{0, 0},
                new long[]{Long.MIN_VALUE, Long.MIN_VALUE}, 0, 20, 20));
        assertEquals(-1, SmeltSplit.homeNext(1, new boolean[]{true, false}, new int[]{20, 0}, new int[]{20, 0},
                new long[]{0, Long.MIN_VALUE}, 100, 0, 0));
    }
}
