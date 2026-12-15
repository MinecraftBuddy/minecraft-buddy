package adris.altoclef.util.helpers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// (Tuning wheat_field, off: test akker) a wheat order with no ripe wheat and no hay in sight plants a field and harvests it.
// the wheat task only takes hay or ripe wheat, the crop task harvests only ripe crops and replants only the holes it made, so
// away from a village an order of wheat wandered for 40 minutes: 13 of 63 wheat orders on 30 Nov 2026 stalled so, with seeds in
// the bag and no grown wheat. after AFTER_TICKS of the wheat task with no ripe wheat block and no hay known: seeds from grass,
// a hoe, a water bucket (or a water source block), a flat, dry, open 9x9 of dirt or grass under the sky outside the base's box,
// water in its middle and four rows of wheat round it, then the ripe wheat harvested and its cell sown again until the order's
// count is in the bag. given up alive (ORDER, read by the buddy's Obtain) when no grass, hoe, site or water is found, or when
// the wheat count has not risen for NO_RISE_TICKS since the planting.
//
// the game (26.3): farmland within 4 of water (across, at its level or one above) is moist; a crop grows a stage on a random
// tick with chance 1 / (floor(25 / f) + 1), f = 1 + 3 for its own moist farmland + 3/4 for each moist farmland beside it,
// halved when the same crop stands beside it on both axes or on a diagonal. rows two apart (an empty row between) keep every
// stalk off that halving: f = 5.5, a stage in about five random ticks, ripe (age 7) in about 40 game minutes on average,
// the first of 36 well before. a jump on farmland tramples it with chance fallDistance - 0.5, a walk never does; the walk
// here keeps off the planted rows altogether (keepsOff). the rules here are pure; WheatFieldTask plays them
public final class WheatField {
    public static final String SWITCH = "wheat_field";

    private WheatField() {
    }

    public static boolean on() {
        return Tuning.get(SWITCH, 0) > 0;
    }

    // ---- the trigger

    // this long of the wheat task with no ripe wheat block and no hay known (7 game minutes)
    public static final long AFTER_TICKS = 7 * 1200L;
    // at most this much of a gap between two of the wheat task's ticks counts: the time another chain held the wheel (a
    // fight, a meal, a night shut in) is not the wheat task's
    public static final long GAP_CAP_TICKS = 20;

    // the ticks one tick of the wheat task adds to the clock, from the last one's game time: none for the first, at most
    // GAP_CAP_TICKS
    public static long dryStep(long last, long now) {
        if (last == Long.MIN_VALUE) return 0;
        return Math.min(GameClock.since(last, now), GAP_CAP_TICKS);
    }

    // the field begins: long enough with nothing known, and nothing known now
    public static boolean startField(long dryTicks, boolean ripeKnown, boolean hayKnown) {
        return dryTicks >= AFTER_TICKS && !ripeKnown && !hayKnown;
    }

    // ---- the seeds

    // twice the wheat still wanted, at least SEEDS_LEAST and at most SEEDS_MOST
    public static final int SEEDS_LEAST = 24;
    public static final int SEEDS_MOST = 40;
    // grass that gave no seed for this long (5 game minutes) ends the seeds; with fewer than SEEDS_GO_ON the field is given up
    public static final long SEEDS_DRY_TICKS = 5 * 1200L;
    public static final int SEEDS_GO_ON = 8;

    public static int seedTarget(int shortfall) {
        return Math.max(SEEDS_LEAST, Math.min(SEEDS_MOST, 2 * Math.max(0, shortfall)));
    }

    public enum Seeds { ENOUGH, MORE, GIVE_UP }

    // have: the seeds in the bag; sinceRise: the ticks since their count last rose (or since the field began)
    public static Seeds seeds(int have, int target, long sinceRise) {
        if (have >= target) return Seeds.ENOUGH;
        if (sinceRise < SEEDS_DRY_TICKS) return Seeds.MORE;
        return have >= SEEDS_GO_ON ? Seeds.ENOUGH : Seeds.GIVE_UP;
    }

    // ---- the hoe and the water

    // the catalogue's hoe or water bucket has this long (10 and 5 game minutes)
    public static final long HOE_TICKS = 10 * 1200L;
    public static final long WATER_TICKS = 5 * 1200L;

    // an iron hoe when the bag holds the iron for it, else a stone one (cobblestone is everywhere)
    public static String hoeToMake(int iron) {
        return iron >= 2 ? "iron_hoe" : "stone_hoe";
    }

    public enum Water { BUCKET, FETCH, NATURAL }

    // the field's water: the bag's water bucket; else one filled by the catalogue when the bag holds a bucket or the iron for one,
    // or a known container holds either; else (or after the fetch ran out of time) a water source block at the site
    public static Water water(boolean waterBucket, boolean bucket, int iron, boolean stored, boolean fetchFailed) {
        if (waterBucket) return Water.BUCKET;
        if (fetchFailed) return Water.NATURAL;
        return bucket || iron >= 3 || stored ? Water.FETCH : Water.NATURAL;
    }

    // ---- the layout, relative to the water at (0, 0)

    // the 9x9 round the water
    public static final int HALF = 4;
    // the planted rows; the rows between (-4, -2, 0, 2, 4) stay as they are, the walk's ways
    public static final int[] ROWS = {-3, -1, 1, 3};
    public static final int[] WAYS = {-4, -2, 0, 2, 4};
    // farmland this far from water across (at its level) is moist (FarmlandBlock.isNearWater)
    public static final int MOIST = 4;

    public static boolean planted(int dx, int dz) {
        if (Math.abs(dx) > HALF) return false;
        for (int r : ROWS) {
            if (dz == r) return true;
        }
        return false;
    }

    // the 36 cells of the rows (dx, dz), the ones nearest the water first
    public static List<int[]> layout() {
        List<int[]> out = new ArrayList<>();
        for (int dz : ROWS) {
            for (int dx = -HALF; dx <= HALF; dx++) {
                out.add(new int[]{dx, dz});
            }
        }
        out.sort(Comparator.<int[]>comparingInt(c -> Math.abs(c[1])).thenComparingInt(c -> Math.abs(c[0]))
                .thenComparingInt(c -> c[1]).thenComparingInt(c -> c[0]));
        return out;
    }

    public static boolean moist(int dx, int dz) {
        return Math.max(Math.abs(dx), Math.abs(dz)) <= MOIST && !(dx == 0 && dz == 0);
    }

    // two cells side by side or on a diagonal
    public static boolean touching(int[] a, int[] b) {
        return Math.max(Math.abs(a[0] - b[0]), Math.abs(a[1] - b[1])) == 1;
    }

    // ---- the work of one cell

    // a cell of the rows as the world has it: ripe or growing wheat; moist farmland with nothing on it; dirt or grass with
    // air over it, or a plant over it (short grass, a flower) that comes off first; anything else (a block, water, a trampled
    // cell under a crop of another kind) is lost to the field
    public enum Cell { RIPE, GROWING, FARMLAND, SOIL, COVERED, LOST }

    public enum Act { HARVEST, PLANT, TILL, CLEAR, NONE }

    // what one cell asks for now. a till or a clearing only while the bag holds more seeds than there is bare farmland, so no
    // more cells are made than there are seeds for
    public static Act act(Cell c, int seeds, boolean hoe, boolean spare) {
        return switch (c) {
            case RIPE -> Act.HARVEST;
            case FARMLAND -> seeds > 0 ? Act.PLANT : Act.NONE;
            case SOIL -> hoe && spare ? Act.TILL : Act.NONE;
            case COVERED -> hoe && spare ? Act.CLEAR : Act.NONE;
            default -> Act.NONE;
        };
    }

    private static int rank(Act a) {
        return switch (a) {
            case HARVEST -> 0;
            case PLANT -> 1;
            case TILL, CLEAR -> 2;
            case NONE -> 3;
        };
    }

    // the cell to work on next: a harvest first, then a seed, then a till or a clearing, the nearest of each; -1 for none
    public static int pick(Cell[] cells, double[] dist, int seeds, boolean hoe) {
        int bare = 0;
        for (Cell c : cells) {
            if (c == Cell.FARMLAND) bare++;
        }
        boolean spare = seeds > bare;
        int best = -1;
        int bestRank = rank(Act.NONE);
        for (int i = 0; i < cells.length; i++) {
            int r = rank(act(cells[i], seeds, hoe, spare));
            if (r == rank(Act.NONE)) continue;
            if (best < 0 || r < bestRank || r == bestRank && dist[i] < dist[best]) {
                best = i;
                bestRank = r;
            }
        }
        return best;
    }

    public static Act actAt(Cell[] cells, int i, int seeds, boolean hoe) {
        int bare = 0;
        for (Cell c : cells) {
            if (c == Cell.FARMLAND) bare++;
        }
        return act(cells[i], seeds, hoe, seeds > bare);
    }

    // a cell worked on this long without its state changing is set aside for SKIP_TICKS (a click that never lands)
    public static final long STUCK_TICKS = 600;
    public static final long SKIP_TICKS = 6000;
    // the planting has this long from the water (15 game minutes); what stands then is the field
    public static final long PLANT_TICKS = 15 * 1200L;

    // ---- the site

    // one column of the search as its top block is (the highest that blocks motion, a fluid included): dirt or grass, a
    // still water source, another full block to walk on, or none of these (or no room over it: two open cells, under the sky)
    public static final byte NONE = 0, SOIL = 1, WATER = 2, FIRM = 3;
    // the site within this of the order's spot first, then within SITE_WIDE
    public static final int SITE_NEAR = 48;
    public static final int SITE_WIDE = 80;
    // no site in this long of looking and wandering (5 game minutes) gives the field up
    public static final long SITE_TICKS = 5 * 1200L;
    // a site by a water source block needs this many of its row cells to be dirt or grass (or as many as there are seeds)
    public static final int NATURAL_LEAST = 12;
    // a site not watered this long after it was picked (10 game minutes: the walk there, the dig and the pour) is dropped for
    // another, at most SITE_DROPS times; the next site keeps clear of the dropped ones' 9x9
    public static final long BUILD_TICKS = 10 * 1200L;
    public static final int SITE_DROPS = 2;

    public interface Columns {
        byte kind(int x, int z);

        // the height of the column's top block
        int top(int x, int z);
    }

    // the site: the water's cell (x, y, z), y the height of the soil round it; dig = the water goes in from the bag's bucket
    // into a cell dug there, else the water is a source already there; cells = the row cells of dirt or grass
    public record Site(int x, int y, int z, boolean dig, int cells) {
    }

    public static int need(int seeds, boolean dig) {
        int rows = ROWS.length * (2 * HALF + 1);
        return Math.max(1, dig ? Math.min(seeds, rows) : Math.min(seeds, NATURAL_LEAST));
    }

    // the site with its water at (cx, cz), or null. the 9x9 flat at the water's height and every column open over it; dug water:
    // the middle dirt or grass and no water in the 9x9 (dry), else a water source in the middle; at least need row cells of dirt
    // or grass; and each way's ends (x = -5 and 5) a step up or down at most, so the walk gets into every way without
    // crossing a row
    public static Site site(Columns cols, int cx, int cz, boolean dig, int need) {
        byte mid = cols.kind(cx, cz);
        if (dig ? mid != SOIL : mid != WATER) return null;
        int y = cols.top(cx, cz);
        int soil = 0;
        for (int dx = -HALF; dx <= HALF; dx++) {
            for (int dz = -HALF; dz <= HALF; dz++) {
                if (dx == 0 && dz == 0) continue;
                byte k = cols.kind(cx + dx, cz + dz);
                if (k == NONE || cols.top(cx + dx, cz + dz) != y) return null;
                if (dig && k == WATER) return null;
                if (k == SOIL && planted(dx, dz)) soil++;
            }
        }
        if (soil < need) return null;
        for (int dz : WAYS) {
            for (int sx : new int[]{-HALF - 1, HALF + 1}) {
                if (cols.kind(cx + sx, cz + dz) == NONE || Math.abs(cols.top(cx + sx, cz + dz) - y) > 1) return null;
            }
        }
        return new Site(cx, y, cz, dig, soil);
    }

    // none of the 9x9, at the soil's height or the one over it, in the base's box (the guard keeps every break and place there)
    public static boolean clearOf(BaseGuard.Box keep, int cx, int y, int cz) {
        if (keep == null) return true;
        return Math.abs(cx - keep.x()) > keep.r() + HALF || Math.abs(cz - keep.z()) > keep.r() + HALF
                || y + 1 < keep.y() - keep.r() || y > keep.y() + keep.r();
    }

    // every site with its water within radius of (fromX, fromZ), the nearest first, at most max of them
    public static List<Site> sites(Columns cols, int fromX, int fromZ, int radius, BaseGuard.Box keep, boolean dig, int need, int max) {
        List<Site> out = new ArrayList<>();
        long r2 = (long) radius * radius;
        for (int cx = fromX - radius; cx <= fromX + radius; cx++) {
            for (int cz = fromZ - radius; cz <= fromZ + radius; cz++) {
                long dx = cx - fromX, dz = cz - fromZ;
                if (dx * dx + dz * dz > r2) continue;
                Site s = site(cols, cx, cz, dig, need);
                if (s != null && clearOf(keep, cx, s.y(), cz)) out.add(s);
            }
        }
        out.sort(Comparator.comparingLong((Site s) -> (long) (s.x() - fromX) * (s.x() - fromX) + (long) (s.z() - fromZ) * (s.z() - fromZ))
                .thenComparingInt(s -> -s.cells()));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    // ---- the growth

    // the wheat count that has not risen for this long since the planting (30 game minutes) gives the field up
    public static final long NO_RISE_TICKS = 30 * 1200L;

    // ---- the give-up

    // a give-up nobody took this long (a #get with no buddy to end the order) ends the wheat task itself; its reason stays
    public static final long GIVE_UP_UNTAKEN_TICKS = 40;

    // the order's field, begun anew at every order's start (RunMemory.orderStart), so a wheat task begun again in the same
    // order (after a meal, a night, the buddy's next try) goes on with the same field
    public static final Order ORDER = new Order();

    public static void orderStart() {
        ORDER.reset();
    }

    public static final class Order {
        // the trigger's clock
        private long _dry;
        private long _lastTick = Long.MIN_VALUE;
        // begun, and the seeds wanted
        private boolean _started;
        private long _startedAt;
        private int _seedTarget;
        private int _seedMax;
        private long _seedRiseAt;
        private boolean _seedsDone;
        // the hoe's, the water's and the site's clocks (Long.MIN_VALUE until they begin)
        private long _hoeFrom = Long.MIN_VALUE;
        private long _waterFrom = Long.MIN_VALUE;
        private boolean _fetchFailed;
        private long _siteFrom = Long.MIN_VALUE;
        // read by the pather's thread (keepsOff, noBreak)
        private volatile Site _site;
        private long _siteAt;
        private final List<int[]> _dropped = new ArrayList<>();
        private boolean _watered;
        private long _wateredAt;
        // the planting and the growth
        private boolean _planted;
        private int _wheatMax;
        private long _riseAt;
        // the give-up
        private boolean _gaveUp;
        private String _giveUp;
        private long _giveUpAt;

        public void reset() {
            _dry = 0;
            _lastTick = Long.MIN_VALUE;
            _started = false;
            _seedsDone = false;
            _hoeFrom = Long.MIN_VALUE;
            _waterFrom = Long.MIN_VALUE;
            _fetchFailed = false;
            _siteFrom = Long.MIN_VALUE;
            _site = null;
            _dropped.clear();
            _watered = false;
            _planted = false;
            _gaveUp = false;
            _giveUp = null;
        }

        // one tick of the wheat task before the field: the clock runs while nothing is known
        public void dryTick(long now, boolean known) {
            if (!known) _dry += dryStep(_lastTick, now);
            _lastTick = now;
        }

        public long dry() {
            return _dry;
        }

        public boolean shouldStart(boolean ripeKnown, boolean hayKnown) {
            return !_started && startField(_dry, ripeKnown, hayKnown);
        }

        public void start(long now, int shortfall, int seeds) {
            _started = true;
            _startedAt = now;
            _seedTarget = WheatField.seedTarget(shortfall);
            _seedMax = seeds;
            _seedRiseAt = now;
        }

        public boolean started() {
            return _started;
        }

        public int seedTarget() {
            return _seedTarget;
        }

        public long since(long now) {
            return GameClock.since(_startedAt, now);
        }

        // the seeds in the bag this tick: the step's answer
        public Seeds seeds(int have, long now) {
            if (have > _seedMax) {
                _seedMax = have;
                _seedRiseAt = now;
            }
            return WheatField.seeds(have, _seedTarget, GameClock.since(_seedRiseAt, now));
        }

        public boolean seedsDone() {
            return _seedsDone;
        }

        public void seedsDone(boolean done) {
            _seedsDone = done;
        }

        // the hoe's clock runs from the first tick without one; true once it ran out
        public boolean hoeOut(long now) {
            if (_hoeFrom == Long.MIN_VALUE) _hoeFrom = now;
            return GameClock.since(_hoeFrom, now) >= HOE_TICKS;
        }

        public boolean waterOut(long now) {
            if (_waterFrom == Long.MIN_VALUE) _waterFrom = now;
            return GameClock.since(_waterFrom, now) >= WATER_TICKS;
        }

        public boolean fetchFailed() {
            return _fetchFailed;
        }

        public void fetchFailed(boolean failed) {
            _fetchFailed = failed;
        }

        public boolean siteOut(long now) {
            if (_siteFrom == Long.MIN_VALUE) _siteFrom = now;
            return GameClock.since(_siteFrom, now) >= SITE_TICKS;
        }

        public Site site() {
            return _site;
        }

        public void site(Site site) {
            _site = site;
        }

        public void site(Site site, long now) {
            _site = site;
            _siteAt = now;
        }

        // the site picked and still not watered after BUILD_TICKS
        public boolean buildOut(long now) {
            return _site != null && !_watered && GameClock.since(_siteAt, now) >= BUILD_TICKS;
        }

        // the site given up for another: the search and its clock start again. how many were dropped in this order
        public int dropSite() {
            Site s = _site;
            if (s != null) _dropped.add(new int[]{s.x(), s.z()});
            _site = null;
            _siteFrom = Long.MIN_VALUE;
            return _dropped.size();
        }

        public int dropped() {
            return _dropped.size();
        }

        // a site with its water at (x, z) would share a cell with a dropped one's 9x9
        public boolean refused(int x, int z) {
            for (int[] d : _dropped) {
                if (Math.abs(d[0] - x) <= 2 * HALF && Math.abs(d[1] - z) <= 2 * HALF) return true;
            }
            return false;
        }

        public boolean watered() {
            return _watered;
        }

        public void watered(long now) {
            _watered = true;
            _wateredAt = now;
        }

        // the planting ran out of time (from the water)
        public boolean plantOut(long now) {
            return _watered && GameClock.since(_wateredAt, now) >= PLANT_TICKS;
        }

        public boolean planted() {
            return _planted;
        }

        // the planting is done: the growth clock begins with the wheat the bag holds now
        public void planted(int wheat, long now) {
            _planted = true;
            _wheatMax = wheat;
            _riseAt = now;
        }

        // the wheat in the bag this tick; true when it rose
        public boolean wheat(int count, long now) {
            if (!_planted || count <= _wheatMax) return false;
            _wheatMax = count;
            _riseAt = now;
            return true;
        }

        // why the field gives up for want of growth, null while the wheat count rose within NO_RISE_TICKS
        public String noRise(long now, int count, int wanted) {
            if (!_planted || GameClock.since(_riseAt, now) < NO_RISE_TICKS) return null;
            return "the wheat count has not risen in " + NO_RISE_TICKS / 1200 + " game minutes since the planting (" + count + " of "
                    + wanted + ")";
        }

        // the give-up, once an order: true the first time
        public boolean giveUp(String why, long now) {
            if (_gaveUp) return false;
            _gaveUp = true;
            _giveUp = why;
            _giveUpAt = now;
            return true;
        }

        public boolean gaveUp() {
            return _gaveUp;
        }

        // the reason for whoever ends the order (the buddy's Obtain), once; null when there is none waiting
        public String take() {
            String why = _giveUp;
            _giveUp = null;
            return why;
        }

        // a give-up nobody took within GIVE_UP_UNTAKEN_TICKS: the wheat task ends then, and the reason stays for take
        public boolean untaken(long now) {
            return _gaveUp && _giveUp != null && GameClock.since(_giveUpAt, now) >= GIVE_UP_UNTAKEN_TICKS;
        }

        // (any thread) the walk never enters a row's cell over the soil (standing there is standing on farmland), nor the
        // water's cell or the one over it
        public boolean keepsOff(int x, int y, int z) {
            Site s = _site;
            if (s == null) return false;
            int dx = x - s.x(), dz = z - s.z();
            if (dx == 0 && dz == 0) return y == s.y() || y == s.y() + 1;
            return y == s.y() + 1 && WheatField.planted(dx, dz);
        }

        // (any thread) no break of the 9x9's soil but the water's own cell (dug for the water), nor of the block under the water
        public boolean noBreak(int x, int y, int z) {
            Site s = _site;
            if (s == null) return false;
            int dx = x - s.x(), dz = z - s.z();
            if (dx == 0 && dz == 0) return y == s.y() - 1;
            return y == s.y() && Math.abs(dx) <= HALF && Math.abs(dz) <= HALF;
        }
    }
}
