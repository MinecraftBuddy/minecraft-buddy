package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import baritone.api.utils.BetterBlockPos;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.Test;

public class BasePortalTest {
    private static final BlockPos FEET = new BlockPos(0, 64, 0);

    // the base's portal in the loaded chunks counts though the cache gave none
    @Test
    public void aPortalTheCacheMissedIsKnownFromTheLoadedChunks() {
        List<BlockPos> loaded = List.of(new BlockPos(16, 64, 0), new BlockPos(17, 64, 0));
        List<BlockPos> merged = BasePortal.mergeNearest(loaded, List.of(), FEET, 25);
        assertEquals(loaded, merged);
    }

    // a cell both gave is there once, nearest first, whatever kind of position it came as
    @Test
    public void bothListsOnceAndNearestFirst() {
        List<BlockPos> loaded = List.of(new BlockPos(16, 64, 0), new BlockPos(17, 64, 0));
        List<BlockPos> cached = List.of(new BetterBlockPos(17, 64, 0), new BlockPos(300, 70, 0), new BlockPos(5, 64, 0));
        List<BlockPos> merged = BasePortal.mergeNearest(loaded, cached, FEET, 25);
        assertEquals(List.of(new BlockPos(5, 64, 0), new BlockPos(16, 64, 0), new BlockPos(17, 64, 0), new BlockPos(300, 70, 0)), merged);
    }

    // the tracker's 25 a kind: the far ones go
    @Test
    public void cappedAtMaxKeepingTheNearest() {
        List<BlockPos> loaded = List.of(new BlockPos(3, 64, 0), new BlockPos(1, 64, 0));
        List<BlockPos> cached = List.of(new BlockPos(2, 64, 0), new BlockPos(900, 64, 0));
        assertEquals(List.of(new BlockPos(1, 64, 0), new BlockPos(2, 64, 0)), BasePortal.mergeNearest(loaded, cached, FEET, 2));
    }

    @Test
    public void nothingToMergeIsNothing() {
        assertTrue(BasePortal.mergeNearest(List.of(), List.of(), FEET, 25).isEmpty());
    }

    @Test
    public void theBuildLineSaysWhyNoneCounted() {
        assertEquals("no scan had looked for one yet", BasePortal.whyNone(true, false, 0, null, 0));
        assertEquals("none in the loaded chunks within 128 blocks nor in the pather's cache", BasePortal.whyNone(true, true, 0, null, 0));
        assertEquals("none in the pather's cache", BasePortal.whyNone(false, true, 0, null, 0));
        assertEquals("6 portal cells known, none to walk into (gone, no cell to stand in, or past 2000 blocks), the nearest at 10, 64, -3, 11 blocks off",
                BasePortal.whyNone(true, true, 6, new BlockPos(10, 64, -3), 10.6));
    }
}
