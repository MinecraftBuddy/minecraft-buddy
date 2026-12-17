package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import net.milenco.buddy.client.StructureBook.Dim;
import net.milenco.buddy.client.StructureBook.Kind;
import net.milenco.buddy.client.StructureBook.Signs;
import net.milenco.buddy.client.StructureBook.Spawner;
import net.milenco.buddy.client.StructureBook.Structure;

/**
 * The structures the buddy remembers (StructureBook): which blocks show which structure (and which do not, such as the fake
 * nether bricks of an anti-xray), one record per structure across its chunks, spawners and portals as points that go when
 * they are gone, the file read back (also one of fewer fields), the nearest, what each offers and serves, and the words.
 */
class StructureBookTest {
	private static final double EPS = 1e-9;

	/** Counts of blocks, as "id", n, "id", n. */
	private static Map<String, Integer> c(Object... kv) {
		Map<String, Integer> m = new HashMap<>();
		for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
		return m;
	}

	private static Set<Kind> rec(Dim d, Map<String, Integer> counts, String... mobs) {
		return StructureBook.recognise(d, counts, Set.of(mobs));
	}

	/** A chunk with these counts in one section ({@code sy}), and no spawner or portal. */
	private static Signs chunk(int cx, int cz, int sy, Map<String, Integer> counts) {
		return new Signs(cx, cz, Map.of(sy, counts), List.of(), List.of());
	}

	@Test
	void aDimensionIsKnownByItsKindOfWorld() {
		assertEquals(Dim.OVERWORLD, StructureBook.dimOf("minecraft:overworld"));
		assertEquals(Dim.NETHER, StructureBook.dimOf("minecraft:the_nether"));
		assertEquals(Dim.NETHER, StructureBook.dimOf("minecraft:world_nether"));
		assertEquals(Dim.END, StructureBook.dimOf("minecraft:the_end"));
		assertEquals(Dim.END, StructureBook.dimOf("minecraft:world_the_end"));
		assertEquals(Dim.OVERWORLD, StructureBook.dimOf("minecraft:endless_plains_overworld"));
		assertEquals(Dim.OVERWORLD, StructureBook.dimOf(null));
	}

	@Test
	void aFortressIsItsFencesAndStairsNotItsBricks() {
		assertEquals(EnumSet.of(Kind.FORTRESS), rec(Dim.NETHER, c("nether_brick_fence", 6, "nether_brick_stairs", 2)));
		assertTrue(rec(Dim.NETHER, c("nether_brick_fence", 7)).isEmpty());
		// an anti-xray sends nether bricks as fakes inside the netherrack: they are not even counted
		assertFalse(StructureBook.MARKS.get(Dim.NETHER).containsKey("nether_bricks"));
		assertFalse(StructureBook.MARKS.get(Dim.NETHER).containsKey("polished_blackstone_bricks"));
		// a blaze spawner is a fortress's
		assertEquals(EnumSet.of(Kind.FORTRESS), rec(Dim.NETHER, c(), "blaze"));
		// fences in the overworld are a player's
		assertTrue(rec(Dim.OVERWORLD, c("nether_brick_fence", 40)).isEmpty());
	}

	@Test
	void aBastionIsManyCrackedBricksMoreThanARuinedPortalHolds() {
		assertEquals(EnumSet.of(Kind.BASTION), rec(Dim.NETHER, c("cracked_polished_blackstone_bricks", 64)));
		assertEquals(EnumSet.of(Kind.BASTION), rec(Dim.NETHER, c("cracked_polished_blackstone_bricks", 16, "gilded_blackstone", 2)));
		assertEquals(EnumSet.of(Kind.BASTION), rec(Dim.NETHER, c(), "magma_cube"));
		// a ruined portal in the nether: some cracked bricks round its obsidian, no bastion
		assertEquals(EnumSet.of(Kind.RUINED_PORTAL), rec(Dim.NETHER, c("cracked_polished_blackstone_bricks", 30, "obsidian", 11, "crying_obsidian", 2)));
		// a lit portal is a portal, not a ruin
		assertTrue(rec(Dim.NETHER, c("obsidian", 14, "nether_portal", 6)).isEmpty());
	}

	@Test
	void theOverworldsStructuresEachByBlocksThatHardlyMeetElsewhere() {
		assertEquals(EnumSet.of(Kind.VILLAGE), rec(Dim.OVERWORLD, c("bell", 1, "dirt_path", 40)));
		assertEquals(EnumSet.of(Kind.FIELDS), rec(Dim.OVERWORLD, c("farmland", 24, "wheat", 20, "carrots", 4)));
		assertTrue(rec(Dim.OVERWORLD, c("farmland", 24, "wheat", 3)).isEmpty());
		// netherrack grows in the overworld only round a ruined portal; obsidian alone is a lava pool's
		assertEquals(EnumSet.of(Kind.RUINED_PORTAL), rec(Dim.OVERWORLD, c("netherrack", 54, "obsidian", 11, "gold_block", 2)));
		assertTrue(rec(Dim.OVERWORLD, c("obsidian", 30)).isEmpty());
		assertTrue(rec(Dim.OVERWORLD, c("netherrack", 54, "obsidian", 11, "nether_portal", 6)).isEmpty());
		assertEquals(EnumSet.of(Kind.STRONGHOLD), rec(Dim.OVERWORLD, c("end_portal_frame", 3)));
		assertEquals(EnumSet.of(Kind.STRONGHOLD), rec(Dim.OVERWORLD, c(), "silverfish"));
		assertEquals(EnumSet.of(Kind.DESERT_PYRAMID), rec(Dim.OVERWORLD, c("blue_terracotta", 1, "orange_terracotta", 12, "tnt", 9)));
		// trail ruins hold blue and orange terracotta, badlands orange: no TNT under either
		assertTrue(rec(Dim.OVERWORLD, c("blue_terracotta", 40, "orange_terracotta", 20)).isEmpty());
		assertTrue(rec(Dim.OVERWORLD, c("orange_terracotta", 900)).isEmpty());
		assertEquals(EnumSet.of(Kind.JUNGLE_TEMPLE), rec(Dim.OVERWORLD, c("mossy_cobblestone", 60, "tripwire_hook", 2, "dispenser", 1)));
		assertEquals(EnumSet.of(Kind.JUNGLE_TEMPLE), rec(Dim.OVERWORLD, c("mossy_cobblestone", 60, "sticky_piston", 3, "lever", 3)));
		// a player's piston door, a mossy boulder
		assertTrue(rec(Dim.OVERWORLD, c("sticky_piston", 3, "lever", 3)).isEmpty());
		assertTrue(rec(Dim.OVERWORLD, c("mossy_cobblestone", 60)).isEmpty());
		assertEquals(EnumSet.of(Kind.MONUMENT), rec(Dim.OVERWORLD, c("prismarine_bricks", 40, "dark_prismarine", 24)));
		assertTrue(rec(Dim.OVERWORLD, c("prismarine", 20, "sea_lantern", 4)).isEmpty());
		assertEquals(EnumSet.of(Kind.TRIAL_CHAMBER), rec(Dim.OVERWORLD, c("vault", 1)));
		assertEquals(EnumSet.of(Kind.TRIAL_CHAMBER), rec(Dim.OVERWORLD, c("trial_spawner", 2)));
		assertEquals(EnumSet.of(Kind.ANCIENT_CITY), rec(Dim.OVERWORLD, c("reinforced_deepslate", 1)));
		assertTrue(rec(Dim.OVERWORLD, c()).isEmpty());
	}

	@Test
	void anEndCityIsPurpurWithEndRods() {
		assertEquals(EnumSet.of(Kind.END_CITY), rec(Dim.END, c("purpur_block", 30, "purpur_pillar", 4, "end_rod", 2)));
		assertTrue(rec(Dim.END, c("purpur_block", 30, "purpur_pillar", 4)).isEmpty());
		assertTrue(rec(Dim.OVERWORLD, c("purpur_block", 300, "end_rod", 20)).isEmpty());
	}

	@Test
	void everyRuleReadsMarkedBlocksAndEachDimensionHasAGate() {
		Map<Dim, Map<String, Integer>> all = new HashMap<>();
		for (Dim d : Dim.values()) {
			Map<String, Boolean> marks = StructureBook.MARKS.get(d);
			assertTrue(marks.size() <= 64, d + ": one bit per mark");
			assertTrue(marks.containsValue(true), d + ": a gate");
			Map<String, Integer> big = new HashMap<>();
			for (String id : marks.keySet()) big.put(id, 1000);
			all.put(d, big);
		}
		// every kind but the points is shown by its own dimension's marks; none by another's
		Set<Kind> seen = EnumSet.noneOf(Kind.class);
		for (Dim d : Dim.values()) {
			Map<String, Integer> big = new HashMap<>(all.get(d));
			// (a lit portal keeps the ruin out)
			big.remove("nether_portal");
			for (Kind k : StructureBook.recognise(d, big, Set.of())) {
				assertTrue(k.dims.contains(d), k + " in " + d);
				seen.add(k);
			}
		}
		for (Kind k : Kind.values()) if (!k.point()) assertTrue(seen.contains(k), "no marks show " + k);
	}

	@Test
	void aFortressIsOneRecordHoweverManyChunksItSpans() {
		StructureBook b = new StructureBook();
		Map<String, Integer> bridge = c("nether_brick_fence", 64);
		// a bridge going east, chunk by chunk, and a corridor two chunks off it
		for (int cx = 0; cx < 6; cx++) assertTrue(b.see(Dim.NETHER, chunk(cx, 10, 4, bridge), 1000 + cx));
		b.see(Dim.NETHER, chunk(3, 13, 4, bridge), 2000);
		assertEquals(1, b.size());
		Structure f = b.all().get(0);
		assertEquals(Kind.FORTRESS, f.kind);
		assertEquals(7, f.chunks.size());
		assertEquals(4 * 16 + 8, f.y);
		// the same chunk again changes nothing
		assertFalse(b.see(Dim.NETHER, chunk(2, 10, 4, bridge), 3000));
		assertTrue(b.wasRead(2, 10));
		assertFalse(b.wasRead(2, 11));
		// another fortress far off is a record of its own
		b.see(Dim.NETHER, chunk(40, 10, 4, bridge), 4000);
		assertEquals(2, b.size());
	}

	@Test
	void aChunkBetweenTwoRecordsOfOneStructureMakesThemOne() {
		StructureBook b = new StructureBook();
		Map<String, Integer> walls = c("cracked_polished_blackstone_bricks", 200);
		// a bastion takes a chunk within three of its own
		b.see(Dim.NETHER, chunk(0, 0, 5, walls), 1);
		b.see(Dim.NETHER, chunk(6, 0, 5, walls), 2);
		assertEquals(2, b.size());
		b.see(Dim.NETHER, chunk(3, 0, 5, walls), 3);
		assertEquals(1, b.size());
		assertEquals(3, b.all().get(0).chunks.size());
		assertEquals(3 * 16 + 8, b.all().get(0).midX(), EPS);
	}

	@Test
	void theHeightIsTheSectionHoldingMostOfItsBlocks() {
		StructureBook b = new StructureBook();
		b.see(Dim.NETHER, new Signs(0, 0, Map.of(3, c("nether_brick_fence", 2), 4, c("nether_brick_fence", 20), 5, c("nether_wart", 9)),
			List.of(), List.of()), 1);
		assertEquals(72, b.all().get(0).y);
		// below the world's zero
		StructureBook deep = new StructureBook();
		deep.see(Dim.OVERWORLD, chunk(0, 0, -3, c("reinforced_deepslate", 40)), 1);
		assertEquals(-40, deep.all().get(0).y);
	}

	// a chunk near the buddy is read again every few minutes: a spawner placed or dug free beside the buddy after its chunk
	// was read comes in, a portal built there too, and both go again when broken; a chunk farther off is read once a game
	@Test
	void aChunkNearTheBuddyIsReadAgainAndWhatAppearsOrGoesIsSeen() {
		StructureBook b = new StructureBook();
		long again = 2 * 60_000;
		assertTrue(b.due(20, 1, true, 0, again));
		assertFalse(b.see(Dim.OVERWORLD, new Signs(20, 1, Map.of(), List.of(), List.of()), 1_000));
		// read: not again at once, near or not; far off never again in this game
		assertFalse(b.due(20, 1, true, 30_000, again));
		assertFalse(b.due(20, 1, false, 30_000, again));
		assertFalse(b.due(20, 1, false, 10 * again, again));
		// near, after the pause: read again, and the spawner a player placed meanwhile is recorded
		assertTrue(b.due(20, 1, true, 1_000 + again, again));
		Spawner blaze = new Spawner(330, 158, 22, "blaze");
		List<int[]> portal = List.of(new int[]{334, 159, 23}, new int[]{334, 160, 23});
		assertTrue(b.see(Dim.OVERWORLD, new Signs(20, 1, Map.of(9, c("nether_portal", 2)), List.of(blaze), portal), 1_000 + again));
		assertEquals(Set.of(Kind.SPAWNER, Kind.PORTAL), StructureBook.kinds(b.all()));
		assertFalse(b.due(20, 1, true, 1_000 + again + 1, again));
		// the next read after they are mined and broken: gone
		assertTrue(b.see(Dim.OVERWORLD, new Signs(20, 1, Map.of(), List.of(), List.of()), 1_000 + 2 * again));
		assertEquals(0, b.size());
	}

	// the times of the reads are kept for the chunks near the buddy only, however far it goes
	@Test
	void theReadTimesStaySmall() {
		StructureBook b = new StructureBook();
		for (int x = 0; x < 300; x++) for (int z = -12; z <= 12; z++) b.see(Dim.OVERWORLD, new Signs(x, z, Map.of(), List.of(), List.of()), x);
		b.prune(299, 0, 4);
		assertTrue(b.timed() <= 81, "kept " + b.timed());
		// a chunk forgotten here is still read once: never again far off, read again when near
		assertFalse(b.due(0, 0, false, 1_000_000, 120_000));
		assertTrue(b.due(0, 0, true, 1_000_000, 120_000));
	}

	@Test
	void aSpawnerIsAPointWithItsMobAndGoesWhenItIsGone() {
		StructureBook b = new StructureBook();
		Spawner blaze = new Spawner(130, 66, -330, "blaze");
		assertTrue(b.see(Dim.NETHER, new Signs(8, -21, Map.of(), List.of(blaze), List.of()), 1));
		// the spawner's chunk shows the fortress too
		assertEquals(Set.of(Kind.SPAWNER, Kind.FORTRESS), StructureBook.kinds(b.all()));
		Structure s = b.all().stream().filter(r -> r.kind == Kind.SPAWNER).findFirst().orElseThrow();
		assertEquals("blaze", s.mob);
		assertEquals("blaze spawner", s.words());
		assertEquals(66, b.all().stream().filter(r -> r.kind == Kind.FORTRESS).findFirst().orElseThrow().y);
		assertFalse(b.see(Dim.NETHER, new Signs(8, -21, Map.of(), List.of(blaze), List.of()), 2));
		// read again without it: mined
		assertTrue(b.see(Dim.NETHER, new Signs(8, -21, Map.of(), List.of(), List.of()), 3));
		assertEquals(Set.of(Kind.FORTRESS), StructureBook.kinds(b.all()));
		// a spawner whose mob the client was not told
		StructureBook u = new StructureBook();
		u.see(Dim.OVERWORLD, new Signs(0, 0, Map.of(), List.of(new Spawner(3, -20, 4, "")), List.of()), 1);
		assertEquals("spawner", u.all().get(0).words());
	}

	@Test
	void aPortalIsWhereItIsSteppedIntoOnePerPortal() {
		List<int[]> blocks = new ArrayList<>();
		// a portal of 2 by 3 along x at y 70, and a second one 5 blocks off along z
		for (int x = 10; x < 12; x++) for (int y = 70; y < 73; y++) blocks.add(new int[]{x, y, 4});
		for (int z = 9; z < 12; z++) for (int y = 64; y < 67; y++) blocks.add(new int[]{14, y, z});
		List<int[]> at = StructureBook.portalPlaces(blocks);
		assertEquals(2, at.size());
		// the middle of the lowest row, rounded half up
		assertEquals(List.of(11, 70, 4), List.of(at.get(0)[0], at.get(0)[1], at.get(0)[2]));
		assertEquals(List.of(14, 64, 10), List.of(at.get(1)[0], at.get(1)[1], at.get(1)[2]));
		assertTrue(StructureBook.portalPlaces(List.of()).isEmpty());
	}

	@Test
	void aPortalAcrossTwoChunksIsOneAndGoesWhenBroken() {
		StructureBook b = new StructureBook();
		// a portal four wide from x 14 to 17: two columns in chunk 0, two in chunk 1
		List<int[]> west = new ArrayList<>(), east = new ArrayList<>();
		for (int x = 14; x < 18; x++) for (int y = 70; y < 75; y++) (x < 16 ? west : east).add(new int[]{x, y, 5});
		b.see(Dim.OVERWORLD, new Signs(0, 0, Map.of(4, c("nether_portal", 10)), List.of(), west), 1);
		b.see(Dim.OVERWORLD, new Signs(1, 0, Map.of(4, c("nether_portal", 10)), List.of(), east), 2);
		assertEquals(1, b.size());
		Structure p = b.all().get(0);
		assertEquals(Kind.PORTAL, p.kind);
		assertEquals(15, p.x);
		assertEquals(70, p.y);
		assertEquals("nether portal", p.words());
		// read again with no portal in it: broken
		assertTrue(b.see(Dim.OVERWORLD, chunk(0, 0, 4, c("obsidian", 6)), 3));
		assertEquals(0, b.size());
	}

	@Test
	void aFileReadBackIsTheSameBook(@TempDir Path dir) throws Exception {
		StructureBook b = new StructureBook();
		for (int cx = 0; cx < 3; cx++) b.see(Dim.NETHER, chunk(cx, -2, 4, c("nether_brick_fence", 30)), 1000);
		b.see(Dim.NETHER, new Signs(1, -2, Map.of(4, c("nether_brick_fence", 30)), List.of(new Spawner(20, 66, -25, "blaze")), List.of()), 2000);
		b.see(Dim.NETHER, new Signs(30, 30, Map.of(4, c("obsidian", 11, "crying_obsidian", 3)), List.of(), List.of()), 3000);
		assertTrue(b.dirty());
		Path f = dir.resolve("places").resolve("server").resolve("minecraft_the_nether.structures.json");
		b.write(f);
		assertFalse(Files.exists(f.resolveSibling(f.getFileName() + ".part")));
		StructureBook r = StructureBook.read(f);
		assertFalse(r.dirty());
		assertEquals(b.toJson(), r.toJson());
		assertEquals(3, r.size());
		Structure fort = r.all().get(0);
		assertEquals(Kind.FORTRESS, fort.kind);
		assertEquals(3, fort.chunks.size());
		assertEquals(Set.of("crying_obsidian"), r.all().get(2).has);
		assertEquals("blaze", r.all().get(1).mob);
		// a book read back is read in this game afresh: its chunks are read again, and change nothing
		assertFalse(r.wasRead(0, -2));
		assertFalse(r.see(Dim.NETHER, chunk(0, -2, 4, c("nether_brick_fence", 30)), 4000));
		// no file: an empty book
		assertEquals(0, StructureBook.read(dir.resolve("none.json")).size());
	}

	@Test
	void aFileOfFewerFieldsOrUnknownKindsLoadsWhatItCan() {
		// the least a record holds: its kind and place (an area then is the chunk its place lies in)
		StructureBook b = StructureBook.fromJson("{\"structures\":[{\"kind\":\"fortress\",\"x\":120,\"z\":-340},"
			+ "{\"kind\":\"spawner\",\"x\":1,\"y\":20,\"z\":2},"
			+ "{\"kind\":\"lighthouse\",\"x\":0,\"z\":0},{\"kind\":\"village\"},\"x\",{\"kind\":\"village\",\"x\":\"far\",\"z\":3},"
			+ "{\"kind\":\"village\",\"x\":5,\"z\":6,\"chunks\":[1],\"has\":[3,{}],\"t\":7}]}");
		assertEquals(3, b.size());
		Structure f = b.all().get(0);
		assertEquals(Kind.FORTRESS, f.kind);
		assertEquals(List.of(StructureBook.key(7, -22)), f.chunks);
		assertEquals(64, f.y);
		assertEquals("", b.all().get(1).mob);
		// chunks of an odd length: the chunk of its place
		assertEquals(List.of(StructureBook.key(0, 0)), b.all().get(2).chunks);
		assertEquals(Set.of("3"), b.all().get(2).has);
		assertEquals(0, StructureBook.fromJson("{}").size());
		assertEquals(0, StructureBook.fromJson("{\"v\":2,\"structures\":{}}").size());
	}

	@Test
	void theNearestIsTheNearestChunkOfAnAreaOrThePoint() {
		StructureBook b = new StructureBook();
		for (int cx = 10; cx < 20; cx++) b.see(Dim.NETHER, chunk(cx, 0, 4, c("nether_brick_fence", 30)), 1);
		b.see(Dim.NETHER, new Signs(30, 0, Map.of(), List.of(new Spawner(490, 60, 5, "blaze")), List.of()), 2);
		StructureBook.Found f = b.nearest(EnumSet.of(Kind.FORTRESS), 0, 0);
		assertNotNull(f);
		assertEquals(Kind.FORTRESS, f.s().kind);
		assertEquals(10 * 16 + 8, f.x(), EPS);
		assertEquals(8, f.z(), EPS);
		assertEquals(Math.hypot(168, 8), f.dist(), EPS);
		// from the far side, the fortress the blaze spawner showed (its chunk) is nearer than the first
		StructureBook.Found g = b.nearest(EnumSet.of(Kind.FORTRESS), 600, 0);
		assertEquals(30 * 16 + 8, g.x(), EPS);
		StructureBook.Found s = b.nearest(EnumSet.of(Kind.SPAWNER), 0, 0);
		assertEquals(490.5, s.x(), EPS);
		assertNull(b.nearest(EnumSet.of(Kind.VILLAGE), 0, 0));
	}

	@Test
	void whatEachOffersTheFlagsAndAVillagesFields() {
		StructureBook b = new StructureBook();
		b.see(Dim.OVERWORLD, chunk(0, 0, 4, c("bell", 1)), 1);
		// fields three chunks off, seen before or after the bell: the village's; fields far off are none of its
		b.see(Dim.OVERWORLD, chunk(3, 1, 4, c("farmland", 30, "wheat", 20, "potatoes", 10)), 2);
		b.see(Dim.OVERWORLD, chunk(40, 0, 4, c("farmland", 30, "beetroots", 30)), 3);
		Structure village = b.all().get(0);
		assertEquals(List.of("bell", "hay_block", "potato", "wheat"), b.offers(village));
		StructureBook early = new StructureBook();
		early.see(Dim.OVERWORLD, chunk(3, 1, 4, c("farmland", 30, "carrots", 30)), 1);
		early.see(Dim.OVERWORLD, chunk(0, 0, 4, c("bell", 1)), 2);
		Structure v2 = early.all().stream().filter(r -> r.kind == Kind.VILLAGE).findFirst().orElseThrow();
		assertEquals(List.of("bell", "hay_block", "carrot"), early.offers(v2));
		StructureBook ruin = new StructureBook();
		ruin.see(Dim.OVERWORLD, chunk(0, 0, 4, c("netherrack", 50, "obsidian", 9, "crying_obsidian", 2, "gold_block", 1)), 1);
		assertEquals(List.of("obsidian", "crying_obsidian", "gold_block"), ruin.offers(ruin.all().get(0)));
		StructureBook end = new StructureBook();
		end.see(Dim.END, chunk(0, 0, 5, c("purpur_block", 300, "end_rod", 6)), 1);
		assertEquals(List.of("shulker_shell"), end.offers(end.all().get(0)));
		end.see(Dim.END, chunk(1, 0, 4, c("purpur_block", 300, "end_rod", 6, "dragon_wall_head", 1)), 2);
		assertEquals(List.of("shulker_shell", "elytra"), end.offers(end.all().get(0)));
		StructureBook sp = new StructureBook();
		sp.see(Dim.OVERWORLD, new Signs(0, 0, Map.of(), List.of(new Spawner(1, 20, 1, "cave_spider"), new Spawner(5, 20, 5, "silverfish")), List.of()), 1);
		assertEquals(List.of("string", "spider_eye"), sp.offers(sp.all().stream().filter(r -> "cave_spider".equals(r.mob)).findFirst().orElseThrow()));
		assertTrue(sp.offers(sp.all().stream().filter(r -> "silverfish".equals(r.mob)).findFirst().orElseThrow()).isEmpty());
	}

	@Test
	void aRecordServesAnItemItOffersOrAStepOnlyItsThingsCanDo() {
		StructureBook b = new StructureBook();
		b.see(Dim.NETHER, chunk(0, 0, 4, c("nether_brick_fence", 30)), 1);
		Structure fort = b.all().get(0);
		assertTrue(b.serves(fort, "minecraft:blaze_rod", List.of()));
		// an eye of ender: blaze rods (blazes only) and ender pearls (endermen)
		assertTrue(b.serves(fort, "ender_eye", List.of(List.of("enderman"), List.of("blaze"))));
		// a step that may take mobs found everywhere needs no fortress
		assertFalse(b.serves(fort, "bone", List.of(List.of("skeleton", "wither_skeleton", "stray"))));
		assertFalse(b.serves(fort, "cobblestone", List.of(List.of("stone"), List.of())));
		// fields serve nothing by themselves
		StructureBook f = new StructureBook();
		f.see(Dim.OVERWORLD, chunk(0, 0, 4, c("farmland", 30, "wheat", 30)), 1);
		assertFalse(f.serves(f.all().get(0), "wheat", List.of(List.of("wheat"))));
		// a village with those fields does
		f.see(Dim.OVERWORLD, chunk(1, 0, 4, c("bell", 1)), 2);
		Structure v = f.all().stream().filter(r -> r.kind == Kind.VILLAGE).findFirst().orElseThrow();
		assertTrue(f.serves(v, "bread", List.of(List.of("wheat"))));
		assertFalse(f.serves(v, "carrot", List.of(List.of("carrots"))));
	}

	@Test
	void theWordsAPlayerReads() {
		Structure fort = new Structure(Kind.FORTRESS);
		assertEquals("Knows a nether fortress 300 blocks from the portal.", StructureBook.note(fort, Dim.NETHER, 120, -340, 312, "portal"));
		assertEquals("Knows a nether fortress at 120, -340.", StructureBook.note(fort, Dim.NETHER, 120.7, -339.2, 0, null));
		assertEquals("Knows a nether fortress 60 blocks away.", StructureBook.note(fort, Dim.NETHER, 120, -340, 57, "here"));
		Structure blaze = new Structure(Kind.SPAWNER);
		blaze.mob = "blaze";
		assertEquals("Knows a blaze spawner in the nether at 130, -330.", StructureBook.note(blaze, Dim.NETHER, 130, -330, 0, null));
		Structure village = new Structure(Kind.VILLAGE);
		assertEquals("Knows a village 650 blocks from the base.", StructureBook.note(village, Dim.OVERWORLD, 600, 200, 642, "base"));
		assertEquals("Knows a village at -600, 200.", StructureBook.note(village, Dim.OVERWORLD, -600, 200, 0, null));
		assertEquals("Knows an ocean monument 1200 blocks away.", StructureBook.note(new Structure(Kind.MONUMENT), Dim.OVERWORLD, 0, 0, 1234, "here"));
		assertEquals("Knows an End city at 1200, 300.", StructureBook.note(new Structure(Kind.END_CITY), Dim.END, 1200, 300, 0, null));
		// the panel's line under the name
		assertEquals("In the nether, 300 blocks from the portal", StructureBook.upFirst(StructureBook.where(Dim.NETHER, 0, 0, 312, "portal")));
		assertEquals("In the nether at 120, -340", StructureBook.upFirst(StructureBook.where(Dim.NETHER, 120, -340, 0, null)));
		assertEquals("In the End at 1200, 300", StructureBook.upFirst(StructureBook.where(Dim.END, 1200, 300, 0, null)));
		assertEquals("650 blocks from the base", StructureBook.where(Dim.OVERWORLD, 0, 0, 642, "base"));
		assertEquals("Cave spider spawner", StructureBook.upFirst(spawner("cave_spider").words()));
		assertEquals("Bastion remnant", StructureBook.upFirst(new Structure(Kind.BASTION).words()));
		assertEquals("an ancient city", StructureBook.withArticle("ancient city"));
	}

	private static Structure spawner(String mob) {
		Structure s = new Structure(Kind.SPAWNER);
		s.mob = mob;
		return s;
	}

	/** Forgotten with the places, at a fresh run, and kept with them by places_keep: one run memory, whose size stays the places'. */
	@Test
	void theStructuresGoWithThePlacesRunMemory() throws Exception {
		RunMemories.Memory m = RunMemories.ALL.stream().filter(x -> x.name().equals("places")).findFirst().orElseThrow();
		assertTrue(List.of(m.fields()).contains("net.milenco.buddy.client.Structures#BOOKS"));
		assertTrue(java.lang.reflect.Modifier.isStatic(Structures.class.getDeclaredField("BOOKS").getModifiers()));
		// no memory of its own: the run_memory event's list stays as it was
		assertTrue(RunMemories.ALL.stream().noneMatch(x -> x.name().contains("structure")));
	}

	/** With places_keep on a fresh run reads the files again: a book of the run before stays in neither memory. */
	@Test
	@SuppressWarnings("unchecked")
	void aFreshRunDropsTheBooksInMemory() throws Exception {
		java.lang.reflect.Field places = Places.class.getDeclaredField("BOOKS"), structures = Structures.class.getDeclaredField("BOOKS");
		places.setAccessible(true);
		structures.setAccessible(true);
		((java.util.Map<String, PlaceBook>) places.get(null)).put("test|minecraft:overworld", new PlaceBook());
		((java.util.Map<String, StructureBook>) structures.get(null)).put("test|minecraft:overworld", new StructureBook());
		Places.forgetBooks();
		Structures.forgetBooks();
		assertTrue(((java.util.Map<?, ?>) places.get(null)).isEmpty());
		assertTrue(((java.util.Map<?, ?>) structures.get(null)).isEmpty());
	}

	/** A file put in a book's place by someone else (the rig, the next run's base) is not written over: the book goes, the file stays. */
	@Test
	@SuppressWarnings("unchecked")
	void aFilePutInItsPlaceStays(@TempDir java.nio.file.Path dir) throws Exception {
		java.lang.reflect.Field books = Structures.class.getDeclaredField("BOOKS"), config = AfkConfig.class.getDeclaredField("instance");
		java.lang.reflect.Method book = Structures.class.getDeclaredMethod("book", String.class, String.class), save = Structures.class.getDeclaredMethod("save");
		java.lang.reflect.Field dirty = StructureBook.class.getDeclaredField("dirty");
		for (var o : List.of(books, config, dirty)) o.setAccessible(true);
		book.setAccessible(true);
		save.setAccessible(true);
		Object before = config.get(null);
		var c = AfkConfig.class.getDeclaredConstructor();
		c.setAccessible(true);
		AfkConfig mine = c.newInstance();
		mine.exchangeDir = dir.toString();
		config.set(null, mine);
		java.nio.file.Path f = dir.resolve("places/test/minecraft_overworld.structures.json");
		try {
			Structures.forgetBooks();
			// a book of its own: written, and written again after its own save
			Object b = book.invoke(null, "test", "minecraft:overworld");
			for (int i = 0; i < 2; i++) {
				dirty.set(b, true);
				save.invoke(null);
				assertTrue(java.nio.file.Files.exists(f));
				assertTrue(!(boolean) dirty.get(b));
			}
			java.nio.file.Files.writeString(f, "{\"v\":1,\"structures\":[]} ");
			java.nio.file.Files.setLastModifiedTime(f, java.nio.file.attribute.FileTime.fromMillis(1_000_000L));
			dirty.set(b, true);
			save.invoke(null);
			assertTrue(java.nio.file.Files.readString(f).endsWith(" "));
			assertTrue(((java.util.Map<?, ?>) books.get(null)).isEmpty());
		} finally {
			Structures.forgetBooks();
			config.set(null, before);
		}
	}

	/** Structures is ticked whatever the buddy does: it links without the autopilot's jar (not on the test classpath). */
	@Test
	void structuresLinksWithoutTheAutopilot() throws Exception {
		boolean autopilot;
		try { Class.forName("adris.altoclef.AltoClef", false, getClass().getClassLoader()); autopilot = true; }
		catch (ClassNotFoundException e) { autopilot = false; }
		org.junit.jupiter.api.Assumptions.assumeFalse(autopilot, "the autopilot is on the test classpath");
		Class.forName("net.milenco.buddy.client.Structures", true, getClass().getClassLoader());
	}
}
