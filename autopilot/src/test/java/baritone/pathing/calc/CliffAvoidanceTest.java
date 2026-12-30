package baritone.pathing.calc;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.CliffAvoidance;
import baritone.utils.BlockStateInterface;
import baritone.utils.ToolSet;
import baritone.utils.pathing.BetterWorldBorder;
import baritone.utils.pathing.Favoring;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

// a node with a drop within two blocks pays CliffAvoidance.NODE_COST, in the nether only. same fake world as
// PortalAvoidanceTest, and the same skip when there's no shadow BaritoneAPI around
public class CliffAvoidanceTest {

    private static final class MapWorld extends BlockStateInterface {
        final Map<Long, BlockState> blocks = new HashMap<>();
        final Set<Long> unloaded = new HashSet<>();

        MapWorld() {
            super(new BetterWorldBorder(new WorldBorder()), -64, 384);
        }

        void set(int x, int y, int z, BlockState s) {
            blocks.put(BlockPos.asLong(x, y, z), s);
        }

        @Override
        protected BlockState getUncached(int x, int y, int z) {
            // y comes in shifted by -minY
            return blocks.getOrDefault(BlockPos.asLong(x, y - 64, z), Blocks.AIR.defaultBlockState());
        }

        @Override
        public boolean isLoaded(int x, int z) {
            return !unloaded.contains(BlockPos.asLong(x, 0, z));
        }

        @Override
        public boolean worldContainsLoadedChunk(int x, int z) {
            return isLoaded(x, z);
        }
    }

    private static final class Ctx extends CalculationContext {
        Ctx(BlockStateInterface bsi, boolean nether) {
            this(bsi, nether, false);
        }

        // bag: blocks to bridge with
        Ctx(BlockStateInterface bsi, boolean nether, boolean bag) {
            this(bsi, nether, bag, 20.0);
        }

        Ctx(BlockStateInterface bsi, boolean nether, boolean bag, double hp) {
            super(null, true, null, null, bsi, new ToolSet(null) {
                @Override
                public double getStrVsBlock(BlockState state) {
                    float hardness = state.getBlock().defaultDestroyTime();
                    return hardness < 0 ? -1 : hardness == 0 ? 1 : 8.0 / (hardness * 30);
                }
            }, bag, false, true, 0, 1.0f, hp, false);
            // no world to ask which dimension this is, so the test says
            this.cliffEdges = nether;
        }
    }

    private Settings settings;
    private boolean potions;

    @Before
    public void setUp() {
        ItemFixture.boot();
        try {
            settings = BaritoneAPI.getSettings();
        } catch (Throwable t) {
            Assume.assumeNoException("needs the shadow BaritoneAPI from the bench harness", t);
        }
        potions = settings.considerPotionEffects.value;
        settings.considerPotionEffects.value = false;
    }

    @After
    public void tearDown() {
        if (settings != null) {
            settings.considerPotionEffects.value = potions;
        }
    }

    // a shelf of stone at y 63 from x -8 to 6, 15 wide in z, with nothing below it and nothing past x = 6
    private static MapWorld shelf() {
        MapWorld w = new MapWorld();
        for (int x = -8; x <= 6; x++) {
            for (int z = -7; z <= 7; z++) {
                w.set(x, 63, z, Blocks.STONE.defaultBlockState());
            }
        }
        return w;
    }

    private static double cost(MapWorld w, int x, int z) {
        return CliffAvoidance.penalty(new Ctx(w, true), new CliffAvoidance.Memo(), x, 64, z);
    }

    @Test
    public void theMiddleOfTheShelfIsFree() {
        assertEquals(0, cost(shelf(), 0, 0), 0);
        // two blocks from the edge: the columns two out are the last ones with a floor
        assertEquals(0, cost(shelf(), 4, 0), 0);
    }

    @Test
    public void aDropWithinTwoBlocksCosts() {
        // x = 7 is air all the way down
        assertEquals(CliffAvoidance.NODE_COST, cost(shelf(), 5, 0), 0);
        assertEquals(CliffAvoidance.NODE_COST, cost(shelf(), 6, 0), 0);
    }

    @Test
    public void aDropOnlyOnTheDiagonalCounts() {
        // one missing corner of the 5x5, everything else is floor
        MapWorld w = shelf();
        for (int x = 7; x <= 8; x++) {
            for (int z = -7; z <= 7; z++) {
                w.set(x, 63, z, Blocks.STONE.defaultBlockState());
            }
        }
        w.set(7, 63, 2, Blocks.AIR.defaultBlockState());
        assertEquals(CliffAvoidance.NODE_COST, cost(w, 5, 0), 0);
        assertEquals(0, cost(w, 5, -1), 0);
    }

    @Test
    public void theFloorHasToBeCloseEnough() {
        // a ledge at y 56 is the 8th block down from feet at 64, 55 is the 9th
        MapWorld near = shelf();
        near.set(7, 56, 0, Blocks.STONE.defaultBlockState());
        near.set(8, 56, 0, Blocks.STONE.defaultBlockState());
        assertEquals(CliffAvoidance.NODE_COST, cost(near, 5, 0), 0); // the other z rows are still sheer
        MapWorld nearEverywhere = shelf();
        MapWorld farEverywhere = shelf();
        for (int x = 7; x <= 8; x++) {
            for (int z = -7; z <= 7; z++) {
                nearEverywhere.set(x, 56, z, Blocks.STONE.defaultBlockState());
                farEverywhere.set(x, 55, z, Blocks.STONE.defaultBlockState());
            }
        }
        assertEquals(0, cost(nearEverywhere, 6, 0), 0);
        assertEquals(CliffAvoidance.NODE_COST, cost(farEverywhere, 6, 0), 0);
    }

    @Test
    public void lavaWithinTheScanIsACliffEvenWithAFloorBelowIt() {
        MapWorld lava = shelf();
        MapWorld ledge = shelf();
        for (int x = 7; x <= 8; x++) {
            for (int z = -7; z <= 7; z++) {
                lava.set(x, 60, z, Blocks.LAVA.defaultBlockState());
                lava.set(x, 50, z, Blocks.STONE.defaultBlockState());
                ledge.set(x, 60, z, Blocks.STONE.defaultBlockState());
            }
        }
        assertEquals(CliffAvoidance.NODE_COST, cost(lava, 6, 0), 0);
        assertEquals(0, cost(ledge, 6, 0), 0);
    }

    @Test
    public void waterIsSomethingToLandIn() {
        MapWorld w = shelf();
        for (int x = 7; x <= 8; x++) {
            for (int z = -7; z <= 7; z++) {
                w.set(x, 58, z, Blocks.WATER.defaultBlockState());
            }
        }
        assertEquals(0, cost(w, 6, 0), 0);
    }

    @Test
    public void aWallIsNotADrop() {
        MapWorld w = shelf();
        for (int z = -7; z <= 7; z++) {
            w.set(7, 64, z, Blocks.NETHERRACK.defaultBlockState());
            w.set(7, 65, z, Blocks.NETHERRACK.defaultBlockState());
        }
        // the wall column is not somewhere to stand, x = 8 is past the reach of anyone at 5
        assertEquals(0, cost(w, 5, 0), 0);
    }

    @Test
    public void aChunkWeDontHaveIsNotACliff() {
        MapWorld w = shelf();
        for (int z = -7; z <= 7; z++) {
            w.unloaded.add(BlockPos.asLong(7, 0, z));
            w.unloaded.add(BlockPos.asLong(8, 0, z));
        }
        assertEquals(0, cost(w, 6, 0), 0);
    }

    @Test
    public void bridgingOutOverTheVoidPaysLikeTheRidgeDoes() {
        // the block under (7, 63, 0) is a bridge step that hasn't been placed yet, so the world says air there
        MapWorld w = shelf();
        assertEquals(CliffAvoidance.NODE_COST, cost(w, 7, 0), 0);
        assertEquals(CliffAvoidance.NODE_COST, cost(w, 8, 0), 0);
        // a floor-less node in the middle of a shelf is nobody's problem
        w.set(0, 63, 0, Blocks.AIR.defaultBlockState());
        assertEquals(0, cost(w, 0, 0), 0);
    }

    @Test
    public void fortressBricksPayAThird() {
        MapWorld w = shelf();
        w.set(6, 63, 0, Blocks.NETHER_BRICKS.defaultBlockState());
        w.set(6, 63, 1, Blocks.NETHER_BRICK_SLAB.defaultBlockState());
        assertEquals(CliffAvoidance.NODE_COST / 3, cost(w, 6, 0), 0);
        assertEquals(CliffAvoidance.NODE_COST / 3, cost(w, 6, 1), 0);
        assertEquals(CliffAvoidance.NODE_COST, cost(w, 6, 2), 0);
    }

    // (camp_route_level) the lava sea at y 30, over it a cobblestone step at y 63 (x 0), fortress brick at y 63 (x 4) and a
    // low cobblestone step at y 55 (x 8); a blaze camp at y 50: on its walk, sea nodes with the feet above y 56 are dear
    @Test
    public void theHighSeaIsDearOnlyOnTheCampWalk() {
        MapWorld w = new MapWorld();
        for (int x = -3; x <= 11; x++) {
            for (int z = -3; z <= 3; z++) {
                w.set(x, 30, z, Blocks.LAVA.defaultBlockState());
            }
        }
        w.set(0, 63, 0, Blocks.COBBLESTONE.defaultBlockState());
        w.set(4, 63, 0, Blocks.NETHER_BRICKS.defaultBlockState());
        w.set(8, 55, 0, Blocks.COBBLESTONE.defaultBlockState());
        Ctx off = new Ctx(w, true);
        assertEquals(Integer.MAX_VALUE, off.seaDearAbove);
        assertEquals(CliffAvoidance.SEA_NODE_COST, CliffAvoidance.penalty(off, new CliffAvoidance.Memo(), 0, 64, 0), 0);
        assertEquals(CliffAvoidance.SEA_NODE_COST, CliffAvoidance.penalty(off, new CliffAvoidance.Memo(), 8, 56, 0), 0);
        assertEquals(CliffAvoidance.FORTRESS_NODE_COST, CliffAvoidance.penalty(off, new CliffAvoidance.Memo(), 4, 64, 0), 0);
        Ctx on = new Ctx(w, true);
        on.seaDearAbove = adris.altoclef.util.helpers.CampRouteLevel.dearAbove(50);
        assertEquals(CliffAvoidance.HIGH_SEA_NODE_COST, CliffAvoidance.penalty(on, new CliffAvoidance.Memo(), 0, 64, 0), 0);
        assertEquals(CliffAvoidance.SEA_NODE_COST, CliffAvoidance.penalty(on, new CliffAvoidance.Memo(), 8, 56, 0), 0);
        assertEquals(CliffAvoidance.FORTRESS_NODE_COST, CliffAvoidance.penalty(on, new CliffAvoidance.Memo(), 4, 64, 0), 0);
    }

    // (camp_ceiling) a blaze camp at y 60: on its walk every node with the feet above y 65 costs the ceiling's price on top of
    // its own, land as well as sea; the fortress deck at the camp's level and land under the ceiling keep their price
    @Test
    public void nodesAboveTheCampCeilingAreDearLandToo() {
        MapWorld w = new MapWorld();
        for (int x = -3; x <= 11; x++) {
            for (int z = -3; z <= 3; z++) {
                w.set(x, 30, z, Blocks.LAVA.defaultBlockState());
                for (int y = 31; y <= 69; y++) w.set(x + 20, y, z, Blocks.NETHERRACK.defaultBlockState());
            }
        }
        w.set(0, 80, 0, Blocks.COBBLESTONE.defaultBlockState());
        w.set(4, 61, 0, Blocks.NETHER_BRICKS.defaultBlockState());
        Ctx off = new Ctx(w, true);
        assertEquals(Integer.MAX_VALUE, off.campCeiling);
        double landHigh = CliffAvoidance.penalty(off, new CliffAvoidance.Memo(), 25, 70, 0);
        Ctx on = new Ctx(w, true);
        on.campCeiling = adris.altoclef.util.helpers.CampCeiling.ceiling(60);
        // land high above the camp: dear with the ceiling, its plain price without
        assertEquals(landHigh + CliffAvoidance.CEILING_NODE_COST, CliffAvoidance.penalty(on, new CliffAvoidance.Memo(), 25, 70, 0), 0);
        // a bridge node high over the sea: the sea's price and the ceiling's
        assertEquals(CliffAvoidance.SEA_NODE_COST + CliffAvoidance.CEILING_NODE_COST, CliffAvoidance.penalty(on, new CliffAvoidance.Memo(), 0, 81, 0), 0);
        // the fortress deck a block over the spawner's level: its own price only
        assertEquals(CliffAvoidance.FORTRESS_NODE_COST, CliffAvoidance.penalty(on, new CliffAvoidance.Memo(), 4, 62, 0), 0);
        assertEquals(0, CliffAvoidance.ceilingCost(65, 65), 0);
        assertEquals(CliffAvoidance.CEILING_NODE_COST, CliffAvoidance.ceilingCost(66, 65), 0);
    }

    // (camp_ceiling) the rule holds for a walk that began at most START_NEAR above the camp's level or below it, and its
    // hold lapses
    @Test
    public void theCampCeilingHoldsForAWalkBegunNearTheCampsLevel() {
        assertTrue(adris.altoclef.util.helpers.CampCeiling.applies(true, 60, 62));
        assertTrue(adris.altoclef.util.helpers.CampCeiling.applies(true, 56, 62));
        assertTrue(adris.altoclef.util.helpers.CampCeiling.applies(true, 51, 62));
        assertTrue(adris.altoclef.util.helpers.CampCeiling.applies(true, 68, 62));
        assertFalse(adris.altoclef.util.helpers.CampCeiling.applies(true, 69, 62));
        assertFalse(adris.altoclef.util.helpers.CampCeiling.applies(true, 83, 62));
        assertFalse(adris.altoclef.util.helpers.CampCeiling.applies(false, 60, 62));
        adris.altoclef.util.helpers.CampCeiling.clear();
        assertEquals(Integer.MAX_VALUE, adris.altoclef.util.helpers.CampCeiling.ceilingAt(1000));
        adris.altoclef.util.helpers.CampCeiling.walking(67, 1000);
        assertEquals(67, adris.altoclef.util.helpers.CampCeiling.ceilingAt(1000 + adris.altoclef.util.helpers.CampCeiling.HOLD_TICKS));
        assertEquals(Integer.MAX_VALUE, adris.altoclef.util.helpers.CampCeiling.ceilingAt(1001 + adris.altoclef.util.helpers.CampCeiling.HOLD_TICKS));
        assertEquals(Integer.MAX_VALUE, adris.altoclef.util.helpers.CampCeiling.ceilingAt(999));
        adris.altoclef.util.helpers.CampCeiling.clear();
    }

    @Test
    public void nothingOutsideTheNether() {
        MapWorld w = shelf();
        assertEquals(0, CliffAvoidance.penalty(new Ctx(w, false), new CliffAvoidance.Memo(), 6, 64, 0), 0);
    }

    @Test
    public void aMemoKeepsItsAnswerAndANewOneAsksAgain() {
        MapWorld w = shelf();
        Ctx ctx = new Ctx(w, true);
        CliffAvoidance.Memo memo = new CliffAvoidance.Memo();
        assertEquals(CliffAvoidance.NODE_COST, CliffAvoidance.penalty(ctx, memo, 6, 64, 0), 0);
        for (int x = 7; x <= 8; x++) {
            for (int z = -7; z <= 7; z++) {
                w.set(x, 63, z, Blocks.STONE.defaultBlockState());
            }
        }
        // the memo is one search's view of the world, and it doesn't look again
        assertEquals(CliffAvoidance.NODE_COST, CliffAvoidance.penalty(ctx, memo, 6, 64, 0), 0);
        assertEquals(0, CliffAvoidance.penalty(ctx, new CliffAvoidance.Memo(), 6, 64, 0), 0);
    }

    // the cells of a found path, or null
    private static List<BetterBlockPos> search(MapWorld w, boolean nether) {
        Ctx ctx = new Ctx(w, nether);
        BetterBlockPos start = new BetterBlockPos(0, 64, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(10, 64, 0), new Favoring(null, ctx), ctx);
        Optional<IPath> p;
        try {
            ctx.claimSearchCaches();
            p = pf.calculate0(10000, 10000);
        } finally {
            ctx.releaseSearchCaches();
        }
        return p.map(IPath::positions).orElse(null);
    }

    private static MapWorld deck(int widthInZ) {
        MapWorld w = new MapWorld();
        for (int x = -2; x <= 12; x++) {
            for (int z = 0; z < widthInZ; z++) {
                w.set(x, 63, z, Blocks.STONE.defaultBlockState());
            }
        }
        return w;
    }

    private static int deepestIn(List<BetterBlockPos> path) {
        int most = 0;
        for (BetterBlockPos pos : path) {
            most = Math.max(most, pos.z);
        }
        return most;
    }

    @Test
    public void theSearchTakesTheInlandRouteInTheNetherAndTheRidgeAnywhereElse() {
        // the straight line from start to goal runs along the edge of a deck with a void on one side
        List<BetterBlockPos> overworld = search(deck(9), false);
        List<BetterBlockPos> nether = search(deck(9), true);
        assertNotNull(overworld);
        assertNotNull(nether);
        assertEquals(0, deepestIn(overworld));
        assertTrue("hugged the edge: " + nether, deepestIn(nether) >= 2);
    }

    @Test
    public void aRidgeIsStillAPathWhenItIsAllThereIs() {
        // two wide and a void on both sides: every node pays, so the penalty can't change which way is cheapest
        List<BetterBlockPos> path = search(deck(2), true);
        assertNotNull(path);
        assertEquals(10, path.get(path.size() - 1).x);
    }

    // (partial_path_firm) ground solid from y 56 to 63 for x -12 to 2, z -7 to 7; past it the lava sea at y 60 out to x 60 and a
    // one-wide cobblestone bridge of the buddy's own at y 63 along z 0 from x 3 to 40. the start two blocks from the ground's
    // edge, the goal far over the sea at x 100: only the tier of 50 gets more than five blocks out, along the bridge
    private static MapWorld groundAndBridge() {
        MapWorld w = new MapWorld();
        for (int x = -12; x <= 2; x++) {
            for (int z = -7; z <= 7; z++) {
                for (int y = 56; y <= 63; y++) {
                    w.set(x, y, z, Blocks.STONE.defaultBlockState());
                }
            }
        }
        for (int x = 3; x <= 60; x++) {
            for (int z = -7; z <= 7; z++) {
                w.set(x, 60, z, Blocks.LAVA.defaultBlockState());
            }
        }
        for (int x = 3; x <= 40; x++) {
            w.set(x, 63, 0, Blocks.COBBLESTONE.defaultBlockState());
        }
        return w;
    }

    private static Optional<IPath> searchFar(MapWorld w, boolean firm) {
        Ctx ctx = new Ctx(w, true);
        ctx.partialPathFirm = firm;
        BetterBlockPos start = new BetterBlockPos(0, 64, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(100, 64, 0), new Favoring(null, ctx), ctx);
        pf.quiet();
        try {
            ctx.claimSearchCaches();
            return pf.calculate0(10000, 10000);
        } finally {
            ctx.releaseSearchCaches();
        }
    }

    @Test
    public void aPartialPathOutOverTheSeaIsRefusedWithTheFirmRuleOnly() {
        // off: the search's fallback walks out along the bridge over the sea, as before
        Optional<IPath> off = searchFar(groundAndBridge(), false);
        assertTrue(off.isPresent());
        BetterBlockPos end = off.get().getDest();
        assertTrue("ends at " + end, end.x > 5);
        // on: its end over the sea cut back to the ground's edge, two blocks from the start, is no path
        assertFalse(searchFar(groundAndBridge(), true).isPresent());
    }

    // (last_sea_cross) the tip of the buddy's own bridge over the lava sea, 34 over it, the portal's floor off by dx and dz at the same
    // height, blocks in the bag. what a standing search of two seconds gives: the end of its way, or null
    private static BetterBlockPos lastWay(int dx, int dz, boolean plain, boolean firm) {
        MapWorld w = new MapWorld();
        for (int x = -60; x <= 60; x++) {
            for (int z = -60; z <= 60; z++) w.set(x, 30, z, Blocks.LAVA.defaultBlockState());
        }
        for (int x = -12; x <= 0; x++) w.set(x, 63, 0, Blocks.COBBLESTONE.defaultBlockState());
        for (int x = dx; x <= dx + 2; x++) {
            for (int z = dz; z <= dz + 2; z++) w.set(x, 63, z, Blocks.OBSIDIAN.defaultBlockState());
        }
        Ctx ctx = new Ctx(w, true, true);
        ctx.partialPathFirm = firm;
        ctx.seaPlain = plain;
        BetterBlockPos start = new BetterBlockPos(0, 64, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(dx, 64, dz), new Favoring(null, ctx), ctx);
        pf.quiet();
        try {
            ctx.claimSearchCaches();
            return pf.calculate0(500, 2000).map(IPath::getDest).orElse(null);
        } finally {
            ctx.releaseSearchCaches();
        }
    }

    @Test
    public void theLastWayOverTheSeaIsFoundAtAPlainPrice() {
        for (int[] at : new int[][]{{23, 0}, {20, 10}, {16, 16}}) {
            BetterBlockPos plain = lastWay(at[0], at[1], true, false);
            assertNotNull(at[0] + "/" + at[1], plain);
            assertTrue("no nearer: " + plain, Math.hypot(at[0] - plain.x, at[1] - plain.z) < Math.hypot(at[0], at[1]) - 3);
        }
        // the case it is for: at 45 degrees no step of a bridge pays the sea's price, along an axis it does
        org.junit.Assert.assertNull(lastWay(16, 16, false, false));
        assertNotNull(lastWay(23, 0, false, false));
    }

    // (portal_drop) the buddy's bridge at y 108 over the lava sea along x, right above the portal it came in by: frame of obsidian in
    // the x plane at z 0, its portal cells at y 96 to 98, a platform of 4 by 3 under it. where a standing search of two seconds ends
    private static BetterBlockPos dropWay(int drop, double hp, boolean platform) {
        MapWorld w = new MapWorld();
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) w.set(x, 30, z, Blocks.LAVA.defaultBlockState());
        }
        for (int x = -12; x <= 0; x++) w.set(x, 108, 1, Blocks.NETHERRACK.defaultBlockState());
        for (int x = -1; x <= 2; x++) {
            for (int y = 95; y <= 99; y++) w.set(x, y, 0, Blocks.OBSIDIAN.defaultBlockState());
            if (platform) for (int z = -1; z <= 1; z++) w.set(x, 95, z, Blocks.OBSIDIAN.defaultBlockState());
        }
        for (int x = 0; x <= 1; x++) {
            for (int y = 96; y <= 98; y++) w.set(x, y, 0, Blocks.NETHER_PORTAL.defaultBlockState());
        }
        Ctx ctx = new Ctx(w, true, true, hp);
        ctx.seaPlain = true;
        ctx.portalDrop = drop;
        BetterBlockPos start = new BetterBlockPos(0, 109, 1);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(0, 96, 0), new Favoring(null, ctx), ctx);
        pf.quiet();
        try {
            ctx.claimSearchCaches();
            return pf.calculate0(500, 2000).map(IPath::getDest).orElse(null);
        } finally {
            ctx.releaseSearchCaches();
        }
    }

    @Test
    public void aPortalStraightBelowIsReachedByAFallOntoItsFrame() {
        assertEquals(new BetterBlockPos(0, 96, 0), dropWay(10, 20, true));
        BetterBlockPos without = dropWay(0, 20, true);
        assertTrue("without the fall: " + without, without == null || without.y > 100);
        BetterBlockPos weak = dropWay(10, 15, true);
        assertTrue("9 blocks cost 6, 15 hp leaves 9: " + weak, weak == null || weak.y > 100);
        BetterBlockPos bare = dropWay(10, 20, false);
        assertTrue("a frame with no floor beside it: " + bare, bare == null || bare.y > 100);
    }

    // the ground of 30 Dec 2026 as the server's world holds it: the nether's roof from y 108 up with the buddy's own tunnel in it, seven
    // blocks of air, the portal it came in by free over the sea, and its own bridge along the frame's south side
    private static BetterBlockPos roofWay(int drop, boolean bridge) {
        MapWorld w = new MapWorld();
        for (int x = -40; x <= 40; x++) {
            for (int z = -40; z <= 40; z++) {
                w.set(x, 30, z, Blocks.LAVA.defaultBlockState());
                for (int y = 108; y <= 116; y++) w.set(x, y, z, Blocks.NETHERRACK.defaultBlockState());
            }
        }
        for (int y = 109; y <= 110; y++) {
            w.set(0, y, 0, Blocks.AIR.defaultBlockState());
            w.set(0, y, -1, Blocks.AIR.defaultBlockState());
            for (int z = -5; z <= -1; z++) w.set(-1, y, z, Blocks.AIR.defaultBlockState());
        }
        for (int x = -1; x <= 2; x++) {
            for (int y = 95; y <= 99; y++) w.set(x, y, 0, Blocks.OBSIDIAN.defaultBlockState());
        }
        for (int x = 0; x <= 1; x++) {
            for (int y = 96; y <= 98; y++) w.set(x, y, 0, Blocks.NETHER_PORTAL.defaultBlockState());
        }
        if (bridge) for (int x = -30; x <= 0; x++) w.set(x, 95, 1, Blocks.COBBLESTONE.defaultBlockState());
        Ctx ctx = new Ctx(w, true, true);
        ctx.seaPlain = true;
        ctx.portalDrop = drop;
        BetterBlockPos start = new BetterBlockPos(0, 109, 0);
        AStarPathFinder pf = new AStarPathFinder(start, start.x, start.y, start.z, new GoalBlock(0, 96, 0), new Favoring(null, ctx), ctx);
        pf.quiet();
        try {
            ctx.claimSearchCaches();
            return pf.calculate0(500, 2000).map(IPath::getDest).orElse(null);
        } finally {
            ctx.releaseSearchCaches();
        }
    }

    @Test
    public void fromATunnelInTheRoofAboveThePortalTheFallIsFound() {
        assertEquals(new BetterBlockPos(0, 96, 0), roofWay(10, true));
        BetterBlockPos without = roofWay(0, true);
        assertTrue("without the fall: " + without, without == null || without.y > 100);
        BetterBlockPos bare = roofWay(10, false);
        assertTrue("no bridge beside the frame: " + bare, bare == null || bare.y > 100);
    }
}
