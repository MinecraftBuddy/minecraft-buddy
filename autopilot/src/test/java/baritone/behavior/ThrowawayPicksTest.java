/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.behavior;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import static org.junit.Assert.*;

public class ThrowawayPicksTest {

    private static final List<String> BAG = Arrays.asList("cobble", "dirt", "netherrack");

    // plenty above any reserve, for the tests that are about ordering and not about counting
    private static final ToIntFunction<String> LOTS = x -> 64;

    // every name in BAG stands for a block, for the tests that are not about what is one
    private static final Predicate<String> ANY = x -> true;

    @Test
    public void respectingProtectionDropsProtectedOnes() {
        // what backfill and everything else that isn't mid movement gets: altoclef's stash is off limits
        List<String> out = ThrowawayPicks.order(BAG, ANY, "cobble"::equals, LOTS, false);
        assertEquals(Arrays.asList("dirt", "netherrack"), out);
    }

    @Test
    public void movementScopeKeepsProtectedButLast() {
        // cobble is protected: the path can use it, but only after the stuff nobody was saving
        List<String> out = ThrowawayPicks.order(BAG, ANY, "cobble"::equals, LOTS, true);
        assertEquals(Arrays.asList("dirt", "netherrack", "cobble"), out);
    }

    @Test
    public void everythingProtectedStillPlacesInMovementScope() {
        // the pre-reserve bug: all protected meant "no throwaway", so the planner and the executor both gave up
        assertTrue(ThrowawayPicks.order(BAG, ANY, x -> true, LOTS, false).isEmpty());
        assertEquals(BAG, ThrowawayPicks.order(BAG, ANY, x -> true, LOTS, true));
    }

    @Test
    public void nothingProtectedIsUntouched() {
        assertEquals(BAG, ThrowawayPicks.order(BAG, ANY, x -> false, LOTS, true));
        assertEquals(BAG, ThrowawayPicks.order(BAG, ANY, x -> false, LOTS, false));
    }

    // the nether brick ingot sits on the alto junk list next to the blocks. picked for a bridge it went into the hand and the
    // click placed nothing, so it must never be a throwaway: not unprotected, not protected with plenty spare, not first
    @Test
    public void aNonBlockIsNeverAThrowaway() {
        List<String> bag = Arrays.asList("brick", "dirt", "netherrack");
        Predicate<String> block = x -> !x.equals("brick");
        assertEquals(Arrays.asList("dirt", "netherrack"), ThrowawayPicks.order(bag, block, x -> false, LOTS, true));
        assertEquals(Arrays.asList("dirt", "netherrack"), ThrowawayPicks.order(bag, block, "brick"::equals, LOTS, true));
        // only the non-block in the bag: nothing to place, so the planner's gate says no bridge
        assertTrue(ThrowawayPicks.order(Arrays.asList("brick"), block, x -> false, LOTS, true).isEmpty());
    }

    @Test
    public void sparePartIsWhatIsHeldAboveTheReserve() {
        assertEquals(0, ThrowawayPicks.spare(6, 6)); // exactly the recipe's cobble: dig out of the hole, don't pillar
        assertEquals(3, ThrowawayPicks.spare(9, 6));
        assertEquals(0, ThrowawayPicks.spare(3, 6)); // short of it: never negative
        assertEquals(5, ThrowawayPicks.spare(5, 0));
    }

    @Test
    public void protectedWithNoNumberIsNeverSpare() {
        // addProtectedItems without a count is FULLY_RESERVED (MAX_VALUE), and held - MAX_VALUE must not wrap around
        assertEquals(0, ThrowawayPicks.spare(0, Integer.MAX_VALUE));
        assertEquals(0, ThrowawayPicks.spare(2304, Integer.MAX_VALUE));
        assertEquals(Arrays.asList("dirt", "netherrack"), ThrowawayPicks.order(BAG, ANY, "cobble"::equals, x -> ThrowawayPicks.spare(64, Integer.MAX_VALUE), true));
    }

    @Test
    public void protectedStackJoinsOnlyWithSomethingAboveItsReserve() {
        // cobble: 6 saved for the recipe. dirt is unprotected and always eligible, it's just not what's being asked about
        Map<String, Integer> held = new HashMap<>();
        Map<String, Integer> saved = new HashMap<>();
        saved.put("cobble", 6);
        ToIntFunction<String> spare = item -> ThrowawayPicks.spare(held.getOrDefault(item, 0), saved.getOrDefault(item, 0));

        held.put("cobble", 6);
        assertEquals(Arrays.asList("dirt", "netherrack"), ThrowawayPicks.order(BAG, ANY, "cobble"::equals, spare, true));

        held.put("cobble", 9);
        assertEquals(Arrays.asList("dirt", "netherrack", "cobble"), ThrowawayPicks.order(BAG, ANY, "cobble"::equals, spare, true));

        // and backfill still gets none of it, however much there is
        assertEquals(Arrays.asList("dirt", "netherrack"), ThrowawayPicks.order(BAG, ANY, "cobble"::equals, spare, false));
    }

    @Test
    public void unprotectedIsFirstAndNeverAsksHowMuchIsHeld() {
        // an unprotected one is eligible whatever the count says, the hotbar lookup is what finds out there's none
        List<String> asked = new ArrayList<>();
        List<String> out = ThrowawayPicks.order(BAG, ANY, "cobble"::equals, item -> {
            asked.add(item);
            return 0;
        }, true);
        assertEquals(Arrays.asList("dirt", "netherrack"), out);
        assertEquals(List.of("cobble"), asked);
    }

    private static boolean[] empties(int... emptySlots) {
        boolean[] e = new boolean[9];
        for (int i : emptySlots) {
            e[i] = true;
        }
        return e;
    }

    @Test
    public void tempSlotNeverStompsSelectedThrowawayOrPending() {
        // every temp slot empty except we hold slot 3, the block is in 5, and a swap into 6 is queued
        for (int roll = 0; roll < 7; roll++) {
            int r = roll;
            OptionalInt slot = ThrowawayPicks.tempHotbarSlot(empties(1, 2, 3, 4, 5, 6, 7), i -> false, 3, 5, 6, n -> r % n);
            assertTrue(slot.isPresent());
            assertFalse(Set.of(3, 5, 6, 0, 8).contains(slot.getAsInt()));
        }
    }

    @Test
    public void tempSlotNeverPicksAnythingButOneToSeven() {
        Set<Integer> seen = new HashSet<>();
        for (int roll = 0; roll < 20; roll++) {
            int r = roll;
            seen.add(ThrowawayPicks.tempHotbarSlot(empties(0, 1, 2, 3, 4, 5, 6, 7, 8), i -> false, -1, -1, -1, n -> r % n).getAsInt());
        }
        assertEquals(new HashSet<>(Arrays.asList(1, 2, 3, 4, 5, 6, 7)), seen);
    }

    @Test
    public void tempSlotPrefersEmptyOnes() {
        // only 2 is empty, but 1 and 4 are the ones in hand and holding the block, so 2 it is regardless of the roll
        for (int roll = 0; roll < 6; roll++) {
            int r = roll;
            assertEquals(2, ThrowawayPicks.tempHotbarSlot(empties(2), i -> false, 1, 4, -1, n -> r % n).getAsInt());
        }
    }

    @Test
    public void tempSlotFallsBackToOccupiedWhenNothingIsEmpty() {
        // a full hotbar still has to find somewhere, as long as it isn't one of the protected slots
        for (int roll = 0; roll < 5; roll++) {
            int r = roll;
            int slot = ThrowawayPicks.tempHotbarSlot(empties(), i -> false, 1, 4, -1, n -> r % n).getAsInt();
            assertNotEquals(1, slot);
            assertNotEquals(4, slot);
        }
    }

    @Test
    public void tempSlotHonorsCallerDisallowAndGivesUpWhenBoxedIn() {
        assertEquals(OptionalInt.empty(), ThrowawayPicks.tempHotbarSlot(empties(1, 2, 3, 4, 5, 6, 7), i -> true, -1, -1, -1, n -> 0));
        // 7 slots, one in hand, one holding the block, five more the caller says no to -> nothing left
        assertEquals(OptionalInt.empty(), ThrowawayPicks.tempHotbarSlot(empties(), i -> i > 2, 1, 2, -1, n -> 0));
    }

    @Test
    public void aStackPickedByTheBuilderFollowsTheSameReserveRule() {
        // nobody is saving an unprotected item
        assertTrue(ThrowawayPicks.mayBurn(false, false, 0));
        assertTrue(ThrowawayPicks.mayBurn(false, true, 0));
        // a protected one is for movements only, and only above the reserve
        assertFalse(ThrowawayPicks.mayBurn(true, false, 64));
        assertFalse(ThrowawayPicks.mayBurn(true, true, 0));
        assertTrue(ThrowawayPicks.mayBurn(true, true, 1));
        // and it agrees with order() about the same stack
        assertEquals(ThrowawayPicks.mayBurn(true, true, 0), ThrowawayPicks.order(BAG, ANY, "cobble"::equals, x -> 0, true).contains("cobble"));
        assertEquals(ThrowawayPicks.mayBurn(true, true, 3), ThrowawayPicks.order(BAG, ANY, "cobble"::equals, x -> 3, true).contains("cobble"));
    }

    @Test
    public void theHandWaitsUntilTheAwaitedItemIsInTheSelectedSlot() {
        assertFalse(ThrowawayPicks.handWaiting(null, "bucket", 7, 7, 10, 10));
        // selected the slot, the cobble hasn't arrived, a bucket is in there instead
        assertTrue(ThrowawayPicks.handWaiting("cobble", "bucket", 7, 7, 10, 10));
        assertTrue(ThrowawayPicks.handWaiting("cobble", null, 7, 7, 10, 10));
        // it landed
        assertFalse(ThrowawayPicks.handWaiting("cobble", "cobble", 7, 7, 10, 11));
        // somebody else's slot, say the bucket in slot 3 for a mlg
        assertFalse(ThrowawayPicks.handWaiting("cobble", "bucket", 7, 3, 10, 10));
    }

    @Test
    public void aWaitNobodyRefreshedExpires() {
        // the movement asks every tick, so a stamp from several ticks ago is a movement that stopped
        assertTrue(ThrowawayPicks.handWaiting("cobble", "bucket", 7, 7, 10, 12));
        assertFalse(ThrowawayPicks.handWaiting("cobble", "bucket", 7, 7, 10, 13));
    }

    @Test
    public void failureReasonsComeOutInOrder() {
        assertEquals(ThrowawayPicks.Failure.PAUSED, ThrowawayPicks.classify(true, true, true, true, true));
        assertEquals(ThrowawayPicks.Failure.AVOIDED, ThrowawayPicks.classify(false, true, false, false, false));
        assertEquals(ThrowawayPicks.Failure.NONE_IN_INVENTORY, ThrowawayPicks.classify(false, false, false, false, false));
        assertEquals(ThrowawayPicks.Failure.ALL_PROTECTED, ThrowawayPicks.classify(false, false, true, false, false));
        assertEquals(ThrowawayPicks.Failure.NOT_ON_HOTBAR, ThrowawayPicks.classify(false, false, true, true, false));
        assertEquals(ThrowawayPicks.Failure.NO_MATCH, ThrowawayPicks.classify(false, false, true, true, true));
    }

    // (nether_bridge_stone) the walk's order with cobblestone protected for its recipe, as in the nether's rods task: dirt and
    // netherrack first, the stones last
    private static final List<String> NETHER_ORDER = Arrays.asList("dirt", "netherrack", "basalt", "cobble", "deepslate", "blackstone");
    private static final List<String> STONES = Arrays.asList("cobble", "deepslate", "blackstone");

    // the blocks' own blast resistance, as the game gives it
    private static final Map<String, Float> RESISTANCE = new HashMap<>();

    static {
        RESISTANCE.put("dirt", 0.5f);
        RESISTANCE.put("netherrack", 0.4f);
        RESISTANCE.put("soul_sand", 0.5f);
        RESISTANCE.put("basalt", 4.2f);
        RESISTANCE.put("nether_bricks", 6.0f);
        RESISTANCE.put("cobble", 6.0f);
        RESISTANCE.put("deepslate", 6.0f);
        RESISTANCE.put("blackstone", 6.0f);
    }

    private static final Predicate<String> PROOF = x -> ThrowawayPicks.blastProof(RESISTANCE.getOrDefault(x, 0f));

    private static ToIntFunction<String> bag(Map<String, Integer> counts) {
        return x -> counts.getOrDefault(x, 0);
    }

    private static List<String> stoneFirst(List<String> order, boolean nether, boolean deep, Map<String, Integer> counts) {
        return ThrowawayPicks.stoneFirst(order, nether, deep, STONES, PROOF, bag(counts), ThrowawayPicks.STONE_FLOOR);
    }

    @Test
    public void whatAGhastsBallBreaks() {
        // the strongest ray (1.3) gets through a block costing (resistance + 0.3) x 0.3 under it
        assertFalse(ThrowawayPicks.blastProof(0.4f));  // netherrack
        assertFalse(ThrowawayPicks.blastProof(0.5f));  // dirt, soul sand
        assertFalse(ThrowawayPicks.blastProof(4.0f));  // 1.29: one hundredth short of the ray
        assertTrue(ThrowawayPicks.blastProof(4.2f));   // basalt: 1.35
        assertTrue(ThrowawayPicks.blastProof(6.0f));   // cobblestone, nether bricks: 1.89
        assertTrue(ThrowawayPicks.blastProof(1200f));  // obsidian
    }

    @Test
    public void netherDeepCellTakesStoneFirst() {
        Map<String, Integer> counts = new HashMap<>();
        counts.put("netherrack", 64);
        counts.put("cobble", 20);
        // basalt holds against a ball as well as the stones do: it moves ahead with them, in its own place among them
        assertEquals(Arrays.asList("basalt", "cobble", "deepslate", "blackstone", "dirt", "netherrack"), stoneFirst(NETHER_ORDER, true, true, counts));
    }

    @Test
    public void rimGuardsDropSideTakesBlackstoneOverNetherrack() {
        // (wall_blast_proof) realfort-t2d r80: the wall's list in the throwaway order (netherrack ahead of blackstone), 15
        // netherrack and 10 blackstone in the bag over the lava sea: blackstone first
        Map<String, Integer> counts = new HashMap<>();
        counts.put("netherrack", 15);
        counts.put("blackstone", 10);
        List<String> wall = Arrays.asList("netherrack", "blackstone");
        assertEquals(Arrays.asList("blackstone", "netherrack"), stoneFirst(wall, true, true, counts));
        // the floor's stone stays: with 5 blackstone the netherrack goes on as before
        counts.put("blackstone", 5);
        assertSame(wall, stoneFirst(wall, true, true, counts));
        // no drop under the cell: as before
        counts.put("blackstone", 10);
        assertSame(wall, stoneFirst(wall, true, false, counts));
    }

    @Test
    public void netherBricksKeepTheirPlaceAheadOfTheStones() {
        Map<String, Integer> counts = new HashMap<>();
        counts.put("netherrack", 64);
        counts.put("nether_bricks", 20);
        counts.put("cobble", 20);
        // nether bricks ahead of cobble in the order: they stay ahead, netherrack and dirt still give way to both
        List<String> order = Arrays.asList("dirt", "netherrack", "nether_bricks", "cobble");
        assertEquals(Arrays.asList("nether_bricks", "cobble", "dirt", "netherrack"), stoneFirst(order, true, true, counts));
        // already the order the rule wants: as it was
        List<String> settled = Arrays.asList("nether_bricks", "cobble", "netherrack");
        assertSame(settled, stoneFirst(settled, true, true, counts));
        // the stones ahead of the bricks in the order stay ahead of them, nothing pulls the bricks past a stone
        List<String> stoneAhead = Arrays.asList("netherrack", "cobble", "soul_sand", "nether_bricks");
        assertEquals(Arrays.asList("cobble", "nether_bricks", "netherrack", "soul_sand"), stoneFirst(stoneAhead, true, true, counts));
    }

    @Test
    public void shallowCellOrOverworldKeepsTheOrder() {
        Map<String, Integer> counts = new HashMap<>();
        counts.put("netherrack", 64);
        counts.put("cobble", 20);
        // nether, firm ground under the cell
        assertSame(NETHER_ORDER, stoneFirst(NETHER_ORDER, true, false, counts));
        // the overworld, even over a deep drop
        assertSame(NETHER_ORDER, stoneFirst(NETHER_ORDER, false, true, counts));
    }

    @Test
    public void theStandsAndThePicksStoneStayInTheBag() {
        Map<String, Integer> counts = new HashMap<>();
        counts.put("netherrack", 64);
        // six of the three stones together: the stand's 3 and the pickaxe's 3, so the bridge stays netherrack
        counts.put("cobble", 4);
        counts.put("blackstone", 2);
        assertSame(NETHER_ORDER, stoneFirst(NETHER_ORDER, true, true, counts));
        // one more: a block above the floor, the stones go ahead of dirt and netherrack (basalt stays ahead of them)
        counts.put("deepslate", 1);
        assertEquals("cobble", stoneFirst(NETHER_ORDER, true, true, counts).get(1));
        assertEquals("basalt", stoneFirst(NETHER_ORDER, true, true, counts).get(0));
    }

    @Test
    public void aStoneTheReserveKeepsOutStaysOut() {
        // cobble held 7 but all of it reserved (order left it out): only the stones order allows move up, none is added
        List<String> order = Arrays.asList("dirt", "netherrack", "blackstone");
        Map<String, Integer> counts = new HashMap<>();
        counts.put("cobble", 7);
        counts.put("blackstone", 3);
        assertEquals(Arrays.asList("blackstone", "dirt", "netherrack"), stoneFirst(order, true, true, counts));
        // no stone in the order at all: as it was, nether bricks included
        List<String> none = Arrays.asList("dirt", "netherrack", "nether_bricks");
        assertSame(none, stoneFirst(none, true, true, counts));
    }

    @Test
    public void theRuleThroughTheRealOrder() {
        // order first (cobble protected with 3 kept for the stand), then the rule: cobble moves ahead of netherrack
        Map<String, Integer> counts = new HashMap<>();
        counts.put("netherrack", 30);
        counts.put("cobble", 12);
        ToIntFunction<String> spare = x -> ThrowawayPicks.spare(counts.getOrDefault(x, 0), "cobble".equals(x) ? 3 : 0);
        List<String> order = ThrowawayPicks.order(Arrays.asList("dirt", "cobble", "netherrack"), ANY, "cobble"::equals, spare, true);
        assertEquals(Arrays.asList("dirt", "netherrack", "cobble"), order);
        assertEquals(Arrays.asList("cobble", "dirt", "netherrack"), stoneFirst(order, true, true, counts));
        // the bag from the rods run: unprotected nether bricks ahead of the protected cobble, and they stay the bridge
        counts.put("nether_bricks", 16);
        List<String> withBricks = ThrowawayPicks.order(Arrays.asList("dirt", "cobble", "netherrack", "nether_bricks"), ANY, "cobble"::equals, spare, true);
        assertEquals(Arrays.asList("dirt", "netherrack", "nether_bricks", "cobble"), withBricks);
        assertEquals(Arrays.asList("nether_bricks", "cobble", "dirt", "netherrack"), stoneFirst(withBricks, true, true, counts));
    }

    @Test
    public void logsOnlyOnceNothingElseIsHeld() {
        java.util.Map<String, Integer> held = java.util.Map.of("cobblestone", 1, "oak_log", 16);
        java.util.List<String> list = java.util.List.of("netherrack", "cobblestone");
        assertEquals(list, ThrowawayPicks.logsLast(list, i -> held.getOrDefault(i, 0) > 0, java.util.List.of("oak_log"), i -> 16));
        assertEquals(java.util.List.of("netherrack", "cobblestone", "oak_log"),
                ThrowawayPicks.logsLast(list, i -> false, java.util.List.of("oak_log"), i -> 16));
        // a recipe keeps them all
        assertEquals(list, ThrowawayPicks.logsLast(list, i -> false, java.util.List.of("oak_log"), i -> 0));
    }

    // (home_climb_wood) a walk home places the planks, then the logs, after the rest, with cobblestone still held; the order's
    // own logs, kept, are not among them
    @Test
    public void aWalkHomePlacesWoodAfterTheRest() {
        java.util.List<String> list = java.util.List.of("cobblestone", "stone_bricks");
        java.util.Map<String, Integer> spare = java.util.Map.of("oak_planks", 3, "oak_log", 14, "acacia_log", 0);
        assertEquals(java.util.List.of("cobblestone", "stone_bricks", "oak_planks", "oak_log"),
                ThrowawayPicks.logsLast(list, i -> false, java.util.List.of("oak_planks", "oak_log", "acacia_log"), i -> spare.getOrDefault(i, 0)));
    }
}
