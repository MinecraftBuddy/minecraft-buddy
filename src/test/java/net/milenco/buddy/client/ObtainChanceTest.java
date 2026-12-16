package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;

/**
 * The estimated success rate of an order (ObtainChance): the narrowest of order, item, group and all with enough runs,
 * the far biomes a group of their own, a Wilson 80% range in tens, the other kit's figures while the rig has run one.
 */
class ObtainChanceTest {
	private static final ObtainChance.Table T = ObtainChance.parse(JsonParser.parseString("""
		{"min_runs": 10, "groups": {"bone": "mobs", "string": "mobs", "glow_lichen": "wide-raw"},
		 "far_prefix": ["cherry_"], "far_items": ["cactus"],
		 "kits": {"elytra": {
		   "blaze_rod 9": {"runs": 292, "home": 256, "died": 16}, "blaze_rod": {"runs": 292, "home": 256, "died": 16},
		   "bone 16": {"runs": 36, "home": 32, "died": 4}, "bone": {"runs": 36, "home": 32, "died": 4},
		   "glow_lichen 16": {"runs": 2, "home": 2, "died": 0}, "glow_lichen": {"runs": 2, "home": 2, "died": 0},
		   "group:mobs": {"runs": 146, "home": 130, "died": 9}, "group:wide-raw": {"runs": 23, "home": 17, "died": 1},
		   "group:far biome": {"runs": 19, "home": 6, "died": 0}, "all": {"runs": 324, "home": 234, "died": 17}}}}
		""").getAsJsonObject());

	@Test
	void anOrderWithEnoughRunsIsSaidFromItsOwnRuns() {
		ObtainChance.Est e = ObtainChance.estimate(T, "blaze_rod", 9, true);
		assertEquals("order", e.from());
		assertEquals(88, e.pct());
		assertEquals("about 9 in 10 (80-90%)", e.said());
		assertEquals("292 tries", e.source());
		assertEquals("about 9 in 10 come home (80-90%, 292 tries; 5% died)", e.line());
		// tried enough: the same for a player who asked
		assertEquals(e.line(), e.line(true));
	}

	@Test
	void anotherCountOfTheItemTakesTheItem() {
		assertEquals("item", ObtainChance.estimate(T, "bone", 8, true).from());
	}

	@Test
	void anItemWithFewRunsTakesItsGroupAsAGuess() {
		ObtainChance.Est e = ObtainChance.estimate(T, "glow_lichen", 16, true);
		assertEquals("group:wide-raw", e.from());
		assertEquals("a guess from gathered orders", e.source());
		// a plain command's line (the practice rig's start event) as before
		assertEquals("about 7 in 10 come home (60-80%, a guess from gathered orders)", e.line());
		// an order a player asked says what the guess is
		assertEquals("about 7 in 10 come home (60-80%, a guess from other gathered orders: this item was not practised enough)", e.line(true));
		assertTrue(e.guess());
	}

	@Test
	void aFarBiomeItemTakesTheFarBiomesGroup() {
		ObtainChance.Est e = ObtainChance.estimate(T, "cherry_sapling", 16, true);
		assertEquals("group:far biome", e.from());
		assertEquals("about 3 in 10 (20-50%)", e.said());
		assertEquals("group:far biome", ObtainChance.estimate(T, "cactus", 8, true).from());
	}

	@Test
	void aNarrowRangeIsSaidOnce() {
		assertEquals("about 9 in 10 (90%)", ObtainChance.estimate(T, "string", 8, true).said());
	}

	@Test
	void anItemNeverTriedInNoGroupTakesAllOrders() {
		assertEquals("all", ObtainChance.estimate(T, "diamond", 1, true).from());
	}

	@Test
	void withoutAnElytraTheOnlyKitRunStandsForIt() {
		assertEquals("elytra", ObtainChance.estimate(T, "bone", 16, false).kit());
	}

	@Test
	void noKitsNoEstimate() {
		ObtainChance.Table empty = ObtainChance.parse(JsonParser.parseString("{\"kits\": {}}").getAsJsonObject());
		assertNull(ObtainChance.estimate(empty, "bone", 16, true));
	}
}
