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

	@Test
	void noPlanNoTakes() {
		assertTrue(ObtainKit.orderTakes(null).isEmpty());
	}
}
