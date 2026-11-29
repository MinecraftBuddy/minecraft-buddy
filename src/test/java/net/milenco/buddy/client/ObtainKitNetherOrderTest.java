package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * An order the autopilot fetches in the nether is a nether order for its kit and pack (the glowstone run was classed DEEP
 * off a witch and packed no golden boots), and the turn home for gold takes a golden piece at a base and gives the order up
 * after two turns instead of going round.
 */
class ObtainKitNetherOrderTest {
	@Test
	void theAutopilotsNetherWayRaisesTheDanger() {
		assertEquals(ObtainKit.Danger.NETHER, ObtainKit.orderDanger(ObtainKit.Danger.DEEP, true), "a witch's glowstone dust, fetched in the nether");
		assertEquals(ObtainKit.Danger.NETHER, ObtainKit.orderDanger(ObtainKit.Danger.SURFACE, true));
		assertEquals(ObtainKit.Danger.NETHER, ObtainKit.orderDanger(ObtainKit.Danger.NETHER, true));
		// never lowered: an End order stays one
		assertEquals(ObtainKit.Danger.END, ObtainKit.orderDanger(ObtainKit.Danger.END, true));
		// the plan decides when the autopilot does not go there
		assertEquals(ObtainKit.Danger.DEEP, ObtainKit.orderDanger(ObtainKit.Danger.DEEP, false));
		assertEquals(ObtainKit.Danger.UNDERGROUND, ObtainKit.orderDanger(ObtainKit.Danger.UNDERGROUND, false));
	}

	@Test
	void theNetherPackHasGoldenBootsTheDeepsHasNot() {
		List<ObtainKit.Need> nether = ObtainKit.loadout(ObtainKit.orderDanger(ObtainKit.Danger.DEEP, true), 0);
		assertTrue(nether.stream().anyMatch(n -> n.name().equals("gold boots") && n.any().equals(List.of("golden_boots"))));
		assertTrue(nether.stream().anyMatch(n -> n.name().equals("obsidian")));
		assertTrue(nether.stream().anyMatch(n -> n.name().equals("bed")));
		List<ObtainKit.Need> deep = ObtainKit.loadout(ObtainKit.orderDanger(ObtainKit.Danger.DEEP, false), 0);
		assertFalse(deep.stream().anyMatch(n -> n.name().equals("gold boots")));
	}

	@Test
	void theFireResistanceLineTakesOnlyFireResistance() {
		List<ObtainKit.Need> nether = ObtainKit.loadout(ObtainKit.Danger.NETHER, 0);
		ObtainKit.Need fire = nether.stream().filter(n -> n.name().equals("fire resistance")).findFirst().orElseThrow();
		assertEquals(4, fire.count());
		// the item alone is a water bottle as well: every id names its potion
		assertTrue(fire.any().stream().allMatch(id -> id.matches("(splash_|lingering_)?potion\\{(long_)?fire_resistance\\}")), fire.any().toString());
		assertEquals("potion{long_fire_resistance}", fire.any().get(0), "the long ones first");
	}

	@Test
	void theGoldPieceIsTheBootsFirst() {
		Map<String, Integer> both = Map.of("golden_boots", 1, "golden_helmet", 1);
		assertEquals("golden_boots", ObtainKit.goldPiece(id -> both.getOrDefault(id, 0)));
		assertEquals("golden_helmet", ObtainKit.goldPiece(id -> id.equals("golden_helmet") ? 1 : 0));
		assertEquals("golden_chestplate", ObtainKit.goldPiece(id -> id.equals("golden_chestplate") ? 2 : 0));
		assertNull(ObtainKit.goldPiece(id -> id.equals("iron_boots") ? 1 : 0));
		assertEquals("golden_boots", ObtainKit.GOLDEN.get(0), "the pass takes the boots first within the tier");
	}

	@Test
	void twoTurnsHomeForGoldThenTheOrderIsGivenUp() {
		assertEquals(ObtainKit.GoldTurn.HOME_TO_THE_CHESTS, ObtainKit.goldTurn(0, true));
		assertEquals(ObtainKit.GoldTurn.HOME_TO_THE_CHESTS, ObtainKit.goldTurn(1, true));
		assertEquals(ObtainKit.GoldTurn.GIVE_UP, ObtainKit.goldTurn(2, true));
		assertEquals(ObtainKit.GoldTurn.HOME, ObtainKit.goldTurn(0, false));
		assertEquals(ObtainKit.GoldTurn.HOME, ObtainKit.goldTurn(1, false));
		assertEquals(ObtainKit.GoldTurn.GIVE_UP, ObtainKit.goldTurn(2, false));
		// after a turn: given up only after the second, and only with no gold got
		assertFalse(ObtainKit.goldGivesUp(1, false));
		assertTrue(ObtainKit.goldGivesUp(2, false));
		assertFalse(ObtainKit.goldGivesUp(2, true));
	}
}
