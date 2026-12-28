package adris.altoclef.util.helpers;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// (biome_line) the wander's line for a biome-bound block: the bands by biome id, the heading from what the rings saw, the rings'
// time across the wander's restarts, the re-aim, and the want kept with biome_line on and fly_scout off
public class BiomeLineTest {
    private static final double EPS = 1e-9;
    private Path tuning;
    private String tuningWas;

    @Before
    public void on() throws Exception {
        tuningWas = System.getProperty("buddy.tuning");
        tuning = Files.createTempFile("tuning", ".properties");
        System.setProperty("buddy.tuning", tuning.toString());
        BiomeWant.clear();
        BiomeLine.orderStart();
    }

    @After
    public void off() throws Exception {
        Files.writeString(tuning, "");
        Tuning.now(BiomeLine.SWITCH, 0);
        Tuning.now(BiomeLine.FLY_SWITCH, 0);
        Files.deleteIfExists(tuning);
        if (tuningWas == null) {
            System.clearProperty("buddy.tuning");
        } else {
            System.setProperty("buddy.tuning", tuningWas);
        }
        Tuning.now(BiomeLine.SWITCH, 0);
        BiomeWant.clear();
        BiomeLine.orderStart();
    }

    private void set(String lines) throws Exception {
        Files.writeString(tuning, lines);
        Tuning.now(BiomeLine.SWITCH, 0);
    }

    private static BiomeLine.Sums seen(String biome, double x, double z, int columns) {
        BiomeLine.Sums s = new BiomeLine.Sums();
        for (int i = 0; i < columns; i++) s.add(biome, x, z);
        return s;
    }

    // ---------- the bands ----------

    @Test
    public void bandsByBiomeId() {
        assertTrue(BiomeLine.in(BiomeLine.Band.COLD, "snowy_plains"));
        assertTrue(BiomeLine.in(BiomeLine.Band.COLD, "frozen_river"));
        assertTrue(BiomeLine.in(BiomeLine.Band.COLD, "old_growth_pine_taiga"));
        assertTrue(BiomeLine.in(BiomeLine.Band.COLD, "taiga"));
        assertTrue(!BiomeLine.in(BiomeLine.Band.COLD, "old_growth_birch_forest"));
        assertTrue(BiomeLine.in(BiomeLine.Band.WARM, "windswept_savanna"));
        assertTrue(BiomeLine.in(BiomeLine.Band.WARM, "eroded_badlands"));
        assertTrue(BiomeLine.in(BiomeLine.Band.WARM, "lukewarm_ocean"));
        assertTrue(BiomeLine.in(BiomeLine.Band.OCEAN, "lukewarm_ocean"));
        assertTrue(!BiomeLine.in(BiomeLine.Band.WARM, "cold_ocean"));
        assertTrue(BiomeLine.in(BiomeLine.Band.MOUNTAIN, "stony_peaks"));
        assertTrue(BiomeLine.in(BiomeLine.Band.MOUNTAIN, "windswept_hills"));
        assertTrue(BiomeLine.in(BiomeLine.Band.MOUNTAIN, "meadow"));
        for (BiomeLine.Band b : BiomeLine.Band.values()) assertTrue(!BiomeLine.in(b, "plains"));
    }

    @Test
    public void whatEachBlockLooksFor() {
        for (String id : new String[]{"mangrove_log", "jungle_log", "acacia_log", "cactus", "red_sand", "red_sandstone", "bamboo", "melon", "cocoa"}) {
            assertEquals(id, BiomeLine.Aim.WARM, BiomeLine.aim(BiomeWant.of(id).biomes()));
        }
        assertEquals(BiomeLine.Aim.MOUNTAIN, BiomeLine.aim(BiomeWant.of("cherry_log").biomes()));
        assertEquals(BiomeLine.Aim.MOUNTAIN, BiomeLine.aim(BiomeWant.of("pale_oak_log").biomes()));
        assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(BiomeWant.of("dark_oak_log").biomes()));
        assertEquals(BiomeLine.Aim.COLD, BiomeLine.aim(BiomeWant.of("spruce_log")));
        // any log: as before spruce had its line
        assertEquals(BiomeLine.Aim.MOUNTAIN, BiomeLine.aim(BiomeWant.of("oak_log", "spruce_log", "cherry_log", "dark_oak_log")));
        assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(BiomeWant.ANIMALS.get("rabbit")));
    }

    @Test
    public void spruceHeadsForTheColdSideElseAwayFromTheWarm() {
        BiomeLine.Sums s = seen("savanna", 600, 0, 40);
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.COLD, 0, 0, 0, 1000, s);
        assertEquals(-1, h.dx(), EPS);
        assertEquals("warm", h.bent());
        s = seen("snowy_plains", 0, -600, 40);
        s.add("savanna", 500, 0);
        h = BiomeLine.heading(BiomeLine.Aim.COLD, 0, 0, 0, 1000, s, true);
        assertEquals(-1, h.dz(), EPS);
        assertEquals("cold", h.bent());
        assertEquals("none", BiomeLine.heading(BiomeLine.Aim.COLD, 0, 0, 0, 1000, new BiomeLine.Sums()).bent());
        assertEquals(1, BiomeLine.score(BiomeLine.Aim.COLD, "taiga"));
        assertEquals(-1, BiomeLine.score(BiomeLine.Aim.COLD, "savanna"));
    }

    // ---------- the heading ----------

    @Test
    public void nothingSeenGoesStraightOutward() {
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.WARM, 100, 100, 100, 1100, new BiomeLine.Sums());
        assertEquals(0, h.dx(), EPS);
        assertEquals(1, h.dz(), EPS);
        assertEquals("none", h.bent());
        assertEquals(0, h.yaw());
        // on the base itself: east
        h = BiomeLine.heading(BiomeLine.Aim.OUTWARD, 0, 0, 0, 0, new BiomeLine.Sums());
        assertEquals(1, h.dx(), EPS);
        assertEquals(-90, h.yaw());
    }

    @Test
    public void warmTargetHeadsTowardTheWarmSide() {
        // the buddy went south, the rings saw savanna to the base's east
        BiomeLine.Sums s = seen("savanna", 600, 0, 40);
        s.add("snowy_plains", -500, 0);
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 0, 1000, s);
        assertEquals(1, h.dx(), EPS);
        assertEquals(0, h.dz(), EPS);
        assertEquals("warm", h.bent());
    }

    @Test
    public void warmTargetWithOnlyColdSeenHeadsAwayFromIt() {
        BiomeLine.Sums s = seen("snowy_taiga", 0, -800, 40);
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 1000, 0, s);
        assertEquals(0, h.dx(), EPS);
        assertEquals(1, h.dz(), EPS);
        assertEquals("cold", h.bent());
    }

    @Test
    public void aBandTooThinOrAllRoundTheBaseShowsNoSide() {
        // fewer columns than a chunk's worth
        BiomeLine.Sums thin = seen("desert", 800, 0, BiomeLine.MIN_COLUMNS - 1);
        assertEquals("none", BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 0, 500, thin).bent());
        // warm on both sides of the base: its middle is the base
        BiomeLine.Sums round = seen("desert", 800, 0, 20);
        for (int i = 0; i < 20; i++) round.add("desert", -800, 0);
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 0, 500, round);
        assertEquals("none", h.bent());
        assertEquals(1, h.dz(), EPS);
    }

    @Test
    public void cherryHeadsForTheMountainsAndOffTheSea() {
        BiomeLine.Sums s = seen("jagged_peaks", 0, 900, 30);
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.MOUNTAIN, 0, 0, 1000, 0, s);
        assertEquals(0, h.dx(), EPS);
        assertEquals(1, h.dz(), EPS);
        assertEquals("mountain", h.bent());
        // the sea to the west as well: between south and east
        for (int i = 0; i < 30; i++) s.add("ocean", -900, 0);
        h = BiomeLine.heading(BiomeLine.Aim.MOUNTAIN, 0, 0, 1000, 0, s);
        assertEquals(Math.sqrt(0.5), h.dx(), EPS);
        assertEquals(Math.sqrt(0.5), h.dz(), EPS);
        assertEquals("mountain+ocean", h.bent());
        // the sea alone
        h = BiomeLine.heading(BiomeLine.Aim.MOUNTAIN, 0, 0, 0, 1000, seen("deep_ocean", -900, 0, 30));
        assertEquals(1, h.dx(), EPS);
        assertEquals("ocean", h.bent());
    }

    @Test
    public void darkOakIgnoresTheBands() {
        BiomeLine.Heading h = BiomeLine.heading(BiomeLine.Aim.OUTWARD, 0, 0, -700, 0, seen("jungle", 900, 0, 50));
        assertEquals(-1, h.dx(), EPS);
        assertEquals("none", h.bent());
    }

    // ---------- the re-aim ----------

    @Test
    public void reaimWithin64() {
        BiomeLine.Heading east = new BiomeLine.Heading(1, 0, "none");
        assertNull(BiomeLine.reaim(1024, 0, east, 0, 0));
        assertNull(BiomeLine.reaim(1024, 0, east, 1024 - 65, 30));
        assertArrayEquals(new double[]{2048, 0}, BiomeLine.reaim(1024, 0, east, 1024 - 63, 0), EPS);
        // carried past it (a crossing): far enough on to lie ahead again
        assertArrayEquals(new double[]{4096, 0}, BiomeLine.reaim(1024, 0, east, 3500, 200), EPS);
    }

    // ---------- the order's line ----------

    @Test
    public void ringsTimeCountsAcrossRestartsThenTheLine() {
        BiomeWant.Where jungle = BiomeWant.of("jungle_log");
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 1000;
        // a wander of 5 game minutes, an interrupt of 2 minutes (no ticks), the same tick asked twice, then the rest
        for (int i = 0; i < 6000; i++) assertEquals(BiomeLine.Step.RINGS, line.tick(jungle, t++, 0, 0, null, false));
        t += 2400;
        assertEquals(BiomeLine.Step.RINGS, line.tick(jungle, t, 0, 0, null, false));
        assertEquals(BiomeLine.Step.RINGS, line.tick(jungle, t++, 0, 0, null, false));
        assertEquals(6001, line.ticks());
        while (line.ticks() < BiomeLine.RINGS_TICKS - 1) assertEquals(BiomeLine.Step.RINGS, line.tick(jungle, t++, 0, 0, null, false));
        assertNull(line.target());
        // 12 game minutes of wandering in all: the line, outward from the first wander's spot through where the buddy is
        assertEquals(BiomeLine.Step.START, line.tick(jungle, t++, 0, 500, null, false));
        assertArrayEquals(new int[]{0, 1524}, line.target());
        assertEquals(BiomeLine.Step.LINE, line.tick(jungle, t++, 0, 800, null, false));
        assertTrue(line.startLog("jungle_log").startsWith("biome line: rings done after 720 s, heading 0 deg from 0 500, bent by none, for jungle_log"));
    }

    @Test
    public void aPlaceGivenWithTheOrderSkipsTheRings() {
        // (steering 235) the order's place: no rings, the walk's and the flight's heading toward it from where the buddy stands
        BiomeWant.Where jungle = BiomeWant.of("jungle_log");
        BiomeLine.Line line = new BiomeLine.Line();
        assertTrue(!BiomeLine.placeGiven());
        // a place in the nether is no place for the overworld's line
        BiomeLine.give(new BiomeLine.Place("the_nether", 300, -400));
        assertTrue(!BiomeLine.placeGiven());
        assertNull(BiomeLine.given());
        BiomeLine.give(new BiomeLine.Place("overworld", 300, -400));
        try {
            assertTrue(BiomeLine.placeGiven());
            assertTrue(BiomeLine.ringsOn());
            assertEquals(BiomeLine.Step.START, line.tick(jungle, 10, 0, 0, null, false));
            assertArrayEquals(new int[]{300, -400}, line.target());
            BiomeLine.Heading h = line.flight(jungle);
            assertNotNull(h);
            assertEquals(0.6, h.dx(), EPS);
            assertEquals(-0.8, h.dz(), EPS);
            assertEquals("place", h.bent());
            assertEquals(h, line.heading());
            assertTrue(line.startLog("jungle_log").startsWith("biome line: a place given with the order, 300 -400, 500 blocks off; heading"));
            // the place reached, the walk aims further along the same heading
            assertEquals(BiomeLine.Step.REAIM, line.tick(jungle, 11, 290, -390, null, false));
            assertArrayEquals(new int[]{300 + (int) Math.floor(0.6 * BiomeLine.AHEAD), -400 - (int) Math.ceil(0.8 * BiomeLine.AHEAD)}, line.target());
            // the line's reset keeps the place (the order's start comes after the command); a new command without one clears it
            line.reset();
            assertTrue(BiomeLine.placeGiven());
            assertArrayEquals(new double[]{300, -400}, BiomeLine.given(), EPS);
        } finally {
            BiomeLine.give(null);
        }
        assertTrue(!BiomeLine.placeGiven());
        assertNull(BiomeLine.given());
    }

    @Test
    public void bandsSaidForTheGiveUp() {
        BiomeLine.Line line = new BiomeLine.Line();
        assertEquals("warm 0, cold 0, mountain 0, ocean 0", line.bands());
        line.see("snowy_taiga", 0, 0);
        line.see("deep_frozen_ocean", 0, 0);
        line.see("warm_ocean", 0, 0);
        line.see("plains", 0, 0);
        assertEquals("warm 1, cold 2, mountain 0, ocean 2", line.bands());
        line.reset();
        assertEquals("warm 0, cold 0, mountain 0, ocean 0", line.bands());
    }

    @Test
    public void lineFromTheBaseReaimsAndStartsOverForAnotherWant() {
        BiomeWant.Where acacia = BiomeWant.of("acacia_log");
        BiomeLine.Line line = new BiomeLine.Line();
        BaseGuard.Box base = new BaseGuard.Box(-1000, 64, 0, 16);
        long t = 0;
        // the rings round a spot 1000 east of the bed (the box's middle is the bed's block, its centre at x.5 z.5): outward is east
        while (line.ticks() < BiomeLine.RINGS_TICKS - 1) line.tick(acacia, t++, 0.5, 0.5, base, false);
        assertEquals(BiomeLine.Step.START, line.tick(acacia, t++, 0.5, 0.5, base, false));
        assertEquals(-90, line.heading().yaw());
        assertArrayEquals(new int[]{1024, 0}, line.target());
        assertTrue(line.startLog("acacia_log").contains("outward from -1000 0 (the base)"));
        // a crossing keeps the point; within 64 after it: 1024 further
        assertEquals(BiomeLine.Step.LINE, line.tick(acacia, t++, 1000.5, 0.5, base, true));
        assertEquals(BiomeLine.Step.REAIM, line.tick(acacia, t++, 1000.5, 0.5, base, false));
        assertArrayEquals(new int[]{2048, 0}, line.target());
        assertEquals("biome line: re-aim to 2048 0", line.reaimLog());
        // another want: the rings again, from nothing
        assertEquals(BiomeLine.Step.RINGS, line.tick(BiomeWant.of("cherry_log"), t++, 1000.5, 0.5, base, false));
        assertEquals(1, line.ticks());
        assertNull(line.target());
    }

    @Test
    public void orderStartClearsTheLine() {
        BiomeWant.Where w = BiomeWant.of("mangrove_log");
        for (long t = 0; t < 100; t++) BiomeLine.ORDER.tick(w, t, 0, 0, null, false);
        assertEquals(100, BiomeLine.ORDER.ticks());
        BiomeLine.orderStart();
        assertEquals(0, BiomeLine.ORDER.ticks());
    }

    @Test
    public void samplesOncePerIntervalWhileTheRingsRun() {
        BiomeLine.Line line = new BiomeLine.Line();
        assertTrue(line.sampleDue(500));
        assertTrue(!line.sampleDue(600));
        assertTrue(line.sampleDue(700));
        // a chunk is looked at once
        assertTrue(line.firstLook(3, -4));
        assertTrue(!line.firstLook(3, -4));
    }

    // ---------- the want, kept for the line ----------

    @Test
    public void wantKeptWithBiomeLineOnAndFlyScoutOff() throws Exception {
        // (fly_line is on by default since 11 Dec 2026: off here, so that biome_line alone is what keeps the want)
        set("fly_scout=0\nbiome_line=0\nfly_line=0\n");
        BiomeWant.wander(new String[]{"jungle_log"}, 100);
        assertNull(BiomeWant.current(100));
        set("fly_scout=0\nbiome_line=1\nfly_line=0\n");
        BiomeWant.wander(new String[]{"jungle_log"}, 100);
        assertNotNull(BiomeWant.current(100));
        assertEquals("jungle_log", BiomeWant.currentFor());
        // a block that grows anywhere keeps nothing
        BiomeWant.clear();
        BiomeWant.wander(new String[]{"oak_log"}, 100);
        assertNull(BiomeWant.current(100));
    }

    // ---------- (fly_line) the flight along the line ----------

    @Test
    public void theFlightsWarmBandLeavesTheWarmOceansOut() {
        assertTrue(BiomeLine.in(BiomeLine.Band.WARM_LAND, "savanna"));
        assertTrue(BiomeLine.in(BiomeLine.Band.WARM_LAND, "mangrove_swamp"));
        assertTrue(!BiomeLine.in(BiomeLine.Band.WARM_LAND, "warm_ocean"));
        assertTrue(!BiomeLine.in(BiomeLine.Band.WARM_LAND, "lukewarm_ocean"));
        assertTrue(!BiomeLine.in(BiomeLine.Band.WARM_LAND, "deep_lukewarm_ocean"));
        assertTrue(!BiomeLine.in(BiomeLine.Band.WARM_LAND, "plains"));
        // only warm sea seen, north of the base: the walk heads for it, the flight straight outward (east, through the buddy)
        BiomeLine.Sums sea = seen("warm_ocean", 0, -500, 32);
        BiomeLine.Heading walk = BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 300, 0, sea);
        assertEquals("warm", walk.bent());
        assertEquals(180, Math.abs(walk.yaw()));
        BiomeLine.Heading fly = BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 300, 0, sea, true);
        assertEquals("none", fly.bent());
        assertEquals(-90, fly.yaw());
        // warm sea north and warm land south: the walk heads for the middle of both (north, the sea outweighs), the flight
        // for the land (south)
        BiomeLine.Sums both = seen("warm_ocean", 0, -500, 32);
        for (int i = 0; i < 16; i++) both.add("savanna", 0, 400);
        assertEquals(180, Math.abs(BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 300, 0, both).yaw()));
        assertEquals(0, BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 300, 0, both, true).yaw());
        // the walk's own heading stays as it was (the sea counts there)
        assertEquals(walk, BiomeLine.heading(BiomeLine.Aim.WARM, 0, 0, 300, 0, sea, false));
    }

    @Test
    public void theLineKeepsTheFlightsHeadingForItsWant() {
        BiomeWant.Where jungle = BiomeWant.of("jungle_log");
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 0;
        while (line.ticks() < BiomeLine.RINGS_TICKS - 1) {
            line.tick(jungle, t++, 0, 0, null, false);
            assertNull(line.flight(jungle));
        }
        assertEquals(BiomeLine.Step.START, line.tick(jungle, t++, 0, 400, null, false));
        BiomeLine.Heading h = line.flight(jungle);
        assertNotNull(h);
        assertEquals(0, h.yaw());
        assertNull(line.flight(BiomeWant.of("cherry_log")));
        assertNull(line.flight(null));
        // fixed for the order: where the buddy goes after does not turn it
        line.tick(jungle, t++, 900, 400, null, false);
        assertEquals(h, line.flight(jungle));
        line.reset();
        assertNull(line.flight(jungle));
    }

    // (fly_rings_floor) the flight's heading is there from the floor on, by the bands so far; the walk's rings go on
    @Test
    public void theFlightMayLeaveFromTheRingsFloorOn() throws Exception {
        set("fly_line=1\nfly_rings_floor=5\n");
        Tuning.now(BiomeLine.FLOOR_SWITCH, 0);
        assertEquals(6000, BiomeLine.floorTicks());
        BiomeWant.Where jungle = BiomeWant.of("jungle_log");
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 0;
        line.tick(jungle, t++, 0, 0, null, false);
        while (line.ticks() < 5999) {
            line.tick(jungle, t++, 0, 300, null, false);
            assertNull(line.flight(jungle));
        }
        assertEquals(BiomeLine.Step.RINGS, line.tick(jungle, t++, 0, 300, null, false));
        assertEquals(300, line.ringSeconds());
        assertEquals(0, line.flight(jungle).yaw());
        assertNull(line.target());
        assertNull(line.flight(BiomeWant.of("cherry_log")));
        // it follows the bands until the flight leaves: warm land seen to the east turns it there
        for (int x = 100; x < 400; x += 4) line.see("jungle", x, 0);
        BiomeLine.Heading east = line.flight(jungle);
        assertEquals(-90, east.yaw());
        // the flight left on it: kept for the order, through the end of the rings and for the second line
        line.flew(jungle, east);
        for (int x = -4000; x < -100; x += 4) line.see("jungle", x, 0);
        while (line.ticks() < BiomeLine.RINGS_TICKS) line.tick(jungle, t++, 0, 300, null, false);
        assertEquals(east, line.flight(jungle));
        assertNotNull(line.second(jungle, 0, 0));
        line.reset();
        assertNull(line.flight(jungle));
    }

    // a village's hay keeps its twelve minutes, and with the switch off every order does
    @Test
    public void theFloorIsNotForHayAndOffByDefault() throws Exception {
        set("fly_line=1\nfly_rings_floor=5\n");
        Tuning.now(BiomeLine.FLOOR_SWITCH, 0);
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 0;
        while (line.ticks() < BiomeLine.RINGS_TICKS - 1) line.tick(BiomeWant.HAY, t++, 0, 300, null, false);
        assertNull(line.flight(BiomeWant.HAY));
        line.tick(BiomeWant.HAY, t++, 0, 300, null, false);
        assertNotNull(line.flight(BiomeWant.HAY));
        set("fly_line=1\n");
        Tuning.now(BiomeLine.FLOOR_SWITCH, 0);
        assertEquals(0, BiomeLine.floorTicks());
    }

    @Test
    public void ringsRunForTheFlightWithBiomeLineOff() throws Exception {
        set("biome_line=0\nfly_line=0\n");
        Tuning.now(BiomeLine.FLY_SWITCH, 0);
        assertTrue(!BiomeLine.ringsOn());
        set("biome_line=0\nfly_line=1\n");
        Tuning.now(BiomeLine.FLY_SWITCH, 0);
        assertTrue(BiomeLine.ringsOn());
        assertTrue(BiomeLine.flyOn());
        assertTrue(!BiomeLine.on());
        // the want is kept for the flight
        BiomeWant.wander(new String[]{"cherry_log"}, 100);
        assertNotNull(BiomeWant.current(100));
        // the start's log names the flight's heading too
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 0;
        // the first wander's spot at 0 0, the rings' end 300 south of it: outward south
        line.tick(BiomeWant.of("cherry_log"), t++, 0, 0, null, false);
        while (line.ticks() < BiomeLine.RINGS_TICKS) line.tick(BiomeWant.of("cherry_log"), t++, 0, 300, null, false);
        assertTrue(line.startLog("cherry_log").contains("; the flight's heading 0 deg, bent by none"));
    }

    // (fly_second_line) the second line's side: the half of the first line's strip whose columns scored higher for the aim
    // (13 Dec 2026, the offline check's P7b)
    @Test
    public void columnsScoreByTheAimsLandMinusItsOpposite() {
        assertEquals(1, BiomeLine.score(BiomeLine.Aim.WARM, "desert"));
        assertEquals(-1, BiomeLine.score(BiomeLine.Aim.WARM, "snowy_plains"));
        assertEquals(0, BiomeLine.score(BiomeLine.Aim.WARM, "warm_ocean"));
        assertEquals(0, BiomeLine.score(BiomeLine.Aim.WARM, "plains"));
        assertEquals(1, BiomeLine.score(BiomeLine.Aim.MOUNTAIN, "cherry_grove"));
        assertEquals(-1, BiomeLine.score(BiomeLine.Aim.MOUNTAIN, "deep_ocean"));
    }

    @Test
    public void theStripsHalvesAreScoredPerSideOfTheLine() {
        BiomeLine.Line line = new BiomeLine.Line();
        BiomeWant.Where cactus = BiomeWant.of("cactus");
        line.tick(cactus, 1, 0, 0, null, false);
        // facing south (+z) the right hand is west (-x)
        line.see("desert", -40, 300);
        line.see("desert", -40, 302);
        line.see("snowy_plains", 40, 300);
        line.see("desert", -40, -300);   // behind the base: not in the strip
        line.see("desert", -400, 300);   // beyond the strip's 128
        long[] lr = line.halves(0, 0, 0, 1);
        assertEquals(-1, lr[0]);
        assertEquals(2, lr[1]);
        // from a take-off 100 blocks west the desert lies 60 east of the line, on its left; the snow, 140 east, is beyond the strip
        long[] off = line.halves(-100, 0, 0, 1);
        assertEquals(2, off[0]);
        assertEquals(0, off[1]);
        assertNull("no flight heading yet", line.second(cactus, 0, 0));
    }

    // (animal_line) snow all round: the flight for a sheep leaves after five minutes, straight outward; with farm land seen it does not
    @Test
    public void barrenLandLetsTheFlightForAnAnimalGoEarly() {
        BiomeWant.Where sheep = BiomeWant.ANIMALS.get("sheep");
        assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(sheep));
        for (boolean farm : new boolean[]{false, true}) {
            BiomeLine.Line line = new BiomeLine.Line();
            long t = 0;
            line.tick(sheep, t++, 0, 0, null, false);
            for (int i = 0; i < 90; i++) line.see("snowy_plains", i, 0);
            for (int i = 0; i < (farm ? 10 : 9); i++) line.see("plains", i, 0);
            while (line.ticks() < BiomeLine.BARREN_TICKS - 1) line.tick(sheep, t++, 0, 500, null, false);
            assertNull(line.flight(sheep));
            assertEquals(BiomeLine.Step.RINGS, line.tick(sheep, t, 0, 500, null, false));
            BiomeLine.Heading h = line.flight(sheep);
            assertEquals(farm, h == null);
            if (h != null) assertTrue(h.dz() > 0.7);
        }
    }

    // (cod_line_early) three minutes of rings are enough where no water with cod was seen, a frozen sea or no sea at all
    @Test
    public void noCodWaterLetsTheFlightForCodGoEarly() {
        long due = BiomeLine.COD_TICKS, few = BiomeLine.MIN_COLUMNS - 1;
        assertTrue(BiomeLine.codEarly(true, true, due, 500, 0));
        assertTrue(BiomeLine.codEarly(true, true, due, 500, few));
        assertFalse("its water is near", BiomeLine.codEarly(true, true, due, 500, few + 1));
        assertFalse("too soon", BiomeLine.codEarly(true, true, due - 1, 500, 0));
        assertFalse("nothing seen yet", BiomeLine.codEarly(true, true, due, few, 0));
        assertFalse("another order", BiomeLine.codEarly(true, false, due, 500, 0));
        assertFalse("off", BiomeLine.codEarly(false, true, due, 500, 0));
        for (String id : new String[]{"ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean", "lukewarm_ocean", "deep_lukewarm_ocean"})
            assertTrue(id, BiomeLine.codWater(id));
        for (String id : new String[]{"frozen_ocean", "deep_frozen_ocean", "warm_ocean", "river", "frozen_river", "beach"})
            assertFalse(id, BiomeLine.codWater(id));
    }

    // (cod_line_early) on, the default: the flight's heading is there after three minutes of rings, not before
    @Test
    public void theFlightForCodLeavesAfterThreeMinutes() {
        BiomeWant.Where cod = BiomeWant.FISH.get("cod");
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 0;
        line.tick(cod, t++, 0, 0, null, false);
        for (int i = 0; i < 90; i++) line.see("frozen_ocean", i, 300);
        while (line.ticks() < BiomeLine.COD_TICKS - 1) line.tick(cod, t++, 0, 500, null, false);
        assertNull(line.flight(cod));
        while (line.ticks() < BiomeLine.COD_TICKS) line.tick(cod, t++, 0, 500, null, false);
        assertNotNull(line.flight(cod));
    }

    // (nest_line) three minutes with no nest that fills in view are enough, straight outward though a cherry grove is among its biomes
    @Test
    public void theFlightForABeeNestLeavesAfterThreeMinutes() {
        assertEquals(BiomeLine.Aim.OUTWARD, BiomeLine.aim(BiomeWant.NEST));
        BiomeLine.Line line = new BiomeLine.Line();
        long t = 0;
        line.tick(BiomeWant.NEST, t++, 0, 0, null, false);
        for (int i = 0; i < 90; i++) line.see("plains", i, 300);
        while (line.ticks() < BiomeLine.COD_TICKS - 1) line.tick(BiomeWant.NEST, t++, 0, 500, null, false);
        assertNull(line.flight(BiomeWant.NEST));
        line.tick(BiomeWant.NEST, t, 0, 500, null, false);
        BiomeLine.Heading h = line.flight(BiomeWant.NEST);
        assertNotNull(h);
        assertTrue(h.dz() > 0.9);
    }
}
