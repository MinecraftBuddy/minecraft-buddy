package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import org.junit.Test;

// (base_portal_cast) the portal at home: which way the bag makes it, what the stocking pass takes for a cast, and where the
// frame goes near the bed
public class HomePortalTest {

    private static final BlockPos BED = new BlockPos(0, 64, 0);
    private static final int GUARD = 16;

    // ---------- the way and the pass ----------

    @Test
    public void theObsidianGoesIntoTheSidesSoACastWantsThatManyLavaBucketsFewer() {
        assertEquals(10, HomePortal.lavaFor(0));
        assertEquals(6, HomePortal.lavaFor(4));
        assertEquals(4, HomePortal.lavaFor(6));
        // the top two and the bottom two are always cast
        assertEquals(4, HomePortal.lavaFor(9));
        assertEquals(10, HomePortal.lavaFor(-1));
    }

    @Test
    public void tenObsidianAndAFlintMakeAFrame() {
        assertEquals(HomePortal.Way.OBSIDIAN, HomePortal.way(12, 0, false, true));
        assertEquals(HomePortal.Way.OBSIDIAN, HomePortal.way(10, 10, true, true));
    }

    @Test
    public void lavaBucketsAWaterBucketAndAFlintMakeACast() {
        assertEquals(HomePortal.Way.LAVA, HomePortal.way(0, 10, true, true));
        assertEquals(HomePortal.Way.LAVA, HomePortal.way(4, 6, true, true));
    }

    @Test
    public void shortOfEitherMakesNone() {
        assertEquals(HomePortal.Way.NONE, HomePortal.way(0, 9, true, true));
        assertEquals(HomePortal.Way.NONE, HomePortal.way(4, 5, true, true));
        assertEquals(HomePortal.Way.NONE, HomePortal.way(0, 10, false, true));
        assertEquals(HomePortal.Way.NONE, HomePortal.way(12, 10, true, false));
        assertEquals(HomePortal.Way.NONE, HomePortal.way(0, 0, true, true));
        String why = HomePortal.whyNone(0, 0, true, true);
        assertTrue(why, why.contains("0 obsidian of 10") && why.contains("0 lava buckets of 10"));
    }

    // the rig's base with no portal and twelve obsidian (BASEPORTAL=none): the loadout's obsidian is enough, no lava
    @Test
    public void aBaseWithTwelveObsidianTakesNoLava() {
        assertEquals(List.of(), HomePortal.packLines(true, false, 12, 0, 1, 1));
        assertEquals(List.of(), HomePortal.packLines(true, false, 10, 10, 1, 1));
    }

    // no portal and no obsidian, nor lava (BASEPORTAL=bare): nothing for a cast, the world
    @Test
    public void aBareBaseTakesNothingForACast() {
        assertEquals(List.of(), HomePortal.packLines(true, false, 0, 0, 1, 1));
    }

    // no portal, no obsidian, ten lava buckets, a water bucket and a flint (BASEPORTAL=lava): the ten buckets, whatever the
    // bag's room, and the water bucket and the flint
    @Test
    public void aBaseWithLavaBucketsTakesTenForACast() {
        List<BasePack.Line> lines = HomePortal.packLines(true, false, 0, 10, 1, 1);
        assertEquals(4, lines.size());
        BasePack.Line lava = lines.get(0);
        assertEquals(List.of("lava_bucket"), lava.any());
        assertEquals(10, lava.count());
        assertTrue(lava.whole());
        assertFalse(lava.stock());
        assertEquals(List.of("water_bucket"), lines.get(1).any());
        assertEquals(List.of("flint_and_steel"), lines.get(2).any());
    }

    // the cast's mould and the way out: 64 blocks, after the lava buckets, whatever room the bag has (the loadout's blocks are a
    // stock that waits while the bag is nearly full, and a cast went up with 16)
    @Test
    public void aCastAtHomePacksTheBlocksOfItsMould() {
        List<BasePack.Line> lines = HomePortal.packLines(true, false, 0, 10, 1, 1);
        BasePack.Line blocks = lines.get(lines.size() - 1);
        assertTrue(blocks.any().contains("cobblestone"));
        assertEquals(HomePortal.CAST_BLOCKS, blocks.count());
        assertEquals(64, blocks.count());
        assertTrue(blocks.whole());
        assertFalse(blocks.stock());
        // with five free slots, the 16 of the first blocks line in the bag and the lava buckets taken: the 48 more still come
        Map<String, Integer> bag = Map.of("cobblestone", 16, "lava_bucket", 10, "water_bucket", 1, "flint_and_steel", 1);
        Map<String, Integer> base = Map.of("cobblestone", 128);
        BasePack.Take t = BasePack.next(lines, id -> bag.getOrDefault(id, 0), id -> base.getOrDefault(id, 0), new HashSet<>(), 5);
        assertNotNull(t);
        assertEquals("cobblestone", t.id());
        assertEquals(48, t.count());
        // no cast, no blocks for it
        assertEquals(List.of(), HomePortal.packLines(true, true, 0, 10, 1, 1));
    }

    // the obsidian the base has counts: four in the sides, six lava buckets for the rest
    @Test
    public void someObsidianTakesThatManyLavaBucketsFewer() {
        List<BasePack.Line> lines = HomePortal.packLines(true, false, 4, 8, 1, 1);
        assertEquals(6, lines.get(0).count());
    }

    @Test
    public void noCastWhenAPortalStandsOrTheWayIsNotTheNetherOrSomethingIsShort() {
        assertEquals(List.of(), HomePortal.packLines(true, true, 0, 10, 1, 1));
        assertEquals(List.of(), HomePortal.packLines(false, false, 0, 10, 1, 1));
        assertEquals(List.of(), HomePortal.packLines(true, false, 0, 9, 1, 1));
        assertEquals(List.of(), HomePortal.packLines(true, false, 0, 10, 0, 1));
        assertEquals(List.of(), HomePortal.packLines(true, false, 0, 10, 1, 0));
    }

    // a bag with five free slots takes the cast's lava buckets all the same, not the stocks
    @Test
    public void theCastsLavaIsTakenWithTheBagNearlyFull() {
        List<BasePack.Line> lines = List.of(new BasePack.Line("food", List.of("bread"), 32),
                HomePortal.packLines(true, false, 0, 10, 1, 1).get(0));
        Map<String, Integer> base = Map.of("bread", 32, "lava_bucket", 10);
        BasePack.Take t = BasePack.next(lines, id -> 0, id -> base.getOrDefault(id, 0), new HashSet<>(), 5);
        assertNotNull(t);
        assertEquals("lava_bucket", t.id());
        assertEquals(10, t.count());
    }

    // ---------- the frame and its site ----------

    @Test
    public void theFramesTenCellsStandInOnePlaneWithoutCorners() {
        BlockPos o = new BlockPos(100, 64, 200);
        List<BlockPos> f = HomePortal.frame(o);
        assertEquals(10, f.size());
        assertEquals(10, Set.copyOf(f).size());
        for (BlockPos c : f) assertEquals(100, c.getX());
        assertTrue(f.contains(o.below()));
        assertTrue(f.contains(o.offset(0, 3, 1)));
        assertTrue(f.contains(o.offset(0, 2, -1)));
        assertTrue(f.contains(o.offset(0, 0, 2)));
        assertFalse(f.contains(o.offset(0, -1, -1)));
        assertFalse(f.contains(o.offset(0, 3, 2)));
        // the sides first, each column bottom up
        assertEquals(List.of(o.offset(0, 0, -1), o.offset(0, 1, -1), o.offset(0, 2, -1), o.offset(0, 0, 2), o.offset(0, 1, 2), o.offset(0, 2, 2)),
                f.subList(0, HomePortal.SIDES));
    }

    // a flat world of natural ground under the bed's feet; cells set apart from it
    private static final class Flat implements HomePortal.Grid {
        final int top;
        final Map<BlockPos, HomePortal.Cell> set = new HashMap<>();

        Flat(int top) {
            this.top = top;
        }

        Flat put(BlockPos p, HomePortal.Cell c) {
            set.put(p, c);
            return this;
        }

        Flat fill(BlockPos a, BlockPos b, HomePortal.Cell c) {
            for (BlockPos p : BlockPos.betweenClosed(a, b)) set.put(p.immutable(), c);
            return this;
        }

        @Override
        public HomePortal.Cell at(int x, int y, int z) {
            HomePortal.Cell c = set.get(new BlockPos(x, y, z));
            if (c != null) return c;
            return y < top ? HomePortal.Cell.FIRM : HomePortal.Cell.OPEN;
        }
    }

    @Test
    public void onFlatGroundTheSiteIsTheNearestOutsideTheGuardsBox() {
        BlockPos s = HomePortal.site(new Flat(64), BED, GUARD, List.of());
        // the region reaches two blocks back across x: 19 is the first origin whose region is out of the 16
        assertEquals(new BlockPos(19, 64, 0), s);
        assertTrue(HomePortal.outsideGuard(s, BED, GUARD));
        assertFalse(HomePortal.outsideGuard(new BlockPos(18, 64, 0), BED, GUARD));
        assertEquals(0, HomePortal.dig(new Flat(64), s));
    }

    @Test
    public void theSiteKeepsWithinReachOfTheBed() {
        BlockPos s = HomePortal.site(new Flat(64), BED, GUARD, List.of());
        assertTrue(Math.hypot(s.getX(), s.getZ()) <= HomePortal.SITE_NEAR);
    }

    @Test
    public void noLavaOrWaterInTheRegion() {
        Flat g = new Flat(64).put(new BlockPos(21, 63, 3), HomePortal.Cell.WET);
        BlockPos s = HomePortal.site(g, BED, GUARD, List.of());
        assertNotNull(s);
        // the region round s (x - 2 to x + 3, z - 3 to z + 4) leaves the water out
        assertFalse(s.toShortString(), s.getX() >= 18 && s.getX() <= 23 && s.getZ() >= -1 && s.getZ() <= 6);
        assertEquals(new BlockPos(19, 64, -2), s);
        assertEquals(-1, HomePortal.dig(g, new BlockPos(19, 64, 0)));
    }

    // a path of bricks is stood on beside the frame, never broken for its bottom
    @Test
    public void aBuiltFloorIsNoPlaceForTheFramesBottom() {
        Flat g = new Flat(64).fill(new BlockPos(17, 63, -30), new BlockPos(24, 63, 30), HomePortal.Cell.BUILT);
        assertEquals(-1, HomePortal.dig(g, new BlockPos(19, 64, 0)));
        Flat side = new Flat(64).fill(new BlockPos(18, 63, -1), new BlockPos(18, 63, 2), HomePortal.Cell.BUILT);
        assertEquals(0, HomePortal.dig(side, new BlockPos(19, 64, 0)));
        BlockPos s = HomePortal.site(g, BED, GUARD, List.of());
        assertNotNull(s);
        assertTrue(s.toShortString(), s.getX() < 17 || s.getX() > 24);
    }

    @Test
    public void aFlowerIsBrokenButABlockSomeonePutThereIsNot() {
        Flat flower = new Flat(64).put(new BlockPos(19, 64, 0), HomePortal.Cell.LOOSE);
        assertEquals(1, HomePortal.dig(flower, new BlockPos(19, 64, 0)));
        Flat chest = new Flat(64).put(new BlockPos(20, 65, 1), HomePortal.Cell.HARD);
        assertEquals(-1, HomePortal.dig(chest, new BlockPos(19, 64, 0)));
        Flat wall = new Flat(64).put(new BlockPos(18, 66, 2), HomePortal.Cell.BUILT);
        assertEquals(-1, HomePortal.dig(wall, new BlockPos(19, 64, 0)));
        // with a flower at the nearest spot a clear one a block further is taken
        BlockPos s = HomePortal.site(flower, BED, GUARD, List.of());
        assertEquals(0, HomePortal.dig(flower, s));
    }

    @Test
    public void aSiteGivenUpKeepsTheNextAway() {
        BlockPos first = HomePortal.site(new Flat(64), BED, GUARD, List.of());
        BlockPos next = HomePortal.site(new Flat(64), BED, GUARD, List.of(first));
        assertNotNull(next);
        assertTrue(Math.hypot(next.getX() - first.getX(), next.getZ() - first.getZ()) >= HomePortal.SITE_AWAY);
    }

    @Test
    public void theGroundAFewBlocksUpOrDownStillCounts() {
        BlockPos s = HomePortal.site(new Flat(67), BED, GUARD, List.of());
        assertEquals(new BlockPos(19, 67, 0), s);
        assertNull(HomePortal.site(new Flat(64 + HomePortal.SITE_DY + 1), BED, GUARD, List.of(), false));
    }

    // (base_portal_site_wide) the third pass: ground 7 to 16 up or down, found only with it; beyond 16 none
    @Test
    public void theWidePassFindsGroundFurtherUpOrDown() {
        BlockPos s = HomePortal.site(new Flat(64 + HomePortal.SITE_DY + 1), BED, GUARD, List.of(), true);
        assertNotNull(s);
        assertEquals(64 + HomePortal.SITE_DY + 1, s.getY());
        assertNull(HomePortal.site(new Flat(64 + HomePortal.SITE_DY_WIDE + 1), BED, GUARD, List.of(), true));
    }

    @Test
    public void allWaterIsNoSite() {
        HomePortal.Grid sea = (x, y, z) -> y < 64 ? HomePortal.Cell.WET : HomePortal.Cell.OPEN;
        assertNull(HomePortal.site(sea, BED, GUARD, List.of()));
    }
}
