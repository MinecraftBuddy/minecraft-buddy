package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * What the order's own plan takes out of the base's chests, for the stocking pass: the recipe's lack at the highest step the
 * base holds, the bag used first, and nothing the base does not hold.
 */
class ObtainKitOrderMakingsTest {

	/** A buddy at the base with the stems stripped already and a table where it works: the hanging signs lack their chains. */
	private static ObtainPlanTest.World signs() {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.add("stripped_warped_stem", 6);
		w.stations.add("crafting_table");
		return w;
	}

	@Test
	void theChainsIronComesFromTheBase() {
		ObtainPlanTest.World w = signs();
		w.base.put("iron_ingot", 10);
		// two chains: an ingot each, and two nuggets each out of a third ingot
		Map<String, Integer> takes = ObtainKit.orderTakes(ObtainPlan.plan("warped_hanging_sign", 4, w));
		assertEquals(Map.of("iron_ingot", 3), takes);
	}

	@Test
	void theChainsThemselvesBeforeTheirIron() {
		ObtainPlanTest.World w = signs();
		w.base.put("iron_ingot", 10);
		w.base.put("iron_chain", 5);
		assertEquals(Map.of("iron_chain", 2), ObtainKit.orderTakes(ObtainPlan.plan("warped_hanging_sign", 4, w)));
	}

	@Test
	void theBagFirst() {
		ObtainPlanTest.World w = signs();
		w.add("iron_chain", 1);
		w.base.put("iron_chain", 5);
		assertEquals(Map.of("iron_chain", 1), ObtainKit.orderTakes(ObtainPlan.plan("warped_hanging_sign", 4, w)));
		// a bag with the chains takes nothing
		w.add("iron_chain", 1);
		assertTrue(ObtainKit.orderTakes(ObtainPlan.plan("warped_hanging_sign", 4, w)).isEmpty());
	}

	@Test
	void theStockingPassReadsTheBaseItself() {
		// the planner's own idea of the base holds nothing; the pass's reading of the chests holds the chains
		ObtainPlanTest.World w = signs();
		ObtainPlan.Have read = ObtainPlan.withBase(w, id -> id.equals("iron_chain") ? 3 : 0);
		assertEquals(Map.of("iron_chain", 2), ObtainKit.orderTakes(ObtainPlan.plan("warped_hanging_sign", 4, read)));
		assertEquals(6, read.inv("stripped_warped_stem"));
		assertTrue(read.station("crafting_table"));
	}

	/** The logs in the base's chest are taken to be stripped (realfort-verhout r7); without them the trees are, nothing is chopped first. */
	@Test
	void theLogsToStripComeFromTheBase() {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.stations.add("crafting_table");
		w.add("diamond_axe", 1);
		w.base.put("iron_chain", 5);
		w.base.put("dark_oak_log", 16);
		assertEquals(Map.of("iron_chain", 2, "dark_oak_log", 6), ObtainKit.orderTakes(ObtainPlan.plan("dark_oak_hanging_sign", 4, w)));
		w.base.remove("dark_oak_log");
		assertTrue(ObtainPlan.plan("dark_oak_hanging_sign", 4, w).steps().stream().noneMatch(s -> "dark_oak_log".equals(s.item())));
	}

	/** Concrete from what the base holds: the powder itself before its sand and gravel. */
	@Test
	void concreteTakesItsPowderFromTheBase() {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.stations.add("crafting_table");
		w.add("water_bucket", 1);
		w.add("iron_pickaxe", 1);
		w.base.put("red_concrete_powder", 16);
		assertEquals(Map.of("red_concrete_powder", 8), ObtainKit.orderTakes(ObtainPlan.plan("red_concrete", 8, w)));
	}

	/** Waxed copper: the copper, the chest, the shears and the campfire from the base, the honeycomb from a nest; candles alike. */
	@Test
	void waxedCopperTakesItsCopperAndTheNestsToolsFromTheBase() {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.stations.add("crafting_table");
		w.base.put("copper_ingot", 64);
		w.base.put("chest", 8);
		w.base.put("shears", 1);
		w.base.put("campfire", 1);
		w.base.put("string", 10);
		assertEquals(Map.of("copper_ingot", 32, "chest", 4, "shears", 1, "campfire", 1),
			ObtainKit.orderTakes(ObtainPlan.plan("waxed_copper_chest", 4, w)));
		assertEquals(Map.of("string", 4, "shears", 1, "campfire", 1), ObtainKit.orderTakes(ObtainPlan.plan("candle", 4, w)));
		// the honeycomb itself before a nest
		w.base.put("honeycomb", 4);
		assertEquals(Map.of("string", 4, "honeycomb", 4), ObtainKit.orderTakes(ObtainPlan.plan("candle", 4, w)));
	}

	/** Mud takes a bottle and dirt along, mud bricks the wheat as well. */
	@Test
	void mudTakesItsBottleAndDirtFromTheBase() {
		ObtainPlanTest.World w = new ObtainPlanTest.World();
		w.stations.add("crafting_table");
		w.base.put("glass_bottle", 3);
		w.base.put("dirt", 64);
		w.base.put("wheat", 16);
		assertEquals(Map.of("glass_bottle", 1, "dirt", 8), ObtainKit.orderTakes(ObtainPlan.plan("mud", 8, w)));
		assertEquals(Map.of("glass_bottle", 1, "dirt", 4, "wheat", 4), ObtainKit.orderTakes(ObtainPlan.plan("mud_bricks", 4, w)));
	}

	@Test
	void noPlanNoTakes() {
		assertTrue(ObtainKit.orderTakes(null).isEmpty());
	}
}
