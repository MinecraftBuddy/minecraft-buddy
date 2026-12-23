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
        BlockState state = block.defaultBlockState();
        BlockGetter all = new BlockGetter() {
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
        return CornerWallTask.takesBlock(all, BlockPos.ZERO, Direction.NORTH);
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
}
