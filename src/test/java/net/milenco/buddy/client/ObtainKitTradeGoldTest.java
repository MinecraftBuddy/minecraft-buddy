package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** The base's gold in the pack of a blaze order: only where the potion has to be traded for (pack_trade_gold). */
class ObtainKitTradeGoldTest {
	private static ObtainPlan.Plan plan(String item, int count, Map<String, Integer> base) {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.stations.add("crafting_table");
		return ObtainPlan.plan(item, count, ObtainPlan.withBase(w, id -> base.getOrDefault(id, 0)));
	}

	private static ObtainKit.Need gold(String item, int count, Map<String, Integer> base, boolean canBrew) {
		return ObtainKit.tradeGold(plan(item, count, base), id -> base.getOrDefault(id, 0), canBrew);
	}

	private static Map<String, Integer> base(Object... kv) {
		Map<String, Integer> m = new HashMap<>();
		m.put("gold_ingot", 48);
		for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
		return m;
	}

	@Test
	void aBlazeOrderWithNoPotionTakesTheGold() {
		for (int rods : new int[] { 1, 2, 3, 9 }) {
			ObtainKit.Need n = gold("blaze_rod", rods, base(), true);
			assertNotNull(n, rods + " rods");
			assertEquals(List.of("gold_ingot"), n.any());
			// as much as the dig in the nether goes for: half for two rods or fewer
			assertEquals(rods > 2 ? 96 : 48, n.count());
		}
		assertEquals(48, gold("blaze_powder", 4, base(), true).count());
		assertEquals(96, gold("blaze_powder", 8, base(), true).count());
	}

	@Test
	void aPotionAtHomeNeedsNoGold() {
		for (String potion : ObtainKit.FIRE_RES) assertNull(gold("blaze_rod", 9, base(potion, 1), true), potion);
	}

	@Test
	void aBrewAtHomeNeedsNoGold() {
		assertNull(gold("blaze_rod", 9, base("nether_wart", 1, "magma_cream", 1, "blaze_powder", 1), true));
		assertNull(gold("blaze_rod", 9, base("nether_wart", 1, "slime_ball", 1, "blaze_powder", 2), true));
		// one powder is the stand's fuel, none left for the cream
		assertNotNull(gold("blaze_rod", 9, base("nether_wart", 1, "slime_ball", 1, "blaze_powder", 1), true));
		assertNotNull(gold("blaze_rod", 9, base("magma_cream", 1, "blaze_powder", 1), true));
		// brewing at home off, or the potions switched off
		assertNotNull(gold("blaze_rod", 9, base("nether_wart", 1, "magma_cream", 1, "blaze_powder", 1), false));
	}

	@Test
	void noBlazeHuntOrNoGoldTakesNothing() {
		assertNull(gold("quartz", 16, base(), true));
		assertNull(gold("blaze_powder", 4, base("blaze_rod", 2), true));
		assertNull(gold("blaze_rod", 9, base("gold_ingot", 0), true));
		assertNull(ObtainKit.tradeGold(null, id -> 64, true));
	}
}
