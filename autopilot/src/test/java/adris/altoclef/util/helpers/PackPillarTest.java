package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import java.util.List;
import java.util.Map;
import org.junit.Test;

// Tuning zp_pack_pillar: how high, when, and that the perch holds with none of the pack a foe yet
public class PackPillarTest {

    @Test
    public void twoOnFlatGroundThreeByAStep() {
        assertEquals(2, PackPillar.height(0, 6, 30));
        assertEquals(3, PackPillar.height(1, 6, 30));
        assertEquals(0, PackPillar.height(2, 6, 30));
        assertEquals(0, PackPillar.height(0, 3, 30));
        assertEquals(0, PackPillar.height(0, 6, 1));
    }

    @Test
    public void aLedgeTwoColumnsOffCounts() {
        WitherGapRules.Grid flat = (x, y, z) -> y < 64 ? WitherGapRules.Cell.DIG : WitherGapRules.Cell.OPEN;
        assertEquals(0, PackPillar.rise(flat, 0, 64, 0, List.of()), 0);
        WitherGapRules.Grid ledge = (x, y, z) -> y < 64 || x == 2 && y < 65 ? WitherGapRules.Cell.DIG : WitherGapRules.Cell.OPEN;
        assertEquals(1, PackPillar.rise(ledge, 0, 64, 0, List.of()), 0);
        assertEquals(0, PackPillar.rise(ledge, -1, 64, 0, List.of()), 0);
        // a wall three high counts only for one that is up there, or by a stair
        WitherGapRules.Grid wall = (x, y, z) -> y < 64 || x >= 2 && y < 67 ? WitherGapRules.Cell.DIG : WitherGapRules.Cell.OPEN;
        assertEquals(0, PackPillar.rise(wall, 0, 64, 0, List.of()), 0);
        assertEquals(3, PackPillar.rise(wall, 0, 64, 0, List.of(new int[]{5, 67, 1})), 0);
        WitherGapRules.Grid stair = (x, y, z) -> y < 64 || x == 2 && y < 64 + Math.max(0, Math.min(3, z + 1)) ? WitherGapRules.Cell.DIG : WitherGapRules.Cell.OPEN;
        assertEquals(3, PackPillar.rise(stair, 0, 64, 0, List.of()), 0);
        assertTrue(PackPillar.stay(10) > PackPillar.stay(PackPillar.ARRIVE));
    }

    @Test
    public void inTimeOnFirmGroundWithNoSpearAndNoGhast() {
        assertNull(PackPillar.startNo(2, 7, false, false, false));
        assertNotNull(PackPillar.startNo(2, 5, false, false, false));
        assertNotNull(PackPillar.startNo(3, 7, false, false, false));
        assertNotNull(PackPillar.startNo(0, 12, false, false, false));
        assertNotNull(PackPillar.startNo(2, 12, true, false, false));
        assertNotNull(PackPillar.startNo(2, 12, false, true, false));
        assertNotNull(PackPillar.startNo(2, 12, false, false, true));
        assertEquals(0.0, Tuning.DEFAULTS.get(PackPillar.KEY), 0);
    }

    @Test
    public void thePerchHoldsForAPackThatHasNotStruck() {
        CombatCommit c = new CombatCommit();
        c.perchFacts(facts(64, 0));
        c.step(tick(100));
        assertEquals(Event.PERCH_START, c.startPiglinPillar(tick(100), 2, 5, 8));
        assertTrue(c.perching());
        c.perchFacts(facts(66, 4));
        assertEquals(Event.NONE, c.step(tick(140)));
        assertTrue(c.perching());
        // none near for a while: down again
        for (long now = 141; now <= 141 + PerchRules.QUIET_TICKS && c.perching(); now++) {
            c.perchFacts(facts(66, 0));
            c.step(tick(now));
        }
        assertTrue(!c.perching());
    }

    private static PerchRules.Facts facts(double feetY, int near) {
        return new PerchRules.Facts(true, feetY, 0, 30, 6, true, 0, PerchRules.Facts.NEVER, false, Map.of(), near, near, false, false);
    }

    private static Tick tick(long now) {
        return new Tick(now, 20, 0, 0, List.of(), null, Way.NONE, true);
    }
}
