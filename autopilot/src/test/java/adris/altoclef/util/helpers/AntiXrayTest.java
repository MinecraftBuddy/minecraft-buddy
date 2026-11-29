package adris.altoclef.util.helpers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import baritone.api.utils.Dimension;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.BeforeClass;
import org.junit.Test;

// exposed_targets_only: a block of the anti-xray's hidden kinds counts only with a face open to air, a fluid or a see-through
// block that is no hidden kind itself; the lists are the test server's, by world
public class AntiXrayTest {

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // a block at the middle of a grid of netherrack, some cells set by hand
    private static final BlockPos MID = new BlockPos(4, 70, -3);

    private static AntiXray.Cells grid(Map<BlockPos, BlockState> set) {
        return (x, y, z) -> set.getOrDefault(new BlockPos(x, y, z), Blocks.NETHERRACK.defaultBlockState());
    }

    private static boolean exposedWith(Dimension dim, BlockPos at, BlockState neighbour) {
        Map<BlockPos, BlockState> set = new HashMap<>();
        set.put(MID, Blocks.GLOWSTONE.defaultBlockState());
        set.put(at, neighbour);
        return AntiXray.exposed(dim, MID.getX(), MID.getY(), MID.getZ(), grid(set));
    }

    @Test
    public void theListsAreTheServersHiddenBlocksByWorld() {
        for (Block b : new Block[]{Blocks.GLOWSTONE, Blocks.NETHER_BRICKS, Blocks.MAGMA_BLOCK, Blocks.BONE_BLOCK,
                Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.NETHER_GOLD_ORE, Blocks.NETHER_QUARTZ_ORE, Blocks.ANCIENT_DEBRIS}) {
            assertTrue(b.toString(), AntiXray.hidden(Dimension.NETHER, b));
        }
        for (Block b : new Block[]{Blocks.IRON_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.RAW_IRON_BLOCK, Blocks.RAW_COPPER_BLOCK,
                Blocks.REDSTONE_ORE, Blocks.LAPIS_ORE, Blocks.GOLD_ORE}) {
            assertTrue(b.toString(), AntiXray.hidden(Dimension.OVERWORLD, b));
            assertTrue(b.toString(), AntiXray.hidden(Dimension.END, b));
        }
        // the replacement blocks, and what the other world's list hides, are what they look like
        assertFalse(AntiXray.hidden(Dimension.NETHER, Blocks.NETHERRACK));
        assertFalse(AntiXray.hidden(Dimension.NETHER, Blocks.BASALT));
        assertFalse(AntiXray.hidden(Dimension.OVERWORLD, Blocks.COAL_ORE));
        assertFalse(AntiXray.hidden(Dimension.OVERWORLD, Blocks.STONE));
        assertFalse(AntiXray.hidden(Dimension.OVERWORLD, Blocks.GLOWSTONE));
        assertFalse(AntiXray.hidden(Dimension.NETHER, Blocks.IRON_ORE));
    }

    @Test
    public void everyNameOnTheListsIsABlock() {
        Set<String> names = new HashSet<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            names.add(BuiltInRegistries.BLOCK.getKey(b).getPath());
        }
        for (String id : AntiXray.NETHER) assertTrue(id, names.contains(id));
        for (String id : AntiXray.OVERWORLD) assertTrue(id, names.contains(id));
    }

    @Test
    public void shutInByRockIsNoTarget() {
        Map<BlockPos, BlockState> set = new HashMap<>();
        set.put(MID, Blocks.GLOWSTONE.defaultBlockState());
        assertFalse(AntiXray.exposed(Dimension.NETHER, MID.getX(), MID.getY(), MID.getZ(), grid(set)));
        // soul sand and basalt are rock too
        assertFalse(exposedWith(Dimension.NETHER, MID.below(), Blocks.SOUL_SAND.defaultBlockState()));
        assertFalse(exposedWith(Dimension.NETHER, MID.east(), Blocks.BASALT.defaultBlockState()));
    }

    @Test
    public void airOrAFluidOnAnyFaceOpensIt() {
        assertTrue(exposedWith(Dimension.NETHER, MID.below(), Blocks.AIR.defaultBlockState()));
        assertTrue(exposedWith(Dimension.NETHER, MID.above(), Blocks.CAVE_AIR.defaultBlockState()));
        assertTrue(exposedWith(Dimension.NETHER, MID.north(), Blocks.LAVA.defaultBlockState()));
        assertTrue(exposedWith(Dimension.OVERWORLD, MID.west(), Blocks.WATER.defaultBlockState()));
    }

    @Test
    public void aSeeThroughBlockOpensItUnlessItMayBeAFakeItself() {
        assertTrue(exposedWith(Dimension.NETHER, MID.south(), Blocks.NETHER_BRICK_FENCE.defaultBlockState()));
        assertTrue(exposedWith(Dimension.NETHER, MID.south(), Blocks.GLASS.defaultBlockState()));
        // a fake glowstone beside a fake glowstone in the nether, where glowstone is hidden; in the overworld it is real
        assertFalse(exposedWith(Dimension.NETHER, MID.above(), Blocks.GLOWSTONE.defaultBlockState()));
        assertTrue(exposedWith(Dimension.OVERWORLD, MID.above(), Blocks.GLOWSTONE.defaultBlockState()));
        // nether bricks beside nether bricks: both may be fakes
        assertFalse(exposedWith(Dimension.NETHER, MID.east(), Blocks.NETHER_BRICKS.defaultBlockState()));
    }

    @Test
    public void anUnloadedNeighbourOrNoneOpensNothing() {
        // void air is what the client reads in a chunk it has not loaded
        assertFalse(exposedWith(Dimension.NETHER, MID.west(), Blocks.VOID_AIR.defaultBlockState()));
        assertFalse(AntiXray.opens(Dimension.NETHER, null));
    }

    @Test
    public void aTargetTurnedIntoAnotherSolidBlockUnbrokenWasAFake() {
        assertTrue(AntiXray.revealedFake(true, Blocks.NETHERRACK.defaultBlockState()));
        assertTrue(AntiXray.revealedFake(true, Blocks.BASALT.defaultBlockState()));
        // a break leaves air (or a fluid flowing in)
        assertFalse(AntiXray.revealedFake(true, Blocks.AIR.defaultBlockState()));
        assertFalse(AntiXray.revealedFake(true, Blocks.LAVA.defaultBlockState()));
        // a task on kinds that are never hidden: dirt turning into grass is no fake
        assertFalse(AntiXray.revealedFake(false, Blocks.GRASS_BLOCK.defaultBlockState()));
    }
}
