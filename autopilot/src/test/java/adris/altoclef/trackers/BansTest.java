package adris.altoclef.trackers;

import adris.altoclef.trackers.Bans.Key;
import adris.altoclef.trackers.Bans.Until;
import baritone.api.utils.Dimension;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BansTest {
    private final List<String> lines = new ArrayList<>();
    private final Bans bans = new Bans(lines::add);

    private static Key block(int x, int y, int z) {
        return Key.block(Dimension.OVERWORLD, x, y, z);
    }

    @Test
    public void aBanIsBannedAndOnlyThatKey() {
        bans.tick(100);
        assertTrue(bans.ban(block(1, 2, 3), "test", 40));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 1, 2, 3));
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 1, 3, 3));
        assertFalse(bans.entityBanned(1));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0), lines.get(0).startsWith("ban: + block 1 2 3 (overworld), test, 2 s"));
    }

    @Test
    public void theDimensionIsPartOfTheKey() {
        bans.ban(block(5, 64, 5), "test", Bans.RUN);
        assertFalse(bans.blockBanned(Dimension.NETHER, 5, 64, 5));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 5, 64, 5));
    }

    @Test
    public void entitiesAndBlocksNeverCollide() {
        bans.ban(Key.entity(7), "test", Bans.RUN);
        assertTrue(bans.entityBanned(7));
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 7, 0, 0));
    }

    @Test
    public void theClockEndsItWithOneLine() {
        bans.tick(0);
        bans.ban(block(0, 0, 0), "test", 100);
        bans.tick(99);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        bans.tick(100);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertEquals(0, bans.count());
        assertEquals("ban: - block 0 0 0 (overworld), test (expired)", lines.get(1));
        bans.tick(200);
        assertEquals(2, lines.size());
    }

    @Test
    public void aBanPastItsClockIsOverBeforeTheSweep() {
        // the query does not wait for tick() to tidy up
        bans.tick(0);
        bans.ban(Key.entity(3), "test", 10);
        bans.tick(5);
        assertTrue(bans.entityBanned(3));
    }

    @Test
    public void forTheRunNeverRunsOut() {
        bans.ban(block(0, 0, 0), "test", Bans.RUN);
        bans.tick(Long.MAX_VALUE - 1);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertTrue(lines.get(0).endsWith("for the run"));
    }

    @Test
    public void theSameReasonTwiceIsOneBanAndOneLine() {
        bans.tick(0);
        assertTrue(bans.ban(block(0, 0, 0), "trap", Bans.RUN));
        assertFalse(bans.ban(block(0, 0, 0), "trap", Bans.RUN));
        assertEquals(1, bans.count());
        assertEquals(1, lines.size());
    }

    // a ban out on strikes has its count behind the reason ("couldn't reach it (2 tries)"): the reason alone lifts it
    @Test
    public void liftTakesABanOutOnStrikesByItsReason() {
        Key key = Key.block(Dimension.NETHER, 12702, 62, -1095);
        bans.ban(key, "no way to its blaze camp", Bans.RUN);
        assertTrue(bans.strike(key, "no way to the blaze spawner", 0, 100, 1200));
        assertEquals("another strike reason stays", 0, bans.lift("no way to the blaze", key::equals));
        assertEquals(1, bans.lift("no way to its blaze camp", key::equals));
        assertTrue(bans.banned(key));
        assertEquals(1, bans.lift("no way to the blaze spawner", key::equals));
        assertFalse(bans.banned(key));
        assertTrue("and the next strike counts anew", bans.strike(key, "no way to the blaze spawner", 0, 100, 1200));
    }

    @Test
    public void liftTakesOnlyItsOwnReason() {
        bans.ban(block(0, 0, 0), "outpost", Bans.RUN);
        bans.ban(block(0, 0, 0), "unreachable", Bans.RUN);
        bans.ban(block(9, 0, 0), "outpost", Bans.RUN);
        assertEquals(1, bans.lift("outpost", k -> k.x() == 0));
        assertTrue("the other reason still holds", bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 9, 0, 0));
        assertTrue(lines.get(lines.size() - 1).endsWith("outpost (lifted)"));
    }

    @Test
    public void aBetterPickEndsOnlyTheBansMadeBelowIt() {
        bans.toolTier(1);
        bans.ban(block(0, 0, 0), "a", Bans.RUN, Until.BETTER_TOOL);
        bans.ban(block(1, 0, 0), "b", Bans.RUN);
        bans.toolTier(1);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        bans.toolTier(2);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertTrue("no BETTER_TOOL on it", bans.blockBanned(Dimension.OVERWORLD, 1, 0, 0));
        // a pick that broke and came back is not better than what the ban saw
        bans.ban(block(2, 0, 0), "c", Bans.RUN, Until.BETTER_TOOL);
        bans.toolTier(1);
        bans.toolTier(2);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 2, 0, 0));
    }

    @Test
    public void aChunkReloadEndsTheBansInThatChunkOnly() {
        bans.ban(block(17, 60, -1), "a", Bans.RUN, Until.CHUNK_RELOAD);
        bans.ban(block(40, 60, -1), "b", Bans.RUN, Until.CHUNK_RELOAD);
        bans.ban(block(18, 60, -2), "c", Bans.RUN);
        bans.chunkUnloaded(1, -1);
        bans.chunkLoaded(Dimension.NETHER, 1, -1);
        assertTrue("a nether load is not this chunk", bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
        bans.chunkLoaded(Dimension.OVERWORLD, 1, -1);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 40, 60, -1));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 18, 60, -2));
    }

    @Test
    public void aHitEndsTheHitUsBans() {
        bans.ban(Key.entity(5), "no path", Bans.RUN, Until.HIT_US);
        bans.ban(Key.entity(6), "drop", Bans.RUN);
        bans.hitBy(6);
        assertTrue(bans.entityBanned(6));
        bans.hitBy(5);
        assertFalse(bans.entityBanned(5));
        assertTrue(lines.get(lines.size() - 1).endsWith("(it hit us)"));
    }

    @Test
    public void clearRunDropsEverythingWithOneLine() {
        bans.ban(block(0, 0, 0), "a", Bans.RUN);
        bans.ban(Key.entity(1), "b", Bans.RUN);
        lines.clear();
        bans.clearRun("world left");
        assertEquals(0, bans.count());
        assertFalse(bans.entityBanned(1));
        assertEquals(List.of("ban: run over (world left), dropped 2"), lines);
        bans.clearRun("again");
        assertEquals(1, lines.size());
    }

    @Test
    public void strikesBanAfterTheAllowanceRunsOut() {
        Key k = block(0, 0, 0);
        assertFalse(bans.strike(k, "far", 2, 100, 50));
        assertFalse(bans.strike(k, "far", 2, 100, 50));
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertTrue(bans.strike(k, "far", 2, 100, 50));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertTrue(lines.get(0), lines.get(0).contains("far (3 tries)"));
    }

    @Test
    public void zeroAllowedBansOnTheFirstStrike() {
        assertTrue(bans.strike(block(0, 0, 0), "now", 0, 10, 50));
        assertTrue(lines.get(0).contains("now (1 try)"));
    }

    @Test
    public void aStrikeFromCloserStartsTheCountOver() {
        Key k = block(0, 0, 0);
        bans.strike(k, "r", 1, 100, 50);
        // closer by more than a block squared: a new try
        assertFalse(bans.strike(k, "r", 1, 90, 50));
        // closer by less: same try, second failure, out
        assertTrue(bans.strike(k, "r", 1, 89.5, 50));
    }

    @Test
    public void aStrikeWithABetterPickStartsTheCountOver() {
        Key k = block(0, 0, 0);
        bans.strike(k, "r", 1, 100, 50);
        bans.toolTier(3);
        assertFalse(bans.strike(k, "r", 1, 100, 50));
        assertTrue(bans.strike(k, "r", 1, 100, 50));
    }

    @Test
    public void theCountStartsOverOnceTheBanIsGone() {
        Key k = block(0, 0, 0);
        bans.tick(0);
        bans.strike(k, "r", 1, 100, 50);
        assertTrue(bans.strike(k, "r", 1, 100, 50));
        bans.tick(50);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
        assertFalse("one strike after the ban is a fresh first", bans.strike(k, "r", 1, 100, 50));
    }

    @Test
    public void aLoadWithoutAnUnloadIsNotAReload() {
        // a tracked block changing (a furnace going lit) sends a load for a chunk that never went anywhere
        bans.ban(block(17, 60, -1), "a", Bans.RUN, Until.CHUNK_RELOAD);
        bans.chunkLoaded(Dimension.OVERWORLD, 1, -1);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
        bans.chunkUnloaded(1, -1);
        bans.chunkLoaded(Dimension.OVERWORLD, 1, -1);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
    }

    @Test
    public void anUnloadOfAChunkWithNoReloadBanIsNotKept() {
        bans.chunkUnloaded(1, -1);
        // the ban comes after, so the next load is not a reload for it
        bans.ban(block(17, 60, -1), "a", Bans.RUN, Until.CHUNK_RELOAD);
        bans.chunkLoaded(Dimension.OVERWORLD, 1, -1);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
    }

    @Test
    public void aShortBanRunningOutDoesNotResetTheStrikes() {
        // the mining task's pair: a short ban of its own plus a strike, every stall
        Key k = block(0, 0, 0);
        bans.tick(0);
        for (int stall = 1; stall <= 3; stall++) {
            bans.ban(k, "mining got nowhere", 20);
            boolean out = bans.strike(k, "mining got nowhere", 2, 100, 1000);
            assertEquals("stall " + stall, stall == 3, out);
            bans.tick(stall * 30L);
        }
        assertTrue("the long one, from the strikes", bans.blockBanned(Dimension.OVERWORLD, 0, 0, 0));
    }

    @Test
    public void strikesOnAKeyThatIsAlreadyOutAreQuiet() {
        Key k = block(0, 0, 0);
        assertTrue(bans.strike(k, "r", 0, 100, 1000));
        int lines0 = lines.size();
        assertFalse(bans.strike(k, "r", 0, 100, 1000));
        assertFalse(bans.strike(k, "r", 0, 100, 1000));
        assertEquals(1, bans.count());
        assertEquals(lines0, lines.size());
    }

    @Test
    public void aPortalRoundTripIsAReload() {
        // no forget packet for the overworld ever reaches us under the overworld's name, leaving the dimension is the unload
        bans.ban(block(17, 60, -1), "a", Bans.RUN, Until.CHUNK_RELOAD);
        bans.dimensionLeft(Dimension.OVERWORLD);
        bans.chunkLoaded(Dimension.NETHER, 1, -1);
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
        bans.chunkLoaded(Dimension.OVERWORLD, 1, -1);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 17, 60, -1));
    }

    @Test
    public void anOldStrikeCountDecays() {
        Key k = block(0, 0, 0);
        bans.tick(0);
        bans.strike(k, "r", 1, 100, 50);
        bans.tick(50);
        assertFalse("the first one is as old as its ban would have been", bans.strike(k, "r", 1, 100, 50));
        bans.tick(60);
        assertTrue(bans.strike(k, "r", 1, 100, 50));
    }

    @Test
    public void aScopedBanIsOnlyForWhoAsks() {
        bans.banFor("detour", block(1, 2, 3), "gave up", Bans.RUN);
        assertFalse("the trackers ask without a scope", bans.blockBanned(Dimension.OVERWORLD, 1, 2, 3));
        assertTrue(bans.banned(block(1, 2, 3), "detour"));
        assertFalse(bans.banned(block(1, 2, 3), "someone else"));
        // and a plain ban counts for the scoped asker too
        bans.ban(block(4, 2, 3), "trap", Bans.RUN);
        assertTrue(bans.banned(block(4, 2, 3), "detour"));
    }

    @Test
    public void aScopedAndAPlainBanOfTheSameReasonAreTwoBans() {
        bans.banFor("detour", block(1, 2, 3), "r", Bans.RUN);
        assertTrue(bans.ban(block(1, 2, 3), "r", Bans.RUN));
        assertTrue(bans.blockBanned(Dimension.OVERWORLD, 1, 2, 3));
    }

    @Test
    public void aBatchIsOneLineAndOnlyCountsTheNewOnes() {
        bans.ban(block(0, 0, 0), "outpost", Bans.RUN);
        lines.clear();
        int n = bans.banAll(List.of(block(0, 0, 0), block(1, 0, 0), block(2, 0, 0)), "outpost", Bans.RUN, "logs near x");
        assertEquals(2, n);
        assertEquals(List.of("ban: + 2 logs near x, for the run"), lines);
        assertEquals(0, bans.banAll(List.of(block(1, 0, 0)), "outpost", Bans.RUN, "logs near x"));
        assertEquals(1, lines.size());
        assertEquals(3, bans.liftAll("outpost", k -> true, "logs near x"));
        assertEquals("ban: - 3 logs near x (lifted)", lines.get(1));
        assertEquals(2, lines.size());
    }

    // (Tuning log_far_surface) a batch's bans that run out together end in one line, as they began: a tree given up was twenty
    // lines at its end (look 88)
    @Test
    public void aBatchEndsInOneLine() {
        bans.tick(0);
        bans.banAll(List.of(block(0, 70, 0), block(1, 71, 0), block(0, 72, 1)), "tree stalled twice", 6000, "logs of the tree near 0 70 0");
        bans.ban(block(9, 9, 9), "test", 6000);
        lines.clear();
        bans.tick(6000);
        assertFalse(bans.blockBanned(Dimension.OVERWORLD, 1, 71, 0));
        assertEquals(List.of("ban: - block 9 9 9 (overworld), test (expired)", "ban: - 3 logs of the tree near 0 70 0, tree stalled twice (expired)"), lines);
    }

    // (Tuning lava_ban_grow) one mob let go of for lava by it again: 60 s, 120 s, 240 s, then for the run, until it hits us. a
    // spider across a lava pit was walked at again after each 60 s ban, seven times in nine minutes (the wide draw, 8 Dec 2026)
    @Test
    public void aLavaBanGrowsEachTimeTheSameMobEarnsItAgain() {
        Key spider = Key.entity(11);
        long t = 0;
        bans.tick(t);
        long[] lengths = new long[3];
        for (int round = 0; round < 3; round++) {
            assertTrue(bans.banGrowing(spider, "lava by it: spider", 1200, 3, Until.HIT_US));
            long start = t;
            while (bans.entityBanned(11)) {
                t += 20;
                bans.tick(t);
            }
            lengths[round] = t - start;
        }
        assertEquals(1200, lengths[0]);
        assertEquals(2400, lengths[1]);
        assertEquals(4800, lengths[2]);
        assertTrue(lines.toString(), lines.contains("ban: entity #11 again, ban 2 of it: 2 min or until it hits us (lava_ban_grow)"));
        assertTrue(bans.banGrowing(spider, "lava by it: spider", 1200, 3, Until.HIT_US));
        t += 1_000_000;
        bans.tick(t);
        assertTrue("the fourth lasts the run", bans.entityBanned(11));
        bans.hitBy(11);
        assertFalse("a hit proves it can reach us", bans.entityBanned(11));
        // off (no doublings): a minute every time, as before
        Key other = Key.entity(12);
        for (int i = 0; i < 3; i++) {
            assertTrue(bans.banGrowing(other, "lava by it: spider", 1200, 0, Until.HIT_US));
            long start = t;
            while (bans.entityBanned(12)) {
                t += 20;
                bans.tick(t);
            }
            assertEquals(1200, t - start);
        }
    }

    // (Tuning entity_ban_grow) one mob that strikes out again: 60 s, 120 s, 240 s, then for the run, until it hits us. the defence
    // picked one zombie it could not reach 25 times in 40 minutes, 60 s each time (test heel)
    @Test
    public void anEntityBanGrowsEachTimeItStrikesOutAgain() {
        Key zombie = Key.entity(7);
        long t = 0;
        bans.tick(t);
        long[] lengths = new long[3];
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 3; i++) assertFalse(bans.strikeGrowing(zombie, "couldn't reach zombie", 3, 100, 1200, 3, Until.HIT_US));
            assertTrue(bans.strikeGrowing(zombie, "couldn't reach zombie", 3, 100, 1200, 3, Until.HIT_US));
            long start = t;
            while (bans.entityBanned(7)) {
                t += 20;
                bans.tick(t);
            }
            lengths[round] = t - start;
        }
        assertEquals(1200, lengths[0]);
        assertEquals(2400, lengths[1]);
        assertEquals(4800, lengths[2]);
        assertTrue(lines.toString(), lines.contains("ban: entity #7 struck out again, ban 2 of it: 2 min or until it hits us (entity_ban_grow)"));
        for (int i = 0; i < 3; i++) bans.strikeGrowing(zombie, "couldn't reach zombie", 3, 100, 1200, 3, Until.HIT_US);
        assertTrue(bans.strikeGrowing(zombie, "couldn't reach zombie", 3, 100, 1200, 3, Until.HIT_US));
        assertTrue(lines.get(lines.size() - 1), lines.get(lines.size() - 1).endsWith("ban 4 of it: for the run or until it hits us (entity_ban_grow)"));
        bans.tick(t + 1_000_000);
        assertTrue("the fourth lasts while it cannot be reached", bans.entityBanned(7));
        bans.hitBy(7);
        assertFalse(bans.entityBanned(7));
        // another mob starts at 60 s
        for (int i = 0; i < 4; i++) bans.strikeGrowing(Key.entity(8), "couldn't reach zombie", 3, 100, 1200, 3, Until.HIT_US);
        bans.tick(t + 1_000_000 + 1200);
        assertFalse(bans.entityBanned(8));
    }

    // (entity_ban_grow) off, or for any other strike: every ban its own clock, the run over clears the rounds
    @Test
    public void noDoublingsIsTheOldStrike() {
        assertEquals(1200, Bans.growTicks(1200, 5, 0));
        assertEquals(1200, Bans.growTicks(1200, 0, 3));
        assertEquals(2400, Bans.growTicks(1200, 1, 3));
        assertEquals(4800, Bans.growTicks(1200, 2, 3));
        assertEquals(Bans.RUN, Bans.growTicks(1200, 3, 3));
        Key zombie = Key.entity(9);
        bans.tick(0);
        for (int i = 0; i < 4; i++) bans.strikeGrowing(zombie, "r", 3, 100, 1200, 3);
        bans.tick(1200);
        bans.clearRun("test");
        for (int i = 0; i < 4; i++) bans.strikeGrowing(zombie, "r", 3, 100, 1200, 3);
        bans.tick(2400);
        assertFalse("a new run starts the rounds over", bans.entityBanned(9));
    }
}
