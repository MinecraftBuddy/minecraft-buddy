package adris.altoclef.tasks.resources;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import adris.altoclef.tasks.resources.CollectBlazeRodsTask.FireWalk;
import net.minecraft.core.BlockPos;
import org.junit.Test;

public class BlazeFireWalkTest {

    private static final BlockPos FIRE = new BlockPos(6, 60, 5);
    private static final BlockPos OTHER = new BlockPos(9, 64, 9);

    @Test
    public void aFireThatLeadsOutOfTheCampIsLeftForAMinute() {
        var w = new FireWalk();
        assertFalse(w.outOfCamp(90));
        assertFalse(w.left(FIRE, 100));
        w.to(FIRE);
        assertTrue(w.outOfCamp(110));
        assertTrue(w.left(FIRE, 111));
        assertFalse(w.left(OTHER, 111));
        // said once, not every tick of the walk back
        assertFalse(w.outOfCamp(111));
        assertFalse(w.left(FIRE, 110 + FireWalk.LEFT_TICKS));
    }

    @Test
    public void aFirePutOutFromTheCampLeavesNothingBehind() {
        var w = new FireWalk();
        w.to(FIRE);
        w.to(null);
        assertFalse(w.outOfCamp(200));
        assertFalse(w.left(FIRE, 201));
    }

    @Test
    public void anotherWorldsClockStartsAnew() {
        var w = new FireWalk();
        w.to(FIRE);
        w.outOfCamp(5000);
        assertFalse(w.left(FIRE, 10));
    }
}
