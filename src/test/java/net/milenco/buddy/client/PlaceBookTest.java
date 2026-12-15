package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The places the buddy remembers (PlaceBook): the cells of four by four chunks, the biome of a chunk and of a cell, the file
 * read back, the nearest place (inside a biome rather than on its rim where that costs little), what a biome offers an order,
 * which orders need a biome, how far a place may lie, and the note an order gets.
 */
class PlaceBookTest {
	private static final double EPS = 1e-9;

	private static final Set<String> JUNGLE = Set.of("jungle", "sparse_jungle", "bamboo_jungle");
	private static final Set<String> CACTUS = Set.of("desert", "badlands", "eroded_badlands", "wooded_badlands");
	/** A piece of the autopilot's BiomeWant table, as BiomeWant.biomesByBlock gives it. */
	private static final Map<String, Set<String>> TABLE = Map.of(
		"jungle_log", JUNGLE,
		"jungle_leaves", JUNGLE,
		"cocoa", JUNGLE,
		"melon", JUNGLE,
		"bamboo", Set.of("jungle", "bamboo_jungle"),
		"cactus", CACTUS,
		"red_sand", Set.of("badlands", "eroded_badlands", "wooded_badlands"));

	/** Every chunk of the cell (cellX, cellZ) of this biome. */
	private static void fill(PlaceBook b, int cellX, int cellZ, String biome) {
		for (int i = 0; i < 16; i++) b.put(cellX * 4 + i % 4, cellZ * 4 + i / 4, biome);
	}

	@Test
	void aChunkLiesInTheCellOfItsCoordinatesDividedByFourRoundedDown() {
		assertEquals(0, PlaceBook.cellOf(0));
		assertEquals(0, PlaceBook.cellOf(3));
		assertEquals(1, PlaceBook.cellOf(4));
		assertEquals(-1, PlaceBook.cellOf(-1));
		assertEquals(-1, PlaceBook.cellOf(-4));
		assertEquals(-2, PlaceBook.cellOf(-5));
		// row by row from the north-west
		assertEquals(0, PlaceBook.slot(0, 0));
		assertEquals(3, PlaceBook.slot(3, 0));
		assertEquals(4, PlaceBook.slot(0, 1));
		assertEquals(15, PlaceBook.slot(-1, -1));
		assertEquals(5, PlaceBook.slot(-3, -3));
		assertEquals(64, PlaceBook.CELL);
		assertEquals(8, PlaceBook.middle(0), EPS);
		assertEquals(-8, PlaceBook.middle(-1), EPS);
	}

	@Test
	void aChunkSeenIsKnownWithItsBiomeAndAgainChangesNothing() {
		PlaceBook b = new PlaceBook();
		assertFalse(b.known(-5, 7));
		assertTrue(b.put(-5, 7, "minecraft:jungle"));
		assertTrue(b.known(-5, 7));
		assertEquals("jungle", b.at(-5, 7));
		assertFalse(b.known(-6, 7));
		assertNull(b.at(-6, 7));
		assertTrue(b.dirty());
		b.saved();
		assertFalse(b.put(-5, 7, "jungle"));
		assertFalse(b.dirty());
		assertTrue(b.put(-5, 7, "terralith:shrubland"));
		assertEquals("terralith:shrubland", b.at(-5, 7));
		assertEquals(1, b.chunks());
		assertFalse(b.put(1, 1, null));
	}

	@Test
	void aChunksBiomeIsWhatMostOfItsColumnsShow() {
		assertEquals("jungle", PlaceBook.chunkBiome("jungle", "river", "jungle", null, "river", "jungle"));
		// a tie: the first by name
		assertEquals("plains", PlaceBook.chunkBiome("river", "plains", "plains", "river"));
		assertNull(PlaceBook.chunkBiome(null, null));
		assertNull(PlaceBook.chunkBiome());
	}

	@Test
	void aCellsBiomeIsWhatMostOfItsChunksSeenAre() {
		PlaceBook b = new PlaceBook();
		assertNull(b.majority(0, 0));
		for (int i = 0; i < 5; i++) b.put(i % 4, i / 4, "jungle");
		for (int i = 5; i < 8; i++) b.put(i % 4, i / 4, "river");
		assertEquals("jungle", b.majority(0, 0));
		// two each: the first by name
		PlaceBook t = new PlaceBook();
		t.put(-4, -4, "savanna");
		t.put(-3, -4, "savanna");
		t.put(-2, -4, "plains");
		t.put(-1, -4, "plains");
		assertEquals("plains", t.majority(-1, -1));
		assertEquals(Map.of("jungle", 1, "plains", 1), merged(b, t));
	}

	private static Map<String, Integer> merged(PlaceBook a, PlaceBook b) {
		Map<String, Integer> out = new java.util.TreeMap<>(a.cellsByMajority());
		b.cellsByMajority().forEach((k, v) -> out.merge(k, v, Integer::sum));
		return out;
	}

	@Test
	void theFileIsReadBackAsItWasWritten(@TempDir Path tmp) throws IOException {
		PlaceBook b = new PlaceBook();
		fill(b, 3, -2, "jungle");
		b.put(-1, -1, "plains");
		b.put(100, -300, "bamboo_jungle");
		b.put(101, -300, "terralith:shrubland");
		Path f = tmp.resolve("places").resolve("example.net").resolve("minecraft_overworld.json");
		b.write(f);
		assertTrue(Files.exists(f));
		assertFalse(Files.exists(f.resolveSibling("minecraft_overworld.json.part")));
		PlaceBook r = PlaceBook.read(f);
		assertEquals(b.chunks(), r.chunks());
		assertFalse(r.dirty());
		assertEquals(b.toJson(), r.toJson());
		for (int cx = 12; cx < 16; cx++) for (int cz = -8; cz < -4; cz++) assertEquals("jungle", r.at(cx, cz));
		assertEquals("plains", r.at(-1, -1));
		assertEquals("bamboo_jungle", r.at(100, -300));
		assertEquals("terralith:shrubland", r.at(101, -300));
		assertFalse(r.known(0, 0));
		// the format the comment says
		String json = Files.readString(f);
		assertTrue(json.startsWith("{\"v\":1,\"biomes\":[\"jungle\",\"plains\""), json);
		assertTrue(json.contains("[3,-2,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1]"), json);
		// no file: an empty book
		assertEquals(0, PlaceBook.read(tmp.resolve("none.json")).chunks());
	}

	@Test
	void whatDoesNotFitTheFormatIsLeftOut() {
		PlaceBook r = PlaceBook.fromJson("{\"v\":1,\"biomes\":[\"jungle\"],\"cells\":[[0,0,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0,9],"
			+ "[1,2,3],\"x\",[1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,\"y\"]]}");
		assertEquals("jungle", r.at(0, 0));
		// a biome past the table is left out
		assertFalse(r.known(3, 3));
		assertEquals(1, r.chunks());
		assertEquals(0, PlaceBook.fromJson("{}").chunks());
	}

	@Test
	void theNearestPlaceIsTheMiddleOfTheCellsChunksOfTheBiome() {
		PlaceBook b = new PlaceBook();
		assertNull(b.nearest(JUNGLE, 0, 0));
		// cell (10, 0): its west column of chunks jungle, the rest plains
		for (int cz = 0; cz < 4; cz++) b.put(40, cz, "jungle");
		for (int cx = 41; cx < 44; cx++) for (int cz = 0; cz < 4; cz++) b.put(cx, cz, "plains");
		PlaceBook.Found f = b.nearest(JUNGLE, 0, 0);
		assertNotNull(f);
		assertEquals("jungle", f.biome());
		assertEquals(40 * 16 + 8, f.x(), EPS);
		assertEquals(32, f.z(), EPS);
		assertEquals(4, f.chunks());
		assertEquals(16, f.seen());
		// four of sixteen seen: on the rim
		assertFalse(f.inside());
		assertEquals(Math.hypot(648, 32), f.dist(), EPS);
		assertNull(b.nearest(CACTUS, 0, 0));
	}

	@Test
	void aPlaceInsideTheBiomeWinsOverANearerRimWhenItCostsLittle() {
		PlaceBook b = new PlaceBook();
		// a rim: one bamboo jungle chunk in cell (4, 0), about 296 blocks east
		fill(b, 4, 0, "plains");
		b.put(18, 1, "bamboo_jungle");
		// inside: a whole cell of jungle about 480 blocks east, within DETOUR of the rim
		fill(b, 7, 0, "jungle");
		PlaceBook.Found f = b.nearest(JUNGLE, 0, 0);
		assertTrue(f.inside());
		assertEquals("jungle", f.biome());
		assertEquals(7 * 64 + 32, f.x(), EPS);
		// the inside cell far beyond: the rim it is
		PlaceBook far = new PlaceBook();
		fill(far, 4, 0, "plains");
		far.put(18, 1, "bamboo_jungle");
		fill(far, 40, 0, "jungle");
		PlaceBook.Found r = far.nearest(JUNGLE, 0, 0);
		assertFalse(r.inside());
		assertEquals("bamboo_jungle", r.biome());
		assertEquals(18 * 16 + 8, r.x(), EPS);
		// a cell of mostly jungle chunks with a few seen: inside once four are, three quarters of those seen
		PlaceBook few = new PlaceBook();
		for (int i = 0; i < 3; i++) few.put(i, 0, "jungle");
		assertFalse(few.nearest(JUNGLE, 0, 0).inside());
		few.put(3, 0, "sparse_jungle");
		assertTrue(few.nearest(JUNGLE, 0, 0).inside());
		few.put(0, 1, "river");
		few.put(1, 1, "river");
		assertFalse(few.nearest(JUNGLE, 0, 0).inside());
	}

	@Test
	void eachBiomesNearestInOnePassIsWhatTheLookupForItAloneFinds() {
		PlaceBook b = new PlaceBook();
		fill(b, 4, 0, "plains");
		b.put(18, 1, "bamboo_jungle");
		b.put(19, 2, "jungle");
		fill(b, 7, 0, "jungle");
		fill(b, -3, 5, "desert");
		b.put(-12, 21, "river");
		fill(b, 40, 2, "jungle");
		for (double[] from : new double[][]{{0, 0}, {2000, 100}, {-500, 900}}) {
			Map<String, PlaceBook.Found> each = b.nearestEach(from[0], from[1]);
			assertEquals(b.biomes(), each.keySet());
			for (String biome : b.biomes()) assertEquals(b.nearest(Set.of(biome), from[0], from[1]), each.get(biome), biome);
		}
	}

	@Test
	void aBiomeOffersTheTablesBlocksThatGrowThereAsItems() {
		assertEquals(List.of("bamboo", "cocoa_beans", "jungle_log", "melon", "jungle_leaves"), PlaceBook.offers("minecraft:jungle", TABLE));
		assertEquals(List.of("cocoa_beans", "jungle_log", "melon", "jungle_leaves"), PlaceBook.offers("sparse_jungle", TABLE));
		assertEquals(List.of("cactus", "red_sand"), PlaceBook.offers("badlands", TABLE));
		assertEquals(List.of("cactus"), PlaceBook.offers("desert", TABLE));
		assertTrue(PlaceBook.offers("plains", TABLE).isEmpty());
	}

	@Test
	void anOrderNeedsABiomeOnlyForAStepWhoseEveryBlockGrowsInSomeBiomes() {
		// green dye: the cactus, besides the logs and the coal for the furnace
		assertEquals(new java.util.TreeSet<>(CACTUS),
			PlaceBook.wanted(List.of(List.of("cactus"), List.of("oak_log"), List.of("coal_ore")), TABLE));
		assertEquals(new java.util.TreeSet<>(JUNGLE), PlaceBook.wanted(List.of(List.of("minecraft:jungle_log")), TABLE));
		// a step that may take any log needs none
		assertTrue(PlaceBook.wanted(List.of(List.of("oak_log", "jungle_log")), TABLE).isEmpty());
		assertTrue(PlaceBook.wanted(List.of(List.of("oak_log"), List.of()), TABLE).isEmpty());
		// by the item's name, for an item the planner has no way to
		assertEquals(new java.util.TreeSet<>(JUNGLE), PlaceBook.wantedByName("cocoa_beans", TABLE));
		assertEquals(new java.util.TreeSet<>(CACTUS), PlaceBook.wantedByName("minecraft:cactus", TABLE));
		assertTrue(PlaceBook.wantedByName("stone", TABLE).isEmpty());
	}

	@Test
	void aPlaceMayLieAsFarAsTheLinesFlightReachesLessWhatItGoesPast() {
		double reach = PlaceBook.reach();
		assertEquals(FlyLine.length(FlyHome.LINE_ROCKETS, 0, 0, 1, 0, 0, 0, Double.POSITIVE_INFINITY) - FlyLine.PLACE_PAST, reach, EPS);
		// 192 rockets fly a line about 4050 out from the bed with the way home kept
		assertTrue(reach > 3600 && reach < 3900, "reach " + reach);
		// a line to a place that far ends just where the rockets turn it
		assertEquals(reach + FlyLine.PLACE_PAST, FlyLine.toPlace(
			FlyLine.length(FlyHome.LINE_ROCKETS, 0, 0, 1, 0, 0, 0, Double.POSITIVE_INFINITY), reach), FlyLine.STEP);
	}

	@Test
	void theNoteSaysWhatTheOrderDoesAboutThePlace() {
		double reach = PlaceBook.reach();
		PlaceBook.Found jungle = new PlaceBook.Found("jungle", 2000, 600, 16, 16, true, 2093);
		assertEquals("Heads straight for a known jungle, 2100 blocks from the base.", PlaceBook.note(JUNGLE, jungle, reach, true));
		assertEquals("Heads straight for a known jungle, 2100 blocks away.", PlaceBook.note(JUNGLE, jungle, reach, false));
		PlaceBook.Found bamboo = new PlaceBook.Found("bamboo_jungle", 50, 0, 2, 16, false, 54);
		assertEquals("Heads straight for a known bamboo jungle, 50 blocks from the base.", PlaceBook.note(JUNGLE, bamboo, reach, true));
		PlaceBook.Found badlands = new PlaceBook.Found("eroded_badlands", 800, 0, 16, 16, true, 812);
		assertEquals("Heads straight for known eroded badlands, 800 blocks from the base.", PlaceBook.note(CACTUS, badlands, reach, true));
		assertEquals("No jungle is known yet: searches round the base instead, which takes longer. Go to one together once and it is remembered.",
			PlaceBook.note(JUNGLE, null, reach, true));
		assertEquals("No badlands or desert is known yet: searches round here instead, which takes longer. Go to one together once and it is remembered.",
			PlaceBook.note(CACTUS, null, reach, false));
		PlaceBook.Found far = new PlaceBook.Found("jungle", 5200, 0, 16, 16, true, 5200);
		assertEquals("The nearest known jungle is 5200 blocks from the base, too far to go: searches round the base instead, which takes longer.",
			PlaceBook.note(JUNGLE, far, reach, true));
		assertNull(PlaceBook.note(Set.of(), jungle, reach, true));
	}

	@Test
	void thePlacesAreARunMemory() throws Exception {
		RunMemories.Memory m = RunMemories.ALL.stream().filter(x -> x.name().equals("places")).findFirst().orElseThrow();
		// (the structures seen go with them: StructureBookTest)
		assertEquals(List.of("net.milenco.buddy.client.Places#BOOKS", "net.milenco.buddy.client.Structures#BOOKS"), List.of(m.fields()));
		assertTrue(java.lang.reflect.Modifier.isStatic(Places.class.getDeclaredField("BOOKS").getModifiers()));
	}

	/** Places is ticked whatever the buddy does: it links without the autopilot's jar (not on the test classpath). */
	@Test
	void placesLinksWithoutTheAutopilot() throws Exception {
		boolean autopilot;
		try { Class.forName("adris.altoclef.AltoClef", false, getClass().getClassLoader()); autopilot = true; }
		catch (ClassNotFoundException e) { autopilot = false; }
		org.junit.jupiter.api.Assumptions.assumeFalse(autopilot, "the autopilot is on the test classpath");
		Class.forName("net.milenco.buddy.client.Places", true, getClass().getClassLoader());
	}

	@Test
	void aBiomesNameAndKind() {
		assertEquals("cherry grove", PlaceBook.name("minecraft:cherry_grove"));
		assertEquals("jungle", PlaceBook.kind("sparse_jungle"));
		assertEquals("savanna", PlaceBook.kind("windswept_savanna"));
		assertEquals("savanna", PlaceBook.kind("savanna_plateau"));
		assertEquals("badlands", PlaceBook.kind("wooded_badlands"));
		assertEquals("dark forest", PlaceBook.kind("dark_forest"));
		assertEquals("a dark forest", PlaceBook.withArticle("dark forest"));
		assertEquals("an old growth birch forest", PlaceBook.withArticle("old growth birch forest"));
		assertEquals(2100, PlaceBook.roundDist(2093));
		assertEquals(60, PlaceBook.roundDist(57));
		// to ten under 300, to fifty under 1000, then to a hundred
		assertEquals(240, PlaceBook.roundDist(237));
		assertEquals(290, PlaceBook.roundDist(294));
		assertEquals(300, PlaceBook.roundDist(312));
		assertEquals(650, PlaceBook.roundDist(642));
		assertEquals(1000, PlaceBook.roundDist(990));
		assertEquals(1300, PlaceBook.roundDist(1260));
	}
}
