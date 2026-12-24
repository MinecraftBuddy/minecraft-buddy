package adris.altoclef.tasks.speedrun.gamer.tasks;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

// (wall_on_leaves) what a wall's block goes against
public class CornerWallLeavesTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static boolean takes(Block block) {
        return CornerWallTask.takesBlock(all(block), BlockPos.ZERO, Direction.NORTH);
    }

    private static BlockGetter all(Block block) {
        BlockState state = block.defaultBlockState();
        return new BlockGetter() {
            @Override
            public BlockEntity getBlockEntity(BlockPos pos) {
                return null;
            }

            @Override
            public BlockState getBlockState(BlockPos pos) {
                return state;
            }

            @Override
            public FluidState getFluidState(BlockPos pos) {
                return state.getFluidState();
            }

            @Override
            public int getHeight() {
                return 384;
            }

            @Override
            public int getMinY() {
                return -64;
            }
        };
    }

    @Test
    public void leavesTakeABlockLikeStone() {
        assertTrue(takes(Blocks.STONE));
        assertTrue(takes(Blocks.OAK_LEAVES));
    }

    @Test
    public void airGrassAndATorchDoNot() {
        assertFalse(takes(Blocks.AIR));
        assertFalse(takes(Blocks.SHORT_GRASS));
        assertFalse(takes(Blocks.TORCH));
    }

    // (wall_on_path) the floor under a wall's side: a village path is a sixteenth low, soul sand and mud two
    @Test
    public void aFloorALittleLowTakesABlockOnItsTop() {
        for (Block low : new Block[]{Blocks.DIRT_PATH, Blocks.FARMLAND, Blocks.SOUL_SAND, Blocks.MUD}) {
            assertTrue(low.toString(), CornerWallTask.takesBlock(all(low), BlockPos.ZERO, Direction.UP));
        }
        for (Block no : new Block[]{Blocks.STONE_SLAB, Blocks.OAK_STAIRS, Blocks.CAULDRON, Blocks.AIR}) {
            assertEquals(no.toString(), 0, CornerWallTask.lowTop(all(no), BlockPos.ZERO), 0);
        }
    }

    // the look goes to the top there is, not over it
    @Test
    public void theLookIsAtTheTopItself() {
        assertEquals(15 / 16.0, CornerWallTask.facePoint(all(Blocks.DIRT_PATH), BlockPos.ZERO, Direction.UP).y, 1e-6);
        assertEquals(14 / 16.0, CornerWallTask.facePoint(all(Blocks.SOUL_SAND), BlockPos.ZERO, Direction.UP).y, 1e-6);
        assertEquals(1, CornerWallTask.facePoint(all(Blocks.STONE), BlockPos.ZERO, Direction.UP).y, 1e-6);
        assertEquals(0.5, CornerWallTask.facePoint(all(Blocks.DIRT_PATH), BlockPos.ZERO, Direction.NORTH).y, 1e-6);
    }
}
