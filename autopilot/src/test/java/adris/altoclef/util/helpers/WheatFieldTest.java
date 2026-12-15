package adris.altoclef.util.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.util.helpers.WheatField.Act;
import adris.altoclef.util.helpers.WheatField.Cell;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

// (wheat_field) the field a wheat order plants with no ripe wheat and no hay about: its trigger, the seeds it wants, the rows round
// the water, the work of each cell, the site and the clocks that give it up
public class WheatFieldTest {

    @Test
    public void offByDefault() {
        assertFalse(WheatField.on());
    }

    // ---- the trigger

    @Test
    public void theFieldBeginsAfterSevenGameMinutesWithNothingKnown() {
        WheatField.Order o = new WheatField.Order();
        long t = 1000;
        for (int i = 0; i < 7 * 1200 - 1; i++) o.dryTick(t++, false);
        // the first tick adds nothing: 8399 ticks, one short
        assertEquals(7 * 1200 - 2, o.dry());
        assertFalse(o.shouldStart(false, false));
        o.dryTick(t++, false);
        o.dryTick(t++, false);
        assertTrue(o.dry() >= WheatField.AFTER_TICKS);
        assertTrue(o.shouldStart(false, false));
        // ripe wheat or hay known now: not yet
        assertFalse(o.shouldStart(true, false));
        assertFalse(o.shouldStart(false, true));
        // begun: never begun again
        o.start(t, 16, 0);
        assertFalse(o.shouldStart(false, false));
    }

    @Test
    public void ticksWithRipeWheatKnownDoNotCount() {
        WheatField.Order o = new WheatField.Order();
        long t = 0;
        for (int i = 0; i < 20 * 1200; i++) o.dryTick(t++, true);
        assertEquals(0, o.dry());
        o.dryTick(t++, false);
        assertEquals(1, o.dry());
    }

    @Test
    public void aGapBetweenTicksCountsAtMostASecond() {
        // another chain held the wheel for ten minutes: one second of it is the wheat task's
        assertEquals(0, WheatField.dryStep(Long.MIN_VALUE, 500));
        assertEquals(1, WheatField.dryStep(500, 501));
        assertEquals(WheatField.GAP_CAP_TICKS, WheatField.dryStep(500, 500 + 12_000));
        // the server's clock a tick behind: nothing
        assertEquals(0, WheatField.dryStep(500, 499));
        assertTrue(WheatField.startField(WheatField.AFTER_TICKS, false, false));
        assertFalse(WheatField.startField(WheatField.AFTER_TICKS - 1, false, false));
    }

    // ---- the seeds

    @Test
    public void twiceTheShortfallBetweenTwentyFourAndForty() {
        assertEquals(32, WheatField.seedTarget(16));
        assertEquals(24, WheatField.seedTarget(5));
        assertEquals(24, WheatField.seedTarget(12));
        assertEquals(26, WheatField.seedTarget(13));
        assertEquals(40, WheatField.seedTarget(30));
        assertEquals(40, WheatField.seedTarget(64));
        assertEquals(24, WheatField.seedTarget(-3));
    }

    @Test
    public void grassThatStopsGivingSeedsEndsTheSeeds() {
        assertEquals(WheatField.Seeds.ENOUGH, WheatField.seeds(32, 32, 0));
        assertEquals(WheatField.Seeds.MORE, WheatField.seeds(10, 32, WheatField.SEEDS_DRY_TICKS - 1));
        // dry: enough to go on with, or not
        assertEquals(WheatField.Seeds.ENOUGH, WheatField.seeds(WheatField.SEEDS_GO_ON, 32, WheatField.SEEDS_DRY_TICKS));
        assertEquals(WheatField.Seeds.GIVE_UP, WheatField.seeds(WheatField.SEEDS_GO_ON - 1, 32, WheatField.SEEDS_DRY_TICKS));
    }

    @Test
    public void aSeedFoundStartsTheSeedsClockAgain() {
        WheatField.Order o = new WheatField.Order();
        o.start(0, 16, 2);
        assertEquals(32, o.seedTarget());
        assertEquals(WheatField.Seeds.MORE, o.seeds(2, WheatField.SEEDS_DRY_TICKS - 1));
        // one more seed at 5999: five more minutes from there
        assertEquals(WheatField.Seeds.MORE, o.seeds(3, WheatField.SEEDS_DRY_TICKS - 1));
        assertEquals(WheatField.Seeds.MORE, o.seeds(3, 2 * WheatField.SEEDS_DRY_TICKS - 2));
        assertEquals(WheatField.Seeds.GIVE_UP, o.seeds(3, 2 * WheatField.SEEDS_DRY_TICKS - 1));
    }

    // ---- the hoe and the water

    @Test
    public void theWaterComesFromTheBagFirst() {
        assertEquals(WheatField.Water.BUCKET, WheatField.water(true, false, 0, false, false));
        assertEquals(WheatField.Water.FETCH, WheatField.water(false, true, 0, false, false));
        assertEquals(WheatField.Water.FETCH, WheatField.water(false, false, 3, false, false));
        assertEquals(WheatField.Water.FETCH, WheatField.water(false, false, 0, true, false));
        assertEquals(WheatField.Water.NATURAL, WheatField.water(false, false, 2, false, false));
        assertEquals(WheatField.Water.NATURAL, WheatField.water(false, true, 9, true, true));
        assertEquals("iron_hoe", WheatField.hoeToMake(2));
        assertEquals("stone_hoe", WheatField.hoeToMake(1));
    }

    // ---- the layout

    @Test
    public void thirtySixCellsInFourRowsRoundTheWater() {
        List<int[]> cells = WheatField.layout();
        assertEquals(36, cells.size());
        Map<Integer, Integer> perRow = new HashMap<>();
        for (int[] c : cells) {
            perRow.merge(c[1], 1, Integer::sum);
            assertTrue(c[0] >= -4 && c[0] <= 4);
            assertTrue(WheatField.planted(c[0], c[1]));
            assertFalse(c[0] == 0 && c[1] == 0);
        }
        assertEquals(Map.of(-3, 9, -1, 9, 1, 9, 3, 9), perRow);
        // the nearest to the water first
        assertEquals(1, Math.abs(cells.get(0)[1]));
        assertEquals(0, cells.get(0)[0]);
        assertEquals(3, Math.abs(cells.get(35)[1]));
        assertEquals(4, Math.abs(cells.get(35)[0]));
    }

    @Test
    public void everyCellIsWithinFourOfTheWater() {
        for (int[] c : WheatField.layout()) {
            assertTrue(Arrays.toString(c), WheatField.moist(c[0], c[1]));
        }
        assertFalse(WheatField.moist(5, 0));
        assertFalse(WheatField.moist(0, 0));
    }

    @Test
    public void noTwoCellsOfDifferentRowsTouchSoNoStalkIsSlowed() {
        // CropBlock halves the growth with the same crop beside it on both axes or on a diagonal: across the rows there is never
        // a stalk beside or diagonal, so only the row's own neighbours (one axis) are left
        List<int[]> cells = WheatField.layout();
        for (int[] a : cells) {
            boolean sideX = false, sideZ = false, diagonal = false;
            for (int[] b : cells) {
                if (a == b) continue;
                if (a[1] != b[1]) assertFalse(Arrays.toString(a) + " " + Arrays.toString(b), WheatField.touching(a, b));
                int dx = b[0] - a[0], dz = b[1] - a[1];
                if (dz == 0 && Math.abs(dx) == 1) sideX = true;
                if (dx == 0 && Math.abs(dz) == 1) sideZ = true;
                if (Math.abs(dx) == 1 && Math.abs(dz) == 1) diagonal = true;
            }
            assertFalse(sideX && sideZ);
            assertFalse(diagonal);
        }
        // the ways between the rows are never planted
        for (int dz : WheatField.WAYS) {
            for (int dx = -4; dx <= 4; dx++) assertFalse(WheatField.planted(dx, dz));
        }
    }

    // ---- the work of a cell

    private static double[] distances(int n) {
        double[] d = new double[n];
        for (int i = 0; i < n; i++) d[i] = i;
        return d;
    }

    @Test
    public void aRipeCellIsHarvestedFirstThenSownThenTilled() {
        Cell[] cells = {Cell.SOIL, Cell.FARMLAND, Cell.RIPE, Cell.GROWING};
        double[] dist = distances(4);
        assertEquals(2, WheatField.pick(cells, dist, 5, true));
        cells[2] = Cell.FARMLAND;
        // two bare cells now: the nearer sown first
        assertEquals(1, WheatField.pick(cells, dist, 5, true));
        assertEquals(Act.PLANT, WheatField.actAt(cells, 1, 5, true));
        cells[1] = Cell.GROWING;
        cells[2] = Cell.GROWING;
        assertEquals(0, WheatField.pick(cells, dist, 5, true));
        assertEquals(Act.TILL, WheatField.actAt(cells, 0, 5, true));
        // no hoe: nothing to till
        assertEquals(-1, WheatField.pick(cells, dist, 5, false));
        // the harvest needs neither seeds nor a hoe
        cells[3] = Cell.RIPE;
        assertEquals(3, WheatField.pick(cells, dist, 0, false));
        assertEquals(Act.HARVEST, WheatField.actAt(cells, 3, 0, false));
    }

    @Test
    public void noMoreCellsAreMadeThanThereAreSeeds() {
        // two seeds and two bare cells already: no till, no clearing
        Cell[] cells = {Cell.SOIL, Cell.COVERED, Cell.FARMLAND, Cell.FARMLAND};
        assertEquals(Act.NONE, WheatField.actAt(cells, 0, 2, true));
        assertEquals(Act.NONE, WheatField.actAt(cells, 1, 2, true));
        assertEquals(Act.CLEAR, WheatField.actAt(cells, 1, 3, true));
        assertEquals(Act.NONE, WheatField.actAt(new Cell[]{Cell.LOST}, 0, 9, true));
    }

    // the field played out on the pure rules: each pick done at once
    private static int sow(int seeds, int soil) {
        Cell[] cells = new Cell[36];
        Arrays.fill(cells, Cell.LOST);
        for (int i = 0; i < soil; i++) cells[i] = i % 2 == 0 ? Cell.SOIL : Cell.COVERED;
        double[] dist = distances(36);
        for (int step = 0; step < 1000; step++) {
            int i = WheatField.pick(cells, dist, seeds, true);
            if (i < 0) break;
            switch (WheatField.actAt(cells, i, seeds, true)) {
                case CLEAR -> cells[i] = Cell.SOIL;
                case TILL -> cells[i] = Cell.FARMLAND;
                case PLANT -> {
                    cells[i] = Cell.GROWING;
                    seeds--;
                }
                default -> throw new AssertionError();
            }
        }
        int sown = 0, bare = 0;
        for (Cell c : cells) {
            if (c == Cell.GROWING) sown++;
            if (c == Cell.FARMLAND) bare++;
        }
        assertEquals(0, bare);
        return sown;
    }

    @Test
    public void asManyCellsArePlantedAsThereAreSeeds() {
        assertEquals(20, sow(20, 36));
        assertEquals(36, sow(40, 36));
        assertEquals(8, sow(8, 36));
        assertEquals(12, sow(30, 12));
        assertEquals(0, sow(0, 36));
    }

    // ---- the site

    // a world of columns: everything dirt or grass at height 64 unless set otherwise
    private static final class Land implements WheatField.Columns {
        final Map<Long, byte[]> kinds = new HashMap<>();
        final Map<Long, Integer> tops = new HashMap<>();
        byte base = WheatField.SOIL;

        private static long key(int x, int z) {
            return (long) x * 100_000L + z;
        }

        Land set(int x, int z, byte kind, int top) {
            kinds.put(key(x, z), new byte[]{kind});
            tops.put(key(x, z), top);
            return this;
        }

        @Override
        public byte kind(int x, int z) {
            byte[] k = kinds.get(key(x, z));
            return k == null ? base : k[0];
        }

        @Override
        public int top(int x, int z) {
            return tops.getOrDefault(key(x, z), 64);
        }
    }

    @Test
    public void aFlatDryFieldIsASite() {
        WheatField.Site s = WheatField.site(new Land(), 10, 20, true, 36);
        assertNotNull(s);
        assertEquals(64, s.y());
        assertEquals(36, s.cells());
        assertTrue(s.dig());
    }

    @Test
    public void aBumpWaterOrNoRoomOverItIsNoSite() {
        assertNull(WheatField.site(new Land().set(13, 21, WheatField.SOIL, 65), 10, 20, true, 1));
        assertNull(WheatField.site(new Land().set(6, 24, WheatField.SOIL, 63), 10, 20, true, 1));
        // dry for the dug water
        assertNull(WheatField.site(new Land().set(12, 22, WheatField.WATER, 64), 10, 20, true, 1));
        // a tree or a wall over a column
        assertNull(WheatField.site(new Land().set(9, 18, WheatField.NONE, 64), 10, 20, true, 1));
        // the middle must be dirt or grass for the dig
        assertNull(WheatField.site(new Land().set(10, 20, WheatField.FIRM, 64), 10, 20, true, 1));
        // just outside the 9x9 does not matter, but for the ends of the ways
        assertNotNull(WheatField.site(new Land().set(15, 25, WheatField.NONE, 70), 10, 20, true, 36));
        assertNull(WheatField.site(new Land().set(15, 20, WheatField.NONE, 70), 10, 20, true, 36));
        assertNotNull(WheatField.site(new Land().set(15, 20, WheatField.FIRM, 65), 10, 20, true, 36));
    }

    @Test
    public void stoneInTheWaysIsFineAndRowCellsCountTheSoil() {
        Land land = new Land();
        // the ways' cells stone, a row cell stone: 35 of dirt or grass
        for (int dx = -4; dx <= 4; dx++) land.set(10 + dx, 22, WheatField.FIRM, 64);
        land.set(12, 21, WheatField.FIRM, 64);
        WheatField.Site s = WheatField.site(land, 10, 20, true, 35);
        assertNotNull(s);
        assertEquals(35, s.cells());
        assertNull(WheatField.site(land, 10, 20, true, 36));
        assertEquals(36, WheatField.need(40, true));
        assertEquals(20, WheatField.need(20, true));
        assertEquals(WheatField.NATURAL_LEAST, WheatField.need(40, false));
    }

    @Test
    public void aWaterSourceInTheMiddleIsASiteWithoutABucket() {
        Land land = new Land().set(10, 20, WheatField.WATER, 64);
        assertNull(WheatField.site(land, 10, 20, true, 1));
        WheatField.Site s = WheatField.site(land, 10, 20, false, 12);
        assertNotNull(s);
        assertFalse(s.dig());
        // more water round it is fine there, as long as enough row cells are soil
        land.set(9, 21, WheatField.WATER, 64).set(11, 21, WheatField.WATER, 64);
        assertNotNull(WheatField.site(land, 10, 20, false, 12));
        // and no site by water on soil alone
        assertNull(WheatField.site(new Land(), 10, 20, false, 1));
    }

    @Test
    public void theNearestSiteOutsideTheBaseIsFirst() {
        Land land = new Land();
        List<WheatField.Site> all = WheatField.sites(land, 0, 0, 10, null, true, 36, 5);
        assertEquals(5, all.size());
        assertEquals(0, all.get(0).x());
        assertEquals(0, all.get(0).z());
        // the base's box of 16 round a bed at the spot: the nearest site has its 9x9 clear of the box
        BaseGuard.Box box = new BaseGuard.Box(0, 64, 0, 16);
        List<WheatField.Site> out = WheatField.sites(land, 0, 0, 48, box, true, 36, 3);
        assertFalse(out.isEmpty());
        for (WheatField.Site s : out) {
            assertTrue(WheatField.clearOf(box, s.x(), s.y(), s.z()));
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    assertFalse(box.contains(s.x() + dx, s.y(), s.z() + dz));
                    assertFalse(box.contains(s.x() + dx, s.y() + 1, s.z() + dz));
                }
            }
        }
        WheatField.Site first = out.get(0);
        assertEquals(21, Math.max(Math.abs(first.x()), Math.abs(first.z())));
        // a box far below or above is no matter
        assertTrue(WheatField.clearOf(new BaseGuard.Box(0, 20, 0, 16), 0, 64, 0));
        assertFalse(WheatField.clearOf(new BaseGuard.Box(0, 80, 0, 16), 0, 64, 0));
        assertTrue(WheatField.clearOf(null, 0, 64, 0));
    }

    @Test
    public void theWalkKeepsOffTheRowsAndTheWater() {
        WheatField.Order o = new WheatField.Order();
        assertFalse(o.keepsOff(0, 65, 1));
        o.site(new WheatField.Site(100, 64, 200, true, 36));
        // over a row cell: kept off; over a way: not
        assertTrue(o.keepsOff(100, 65, 201));
        assertTrue(o.keepsOff(104, 65, 197));
        assertFalse(o.keepsOff(100, 65, 202));
        assertFalse(o.keepsOff(99, 65, 200));
        assertFalse(o.keepsOff(105, 65, 201));
        assertFalse(o.keepsOff(100, 66, 201));
        // the water's cell and the one over it
        assertTrue(o.keepsOff(100, 64, 200));
        assertTrue(o.keepsOff(100, 65, 200));
        // the soil of the 9x9 stays, but for the water's own cell; the block under the water too
        assertTrue(o.noBreak(96, 64, 204));
        assertTrue(o.noBreak(101, 64, 200));
        assertFalse(o.noBreak(100, 64, 200));
        assertTrue(o.noBreak(100, 63, 200));
        assertFalse(o.noBreak(105, 64, 200));
        assertFalse(o.noBreak(100, 65, 201));
        o.reset();
        assertFalse(o.keepsOff(100, 65, 201));
        assertFalse(o.noBreak(96, 64, 204));
    }

    // ---- the growth and the give-up

    @Test
    public void thirtyGameMinutesWithoutMoreWheatGiveTheFieldUp() {
        WheatField.Order o = new WheatField.Order();
        assertNull(o.noRise(1_000_000, 0, 16));
        o.planted(3, 1000);
        assertNull(o.noRise(1000 + WheatField.NO_RISE_TICKS - 1, 3, 16));
        assertNotNull(o.noRise(1000 + WheatField.NO_RISE_TICKS, 3, 16));
        // a harvest at 20000 starts the clock again
        assertFalse(o.wheat(3, 20_000));
        assertTrue(o.wheat(4, 20_000));
        assertNull(o.noRise(20_000 + WheatField.NO_RISE_TICKS - 1, 4, 16));
        String why = o.noRise(20_000 + WheatField.NO_RISE_TICKS, 4, 16);
        assertEquals("the wheat count has not risen in 30 game minutes since the planting (4 of 16)", why);
        // fewer (wheat crafted or stored) is no rise, and the most counts
        assertFalse(o.wheat(2, 30_000));
        assertFalse(o.wheat(4, 30_000));
    }

    @Test
    public void theGiveUpIsTakenOnceAndHoldsForTheOrder() {
        WheatField.Order o = new WheatField.Order();
        assertFalse(o.gaveUp());
        assertNull(o.take());
        assertTrue(o.giveUp("no site", 100));
        assertFalse(o.giveUp("another", 101));
        assertTrue(o.gaveUp());
        // nobody took it yet: the task ends after GIVE_UP_UNTAKEN_TICKS
        assertFalse(o.untaken(100 + WheatField.GIVE_UP_UNTAKEN_TICKS - 1));
        assertTrue(o.untaken(100 + WheatField.GIVE_UP_UNTAKEN_TICKS));
        assertEquals("no site", o.take());
        assertNull(o.take());
        assertTrue(o.gaveUp());
        assertFalse(o.untaken(100_000));
        // the next order starts from nothing
        o.reset();
        assertFalse(o.gaveUp());
        assertFalse(o.started());
    }

    @Test
    public void aSiteNotWateredInTimeIsDroppedForAnother() {
        WheatField.Order o = new WheatField.Order();
        assertFalse(o.buildOut(1_000_000));
        o.siteOut(0);
        o.site(new WheatField.Site(100, 64, 200, true, 36), 5000);
        assertFalse(o.buildOut(5000 + WheatField.BUILD_TICKS - 1));
        assertTrue(o.buildOut(5000 + WheatField.BUILD_TICKS));
        assertEquals(1, o.dropSite());
        assertNull(o.site());
        assertFalse(o.keepsOff(100, 65, 201));
        // the next keeps clear of its 9x9; the site's clock starts again
        assertTrue(o.refused(108, 192));
        assertFalse(o.refused(109, 200));
        assertFalse(o.siteOut(WheatField.SITE_TICKS + 5000));
        // watered in time: never dropped
        o.site(new WheatField.Site(300, 64, 200, true, 36), 20_000);
        o.watered(20_100);
        assertFalse(o.buildOut(1_000_000));
        o.reset();
        assertEquals(0, o.dropped());
        assertFalse(o.refused(100, 200));
    }

    @Test
    public void theStepsHaveTheirClocks() {
        WheatField.Order o = new WheatField.Order();
        assertFalse(o.hoeOut(500));
        assertFalse(o.hoeOut(500 + WheatField.HOE_TICKS - 1));
        assertTrue(o.hoeOut(500 + WheatField.HOE_TICKS));
        assertFalse(o.siteOut(0));
        assertTrue(o.siteOut(WheatField.SITE_TICKS));
        assertFalse(o.waterOut(0));
        assertTrue(o.waterOut(WheatField.WATER_TICKS));
        assertFalse(o.plantOut(1_000_000));
        o.watered(10);
        assertFalse(o.plantOut(10 + WheatField.PLANT_TICKS - 1));
        assertTrue(o.plantOut(10 + WheatField.PLANT_TICKS));
    }
}
