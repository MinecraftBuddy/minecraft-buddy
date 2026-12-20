package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (fire_drink_hold) the drink of fire resistance while the buddy burns: in lava or on fire it goes first and is held to its
// end. the lava escape's stop, the mob defense, the way's hold for the blazes, the cut watch and the hand's swaps
public class FireDrinkTest {

    @Test
    public void onByDefault() {
        assertTrue(FireDrink.on());
    }

    @Test
    public void lavaOrFireIsABurn() {
        assertTrue(FireDrink.burning(true, true));
        assertTrue(FireDrink.burning(true, false));
        assertTrue(FireDrink.burning(false, true));
        assertFalse(FireDrink.burning(false, false));
    }

    // ---- the press

    @Test
    public void aPressCountsThisTickAndTheNext() {
        assertTrue(FireDrink.pressedLately(true, 100, 100));
        assertTrue(FireDrink.pressedLately(true, 101, 100));
        assertFalse(FireDrink.pressedLately(true, 102, 100));
        // never pressed, a new world's clock, the switch off
        assertFalse(FireDrink.pressedLately(true, 100, Long.MIN_VALUE));
        assertFalse(FireDrink.pressedLately(true, 99, 100));
        assertFalse(FireDrink.pressedLately(false, 100, 100));
    }

    @Test
    public void aDrinkHoldsWhilePressedOrInUseAndBurning() {
        assertTrue(FireDrink.holds(true, true, false, true, false));
        assertTrue(FireDrink.holds(true, false, true, true, false));
        // neither pressed nor in use: nothing to hold
        assertFalse(FireDrink.holds(true, false, false, true, false));
        // the burn is over: an ordinary drink, the rule is not for it
        assertFalse(FireDrink.holds(true, true, true, false, false));
        // the press is backing off (the use would not start): the fights get the hand back
        assertFalse(FireDrink.holds(true, true, true, true, true));
        assertFalse(FireDrink.holds(false, true, true, true, false));
    }

    @Test
    public void theHoldsForTheBlazesAreNotAskedMidDrink() {
        assertTrue(FireDrink.skipsHolds(true, true));
        assertFalse(FireDrink.skipsHolds(true, false));
        assertFalse(FireDrink.skipsHolds(false, true));
    }

    // ---- the lava escape's stop

    @Test
    public void offTheStopIsTheOldRule() {
        for (int i = 0; i < 16; i++) {
            boolean stop = (i & 1) != 0, lava = (i & 2) != 0, fire = (i & 4) != 0, drink = (i & 8) != 0;
            assertEquals(FireResRules.stopHolds(stop, lava, drink), FireDrink.stopHolds(false, stop, lava, fire, drink));
        }
    }

    @Test
    public void theEscapesStopLetsTheDrinkByInTheLava() {
        assertFalse(FireDrink.stopHolds(true, true, true, true, true));
        // no drink wanted (none in the bag, or the effect has long to run): the stop holds
        assertTrue(FireDrink.stopHolds(true, true, true, true, false));
    }

    // the bob at the surface, the hop out and the shore: out of the lava a tick at a time, still burning
    @Test
    public void theEscapesStopLetsTheDrinkByOnFireOutOfTheLava() {
        assertFalse(FireDrink.stopHolds(true, true, false, true, true));
        // (off, this tick dropped the use key)
        assertTrue(FireDrink.stopHolds(false, true, false, true, true));
        // out and not burning: the stop holds, every bite waits as before
        assertTrue(FireDrink.stopHolds(true, true, false, false, true));
        assertTrue(FireDrink.stopHolds(true, true, false, true, false));
    }

    @Test
    public void noStopAskedHoldsNothing() {
        for (int i = 0; i < 8; i++) {
            assertFalse(FireDrink.stopHolds(true, false, (i & 1) != 0, (i & 2) != 0, (i & 4) != 0));
        }
    }

    // a shallow pool: in, out, in, out with the stop asked every tick and the drink wanted. no tick holds it
    @Test
    public void theBobNeverDropsTheDrink() {
        boolean[] inLava = {true, true, false, false, true, false, true, true, false, false, false};
        for (boolean lava : inLava) {
            assertFalse(FireDrink.stopHolds(true, true, lava, true, true));
            assertTrue(FireDrink.standDown(true, lava, true, true, false, false));
        }
    }

    // ---- the mob defense

    @Test
    public void theFightsStandDownInTheLavaAsBefore() {
        assertTrue(FireDrink.standDown(false, true, true, true, false, false));
        assertTrue(FireDrink.standDown(true, true, true, true, true, true));
        assertFalse(FireDrink.standDown(true, true, true, false, false, false));
    }

    @Test
    public void theFightsStandDownOnFireWithTheRule() {
        assertTrue(FireDrink.standDown(true, false, true, true, false, false));
        // off: on fire out of the lava the fight went on, and its weapon swap cut the drink
        assertFalse(FireDrink.standDown(false, false, true, true, false, false));
        // a press backing off holds nothing, a lit creeper boxing the buddy in keeps its shield or cap, no fire no stand down
        assertFalse(FireDrink.standDown(true, false, true, true, true, false));
        assertFalse(FireDrink.standDown(true, false, true, true, false, true));
        assertFalse(FireDrink.standDown(true, false, false, true, false, false));
        assertFalse(FireDrink.standDown(true, false, true, false, false, false));
    }

    // ---- the way's hold for the blazes

    @Test
    public void burningInLavaThePotionGoesDownAtOnce() {
        assertEquals("burning in lava at 19 hp", FireDrink.lavaLetGo(true, true, true, 18.7));
        // off: the way's rule waits 2 s or 12 hp ("the potion kept for the blazes, on fire, 18.7 hp")
        assertNull(FireDrink.lavaLetGo(false, true, true, 18.7));
        // out of the lava, or in it under the effect (not burning): the way's own rule decides
        assertNull(FireDrink.lavaLetGo(true, false, true, 18.7));
        assertNull(FireDrink.lavaLetGo(true, true, false, 18.7));
    }

    // ---- the cut watch and the hand

    @Test
    public void theCutWatchNeverBacksAFireDrinkOff() {
        assertFalse(FireDrink.cutWatchApplies(true, true, true));
        assertTrue(FireDrink.cutWatchApplies(true, true, false));
        assertTrue(FireDrink.cutWatchApplies(true, false, true));
        assertFalse(FireDrink.cutWatchApplies(false, true, false));
    }

    @Test
    public void theHandIsKeptForTheDrinkButThePotion() {
        assertTrue(FireDrink.refusesSwap(true, false));
        assertFalse(FireDrink.refusesSwap(true, true));
        assertFalse(FireDrink.refusesSwap(false, false));
    }

    @Test
    public void aDrinkEndedShortIsACut() {
        FireDrink.Cuts cuts = new FireDrink.Cuts();
        assertFalse(cuts.step(true, 32, 10));
        assertFalse(cuts.step(true, 25, 11));
        // the slot changed under it: the use ends with 25 to go
        assertTrue(cuts.step(false, 0, 12));
        assertEquals(25, cuts.left());
        // said once
        assertFalse(cuts.step(false, 0, 13));
    }

    @Test
    public void aSwallowIsNoCut() {
        FireDrink.Cuts cuts = new FireDrink.Cuts();
        for (int t = 0; t < 32; t++) {
            assertFalse(cuts.step(true, 32 - t, t));
        }
        assertFalse(cuts.step(false, 0, 32));
    }

    @Test
    public void aStepLongAfterTheLastStartsAfresh() {
        FireDrink.Cuts cuts = new FireDrink.Cuts();
        assertFalse(cuts.step(true, 20, 10));
        assertFalse(cuts.step(false, 0, 10 + FireDrink.GAP + 1));
        // a clear forgets the use too
        assertFalse(cuts.step(true, 20, 100));
        cuts.clear();
        assertFalse(cuts.step(false, 0, 101));
    }
    @Test
    public void aBurnNowCountsWithTheRuleOff() {
        assertTrue(FireDrink.burnLately(false, true, 100, Long.MIN_VALUE));
        assertFalse(FireDrink.burnLately(false, false, 100, 95));
    }

    @Test
    public void aGapInTheBurnHoldsUpToTheLimit() {
        // the on-fire flag dropped between a fire block's hits: the drink goes on
        assertTrue(FireDrink.burnLately(true, false, 100, 100 - FireDrink.BURN_GAP));
        assertFalse(FireDrink.burnLately(true, false, 100, 100 - FireDrink.BURN_GAP - 1));
        // never burned, or a stamp from another world's clock
        assertFalse(FireDrink.burnLately(true, false, 100, Long.MIN_VALUE));
        assertFalse(FireDrink.burnLately(true, false, 100, 150));
    }

    // realfort-bos r43.B: the sight of a blaze came and went on a climb, 18 drinks begun and none drunk
    @Test
    public void aDrinkAtTheMouthOutlivesTheEdge() {
        // the whole drink (32 ticks) from the last tick of sight, the gap's end, and one past it
        assertTrue(FireDrink.edgeHolds(true, true, 132, 100));
        assertTrue(FireDrink.edgeHolds(true, true, 100 + FireDrink.EDGE_GAP, 100));
        assertFalse(FireDrink.edgeHolds(true, true, 101 + FireDrink.EDGE_GAP, 100));
        // no potion in use: the sight gone begins no drink. switched off, never in sight, another world's clock
        assertFalse(FireDrink.edgeHolds(true, false, 101, 100));
        assertFalse(FireDrink.edgeHolds(false, true, 101, 100));
        assertFalse(FireDrink.edgeHolds(true, true, 101, Long.MIN_VALUE));
        assertFalse(FireDrink.edgeHolds(true, true, 99, 100));
    }
}
