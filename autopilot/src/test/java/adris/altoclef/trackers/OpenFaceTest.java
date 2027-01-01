package adris.altoclef.trackers;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.BeforeClass;
import org.junit.Test;

public class OpenFaceTest {

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void landNotLoadedIsNoOpenFace() {
        assertTrue(BlockTracker.openFace(Blocks.AIR.defaultBlockState()));
        assertTrue(BlockTracker.openFace(Blocks.CAVE_AIR.defaultBlockState()));
        assertTrue(BlockTracker.openFace(Blocks.LAVA.defaultBlockState()));
        assertFalse(BlockTracker.openFace(Blocks.VOID_AIR.defaultBlockState()));
        assertFalse(BlockTracker.openFace(Blocks.NETHERRACK.defaultBlockState()));
    }
}
