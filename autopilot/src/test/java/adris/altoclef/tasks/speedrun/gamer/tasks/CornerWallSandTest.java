package adris.altoclef.tasks.speedrun.gamer.tasks;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

// (mount_hole) where a shaft in sand stands: the feet at 0, sand under them, a shaft two deep with its floor at -3
public class CornerWallSandTest {
    private final Map<BlockPos, Block> other = new HashMap<>();

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final BlockGetter sand = new BlockGetter() {
        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return other.getOrDefault(pos, pos.getY() < 0 ? Blocks.SAND : Blocks.AIR).defaultBlockState();
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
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

    private boolean stands() {
        return CornerWallTask.sandStands(sand, BlockPos.ZERO, 2);
    }

    @Test
    public void deepSandStands() {
        assertTrue(stands());
    }

    @Test
    public void aCaveUnderTheFloorDropsIt() {
        other.put(new BlockPos(0, -4, 0), Blocks.AIR);
        assertFalse(stands());
        other.put(new BlockPos(0, -3, 0), Blocks.SANDSTONE);
        assertTrue(stands());
    }

    @Test
    public void aSideOverACaveDropsAndOpensTheShaft() {
        other.put(new BlockPos(1, -3, 0), Blocks.AIR);
        assertFalse(stands());
        other.put(new BlockPos(1, -2, 0), Blocks.SANDSTONE);
        assertTrue(stands());
    }
}
