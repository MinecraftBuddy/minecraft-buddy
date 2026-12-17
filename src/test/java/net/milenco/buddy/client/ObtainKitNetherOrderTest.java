package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

/**
 * An order the autopilot fetches in the nether is a nether order for its kit and pack (the glowstone run was classed DEEP
 * off a witch and packed no golden boots), the piglins' golden piece is the helmet over good boots (steering 217), and the
 * turn home for gold takes a golden piece at a base and gives the order up after two turns instead of going round.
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
	void theNetherPackHasAGoldPieceTheDeepsHasNot() {
		List<ObtainKit.Need> nether = ObtainKit.loadout(ObtainKit.orderDanger(ObtainKit.Danger.DEEP, true), 0);
		// (steering 217) the helmet first: the pass takes a golden helmet when the base's chests hold one
		assertTrue(nether.stream().anyMatch(n -> n.name().equals("gold piece") && n.any().equals(List.of("golden_helmet", "golden_boots"))));
		assertTrue(nether.stream().anyMatch(n -> n.name().equals("obsidian")));
		assertTrue(nether.stream().anyMatch(n -> n.name().equals("bed")));
		List<ObtainKit.Need> deep = ObtainKit.loadout(ObtainKit.orderDanger(ObtainKit.Danger.DEEP, false), 0);
		assertFalse(deep.stream().anyMatch(n -> n.name().equals("gold piece")));
	}

	/** pack_nether_blocks raises a nether order's blocks and nothing else; never below the loadout's own count. */
	@Test
	void aNetherOrderPacksMoreBlocks() {
		List<ObtainKit.Need> nether = ObtainKit.loadout(ObtainKit.Danger.NETHER, 0);
		List<ObtainKit.Need> more = ObtainKit.withBlocks(nether, 128);
		assertEquals(nether.size(), more.size());
		for (int i = 0; i < nether.size(); i++) {
			if (nether.get(i).name().equals("more blocks")) {
				assertEquals(64, nether.get(i).count());
				assertEquals(128, more.get(i).count());
				assertEquals(nether.get(i).any(), more.get(i).any());
			} else assertEquals(nether.get(i), more.get(i));
		}
		assertTrue(more.stream().anyMatch(n -> n.name().equals("more blocks")));
		assertEquals(nether, ObtainKit.withBlocks(nether, 0));
		assertEquals(nether, ObtainKit.withBlocks(nether, 64));
		List<ObtainKit.Need> deep = ObtainKit.loadout(ObtainKit.Danger.DEEP, 0);
		assertEquals(deep, ObtainKit.withBlocks(deep, 128));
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

	/** Carried and worn, by item id: one of each id given (twice for two). */
	private static ToIntFunction<String> have(String... ids) {
		List<String> l = List.of(ids);
		return id -> Collections.frequency(l, id);
	}

	/**
	 * Steering 217: the one golden piece where it costs least. With boots of iron or better the golden helmet: a diamond set
	 * with it is 2+8+6+3 = 19, with golden boots 3+8+6+1 = 18; an iron one 2+6+5+2 = 15 against 2+6+5+1 = 14. Without such
	 * boots the golden boots, as steering 202 had them.
	 */
	@Test
	void theGoldPieceIsTheHelmetOverGoodBoots() {
		assertEquals("golden_helmet", ObtainKit.goldPiece(have("diamond_boots", "diamond_helmet", "golden_helmet")));
		assertEquals("golden_helmet", ObtainKit.goldPiece(have("iron_boots", "iron_helmet", "golden_helmet")));
		// golden boots had as well change nothing
		assertEquals("golden_helmet", ObtainKit.goldPiece(have("netherite_boots", "golden_helmet", "golden_boots")));
		// no golden helmet to be had: the boots
		assertEquals("golden_boots", ObtainKit.goldPiece(have("golden_boots", "diamond_boots", "diamond_helmet")));
		assertEquals("golden_boots", ObtainKit.goldPiece(have("golden_boots")));
		// a golden helmet but no boots better than gold: golden boots 1 with the diamond helmet 3 = 4 beat the golden helmet 2
		// over no boots 0 (or over the golden boots 1, 3)
		assertEquals("golden_boots", ObtainKit.goldPiece(have("golden_helmet", "golden_boots", "diamond_helmet")));
		assertEquals("golden_boots", ObtainKit.goldPiece(have("golden_helmet", "diamond_helmet")), "the boots to make or take");
		// nothing golden: none
		assertNull(ObtainKit.goldPiece(have("diamond_boots", "diamond_helmet")));
		assertNull(ObtainKit.goldPiece(have()));
	}

	@Test
	void theBagsGoldGoesOnThePiglinsPieceFirst() {
		assertEquals("golden_helmet", ObtainKit.goldInBag(have("golden_helmet", "golden_boots"), "golden_helmet"));
		assertEquals("golden_boots", ObtainKit.goldInBag(have("golden_helmet", "golden_boots"), "golden_boots"));
		// the piece not in the bag: any golden piece it holds, one on beats none in the nether
		assertEquals("golden_helmet", ObtainKit.goldInBag(have("golden_helmet"), "golden_boots"));
		assertEquals("golden_chestplate", ObtainKit.goldInBag(have("golden_chestplate", "golden_chestplate"), "golden_boots"));
		assertNull(ObtainKit.goldInBag(have("iron_boots"), "golden_boots"));
		assertNull(ObtainKit.goldInBag(have(), null));
		// a turn home for gold takes the helmet first over good boots, the boots first without them
		assertEquals("golden_helmet", ObtainKit.golden(have("diamond_boots")).get(0));
		assertEquals("golden_boots", ObtainKit.golden(have("golden_helmet")).get(0));
		assertEquals("golden_boots", ObtainKit.golden(have()).get(0));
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
