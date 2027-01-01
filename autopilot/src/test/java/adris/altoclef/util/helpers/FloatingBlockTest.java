package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FloatingBlockTest {

    @Test
    public void threeEmptyCellsUnderItIsABridge() {
        assertTrue(FloatingBlock.floating(k -> true));
    }

    @Test
    public void anyGroundWithinTheDropKeepsItAGroundBlock() {
        for (int ground = 1; ground <= FloatingBlock.DROP; ground++) {
            int at = ground;
            assertFalse(FloatingBlock.floating(k -> k != at));
        }
    }

    @Test
    public void aLedgeWithAFloorFarBelowStillFloats() {
        // floor at 4 blocks down is past the drop we look at
        assertTrue(FloatingBlock.floating(k -> k < 4));
    }

    @Test
    public void outOfViewTheLastLookCounts() {
        FloatingBlock.Seen<String> seen = new FloatingBlock.Seen<>();
        // never looked at, and every cell out of view reads as air: ground all the same
        assertFalse(seen.hangs("stem", false, k -> true));
        assertFalse(seen.hangs("stem", true, k -> k != 1));
        assertFalse(seen.hangs("stem", false, k -> true));
        // a bridge seen hanging stays one out of view, and a fresh look replaces the old one
        assertTrue(seen.hangs("bridge", true, k -> true));
        assertTrue(seen.hangs("bridge", false, k -> true));
        assertFalse(seen.hangs("bridge", true, k -> k != 2));
        assertFalse(seen.hangs("bridge", false, k -> true));
    }
}
