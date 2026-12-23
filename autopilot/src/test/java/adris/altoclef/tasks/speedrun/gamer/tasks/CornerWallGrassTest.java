package adris.altoclef.tasks.speedrun.gamer.tasks;

import net.minecraft.core.BlockPos;
import org.junit.Test;

import static org.junit.Assert.*;

// (wall_through_grass) whose grass a wall's click may go into
public class CornerWallGrassTest {
    private static final BlockPos CELL = new BlockPos(10, 64, -3);

    @Test
    public void theCellsOwnGrassAndTheTallOnesUpperHalf() {
        assertTrue(CornerWallTask.plantOf(CELL, CELL));
        assertTrue(CornerWallTask.plantOf(CELL, CELL.above()));
    }

    @Test
    public void grassBesideOrUnderIsAnotherCell() {
        assertFalse(CornerWallTask.plantOf(CELL, CELL.below()));
        assertFalse(CornerWallTask.plantOf(CELL, CELL.north()));
        assertFalse(CornerWallTask.plantOf(CELL, CELL.east()));
        assertFalse(CornerWallTask.plantOf(CELL, CELL.above(2)));
    }
}
