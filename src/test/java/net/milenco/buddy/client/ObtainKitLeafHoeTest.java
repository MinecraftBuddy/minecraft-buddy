package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** A hoe in the pack of an order whose apples or saplings fall out of leaves (pack_leaf_hoe). */
class ObtainKitLeafHoeTest {
	private static List<String> hoe(String item, int count, Map<String, Integer> base) {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.stations.add("crafting_table");
		ObtainPlan.Plan plan = ObtainPlan.plan(item, count, ObtainPlan.withBase(w, id -> base.getOrDefault(id, 0)));
		return ObtainKit.leafHoe(plan, id -> base.getOrDefault(id, 0)).stream().map(ObtainKit.Need::name).toList();
	}

	@Test
	void applesAndSaplingsTakeTheBasesHoe() {
		assertEquals(List.of("hoe"), hoe("apple", 2, Map.of("iron_hoe", 1)));
		assertEquals(List.of("hoe"), hoe("oak_sapling", 4, Map.of("stone_hoe", 1, "iron_ingot", 9, "stick", 9)));
	}

	@Test
	void withNoHoeItsIronAndSticks() {
		assertEquals(List.of("iron for a hoe", "sticks for a hoe"), hoe("apple", 2, Map.of("iron_ingot", 2, "stick", 2)));
		assertTrue(hoe("apple", 2, Map.of("iron_ingot", 1, "stick", 9)).isEmpty());
	}

	@Test
	void anApplePartWayDownTheOrderCountsToo() {
		assertEquals(List.of("hoe"), hoe("golden_apple", 1, Map.of("iron_hoe", 1, "gold_ingot", 8)));
	}

	@Test
	void noOtherOrderTakesOne() {
		assertTrue(hoe("oak_log", 8, Map.of("iron_hoe", 1)).isEmpty());
		// the base has the apples
		assertTrue(hoe("apple", 2, Map.of("iron_hoe", 1, "apple", 5)).isEmpty());
	}
}
