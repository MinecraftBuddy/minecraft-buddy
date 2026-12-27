package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.CombatCommit.Event;
import adris.altoclef.util.helpers.CombatCommit.Mode;
import adris.altoclef.util.helpers.CombatCommit.Tick;
import adris.altoclef.util.helpers.CombatCommit.Way;
import adris.altoclef.util.helpers.PackNotch.Facts;
import adris.altoclef.util.helpers.WitherGapRules.Cell;
import adris.altoclef.util.helpers.WitherGapRules.Plan;
import adris.altoclef.util.helpers.WitherGapRules.Search;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

// Tuning zp_pack_notch: the slot against an angry pack, over a made-up block grid, when it begins and ends
public class PackNotchTest {

    private static final class World implements WitherGapRules.Grid {
        private final Map<Long, Cell> cells = new HashMap<>();

        @Override
        public Cell at(int x, int y, int z) {
            return cells.getOrDefault(WitherGapRules.key(x, y, z), Cell.DIG);
        }

        World box(int x0, int y0, int z0, int x1, int y1, int z1, Cell c) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) cells.put(WitherGapRules.key(x, y, z), c);
            return this;
        }
    }

    // a hall 3 high (feet at 64) west of a wall at x 0
    private static World hall() {
        return new World().box(-20, 64, -9, -1, 66, 9, Cell.OPEN);
    }

    private static Search look(World w, double nearest) {
        return PackNotch.search(w, -0.5, 64, 0.5, List.of(new double[]{-0.5 - nearest, 0.5}), nearest / PackNotch.THEIRS);
    }

    @Test
    public void aBabyIsHereSoonerAndThereIsTimeToSpare() {
        assertTrue(PackNotch.time(12, true) < PackNotch.time(12, false));
        assertTrue(PackNotch.time(12, false) < 12 / PackNotch.THEIRS);
        // four to dig and the step in: from about twelve off, not from ten
        assertTrue(PackNotch.seconds(0.5, 4) <= PackNotch.time(12, false));
        assertTrue(PackNotch.seconds(0.5, 4) > PackNotch.time(8, false));
        assertEquals(0.0, Tuning.DEFAULTS.get(PackNotch.FIRST), 0);
    }

    @Test
    public void aSlotTwoDeepWithItsSillInTheMouth() {
        Plan p = look(hall(), 11).plan();
        assertNotNull(p);
        assertEquals("1 64 0", p.at());
        assertEquals(4, p.dig().size());
        assertEquals(0, p.fill().get(0)[0]);
        assertEquals(64, p.fill().get(0)[1]);
    }

    @Test
    public void noTimeForItWithThemClose() {
        assertEquals("no time to dig one", look(hall(), 6).no());
        // one that is there already is a step away
        assertNotNull(look(hall().box(0, 64, 0, 1, 65, 0, Cell.OPEN), 6).plan());
    }

    @Test
    public void rockOnEverySideAndNoLavaBehind() {
        assertNull(look(new World().box(-20, 64, -9, 20, 66, 9, Cell.OPEN), 12).plan());
        // a room behind the wall, two thick
        assertNull(look(hall().box(2, 60, -9, 20, 70, 9, Cell.OPEN), 12).plan());
        assertNull(look(hall().box(2, 60, -9, 20, 70, 9, Cell.LAVA), 12).plan());
    }

    @Test
    public void itBeginsForAComingPackWithNoWayOut() {
        assertNull(PackNotch.startNo(3, 11, 1.5, false, false, false, false, 99));
        assertNotNull(PackNotch.startNo(2, 11, 1.5, false, false, false, false, 99));
        assertNotNull(PackNotch.startNo(3, 11, 1.5, true, false, false, false, 99));
        assertNull(PackNotch.startNo(3, 11, 1.5, true, true, false, false, 99));
        assertNotNull(PackNotch.startNo(3, 11, 0.2, false, false, false, false, 99));
        assertNotNull(PackNotch.startNo(3, 11, 1.5, false, false, true, false, 99));
        assertNotNull(PackNotch.startNo(3, 11, 1.5, false, false, false, true, 99));
        assertNotNull(PackNotch.startNo(3, 11, 1.5, false, false, false, false, 10));
    }

    @Test
    public void whatEndsIt() {
        assertNull(PackNotch.leave(new Facts(null, true, false, 20, 4), 300, 0));
        assertNotNull(PackNotch.leave(new Facts("struck", false, false, 0, 4), 10, 0));
        assertNotNull(PackNotch.leave(new Facts(null, false, false, 0, 4), PackNotch.BUILD, 0));
        assertNotNull(PackNotch.leave(new Facts(null, true, false, 20, 0), 300, PackNotch.QUIET));
        assertNull(PackNotch.leave(new Facts(null, false, false, 0, 0), 80, PackNotch.QUIET));
        assertNotNull(PackNotch.leave(new Facts(null, true, false, PackNotch.NO_HIT, 4), 300, 0));
        assertNull(PackNotch.leave(new Facts(null, true, true, PackNotch.NO_HIT, 4), 300, 0));
        assertNotNull(PackNotch.leave(new Facts(null, true, false, 20, 4), PackNotch.CAP, 0));
    }

    @Test
    public void shutUnderTenAndOpenAtSixteen() {
        assertFalse(PackNotch.shut(false, 10, 0));
        assertTrue(PackNotch.shut(false, 9.9, 0));
        assertTrue(PackNotch.shut(true, 15, 100));
        assertFalse(PackNotch.shut(true, 16, 100));
        assertFalse(PackNotch.shut(true, 5, PackNotch.SHUT_MOST));
    }

    @Test
    public void theMachineHoldsItTillItsOwnReason() {
        CombatCommit c = new CombatCommit();
        Tick t = tick(100);
        c.step(t);
        assertEquals(Event.GAP_START, c.startNotch(t, 4, 11, look(hall(), 11).plan()));
        assertTrue(c.notching());
        c.notchFacts(new Facts(null, true, false, 5, 4));
        assertEquals(Event.NONE, c.step(tick(101)));
        assertEquals(Mode.FIGHT, c.mode());
        c.notchFacts(new Facts("out of the slot", true, false, 5, 4));
        assertEquals(Event.GAP_END, c.step(tick(102)));
        assertFalse(c.notching());
        assertFalse(c.notchMay(103));
        assertTrue(c.notchMay(102 + PackNotch.RETRY));
        assertEquals(0.0, Tuning.DEFAULTS.get(PackNotch.KEY), 0);
    }

    private static Tick tick(long now) {
        return new Tick(now, 20, 0, 0, List.of(), null, Way.NONE, true);
    }
}
