package adris.altoclef.util.helpers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OceanRuleTest {

    @Test
    public void theFirstAnswerIsThePlainLine() {
        assertEquals(true, OceanRule.atSurface(null, 48));
        assertEquals(false, OceanRule.atSurface(null, 47));
    }

    @Test
    public void aStepBackAndForthAcrossTheLineChangesNothing() {
        // a path down set off at 47 and its first move went to 48, the wander took it back to 47
        OceanRule.Latch below = new OceanRule.Latch();
        assertEquals(false, below.atSurface(47));
        for (int i = 0; i < 20; i++) {
            assertEquals(false, below.atSurface(48));
            assertEquals(false, below.atSurface(47));
        }
        OceanRule.Latch above = new OceanRule.Latch();
        assertEquals(true, above.atSurface(60));
        for (int i = 0; i < 20; i++) {
            assertEquals(true, above.atSurface(47));
            assertEquals(true, above.atSurface(48));
        }
    }

    @Test
    public void clearlyPastTheLineTheAnswerChanges() {
        OceanRule.Latch latch = new OceanRule.Latch();
        assertEquals(true, latch.atSurface(70));
        assertEquals(true, latch.atSurface(45.5));
        assertEquals(false, latch.atSurface(45));
        assertEquals(false, latch.atSurface(49));
        assertEquals(true, latch.atSurface(49.01));
    }

    // ocean_rule_keep: a block turned down stays out KEEP_TICKS in its world, never in another
    @Test
    public void aTurnedDownBlockIsKeptAWhileInItsWorld() {
        OceanRule.Kept kept = new OceanRule.Kept();
        Object world = new Object();
        assertEquals(false, kept.recent(world, 42L, 100));
        kept.note(world, 42L, 100);
        assertEquals(true, kept.recent(world, 42L, 100 + OceanRule.KEEP_TICKS));
        assertEquals(false, kept.recent(world, 42L, 101 + OceanRule.KEEP_TICKS));
        assertEquals(false, kept.recent(world, 43L, 200));
        assertEquals(false, kept.recent(new Object(), 42L, 200));
        assertEquals(false, kept.recent(world, 42L, 200));
    }

    // realfort-wide5 run 92: feet 62, 61, 62 at water with its top at 62 changed the answer each step
    @Test
    public void aStepIntoTheWaterIsStillTheSurface() {
        OceanRule.TopLatch tops = new OceanRule.TopLatch();
        assertEquals(true, tops.over(62, 62));
        assertEquals(true, tops.over(61, 62));
        assertEquals(true, tops.over(60, 62));
        assertEquals(false, tops.over(59.9, 62));
        assertEquals(false, tops.over(61, 62));
        assertEquals(true, tops.over(62, 62));
    }

    // look 205: a cave under the sea's level is no surface, whatever another water's top said
    @Test
    public void aCaveUnderTheSeaIsNotTheSurface() {
        OceanRule.TopLatch tops = new OceanRule.TopLatch();
        assertEquals(true, tops.over(49, 40));
        assertEquals(false, tops.over(49, 62));
        assertEquals(false, tops.over(61, 62));
    }

    // (ocean_top_hold) a mine that goes down to 59 and up to 62 again: from the third time up what is under the sea stays out
    @Test
    public void aWideSwingOverTheWatersTopHolds() {
        OceanRule.TopLatch l = new OceanRule.TopLatch();
        assertTrue(l.over(64, 62, 0, true));
        for (int i = 1; i <= 3; i++) {
            assertFalse(l.over(59, 62, i * 100, true));
            assertTrue(l.over(62, 62, i * 100 + 50, true));
        }
        assertTrue(l.over(59, 62, 400, true));
        assertTrue(l.over(47, 62, 500, true));
        // well under way: in again, and it takes three more to hold
        assertFalse(l.over(46, 62, 600, true));
        assertTrue(l.over(62, 62, 700, true));
        assertFalse(l.over(59, 62, 800, true));
        // held no longer than five minutes
        OceanRule.TopLatch m = new OceanRule.TopLatch();
        for (int i = 0; i < 3; i++) {
            m.over(59, 62, i * 100, true);
            m.over(62, 62, i * 100 + 50, true);
        }
        assertTrue(m.over(59, 62, 6249, true));
        assertFalse(m.over(59, 62, 6250, true));
        // switched off, or too far apart: as before
        OceanRule.TopLatch n = new OceanRule.TopLatch();
        OceanRule.TopLatch o = new OceanRule.TopLatch();
        for (int i = 0; i < 5; i++) {
            n.over(59, 62, i * 100, false);
            n.over(62, 62, i * 100 + 50, false);
            o.over(59, 62, i * 4000, true);
            o.over(62, 62, i * 4000 + 50, true);
        }
        assertFalse(n.over(59, 62, 600, false));
        assertFalse(o.over(59, 62, 17000, true));
    }
}
