package adris.altoclef.tasks.speedrun.gamer.tasks;

import adris.altoclef.util.helpers.ItemFixture;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.*;

// (pillbox_break_torch) what keeps a side of the pillbox open and may be broken for it
public class SkelCoverTorchTest {

    @BeforeClass
    public static void bootstrap() {
        ItemFixture.boot();
    }

    private static boolean way(Block b, boolean noBody, float hardness) {
        return SkelCoverTask.inTheWay(b.defaultBlockState(), noBody, hardness);
    }

    @Test
    public void aTorchOrAFlowerIsBroken() {
        assertTrue(way(Blocks.TORCH, true, 0));
        assertTrue(way(Blocks.WALL_TORCH, true, 0));
        assertTrue(way(Blocks.SOUL_TORCH, true, 0));
        assertTrue(way(Blocks.POPPY, true, 0));
        assertTrue(way(Blocks.OAK_SAPLING, true, 0));
    }

    @Test
    public void whatABlockGoesIntoIsLeft() {
        assertFalse(way(Blocks.AIR, true, 0));
        assertFalse(way(Blocks.SHORT_GRASS, true, 0));
        assertFalse(way(Blocks.WATER, true, 100));
    }

    @Test
    public void aCropASignalAndABodyAreLeft() {
        assertFalse(way(Blocks.WHEAT, true, 0));
        assertFalse(way(Blocks.REDSTONE_TORCH, true, 0));
        assertFalse(way(Blocks.OAK_FENCE, false, 2));
        assertFalse(way(Blocks.RAIL, true, 0.7f));
    }
}
