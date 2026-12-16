package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * The order's own tool from the base: an axe for logs, wood and stems, a shovel for sand, gravel, soul sand, clay and snow;
 * nothing for any other item. The best tier first.
 */
class ObtainKitOrderToolTest {

	@Test
	void anAxeForLogsAndWood() {
		ObtainKit.Need n = ObtainKit.orderTool("minecraft:oak_log");
		assertEquals("axe", n.name());
		assertEquals("netherite_axe", n.any().get(0));
		assertEquals("wooden_axe", n.any().get(n.any().size() - 1));
		assertEquals(1, n.count());
		assertEquals("axe", ObtainKit.orderTool("crimson_stem").name());
		assertEquals("axe", ObtainKit.orderTool("birch_wood").name());
	}

	@Test
	void aShovelForSandAndSoulSand() {
		assertEquals("shovel", ObtainKit.orderTool("soul_sand").name());
		assertEquals("shovel", ObtainKit.orderTool("minecraft:gravel").name());
		assertEquals("shovel", ObtainKit.orderTool("clay_ball").name());
		assertEquals("diamond_shovel", ObtainKit.orderTool("sand").any().get(1));
	}

	@Test
	void nothingForOtherItems() {
		assertNull(ObtainKit.orderTool("diamond"));
		assertNull(ObtainKit.orderTool("oak_planks"));
		assertNull(ObtainKit.orderTool("blaze_rod"));
		assertNull(ObtainKit.orderTool(null));
	}
}
