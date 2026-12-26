package adris.altoclef.tasks.movement;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.core.BlockPos;
import org.junit.Test;

// (ice_pick_at_column) the ice rule picks its land again only in the land's column or after its hold: within 1.5 it picked
// again one step short and ping-ponged between two columns two or three blocks apart, 64 lines a minute
public class BranchMineIcePickTest {

    private static final BlockPos LAND = new BlockPos(100, 64, 200);

    @Test
    public void oneStepShortKeepsTheLandWithTheKey() {
        // a block lower and one along: within 1.5, but not in the column
        BlockPos shy = new BlockPos(99, 63, 200);
        assertTrue(BranchMineTask.iceRepick(false, shy, LAND, 0, 40));
        assertFalse(BranchMineTask.iceRepick(true, shy, LAND, 0, 40));
        // in the column, at any height: reached
        assertTrue(BranchMineTask.iceRepick(true, new BlockPos(100, 62, 200), LAND, 0, 40));
    }

    @Test
    public void noLandOrTheHoldOverPicksAgain() {
        BlockPos far = new BlockPos(80, 63, 180);
        assertTrue(BranchMineTask.iceRepick(true, far, null, 0, 40));
        assertFalse(BranchMineTask.iceRepick(true, far, LAND, 0, BranchMineTask.ICE_LAND_HOLD));
        assertTrue(BranchMineTask.iceRepick(true, far, LAND, 0, BranchMineTask.ICE_LAND_HOLD + 1));
        assertFalse(BranchMineTask.iceRepick(false, far, LAND, 0, 40));
    }

    // (ice_walk_hold) the frozen ocean's base: bed at 89770 73 -3373, the land picked at 89768 -3375 lay in its box
    @Test
    public void noLandInTheBasesBox() {
        var box = new adris.altoclef.util.helpers.BaseGuard.Box(89770, 73, -3373, 16);
        assertFalse(BranchMineTask.offTheBase(box, new BlockPos(89768, 73, -3375)));
        assertFalse(BranchMineTask.offTheBase(box, new BlockPos(89753, 64, -3373)));
        assertTrue(BranchMineTask.offTheBase(box, new BlockPos(89724, 76, -3345)));
        assertTrue(BranchMineTask.offTheBase(null, new BlockPos(89768, 73, -3375)));
    }

    // (land_base_solid) the bed at 89718 72 -3384 on a floor over the frozen sea, the land picked at 89740 72 -3375 on that floor
    @Test
    public void theBasesFloorOverTheSeaIsNoLand() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var box = new adris.altoclef.util.helpers.BaseGuard.Box(89718, 72, -3384, 16);
        BlockPos floor = new BlockPos(89740, 72, -3375);
        assertTrue(BranchMineTask.baseFloorOverAir(box, p -> p.getY() == 71 ? stone : air, floor));
        assertFalse("a hill", BranchMineTask.baseFloorOverAir(box, p -> p.getY() < 72 ? stone : air, floor));
        assertFalse("far from the base an overhang is land", BranchMineTask.baseFloorOverAir(box, p -> p.getY() == 71 ? stone : air, new BlockPos(89840, 72, -3375)));
        assertFalse(BranchMineTask.baseFloorOverAir(null, p -> air, floor));
    }

    @Test
    public void theWalkGoesOnOverACellWithNoIce() {
        // the walk is held while iceRepick says no: a cell on the way, not the land's column, the hold not over
        assertFalse(BranchMineTask.iceRepick(true, new BlockPos(97, 63, 199), LAND, 0, 300));
        assertTrue(BranchMineTask.iceRepick(true, new BlockPos(100, 64, 200), LAND, 0, 300));
    }
}
