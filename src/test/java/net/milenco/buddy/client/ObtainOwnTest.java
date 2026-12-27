package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.milenco.buddy.client.ObtainCostly.Thing;

/** An order's own choice of the costly things ("9 blaze rods without totems"), on top of the switches. */
class ObtainOwnTest {
	private static final Predicate<String> KNOWN = Set.of("blaze_rod", "diamond_block", "bread", "warped_fungus_on_a_stick")::contains;

	private static ObtainWords.Said parse(String text) { return ObtainWords.parse(text, "Steve", KNOWN); }

	private static void order(String text, String item, int count, String to, Map<Thing, Boolean> own) {
		ObtainWords.Said s = parse(text);
		assertEquals(ObtainWords.Kind.ORDER, s.kind(), text);
		assertEquals(item, s.item(), text);
		assertEquals(count, s.count(), text);
		assertEquals(to, s.to(), text);
		assertEquals(own, s.own().things(), text);
		assertTrue(s.own().known(), text);
	}

	@AfterEach
	void clear() {
		AfkConfig.get().obtainUseTotem = true;
	}

	@Test
	void theChoiceAfterTheItem() {
		order("9 blaze rods without totems", "blaze_rod", 9, null, Map.of(Thing.TOTEM, false));
		order("9 blaze rods with the elytra", "blaze_rod", 9, null, Map.of(Thing.ELYTRA, true));
		order("9 blaze rods without totems but with the elytra please", "blaze_rod", 9, null, Map.of(Thing.TOTEM, false, Thing.ELYTRA, true));
		order("9 blaze rods, without totems, potions and the elytra", "blaze_rod", 9, null,
			Map.of(Thing.TOTEM, false, Thing.POTIONS, false, Thing.ELYTRA, false));
		order("blaze rods Without totems or potions", "blaze_rod", 1, null, Map.of(Thing.TOTEM, false, Thing.POTIONS, false));
		order("9 blaze rods", "blaze_rod", 9, null, Map.of());
		order("warped fungus on a stick without diamond armour", "warped_fungus_on_a_stick", 1, null, Map.of(Thing.DIAMOND_ARMOUR, false));
	}

	@Test
	void theReceiverOnEitherSide() {
		order("9 blaze rods for Alex without totems", "blaze_rod", 9, "Alex", Map.of(Thing.TOTEM, false));
		order("9 blaze rods without totems for Alex", "blaze_rod", 9, "Alex", Map.of(Thing.TOTEM, false));
		order("me 9 blaze rods without totems", "blaze_rod", 9, "Steve", Map.of(Thing.TOTEM, false));
	}

	@Test
	void aWordThatNamesNothingIsKept() {
		ObtainWords.Said s = parse("9 blaze rods without my good sword");
		assertEquals(ObtainWords.Kind.ORDER, s.kind());
		assertEquals(List.of("my good sword"), s.own().unknownWithout());
		assertTrue(ObtainCostly.unknownNote(s.own().unknown()).startsWith("Not known: \"my good sword\"."));
		assertNull(ObtainCostly.unknownNote(List.of()));
	}

	@Test
	void aSentenceWithWithIsNoOrder() {
		assertNull(ObtainWords.heard("shall we get bread with Alex", "Steve", KNOWN));
		ObtainWords.Heard h = ObtainWords.heard("can you get me 9 blaze rods without totems please?", "Steve", KNOWN);
		assertNotNull(h);
		assertFalse(h.bare());
		assertEquals(Map.of(Thing.TOTEM, false), h.said().own().things());
		assertEquals("Steve", h.said().to());
	}

	@Test
	void aYesWithAChoice() {
		for (ObtainWords.Said s : List.of(parse("yes, but without totems"), ObtainWords.heard("yes but without totems", "Steve", KNOWN).said())) {
			assertEquals(ObtainWords.Kind.YES, s.kind());
			assertEquals(Map.of(Thing.TOTEM, false), s.own().things());
		}
		assertTrue(parse("yes please").own().things().isEmpty());
		assertEquals(List.of("the good sword"), parse("yes without the good sword").own().unknownWithout());
	}

	@Test
	void excludeKeepsItsOwnWords() {
		assertEquals(ObtainWords.Kind.EXCLUDE, parse("exclude elytra").kind());
		assertEquals("elytra", parse("exclude elytra").rest());
	}

	@Test
	void theFieldsOfACommand() {
		JsonObject o = JsonParser.parseString("{\"without\":[\"obtainUseTotem\",\"potions\"],\"with\":\"elytra\"}").getAsJsonObject();
		Map<Thing, Boolean> own = ObtainCostly.own(o).things();
		assertEquals(Map.of(Thing.TOTEM, false, Thing.POTIONS, false, Thing.ELYTRA, true), own);
		// written and read back: the order kept over a restart
		JsonObject back = new JsonObject();
		ObtainCostly.put(back, own);
		assertEquals(own, ObtainCostly.own(back).things());
		ObtainCostly.put(back = new JsonObject(), Map.of());
		assertEquals(0, back.size());
		assertTrue(ObtainCostly.own(back).things().isEmpty());
	}

	@Test
	void theChoiceOnTopOfTheSwitches() {
		assertTrue(ObtainCostly.off(Map.of()).isEmpty());
		assertEquals(Set.of(Thing.TOTEM), ObtainCostly.off(Map.of(Thing.TOTEM, false)));
		AfkConfig.get().obtainUseTotem = false;
		assertEquals(Set.of(Thing.TOTEM), ObtainCostly.off(Map.of()));
		assertTrue(ObtainCostly.off(Map.of(Thing.TOTEM, true)).isEmpty());
		// the switch itself stays as it was
		assertFalse(ObtainCostly.standing(Thing.TOTEM));
	}

	@Test
	void inWords() {
		assertEquals("", ObtainCostly.said(Map.of()));
		assertEquals(" without totems", ObtainCostly.said(Map.of(Thing.TOTEM, false)));
		assertEquals(" without totems and potions, with the elytra",
			ObtainCostly.said(Map.of(Thing.TOTEM, false, Thing.POTIONS, false, Thing.ELYTRA, true)));
	}
}
