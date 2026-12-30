package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.BeeNest.Step;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.junit.Before;
import org.junit.Test;

// (nest_known) the nest an order of honeycomb shears: kept by the scan, and what is done about it in which order
public class BeeNestTest {

    @Before
    public void setUp() {
        ItemFixture.boot();
    }

    @Test
    public void theScanKeepsANestForAltoclefOnly() {
        assertTrue(BeeNest.kept(Blocks.BEE_NEST.defaultBlockState(), true));
        assertFalse(BeeNest.kept(Blocks.BEE_NEST.defaultBlockState(), false));
        // a hive is somebody's
        assertFalse(BeeNest.kept(Blocks.BEEHIVE.defaultBlockState(), true));
        assertFalse(BeeNest.kept(Blocks.OAK_LOG.defaultBlockState(), true));
    }

    // a nest in view, peacefully: the campfire in the bag, the shears, the campfire put down, honey, in that order
    @Test
    public void inView() {
        assertEquals(Step.GET_FIRE, BeeNest.step(true, true, true, false, false, false, 0, true));
        assertEquals(Step.GET_SHEARS, BeeNest.step(true, true, true, false, true, false, 5, true));
        assertEquals(Step.PLACE_FIRE, BeeNest.step(true, true, true, false, true, true, 5, true));
        assertEquals(Step.GET_SHEARS, BeeNest.step(true, true, true, true, false, false, 5, true));
        assertEquals(Step.WAIT, BeeNest.step(true, true, true, true, false, true, 4, true));
        assertEquals(Step.GO, BeeNest.step(true, true, true, true, false, true, 4, false));
        assertEquals(Step.SHEAR, BeeNest.step(true, true, true, true, false, true, 5, false));
    }

    // out of view every block reads as air: the nest is not forgotten and its honey not read, the buddy goes back to it
    @Test
    public void outOfView() {
        assertEquals(Step.GET_SHEARS, BeeNest.step(false, false, true, true, false, false, 0, false));
        assertEquals(Step.GO, BeeNest.step(false, false, true, true, false, true, 0, false));
        assertEquals(Step.GO, BeeNest.step(false, false, true, false, true, true, 0, false));
    }

    @Test
    public void aNestThatIsGoneIsForgotten() {
        assertEquals(Step.FORGET, BeeNest.step(true, false, true, true, false, true, 0, true));
    }

    @Test
    public void withoutACampfireWanted() {
        assertEquals(Step.SHEAR, BeeNest.step(true, true, false, false, false, true, 5, true));
    }

    private static BeeNest.Nest nest(int x, double distance, int honey, long since) {
        return new BeeNest.Nest(new BlockPos(x, 70, 0), distance, BeeNest.rank(honey, since));
    }

    // cascade, realfort-honing-proef run 1: the near nest stood at no honey for 23 minutes, the one sheared before filled again
    @Test
    public void aNestThatFilledBeforeGoesBeforeANearerUnknownOne() {
        assertEquals(1, BeeNest.best(List.of(nest(2, 10, 0, -1), nest(1, 137, -1, 5700))).pos().getX());
        // a full one in view goes before both
        assertEquals(3, BeeNest.best(List.of(nest(2, 10, 0, -1), nest(1, 137, -1, 9000), nest(3, 60, 5, -1))).pos().getX());
        // nothing known of any: the nearest
        assertEquals(2, BeeNest.best(List.of(nest(1, 137, -1, -1), nest(2, 10, 0, -1))).pos().getX());
    }

    @Test
    public void theWaitIsLeftOnlyForANestThatIsOrMayBeFull() {
        int here = BeeNest.rank(0, 2000);
        assertTrue(BeeNest.rather(nest(1, 50, 5, -1), here));
        assertTrue(BeeNest.rather(nest(1, 137, -1, BeeNest.REFILL), here));
        assertFalse(BeeNest.rather(nest(1, 137, -1, BeeNest.REFILL - 1), here));
        assertFalse(BeeNest.rather(nest(1, 20, 3, -1), BeeNest.rank(0, -1)));
        assertFalse(BeeNest.rather(null, here));
        // a maybe out of the server's reach: only from a nest nothing is known of; one seen full from anywhere
        assertFalse(BeeNest.rather(nest(1, 290, -1, BeeNest.REFILL), here));
        assertTrue(BeeNest.rather(nest(1, 290, -1, BeeNest.REFILL), BeeNest.rank(0, -1)));
        // a server that runs five chunks round a player: one 137 off has stood still
        assertFalse(BeeNest.rather(nest(1, 137, -1, BeeNest.REFILL), here, BeeNest.reach(5)));
        assertTrue(BeeNest.rather(nest(1, 70, -1, BeeNest.REFILL), here, BeeNest.reach(5)));
        assertEquals(BeeNest.REACH, BeeNest.reach(12), 0);
        assertEquals(BeeNest.REACH, BeeNest.reach(0), 0);
    }

    // cells from right under the nest down: '.' open, '#' ground, 'x' in the way and no ground (a fence, water)
    private static int fire(String cells) {
        boolean[] open = new boolean[cells.length()], solid = new boolean[cells.length()];
        for (int i = 0; i < cells.length(); i++) {
            open[i] = cells.charAt(i) == '.';
            solid[i] = cells.charAt(i) == '#';
        }
        return BeeNest.fireBelow(open, solid);
    }

    @Test
    public void theCampfireGoesOnTheGroundInReachOfItsSmoke() {
        assertEquals(1, fire(".#####"));
        assertEquals(2, fire("..####"));
        assertEquals(4, fire("....##"));
        assertEquals(5, fire(".....#"));
        // the ground too far down, or something in the way: against the trunk, as before
        assertEquals(2, fire("......"));
        assertEquals(2, fire("...x##"));
        assertEquals(2, fire("######"));
    }

    @Test
    public void aNestFoundNotFullStartsItsClockOver() {
        BeeNest.forgetAll();
        BlockPos a = new BlockPos(1000, 70, 1000);
        BeeNest.sheared(a, 1000);
        BeeNest.notFull(a, 1000 + BeeNest.REFILL - 1);
        assertEquals(BeeNest.REFILL - 1, BeeNest.since(a, 1000 + BeeNest.REFILL - 1));
        BeeNest.notFull(a, 1000 + BeeNest.REFILL);
        assertEquals(0, BeeNest.since(a, 1000 + BeeNest.REFILL));
        // a nest never sheared stays unknown
        BlockPos b = new BlockPos(1100, 70, 1000);
        BeeNest.notFull(b, 9000);
        assertEquals(-1, BeeNest.since(b, 9000));
        BeeNest.forgetAll();
    }

    @Test
    public void shearedNestsAreRememberedUntilTheClockGoesBack() {
        BlockPos a = new BlockPos(1000, 70, 1000);
        BlockPos b = new BlockPos(1100, 70, 1000);
        BeeNest.sheared(a, 50_000);
        assertEquals(4000, BeeNest.since(a, 54_000));
        assertEquals(-1, BeeNest.since(b, 54_000));
        // another world, an earlier clock
        BeeNest.sheared(b, 100);
        assertEquals(-1, BeeNest.since(a, 200));
        assertFalse(BeeNest.shearedNests().contains(a));
        BeeNest.forget(b);
        assertFalse(BeeNest.shearedNests().contains(b));
    }

    // (nest_wait) a nest whose honey stays put through four minutes of day is let go, and passed over for half a day
    @Test
    public void aNestThatDoesNotFillIsLetGoForAWhile() {
        BeeNest.forgetAll();
        assertFalse(BeeNest.letGo(BeeNest.STALE - 1));
        assertTrue(BeeNest.letGo(BeeNest.STALE));
        BlockPos nest = new BlockPos(10, 70, 10);
        assertFalse(BeeNest.letGone(nest, 1000));
        BeeNest.letGo(nest, 1000, false);
        assertTrue(BeeNest.letGone(nest, 1000));
        assertTrue(BeeNest.letGone(nest, 1000 + BeeNest.STALE_FOR - 1));
        assertFalse(BeeNest.letGone(nest, 1000 + BeeNest.STALE_FOR));
        // another nest is not touched; a clock gone back (another world) holds nothing; a fresh run forgets
        assertFalse(BeeNest.letGone(new BlockPos(11, 70, 10), 1000));
        assertFalse(BeeNest.letGone(nest, 1000 - BeeNest.EMPTY_FOR));
        BeeNest.forgetAll();
        assertFalse(BeeNest.letGone(nest, 1000));
    }

    // honing7-trap run 1: three nests at no honey, each back in the running before the last was let go
    @Test
    public void anEmptyNestStaysLetGoForTheOrder() {
        BeeNest.forgetAll();
        BlockPos nest = new BlockPos(10, 70, 10);
        BeeNest.letGo(nest, 1000, true);
        assertTrue(BeeNest.letGone(nest, 1000 + BeeNest.STALE_FOR));
        assertTrue(BeeNest.letGone(nest, 1000 + 40 * 1200));
        BeeNest.forgetAll();
    }

    @Test
    public void onlyANestAtNoHoneyNeverShearedIsPassedOverOnSight() {
        assertTrue(BeeNest.hopeless(0, false, false, false));
        assertTrue(BeeNest.hopeless(0, false, true, true));
        assertFalse(BeeNest.hopeless(0, false, false, true));
        assertFalse(BeeNest.hopeless(1, false, true, false));
        assertFalse(BeeNest.hopeless(0, true, false, false));
    }

    // herkans4 run 11: a nest seen full stays one until it is seen otherwise
    @Test
    public void aNestSeenFullIsRemembered() {
        BeeNest.forgetAll();
        BlockPos nest = new BlockPos(10, 70, 10);
        assertFalse(BeeNest.seenFull(nest));
        BeeNest.seen(nest, true);
        assertTrue(BeeNest.seenFull(nest));
        assertEquals(List.of(nest), BeeNest.fullNests());
        BeeNest.seen(nest, false);
        assertFalse(BeeNest.seenFull(nest));
        BeeNest.seen(nest, true);
        BeeNest.forgetAll();
        assertFalse(BeeNest.seenFull(nest));
    }

    @Test
    public void rainCountsTowardLettingGoAndAClearNightDoesNot() {
        assertTrue(BeeNest.waitCounts(true, false));
        assertTrue(BeeNest.waitCounts(true, true));
        assertTrue(BeeNest.waitCounts(false, true));
        assertFalse(BeeNest.waitCounts(false, false));
    }

    // (nest_shorn_empty) shorn, and a whole wait of clear day without honey: its bees are gone. Rain in the wait says nothing
    @Test
    public void aShornNestWithoutHoneyThroughAClearDayIsEmpty() {
        assertTrue(BeeNest.empty(0, true, BeeNest.STALE));
        assertFalse(BeeNest.empty(0, true, BeeNest.STALE - 1));
        assertFalse(BeeNest.empty(3, true, BeeNest.STALE));
        assertTrue(BeeNest.empty(0, false, 0));
    }
}
