package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

// (fire_loop_punch) the step outs of the last 20 s by cell: a third from the same cell or one beside it is a loop, the way
// home's 279 step outs from one burning cell on a lava sea's rim (cascade t2c r152)
public class FireLoopTest {
    @Test
    public void thirdStepFromTheSameCellIsALoop() {
        FireDanger.Loop loop = new FireDanger.Loop();
        assertFalse(loop.repeat(100, 11498, 64, -175));
        loop.note(100, 11498, 64, -175);
        assertFalse(loop.repeat(130, 11498, 64, -175));
        loop.note(130, 11498, 64, -175);
        assertTrue(loop.repeat(160, 11498, 64, -175));
        assertEquals(2, loop.near(160, 11498, 64, -175));
    }

    @Test
    public void aCellBesideCountsAndOneTwoAwayDoesNot() {
        FireDanger.Loop loop = new FireDanger.Loop();
        loop.note(100, 11498, 64, -175);
        loop.note(120, 11499, 65, -175);
        assertTrue(loop.repeat(140, 11498, 64, -176));
        assertFalse(loop.repeat(140, 11500, 64, -175));
    }

    @Test
    public void stepsOlderThanTwentySecondsAreForgotten() {
        FireDanger.Loop loop = new FireDanger.Loop();
        loop.note(0, 5, 64, 5);
        loop.note(10, 5, 64, 5);
        assertTrue(loop.repeat(FireDanger.LOOP_TICKS, 5, 64, 5));
        assertFalse(loop.repeat(FireDanger.LOOP_TICKS + 1, 5, 64, 5));
        assertEquals(1, loop.near(FireDanger.LOOP_TICKS + 1, 5, 64, 5));
    }

    @Test
    public void timeGoingBackDropsEverything() {
        FireDanger.Loop loop = new FireDanger.Loop();
        loop.note(5000, 5, 64, 5);
        loop.note(5010, 5, 64, 5);
        assertFalse(loop.repeat(20, 5, 64, 5));
        assertEquals(0, loop.near(20, 5, 64, 5));
    }

    @Test
    public void clearEndsTheLoop() {
        FireDanger.Loop loop = new FireDanger.Loop();
        loop.note(100, 5, 64, 5);
        loop.note(110, 5, 64, 5);
        loop.clear();
        assertFalse(loop.repeat(120, 5, 64, 5));
    }

    // (fire_loop_near) realfort-netherbos-uit r3: the body in 11444 66 906, the fire in 11443 66 907
    private static boolean holds(net.minecraft.world.phys.AABB b, int x, int y, int z) {
        return x >= Math.floor(b.minX) && x <= Math.floor(b.maxX) && y >= Math.floor(b.minY) && y <= Math.floor(b.maxY)
                && z >= Math.floor(b.minZ) && z <= Math.floor(b.maxZ);
    }

    @Test
    public void aFireDiagonallyBesideCountsOnlyWithTheWiderBox() {
        net.minecraft.world.phys.AABB body = new net.minecraft.world.phys.AABB(11444.1, 66, 906.2, 11444.7, 67.8, 906.8);
        assertFalse(holds(FireDanger.loopBox(body, false), 11443, 66, 907));
        assertTrue(holds(FireDanger.loopBox(body, true), 11443, 66, 907));
        assertFalse(holds(FireDanger.loopBox(body, true), 11442, 66, 907));
        assertFalse(holds(FireDanger.loopBox(body, true), 11443, 65, 907));
        assertFalse(holds(FireDanger.loopBox(body, true), 11443, 68, 907));
    }

    @Test
    public void onByDefault() {
        assertTrue(FireDanger.loopNearOn());
    }
}
