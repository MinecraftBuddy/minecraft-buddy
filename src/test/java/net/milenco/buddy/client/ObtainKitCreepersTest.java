package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * An order that hunts creepers (gunpowder, or something made of it) packs a bow and 128 arrows from a base at any danger: the
 * autopilot's creeper hunt shoots them from range, and with the bow only from the nether up it never began.
 */
class ObtainKitCreepersTest {
	static final ObtainPlan.Have EMPTY = new ObtainPlan.Have() {
		public int inv(String item) { return 0; }
		public Nature.Dim dim() { return Nature.Dim.OVERWORLD; }
	};

	static ObtainKit.Need line(List<ObtainKit.Need> out, String name) {
		return out.stream().filter(n -> n.name().equals(name)).findFirst().orElse(null);
	}

	static long count(List<ObtainKit.Need> out, String name) {
		return out.stream().filter(n -> n.name().equals(name)).count();
	}

	@Test
	void theDeepsLoadoutTakesABowForCreepers() {
		List<ObtainKit.Need> plain = ObtainKit.loadout(ObtainKit.Danger.DEEP, 0, false);
		assertEquals(null, line(plain, "bow"), "no bow at the deep's kit otherwise");
		List<ObtainKit.Need> hunt = ObtainKit.loadout(ObtainKit.Danger.DEEP, 0, true);
		assertEquals(List.of("bow"), line(hunt, "bow").any());
		assertEquals(1, line(hunt, "bow").count());
		assertEquals(List.of("arrow"), line(hunt, "arrows").any());
		assertEquals(128, line(hunt, "arrows").count());
	}

	// the nether's kit has a bow and 32 arrows already: one bow line, the arrows raised to two stacks
	@Test
	void theNethersArrowsAreRaisedNotDoubled() {
		List<ObtainKit.Need> hunt = ObtainKit.loadout(ObtainKit.Danger.NETHER, 0, true);
		assertEquals(1, count(hunt, "bow"));
		assertEquals(1, count(hunt, "arrows"));
		assertEquals(128, line(hunt, "arrows").count());
		assertEquals(32, line(ObtainKit.loadout(ObtainKit.Danger.NETHER, 0, false), "arrows").count());
	}

	// from the plan, not a list: gunpowder itself, and tnt by its recipe; iron is no creeper order
	@Test
	void theOrdersThatHuntCreepers() {
		assertTrue(ObtainKit.creepers(ObtainPlan.plan("gunpowder", 4, EMPTY)));
		assertTrue(ObtainKit.creepers(ObtainPlan.plan("tnt", 1, EMPTY)));
		assertFalse(ObtainKit.creepers(ObtainPlan.plan("iron_ingot", 4, EMPTY)));
		assertFalse(ObtainKit.creepers(null));
	}
}
