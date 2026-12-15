package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import baritone.api.utils.BetterBlockPos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.junit.Test;

public class BaseBedTest {
    private static final BlockPos FEET = new BlockPos(0, 64, 0);
    // the colours stand in for the bed blocks: the merge only needs a kind per cell
    private static final String RED = "red_bed", WHITE = "white_bed", BLUE = "blue_bed";

    private static Map<String, List<BlockPos>> cached(Object... kindsAndLists) {
        Map<String, List<BlockPos>> m = new HashMap<>();
        for (int i = 0; i < kindsAndLists.length; i += 2) {
            @SuppressWarnings("unchecked")
            List<BlockPos> list = (List<BlockPos>) kindsAndLists[i + 1];
            m.put((String) kindsAndLists[i], list);
        }
        return m;
    }

    // the base's red bed 15 blocks off, which the cache never had, counts; the cache's far white bed stays
    @Test
    public void aBedTheCacheMissedIsKnownFromTheLoadedChunks() {
        BlockPos foot = new BlockPos(15, 64, 0), head = new BlockPos(15, 64, 1);
        Map<BlockPos, String> world = Map.of(foot, RED, head, RED);
        Map<String, List<BlockPos>> out = BaseBed.mergeByKind(List.of(foot, head), world::get,
                cached(RED, List.of(), WHITE, List.of(new BlockPos(90, 64, 0))), FEET, 25);
        assertEquals(List.of(foot, head), out.get(RED));
        assertEquals(List.of(new BlockPos(90, 64, 0)), out.get(WHITE));
    }

    // each hit goes to its own colour, nearest first, once though the cache gave it too
    @Test
    public void eachColourItsOwnListNearestFirstAndOnce() {
        BlockPos red = new BlockPos(20, 64, 0), blue = new BlockPos(5, 64, 0), blueFar = new BlockPos(40, 64, 0);
        Map<BlockPos, String> world = Map.of(red, RED, blue, BLUE, blueFar, BLUE);
        Map<String, List<BlockPos>> out = BaseBed.mergeByKind(List.of(blueFar, red, blue), world::get,
                cached(RED, List.of(new BetterBlockPos(20, 64, 0)), BLUE, List.of()), FEET, 25);
        assertEquals(List.of(red), out.get(RED));
        assertEquals(List.of(blue, blueFar), out.get(BLUE));
    }

    // a kind not asked for, or a cell gone since the look, goes nowhere; a kind with nothing seen keeps the cache's own list
    @Test
    public void whatWasNotAskedForOrIsGoneIsDropped() {
        BlockPos gone = new BlockPos(3, 64, 0), white = new BlockPos(4, 64, 0);
        Map<BlockPos, String> world = new HashMap<>();
        world.put(white, WHITE);
        List<BlockPos> redCached = List.of(new BlockPos(70, 64, 0));
        Map<String, List<BlockPos>> out = BaseBed.mergeByKind(List.of(gone, white), world::get, cached(RED, redCached), FEET, 25);
        assertEquals(1, out.size());
        assertSame(redCached, out.get(RED));
        assertFalse(out.containsKey(WHITE));
    }

    // the tracker's count a kind: the far ones go
    @Test
    public void cappedAtMaxKeepingTheNearest() {
        BlockPos a = new BlockPos(1, 64, 0), b = new BlockPos(2, 64, 0), c = new BlockPos(3, 64, 0);
        Map<BlockPos, String> world = Map.of(a, RED, c, RED);
        Map<String, List<BlockPos>> out = BaseBed.mergeByKind(List.of(c, a), world::get, cached(RED, List.of(b, new BlockPos(900, 64, 0))), FEET, 2);
        assertEquals(List.of(a, b), out.get(RED));
    }

    @Test
    public void nothingTrackedIsNothing() {
        assertTrue(BaseBed.mergeByKind(List.of(new BlockPos(1, 64, 0)), p -> RED, new HashMap<String, List<BlockPos>>(), FEET, 25).isEmpty());
    }
}
