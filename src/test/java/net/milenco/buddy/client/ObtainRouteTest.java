package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * The overworld's route to the nether: its lines, its reading of the bag (the practice rig's), the phase it starts from,
 * the order of its pieces, forward only, a piece given up after its tries, and off for an order begun in the nether.
 */
class ObtainRouteTest {
	/** A bag: items carried, pieces worn by slot. */
	static final class Kit implements ObtainRoute.Bag {
		final Map<String, Integer> items = new HashMap<>();
		final Map<String, String> worn = new HashMap<>();
		boolean bedNear, rest, slimeNear, kitAgain, goldClockFix, rawGoldSmelt, netherGold, spareShield, makings, cookRaw, noBall, portal;
		int netherSticks, cookable;

		Kit give(String item, int n) { items.merge(item, n, Integer::sum); return this; }

		Kit give(String item) { return give(item, 1); }

		Kit wear(String slot, String item) { worn.put(slot, item); return this; }

		Kit take(String item) { items.remove(item); return this; }

		public int inv(String item) { return items.getOrDefault(item, 0); }

		public String wornIn(String slot) { return worn.getOrDefault(slot, ""); }

		public int invEnding(String suffix) {
			int n = 0;
			for (var e : items.entrySet()) if (e.getKey().endsWith(suffix)) n += e.getValue();
			return n;
		}

		public boolean bedNear() { return bedNear; }

		public boolean slimeNear() { return slimeNear; }

		public boolean noBallWanted() { return noBall; }

		public boolean restMissing() { return rest; }

		public boolean kitAgain() { return kitAgain; }

		public int netherSticks() { return netherSticks; }

		public boolean goldClockFix() { return goldClockFix; }

		public boolean rawGoldSmelt() { return rawGoldSmelt; }

		public boolean netherGold() { return netherGold; }

		public boolean spareShieldOn() { return spareShield; }

		public boolean shieldMakings() { return makings; }

		public boolean cookRawOn() { return cookRaw; }

		public int cookableMeat() { return cookable; }

		public boolean portalStands() { return portal; }
	}

	private final List<String> said = new ArrayList<>();
	private final BiConsumer<Integer, String> say =
		(i, st) -> said.add(ObtainRoute.BEGUN.equals(st) ? ObtainRoute.line(i) : ObtainRoute.shortLine(i));

	/** The rig's kits per ROUTEFROM, each with the ones before it: the bag a run from that phase begins with. */
	static Kit from(String phase) {
		Kit k = new Kit();
		int to = ObtainRoute.PHASES.indexOf(phase);
		if (to >= ObtainRoute.M1_2) k.give("wooden_pickaxe").give("crafting_table").give("oak_log", 16);
		if (to >= ObtainRoute.M1_3) k.give("stone_pickaxe", 2).give("stone_sword").give("furnace").give("cobblestone", 16).give("stick", 4);
		if (to >= ObtainRoute.M2_1) k.give("cooked_beef", 8).give("red_bed").give("sand", 3);
		if (to >= ObtainRoute.M2_2) k.wear("helmet", "iron_helmet").wear("chestplate", "iron_chestplate").wear("leggings", "iron_leggings")
			.wear("boots", "iron_boots").give("shield");
		if (to >= ObtainRoute.M3_1) k.give("iron_pickaxe", 2).give("iron_sword").give("water_bucket");
		if (to >= ObtainRoute.M3_2) k.give("diamond_pickaxe").give("diamond_sword").give("redstone");
		if (to >= ObtainRoute.M3_3) k.give("obsidian", 10);
		// (steering 202: golden boots worn, the iron ones in the bag; no golden helmet, no spare)
		if (to >= ObtainRoute.M3_3B) k.give("gold_ingot", 96).wear("boots", "golden_boots").give("iron_boots");
		if (to >= ObtainRoute.M3_4) k.give("slime_ball");
		return k;
	}

	/** The kit an M4START run is given in the overworld: everything for the nether but the trade's gold. */
	static Kit m4start() {
		Kit k = new Kit().wear("helmet", "iron_helmet").wear("chestplate", "iron_chestplate").wear("leggings", "iron_leggings")
			.wear("boots", "golden_boots").give("iron_boots").give("shield");
		k.give("iron_sword").give("diamond_pickaxe").give("iron_pickaxe").give("obsidian", 10).give("flint_and_steel").give("red_bed")
			.give("oak_boat").give("cooked_beef", 48).give("cobblestone", 64).give("crafting_table").give("oak_planks", 20).give("stick", 12)
			.give("water_bucket").give("torch", 16).give("diamond_sword").give("bow").give("arrow", 32)
			.give("redstone").give("oak_log", 6).give("potion", 3);
		return k;
	}

	/** The route on from this bag, the lines said so far cleared. */
	private void walk(Kit k) {
		ObtainRoute.reset(true);
		ObtainRoute.begin(true, k, say);
		said.clear();
	}

	private String next(Kit k) {
		ObtainRoute.Piece p = ObtainRoute.next(k, say);
		return p == null ? null : p.name();
	}

	private static Set<String> met(Kit k, boolean furnace) {
		Set<String> out = new java.util.TreeSet<>();
		for (int i = 0; i < ObtainRoute.PHASES.size(); i++) if (ObtainRoute.met(i, k, furnace)) out.add(ObtainRoute.PHASES.get(i));
		return out;
	}

	@Test
	void theLinesAreExactAndNotTheNethersRoute() {
		assertEquals("route: phase m1.1 wood", ObtainRoute.line(ObtainRoute.M1_1));
		assertEquals("route: phase m1.2 stone", ObtainRoute.line(ObtainRoute.M1_2));
		assertEquals("route: phase m1.3 surface", ObtainRoute.line(ObtainRoute.M1_3));
		assertEquals("route: phase m2.1 armour", ObtainRoute.line(ObtainRoute.M2_1));
		assertEquals("route: phase m2.2 tools", ObtainRoute.line(ObtainRoute.M2_2));
		assertEquals("route: phase m3.1 diamonds", ObtainRoute.line(ObtainRoute.M3_1));
		assertEquals("route: phase m3.2 obsidian", ObtainRoute.line(ObtainRoute.M3_2));
		assertEquals("route: phase m3.3 gold", ObtainRoute.line(ObtainRoute.M3_3));
		assertEquals("route: phase m3.3b slime", ObtainRoute.line(ObtainRoute.M3_3B));
		assertEquals("route: phase m3.4 portal", ObtainRoute.line(ObtainRoute.M3_4));
		assertEquals("route: phase m2.1 short", ObtainRoute.shortLine(ObtainRoute.M2_1));
		// the rig reads the nether's phases by "phase (\d) ": these never pass for one of them
		Pattern nether = Pattern.compile("phase (\\d) ");
		for (int i = 0; i < ObtainRoute.PHASES.size(); i++) {
			assertFalse(nether.matcher(ObtainRoute.line(i)).find(), ObtainRoute.line(i));
			assertFalse(nether.matcher(ObtainRoute.shortLine(i)).find(), ObtainRoute.shortLine(i));
		}
	}

	@Test
	void metReadsTheBagAsTheRigDoes() {
		assertEquals(Set.of(), met(new Kit(), false));
		assertEquals(Set.of("m1.1"), met(new Kit().give("wooden_pickaxe"), false));
		// a copper pickaxe is no pickaxe to the rig
		assertEquals(Set.of(), met(new Kit().give("copper_pickaxe"), false));
		// a stone pickaxe is m1.2 only with a furnace held at some time
		assertEquals(Set.of("m1.1"), met(new Kit().give("stone_pickaxe"), false));
		assertEquals(Set.of("m1.1", "m1.2"), met(new Kit().give("stone_pickaxe"), true));
		// eight food (raw meat counts) and a bed; seven is not enough
		assertEquals(Set.of("m1.3"), met(new Kit().give("beef", 5).give("bread", 3).give("white_bed"), false));
		assertEquals(Set.of(), met(new Kit().give("beef", 7).give("white_bed"), false));
		assertEquals(Set.of(), met(new Kit().give("cooked_beef", 8), false));
		// four iron-or-better pieces worn (the helmet too since steering 202) and a shield; one in the bag is not worn, a golden
		// helmet is not iron; golden boots count as the boots (they replace the iron ones in M3.3)
		Kit armour = new Kit().wear("helmet", "iron_helmet").wear("chestplate", "diamond_chestplate").wear("leggings", "iron_leggings")
			.wear("boots", "iron_boots").give("shield");
		assertEquals(Set.of("m2.1"), met(armour, false));
		assertEquals(Set.of("m2.1"), met(new Kit().wear("helmet", "iron_helmet").wear("chestplate", "iron_chestplate").wear("leggings", "iron_leggings")
			.wear("boots", "golden_boots").give("shield"), false));
		assertEquals(Set.of(), met(new Kit().wear("chestplate", "iron_chestplate").wear("leggings", "iron_leggings").wear("boots", "iron_boots")
			.give("shield"), false));
		assertEquals(Set.of(), met(new Kit().wear("helmet", "golden_helmet").wear("chestplate", "iron_chestplate").wear("boots", "iron_boots")
			.give("shield"), false));
		assertEquals(Set.of(), met(new Kit().wear("chestplate", "iron_chestplate").wear("boots", "iron_boots").give("iron_leggings").give("shield"), false));
		assertEquals(Set.of(), met(new Kit().wear("helmet", "iron_helmet").wear("chestplate", "iron_chestplate").wear("boots", "iron_boots"), false));
		// two iron-or-better pickaxes, an iron-or-better sword, a water bucket
		assertEquals(Set.of("m1.1", "m1.2", "m2.2"), met(new Kit().give("iron_pickaxe").give("diamond_pickaxe").give("iron_sword").give("water_bucket"), true));
		assertFalse(met(new Kit().give("iron_pickaxe").give("iron_sword").give("water_bucket"), true).contains("m2.2"));
		assertFalse(met(new Kit().give("iron_pickaxe", 2).give("iron_sword").give("bucket"), true).contains("m2.2"));
		// a diamond pickaxe and sword (netherite counts) and redstone
		assertTrue(met(new Kit().give("diamond_pickaxe").give("netherite_sword").give("redstone"), false).contains("m3.1"));
		assertFalse(met(new Kit().give("diamond_pickaxe").give("iron_sword").give("redstone"), false).contains("m3.1"));
		// ten obsidian
		assertEquals(Set.of("m3.2"), met(new Kit().give("obsidian", 10), false));
		assertEquals(Set.of(), met(new Kit().give("obsidian", 9), false));
		// 96 gold (with nether_gold off) and golden boots worn (steering 202): boots in the bag alone are not worn
		assertEquals(Set.of("m3.3"), met(new Kit().give("gold_ingot", 96).wear("boots", "golden_boots"), false));
		assertEquals(Set.of(), met(new Kit().give("gold_ingot", 96).give("golden_boots"), false));
		assertEquals(Set.of(), met(new Kit().give("gold_ingot", 95).wear("boots", "golden_boots"), false));
		assertEquals(Set.of(), met(new Kit().give("gold_ingot", 96).wear("helmet", "golden_helmet").give("golden_helmet"), false));
		// that and a slime ball; a ball alone is nothing
		assertEquals(Set.of("m3.3", "m3.3b"), met(new Kit().give("gold_ingot", 96).wear("boots", "golden_boots").give("slime_ball"), false));
		assertEquals(Set.of(), met(new Kit().give("slime_ball"), false));
		// the portal's phase is the nether, never the bag
		assertFalse(met(m4start().give("gold_ingot", 64), true).contains("m3.4"));
	}

	/**
	 * Steering 217: over boots of iron or better a golden helmet had is the piglins' piece. Worn, M3.3 is met with no gold
	 * for boots; in the bag, M3.3's piece asks it on (an order from a base walks M3.3 with its packed bag).
	 */
	@Test
	void theGoldenHelmetIsThePieceOverGoodBoots() {
		Kit worn = new Kit().wear("helmet", "golden_helmet").wear("chestplate", "diamond_chestplate").wear("leggings", "diamond_leggings")
			.wear("boots", "diamond_boots").give("diamond_helmet").give("shield");
		worn.netherGold = true;
		assertEquals("golden_helmet", ObtainRoute.goldPieceOf(worn));
		assertTrue(ObtainRoute.goldWorn(worn));
		assertEquals(Set.of("m2.1", "m3.3"), met(worn, false));
		assertEquals(0, ObtainRoute.goldNeed(worn));
		assertFalse(ObtainRoute.piece(ObtainRoute.PHASES.get(ObtainRoute.M3_3) + "/golden boots").wanted().test(worn));
		assertFalse(ObtainRoute.piece(ObtainRoute.PHASES.get(ObtainRoute.M2_1) + "/iron_helmet").wanted().test(worn));
		Kit bag = new Kit().wear("helmet", "diamond_helmet").wear("boots", "diamond_boots").give("golden_helmet");
		bag.netherGold = true;
		assertFalse(ObtainRoute.goldWorn(bag));
		assertEquals("golden_helmet", ObtainRoute.goldPieceOf(bag));
		assertTrue(ObtainRoute.piece(ObtainRoute.PHASES.get(ObtainRoute.M3_3) + "/golden boots").wanted().test(bag));
		assertEquals(0, ObtainRoute.goldNeed(bag));
	}

	/** Steering 200 and 202: with nether_gold the trade's gold is dug in the nether, so M3.3 asks only the golden boots' four. */
	@Test
	void netherGoldLeavesTheOverworldTheBootsAlone() {
		Kit boots = new Kit().wear("boots", "golden_boots");
		boots.netherGold = true;
		assertEquals(Set.of("m3.3"), met(boots, false));
		assertEquals(0, ObtainRoute.tradeGold(boots));
		assertEquals(0, ObtainRoute.goldNeed(boots));
		Kit bare = new Kit();
		bare.netherGold = true;
		assertEquals(4, ObtainRoute.goldNeed(bare));
		Kit before = new Kit().wear("boots", "golden_boots");
		assertEquals(Set.of(), met(before, false));
		assertEquals(96, ObtainRoute.goldNeed(before));
		// a table (or wood for one) asked once more, last before the portal: the trade's gold is folded at it in the nether
		ObtainRoute.Piece last = ObtainRoute.piece(ObtainRoute.PHASES.get(ObtainRoute.M3_4) + "/crafting table last");
		Kit noTable = new Kit();
		noTable.netherGold = true;
		noTable.kitAgain = true;
		assertTrue(last.wanted().test(noTable));
		noTable.give("oak_log");
		assertFalse(last.wanted().test(noTable));
		Kit off = new Kit();
		off.kitAgain = true;
		assertFalse(last.wanted().test(off));
		// the M4START kit carries both helmets: with nether_gold the gold is no longer its first phase
		Kit m4 = m4start();
		m4.netherGold = true;
		assertTrue(ObtainRoute.start(m4) > ObtainRoute.M3_3);
	}

	/**
	 * (base_portal_cast) The portal made at home from the base's obsidian or lava buckets stands: its frame holds the obsidian,
	 * so neither M3.2 nor M3.4 asks for ten more, and M3.2 counts as met (a bag with none left starts past it).
	 */
	@Test
	void theBasesPortalStandsForTheObsidian() {
		Kit cast = new Kit();
		cast.portal = true;
		assertEquals(Set.of("m3.2"), met(cast, false));
		ObtainRoute.Piece m32 = ObtainRoute.piece(ObtainRoute.PHASES.get(ObtainRoute.M3_2) + "/obsidian");
		ObtainRoute.Piece m34 = ObtainRoute.piece(ObtainRoute.PHASES.get(ObtainRoute.M3_4) + "/obsidian");
		cast.kitAgain = true;
		assertFalse(m32.wanted().test(cast));
		assertFalse(m34.wanted().test(cast));
		Kit none = new Kit();
		none.kitAgain = true;
		assertTrue(m32.wanted().test(none));
		assertTrue(m34.wanted().test(none));
		// the M4START kit with its obsidian built into the base's portal: the route starts past the obsidian and asks none
		Kit built = m4start().take("obsidian").give("gold_ingot", 96).give("slime_ball");
		built.kitAgain = true;
		built.portal = true;
		walk(built);
		assertEquals(ObtainRoute.M3_4, ObtainRoute.phase());
		for (int i = 0; i < 40; i++) {
			ObtainRoute.Piece pc = ObtainRoute.next(built, say);
			if (pc == null) break;
			assertFalse(pc.name().equals("obsidian"), pc.key());
			ObtainRoute.tried(pc.key());
			ObtainRoute.tried(pc.key());
			ObtainRoute.tried(pc.key());
		}
	}

	@Test
	void doneAddsWhatTheRouteFetchesForTheNextPhase() {
		ObtainRoute.reset(true);
		// sixteen logs in m1.1, planks a quarter
		assertFalse(ObtainRoute.done(ObtainRoute.M1_1, new Kit().give("wooden_pickaxe")));
		assertFalse(ObtainRoute.done(ObtainRoute.M1_1, new Kit().give("wooden_pickaxe").give("oak_log", 15).give("oak_planks", 3)));
		assertTrue(ObtainRoute.done(ObtainRoute.M1_1, new Kit().give("wooden_pickaxe").give("oak_log", 15).give("oak_planks", 4)));
		assertTrue(ObtainRoute.done(ObtainRoute.M1_1, new Kit().give("wooden_pickaxe").give("birch_log", 16)));
		// the bucket full again in m3.2
		assertFalse(ObtainRoute.done(ObtainRoute.M3_2, new Kit().give("obsidian", 10)));
		assertTrue(ObtainRoute.done(ObtainRoute.M3_2, new Kit().give("obsidian", 10).give("water_bucket")));
		// a bed put down for the night is the bed
		Kit night = new Kit().give("cooked_beef", 8);
		night.bedNear = true;
		assertTrue(ObtainRoute.done(ObtainRoute.M1_3, night));
		assertFalse(ObtainRoute.met(ObtainRoute.M1_3, night, false));
	}

	@Test
	void theStartIsThePhaseAfterTheHighestTheBagMeets() {
		assertEquals(ObtainRoute.M1_1, ObtainRoute.start(new Kit()));
		// the M4START kit has no furnace and no gold: everything else, so the gold first
		assertEquals(ObtainRoute.M3_3, ObtainRoute.start(m4start()));
		for (String phase : ObtainRoute.PHASES.subList(1, ObtainRoute.PHASES.size()))
			assertEquals(phase, ObtainRoute.PHASES.get(ObtainRoute.start(from(phase))), "ROUTEFROM=" + phase);
	}

	@Test
	void onlyAnOrderIntoTheNetherBegunInTheOverworldWalksTheRoute() {
		ObtainRoute.reset(false);
		ObtainRoute.begin(true, new Kit(), say);
		assertFalse(ObtainRoute.on());
		assertNull(ObtainRoute.next(new Kit(), say));
		ObtainRoute.reset(true);
		ObtainRoute.begin(false, new Kit(), say);
		assertFalse(ObtainRoute.on());
		assertFalse(ObtainRoute.before(ObtainRoute.M3_4));
		assertEquals(List.of(), said);
		ObtainRoute.reset(true);
		ObtainRoute.begin(true, new Kit(), say);
		assertTrue(ObtainRoute.on());
		// said once, however often the danger is asked
		ObtainRoute.begin(true, new Kit(), say);
		assertEquals(List.of("route: phase m1.1 wood"), said);
		// and a new order starts it all off again
		ObtainRoute.reset(false);
		assertFalse(ObtainRoute.on());
	}

	@Test
	void aBareStartWalksTheWoodAndTheStoneInOrder() {
		Kit k = new Kit();
		walk(k);
		assertEquals("wood", next(k));
		k.give("wooden_pickaxe").give("oak_log", 16);
		assertEquals("stone pickaxes", next(k));
		assertEquals(List.of("route: phase m1.2 stone"), said);
		k.give("stone_pickaxe", 3).give("stick", 4).give("crafting_table");
		assertEquals("stone sword", next(k));
		k.give("stone_sword");
		assertEquals("furnace", next(k));
		// the furnace is held once and put down to smelt: the phase stays met
		k.give("furnace");
		assertEquals("food", next(k));
		k.take("furnace");
		assertTrue(ObtainRoute.done(ObtainRoute.M1_2, k));
		assertEquals(List.of("route: phase m1.2 stone", "route: phase m1.3 surface"), said);
		k.give("cooked_beef", 8);
		assertEquals("bed", next(k));
		k.give("red_bed");
		assertEquals("sand", next(k));
	}

	@Test
	void theFoodRulesFollowThePhase() {
		walk(new Kit());
		assertTrue(ObtainRoute.before(ObtainRoute.M1_3));
		walk(from("m1.3"));
		assertFalse(ObtainRoute.before(ObtainRoute.M1_3));
		assertTrue(ObtainRoute.before(ObtainRoute.M3_4));
		walk(from("m3.4"));
		assertFalse(ObtainRoute.before(ObtainRoute.M3_4));
		ObtainRoute.reset(true);
		assertFalse(ObtainRoute.before(ObtainRoute.M1_3));
	}

	// kit_failed_skip (test heel, 13 Nov 2026): "equip copper_leggings" ran its 20 minutes in a flooded cave and was asked
	// again at once. a piece that failed waits ten minutes while the phase's next piece goes on; it counts one of its tries
	@Test
	void aFailedPieceWaitsTenMinutesWhileTheNextGoesOn() {
		Kit k = from("m2.1").give("shield");
		walk(k);
		long t0 = 1_000_000;
		ObtainRoute.Piece chest = ObtainRoute.next(k, t0, say);
		assertEquals("m2.1/copper_chestplate", chest.key());
		ObtainRoute.tried(chest.key());
		ObtainRoute.failed(chest.key(), t0);
		assertTrue(ObtainRoute.skipped(chest.key(), t0 + 1));
		// the next piece of the phase while the chestplate waits; without a clock it is asked again at once, as before
		assertEquals("m2.1/copper_leggings", ObtainRoute.next(k, t0 + 60_000, say).key());
		assertEquals("m2.1/copper_chestplate", ObtainRoute.next(k, say).key());
		ObtainRoute.tried("m2.1/copper_leggings");
		ObtainRoute.failed("m2.1/copper_leggings", t0 + 60_000);
		assertEquals("m2.1/copper_boots", ObtainRoute.next(k, t0 + 120_000, say).key());
		// ten minutes on the chestplate is asked again, its second try
		assertFalse(ObtainRoute.skipped(chest.key(), t0 + ObtainRoute.SKIP));
		assertEquals("m2.1/copper_chestplate", ObtainRoute.next(k, t0 + ObtainRoute.SKIP, say).key());
		assertEquals(1, ObtainRoute.tries(chest.key()));
		assertTrue(said.isEmpty());
	}

	// when every piece left in the phase waits, the one that failed first is asked: the phase is not left with tries to go
	@Test
	void everyPieceWaitingAsksTheOneThatFailedFirst() {
		Kit k = from("m2.1").give("shield").give("iron_ingot", 8);
		k.wear("chestplate", "iron_chestplate").wear("leggings", "iron_leggings").wear("helmet", "iron_helmet");
		walk(k);
		long t0 = 5_000_000;
		assertEquals("m2.1/iron_boots", ObtainRoute.next(k, t0, say).key());
		ObtainRoute.tried("m2.1/iron_boots");
		ObtainRoute.failed("m2.1/iron_boots", t0);
		assertEquals("m2.1/iron_boots", ObtainRoute.next(k, t0 + 1000, say).key());
		assertTrue(said.isEmpty());
		// a new order forgets the waits
		ObtainRoute.reset(true);
		assertFalse(ObtainRoute.skipped("m2.1/iron_boots", t0 + 1000));
	}

	@Test
	void theShieldComesFirstAndNoHelmetButTheGoldenOne() {
		// with no iron in the bag: the shield, then copper for the empty slots, then the iron
		Kit k = from("m2.1");
		walk(k);
		assertEquals("shield", next(k));
		k.give("shield");
		assertEquals("copper_chestplate", next(k));
		k.wear("chestplate", "copper_chestplate");
		assertEquals("copper_leggings", next(k));
		k.wear("leggings", "copper_leggings").wear("boots", "copper_boots");
		assertEquals("iron_chestplate", next(k));
		// with the iron for a piece in the bag no copper is made for it: seven ingots are the leggings' and the boots', not
		// the chestplate's
		Kit iron = from("m2.1").give("shield").give("iron_ingot", 7);
		walk(iron);
		assertEquals("copper_chestplate", next(iron));
		iron.wear("chestplate", "copper_chestplate");
		assertEquals("iron_chestplate", next(iron));
		iron.wear("chestplate", "iron_chestplate").wear("leggings", "iron_leggings").wear("boots", "iron_boots");
		// (steering 202) the iron helmet last of M2.1's armour
		assertEquals("iron_helmet", next(iron));
		iron.wear("helmet", "iron_helmet");
		assertEquals("water bucket", next(iron));
		assertEquals(List.of("route: phase m2.2 tools"), said);
		// the one helmet piece of the route is M2.1's iron one; the piglins' piece is M3.3's golden boots
		for (List<ObtainRoute.Piece> phase : ObtainRoute.PIECES)
			for (ObtainRoute.Piece p : phase) assertFalse(p.name().contains("helmet") && !p.key().equals("m2.1/iron_helmet"), p.key());
		assertTrue(ObtainRoute.PIECES.get(ObtainRoute.M3_3).stream().anyMatch(p -> p.name().equals("golden boots")));
	}

	@Test
	void aPieceThatDoesNotComeIsGivenUpAfterThreeTriesAndThePhaseIsShort() {
		Kit k = from("m3.2");
		walk(k);
		ObtainRoute.Piece obsidian = ObtainRoute.next(k, say);
		assertEquals("m3.2/obsidian", obsidian.key());
		ObtainRoute.tried(obsidian.key());
		ObtainRoute.tried(obsidian.key());
		assertEquals("obsidian", next(k));
		ObtainRoute.tried(obsidian.key());
		// the bucket is in the bag, nothing else of m3.2 to ask: short, and on to the golden boots (the gold's first piece)
		assertEquals("golden boots", next(k));
		assertEquals(List.of("route: phase m3.2 short", "route: phase m3.3 gold"), said);
		// the sand is one try, and a phase met without it is no short one
		Kit s = from("m1.3");
		walk(s);
		s.give("cooked_beef", 8).give("red_bed");
		ObtainRoute.Piece sand = ObtainRoute.next(s, say);
		assertEquals("m1.3/sand", sand.key());
		ObtainRoute.tried(sand.key());
		assertEquals("shield", next(s));
		assertEquals(List.of("route: phase m2.1 armour"), said);
	}

	// gold smoke 2 run 2: the gold piece's three tries spent with no gold found; once the bag holds the gold for it, it is asked
	// again (the golden boots since steering 202, four ingots)
	@Test
	void theGoldenBootsComeBackOnceTheGoldIsThere() {
		Kit k = from("m3.3");
		walk(k);
		ObtainRoute.Piece boots = ObtainRoute.next(k, say);
		assertEquals("m3.3/golden boots", boots.key());
		for (int i = 0; i < ObtainRoute.TRIES; i++) ObtainRoute.tried(boots.key());
		assertEquals("gold", next(k));
		k.give("gold_ingot", 3);
		assertEquals("gold", next(k));
		k.give("gold_ingot", 1);
		assertEquals("golden boots again", next(k));
		k.wear("boots", "golden_boots");
		assertEquals("gold", next(k));
	}

	// gold and slime in one stretch (12 Nov 2026): a slime met in the gold phase is taken at once, and only while none is in the bag
	@Test
	void aSlimeMetInTheGoldPhaseIsTakenAlong() {
		Kit k = from("m3.3");
		walk(k);
		assertEquals("golden boots", next(k));
		k.slimeNear = true;
		assertEquals("slime ball", next(k));
		assertEquals("m3.3/slime ball", ObtainRoute.next(k, say).key());
		k.give("slime_ball");
		assertEquals("golden boots", next(k));
		k.take("slime_ball");
		k.slimeNear = false;
		assertEquals("golden boots", next(k));
	}

	@Test
	void theRouteNeverGoesBack() {
		Kit k = from("m2.2");
		walk(k);
		assertEquals(ObtainRoute.M2_2, ObtainRoute.phase());
		// everything lost (a chest of the rig's emptied, a death): the phase under way asks its pieces, no earlier one
		Kit bare = new Kit();
		assertEquals("water bucket", next(bare));
		assertEquals(ObtainRoute.M2_2, ObtainRoute.phase());
		assertEquals(List.of(), said);
	}

	/**
	 * (spare_shield_m2) A second shield at the end of M2.2, once, only with its switch and its makings in the bag; without
	 * either the phase goes on to the diamonds, and a try that ends passes it too.
	 */
	@Test
	void theSpareShieldIsAskedOnceWithItsSwitchAndItsMakings() {
		Kit k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword");
		k.makings = true;
		assertEquals("diamonds", next(k));

		k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword");
		k.spareShield = true;
		assertEquals("diamonds", next(k));

		k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword");
		k.spareShield = true;
		k.makings = true;
		assertEquals("spare shield", next(k));
		assertEquals(ObtainRoute.M2_2, ObtainRoute.phase());
		ObtainRoute.tried("m2.2/spare shield");
		assertEquals("diamonds", next(k));

		k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword").give("shield");
		k.spareShield = true;
		k.makings = true;
		assertEquals("diamonds", next(k));
	}

	/**
	 * (cook_raw_m2) The raw meat carried is cooked once at the end of M2.2, after the spare shield, with its switch and four or
	 * more raw pieces the bag's furnace and fuel cover; then the diamonds. Without the switch or with fewer it is no piece.
	 */
	@Test
	void theRawMeatIsCookedOnceAtTheEndOfTheTools() {
		Kit k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword");
		k.cookable = 12;
		assertEquals("diamonds", next(k));

		k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword");
		k.cookRaw = true;
		k.cookable = ObtainRoute.COOK_MIN - 1;
		assertEquals("diamonds", next(k));

		k = from("m2.2");
		walk(k);
		k.give("water_bucket").give("iron_pickaxe", 2).give("iron_sword");
		k.spareShield = true;
		k.makings = true;
		k.cookRaw = true;
		k.cookable = 12;
		assertEquals("spare shield", next(k));
		ObtainRoute.tried("m2.2/spare shield");
		assertEquals("cook raw meat", next(k));
		assertEquals(ObtainRoute.M2_2, ObtainRoute.phase());
		ObtainRoute.tried("m2.2/cook raw meat");
		assertEquals("diamonds", next(k));
	}

	/** (steering 204) One slime search: when it ends without a ball the route goes on to the portal. */
	@Test
	void theSlimePhaseHasOneTry() {
		Kit k = from("m3.3b");
		walk(k);
		assertEquals("slime ball", next(k));
		ObtainRoute.tried("m3.3b/slime ball");
		assertEquals("flint and steel", next(k));
		assertEquals(ObtainRoute.M3_4, ObtainRoute.phase());
	}

	/**
	 * (base_cream_home) The brew at home crafted the pass's slime ball into the potions' cream: with fire resistance that covers
	 * the route's brew in the bag, no slime ball is asked, neither the search nor one met on the way, and the route starts at
	 * the portal's phase.
	 */
	@Test
	void noSlimeBallUnderFireResistanceBrewedAtHome() {
		Kit k = from("m3.3b");
		k.noBall = true;
		assertEquals(ObtainRoute.M3_4, ObtainRoute.start(k));
		walk(k);
		assertEquals(ObtainRoute.M3_4, ObtainRoute.phase());
		assertNotEquals("slime ball", next(k));
		Kit gold = from("m3.3");
		gold.slimeNear = true;
		gold.noBall = true;
		walk(gold);
		assertNotEquals("slime ball", next(gold));
		// a ball alone is still no progress
		Kit bare = new Kit().give("slime_ball");
		bare.noBall = true;
		assertEquals(ObtainRoute.M1_1, ObtainRoute.start(bare));
	}

	@Test
	void theSlimeBallIsAPhaseBeforeThePortal() {
		Kit k = from("m3.3b");
		walk(k);
		assertEquals(ObtainRoute.M3_3B, ObtainRoute.phase());
		assertEquals("slime ball", next(k));
		k.give("slime_ball");
		assertEquals("flint and steel", next(k));
		assertEquals(ObtainRoute.M3_4, ObtainRoute.phase());
		assertEquals(List.of("route: phase m3.4 portal"), said);
		// a ball alone is no progress: a bare start carrying one begins at the wood
		assertEquals(ObtainRoute.M1_1, ObtainRoute.start(new Kit().give("slime_ball")));
	}

	@Test
	void thePortalPhaseEndsTheRouteAndTheNetherLeavesIt() {
		Kit k = from("m3.4");
		walk(k);
		assertEquals("flint and steel", next(k));
		k.give("flint_and_steel");
		k.rest = true;
		assertEquals("rest", next(k));
		k.rest = false;
		assertEquals("water bottles", next(k));
		k.give("potion", 3);
		// nothing left: the whole order builds the portal; the last phase says nothing more
		assertNull(next(k));
		assertEquals(ObtainRoute.M3_4, ObtainRoute.phase());
		assertEquals(List.of(), said);
		// out of the overworld the route is behind the buddy: on, but walking no more
		ObtainRoute.out();
		assertTrue(ObtainRoute.on());
		assertFalse(ObtainRoute.walking());
		assertNull(next(new Kit()));
	}

	@Test
	void theGoldCoversTheBootsStillToMake() {
		assertEquals(100, ObtainRoute.goldNeed(new Kit()));
		assertEquals(96, ObtainRoute.goldNeed(new Kit().wear("boots", "golden_boots")));
		assertEquals(96, ObtainRoute.goldNeed(new Kit().give("golden_boots")));
		// the M4START kit has the golden boots on: 96 to mine
		walk(m4start());
		assertEquals(ObtainRoute.M3_3, ObtainRoute.phase());
		assertEquals("gold", next(m4start()));
	}

	/** Every piece has its task in the kit (Alto.routePiece): a new one fails here until it is mapped there too. */
	@Test
	void thePiecesAreTheOnesTheKitKnows() {
		List<String> names = new ArrayList<>();
		for (List<ObtainRoute.Piece> phase : ObtainRoute.PIECES) for (ObtainRoute.Piece p : phase) names.add(p.key());
		assertEquals(List.of("m1.1/wood", "m1.2/stone pickaxes", "m1.2/stone sword", "m1.2/furnace", "m1.3/food", "m1.3/bed", "m1.3/sand",
			"m2.1/shield", "m2.1/copper_chestplate", "m2.1/copper_leggings", "m2.1/copper_boots", "m2.1/iron_chestplate",
			"m2.1/iron_leggings", "m2.1/iron_boots", "m2.1/iron_helmet", "m2.2/water bucket", "m2.2/iron pickaxes", "m2.2/iron sword", "m2.2/spare shield", "m2.2/cook raw meat", "m3.1/diamonds",
			"m3.1/redstone", "m3.2/obsidian", "m3.2/water bucket", "m3.3/slime ball", "m3.3/golden boots", "m3.3/golden boots again", "m3.3/gold", "m3.3b/golden boots again", "m3.3b/slime ball",
			"m3.4/flint and steel", "m3.4/rest", "m3.4/crafting table", "m3.4/sticks", "m3.4/food", "m3.4/bed", "m3.4/water bucket",
			"m3.4/iron pickaxes", "m3.4/diamonds", "m3.4/redstone", "m3.4/obsidian", "m3.4/raw gold", "m3.4/golden boots", "m3.4/gold",
			"m3.4/water bottles", "m3.4/crafting table last"), names);
		assertEquals(ObtainRoute.PHASES.size(), ObtainRoute.PIECES.size());
	}

	/**
	 * (m34_kit_again) Before the portal a crafting table while none is in the bag and less than four planks of wood, then the M3
	 * kit's lost pieces asked again, each with its three tries, then the bottles: a run reached M3.4 with no table, no wood, no
	 * bucket, no bed and only a wooden pickaxe, and the bottles stalled it.
	 */
	@Test
	void thePortalsPhaseAsksTheLostKitAgain() {
		Kit k = from("m3.4").give("flint_and_steel");
		walk(k);
		// the M3 kit lost on the way: the table and the wood, the bucket, the bed, every pickaxe above wood
		k.take("crafting_table").take("oak_log").take("water_bucket").take("red_bed").take("iron_pickaxe").take("diamond_pickaxe");
		// with the key off: the bottles alone, as before
		assertEquals("water bottles", next(k));
		k.kitAgain = true;
		assertEquals("crafting table", next(k));
		// four planks of wood are a table: no piece for it
		k.give("oak_planks", 4);
		assertEquals("bed", next(k));
		k.give("red_bed");
		assertEquals("water bucket", next(k));
		k.give("water_bucket");
		// the iron pickaxes before the diamonds (diamond ore wants one)
		assertEquals("iron pickaxes", next(k));
		k.give("iron_pickaxe", 2);
		assertEquals("diamonds", next(k));
		k.give("diamond_pickaxe");
		assertEquals("water bottles", next(k));
		k.give("potion", 3);
		assertNull(next(k));
		assertEquals(ObtainRoute.M3_4, ObtainRoute.phase());
		assertEquals(List.of(), said);
	}

	/**
	 * (nether_sticks) Before the portal the sticks of the nether's stone pickaxes: the gold step's own pickaxes go down to their
	 * reserve, and with two sticks in the bag one stone pickaxe was made and the step ended with 60 cobblestone left.
	 */
	@Test
	void thePortalsPhaseTakesSticksForTheNethersStonePickaxes() {
		Kit k = from("m3.4").give("flint_and_steel").give("potion", 3);
		walk(k);
		k.take("stick").give("stick", 2);
		// with the key at 0: nothing asked
		assertNull(next(k));
		k.netherSticks = 16;
		assertEquals("sticks", next(k));
		k.give("stick", 14);
		assertNull(next(k));
	}

	@Test
	void aLostPieceOfThePortalsPhaseHasItsThreeTries() {
		Kit k = from("m3.4").give("flint_and_steel").give("potion", 3);
		k.kitAgain = true;
		walk(k);
		k.take("water_bucket");
		for (int i = 0; i < ObtainRoute.TRIES; i++) {
			assertEquals("water bucket", next(k));
			ObtainRoute.tried("m3.4/water bucket");
		}
		// given up after three: the portal (the whole order) then
		assertNull(next(k));
		// the gold short: the golden boots worn from the bag's gold first, then the gold; no spare (steering 202)
		Kit g = from("m3.4").give("flint_and_steel").give("potion", 3);
		g.kitAgain = true;
		walk(g);
		g.wear("boots", "iron_boots");
		assertEquals("golden boots", next(g));
		g.wear("boots", "golden_boots").take("gold_ingot").give("gold_ingot", 40);
		assertEquals("gold", next(g));
		g.take("gold_ingot").give("gold_ingot", 101);
		assertNotEquals("gold", next(g));
	}

	/** (gold_runs_on) the gold piece runs on past its 40 minutes while the gold rises; 20 minutes with no rise end it, six hours all its tries. */
	@Test
	void theGoldRunsOnWhileItRises() {
		long min = 60_000L, limit = 40 * min;
		assertEquals(ObtainRoute.GoldClock.ON, ObtainRoute.goldClock(39 * min, 39 * min, 0, limit));
		assertEquals(ObtainRoute.GoldClock.EXTENDED, ObtainRoute.goldClock(41 * min, 5 * min, 0, limit));
		assertEquals(ObtainRoute.GoldClock.EXTENDED, ObtainRoute.goldClock(150 * min, 19 * min, 0, limit));
		assertEquals(ObtainRoute.GoldClock.NO_RISE, ObtainRoute.goldClock(150 * min, 20 * min, 0, limit));
		assertEquals(ObtainRoute.GoldClock.NO_RISE, ObtainRoute.goldClock(41 * min, 41 * min, 0, limit));
		// all tries together: six game hours
		assertEquals(ObtainRoute.GoldClock.ALL_TIME, ObtainRoute.goldClock(60 * min, 1 * min, 300 * min, limit));
		assertEquals(ObtainRoute.GoldClock.ALL_TIME, ObtainRoute.goldClock(10 * min, 1 * min, 360 * min, limit));
		assertEquals(ObtainRoute.GoldClock.ON, ObtainRoute.goldClock(10 * min, 1 * min, 349 * min, limit));
		// the gold counted: ingots, raw gold and ore, a block as nine, four golden boots worn or carried
		Kit k = new Kit().give("gold_ingot", 10).give("raw_gold", 4).give("deepslate_gold_ore", 2).give("gold_block").give("golden_boots")
			.wear("boots", "golden_boots");
		assertEquals(10 + 4 + 2 + 9 + 4 + 4, ObtainRoute.goldCount(k));
		assertEquals("m3.3/gold", ObtainRoute.GOLD_KEY);
		// the six hours make the try under way the piece's last
		ObtainRoute.reset(true);
		ObtainRoute.lastTry(ObtainRoute.GOLD_KEY);
		ObtainRoute.tried(ObtainRoute.GOLD_KEY);
		assertEquals(ObtainRoute.TRIES, ObtainRoute.tries(ObtainRoute.GOLD_KEY));
	}

	/**
	 * (gold_clock_fix) M3.4's gold on M3.3's clock and budget: asked while the six game hours last, passed over once they are
	 * spent, said once; the spare helmet then only from the bag's gold. Without the fix the gold is asked as before.
	 */
	@Test
	void thePortalsGoldIsOnTheGoldsClock() {
		assertTrue(ObtainRoute.goldPiece("m3.3/gold", false));
		assertFalse(ObtainRoute.goldPiece("m3.4/gold", false));
		assertTrue(ObtainRoute.goldPiece("m3.4/gold", true));
		assertFalse(ObtainRoute.goldPiece("m3.4/golden boots", true));
		Kit g = from("m3.4").give("flint_and_steel").give("potion", 3);
		g.kitAgain = true;
		g.goldClockFix = true;
		walk(g);
		g.take("gold_ingot").give("gold_ingot", 40);
		// five of the six hours spent in M3.3: M3.4's gold is asked
		ObtainRoute.goldBank(300 * 60_000L);
		assertEquals("gold", next(g));
		assertNull(ObtainRoute.goldPassedOver(g));
		// the six hours spent: passed over (the golden boots are worn), said once
		ObtainRoute.goldBank(60 * 60_000L);
		assertNull(next(g));
		assertEquals("the gold's 6 game hours spent", ObtainRoute.goldPassedOver(g));
		assertNull(ObtainRoute.goldPassedOver(g));
		// the boots off: made again from the bag's gold only
		g.wear("boots", "iron_boots");
		assertEquals("golden boots", next(g));
		g.take("gold_ingot").give("gold_ingot", 3);
		assertNull(next(g));
		// without the fix: the gold asked as before
		g.goldClockFix = false;
		assertEquals("gold", next(g));
		assertNull(ObtainRoute.goldOver(g));
	}

	/**
	 * (gold_raw_smelt) once the gold is over, the bag's raw gold is smelted before the portal; not while the gold is still
	 * mined (its task smelts as it goes), not with none raw, and not without the switch.
	 */
	@Test
	void theRawGoldIsSmeltedOnceTheGoldIsOver() {
		Kit g = from("m3.4").give("flint_and_steel").give("potion", 3);
		g.kitAgain = true;
		g.goldClockFix = true;
		g.rawGoldSmelt = true;
		walk(g);
		g.take("gold_ingot").give("gold_ingot", 27).give("raw_gold", 12);
		// the gold still mined: the gold piece, not the smelt
		assertEquals("gold", next(g));
		// the six hours spent: the raw gold smelted first
		ObtainRoute.goldBank(360 * 60_000L);
		assertEquals("raw gold", next(g));
		// smelted: nothing raw left, the smelt not asked again
		g.take("raw_gold").give("gold_ingot", 12);
		assertNotEquals("raw gold", next(g));
		// without the switch: never asked
		g.give("raw_gold", 5);
		g.rawGoldSmelt = false;
		assertNotEquals("raw gold", next(g));
	}

	/**
	 * (gold_clock_fix) the gold stopped rising: the last gold try that ended did so with no rise in its last 20 minutes. A later
	 * try in which the gold rose and that ended otherwise undoes it; one with no rise in it changes nothing. A new order starts
	 * the clock anew.
	 */
	@Test
	void thePortalsGoldIsPassedOverOnceTheGoldStoppedRising() {
		Kit g = from("m3.4").give("flint_and_steel").give("potion", 3);
		g.kitAgain = true;
		g.goldClockFix = true;
		walk(g);
		g.take("gold_ingot").give("gold_ingot", 40);
		ObtainRoute.goldTryEnded(true, true);
		assertNull(next(g));
		assertEquals("the gold stopped rising", ObtainRoute.goldPassedOver(g));
		ObtainRoute.goldTryEnded(false, true);
		assertEquals("gold", next(g));
		ObtainRoute.goldTryEnded(true, false);
		ObtainRoute.goldTryEnded(false, false);
		assertNull(next(g));
		ObtainRoute.goldBank(120 * 60_000L);
		int order = ObtainRoute.goldOrder();
		ObtainRoute.reset(true);
		assertEquals(order + 1, ObtainRoute.goldOrder());
		assertEquals(0, ObtainRoute.goldSpent());
		assertNull(ObtainRoute.goldOver(g));
	}

	/**
	 * (gold_keep_picks) a gold try ended for worn pickaxes: the piece given up, and M3.4 asks no gold after it, with or without
	 * gold_clock_fix; the spare helmet only from the bag's gold.
	 */
	@Test
	void noGoldIsAskedAfterTheKitsPickaxesWereKept() {
		Kit g = from("m3.4").give("flint_and_steel").give("potion", 3);
		g.kitAgain = true;
		walk(g);
		g.take("gold_ingot").give("gold_ingot", 40);
		assertEquals("gold", next(g));
		ObtainRoute.goldPicksWorn();
		assertNull(next(g));
		assertEquals("pickaxes worn", ObtainRoute.goldOver(g));
		g.wear("boots", "iron_boots");
		assertEquals("golden boots", next(g));
		g.take("gold_ingot").give("gold_ingot", 3);
		assertNull(next(g));
		ObtainRoute.reset(true);
		assertNull(ObtainRoute.goldOver(g));
	}

	// test bal-onderweg (slime_on_way): a slime met at the diamonds or the obsidian cuts in while no ball is in the bag, three at
	// most, ten minutes apart; the gold has its own piece
	@Test
	void aSlimeOnTheWayCutsInOnlyAtTheDiamondsAndTheObsidian() {
		assertTrue(ObtainRoute.slimeWayDue(ObtainRoute.M3_1, 0, 0, 0, 0, false));
		assertTrue(ObtainRoute.slimeWayDue(ObtainRoute.M3_2, 0, 0, 2, 0, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M3_3, 0, 0, 0, 0, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M2_2, 0, 0, 0, 0, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M3_3B, 0, 0, 0, 0, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M3_2, 0, 0, ObtainRoute.SLIME_WAYS, 0, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M3_2, 599_999, 600_000, 1, 0, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M3_2, 0, 0, 0, 1, false));
		assertFalse(ObtainRoute.slimeWayDue(ObtainRoute.M3_2, 0, 0, 0, 0, true));
	}

	// the golden boots taken off by a craft's cursor steps go on again in the slime phase, before its check
	@Test
	void theSlimePhaseWearsTheGoldenBootsAgain() {
		assertTrue(ObtainRoute.piece("m3.3b/golden boots again") != null);
	}

	@Test
	void theSlimeSearchsStoppedTriesAddUpAndANewOrderStartsAtNothing() {
		ObtainRoute.reset(true);
		assertEquals(0, ObtainRoute.slimeSpent());
		ObtainRoute.slimeBank(7 * 60_000);
		ObtainRoute.slimeBank(-5);
		ObtainRoute.slimeBank(15 * 60_000);
		assertEquals(22 * 60_000, ObtainRoute.slimeSpent());
		ObtainRoute.reset(true);
		assertEquals(0, ObtainRoute.slimeSpent());
	}

	/** (the autopilot's base_portal_cast) a piece of the route under way stops once the buddy is out of the overworld. */
	@Test
	void aPieceOfTheRouteStopsOutOfTheOverworld() {
		assertTrue(ObtainRoute.pieceBehind("m3.4/rest", true, false));
		// in the overworld the piece goes on; a step that is no piece of the route too; and with the switch off
		assertFalse(ObtainRoute.pieceBehind("m3.4/rest", true, true));
		assertFalse(ObtainRoute.pieceBehind(null, true, false));
		assertFalse(ObtainRoute.pieceBehind("m3.4/rest", false, false));
	}
}
