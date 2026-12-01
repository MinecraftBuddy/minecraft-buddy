package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * (fly_home) When the walk home of an order from a base goes by elytra (FlyHome.no): the switch, the overworld, the goods,
 * the bed far enough, a whole elytra and rockets, dry, the open sky, no monster or creeper near; and which orders pack the
 * flight's elytra and rockets.
 */
class FlyHomeTest {
	private static final double FAR = Double.POSITIVE_INFINITY;

	/** The decision with fly_home_min at 300; the tests change one thing at a time from a flight 400 blocks out, a fresh elytra, 64 rockets. */
	private static String go(boolean on, boolean overworld, boolean goods, double dist, boolean open, boolean wet,
			double hostile, double creeper, int elytra, int rockets) {
		return FlyHome.no(on, overworld, goods, dist, 300, open, wet, hostile, creeper, elytra, rockets);
	}

	@Test
	void fliesWithAllInPlace() {
		assertNull(go(true, true, true, 400, true, false, FAR, FAR, 432, 64));
		assertTrue(FlyHome.shouldFly(true, true, true, 400, 300, true, false, FAR, FAR, 432, 64));
		// at the least distance itself, and with the monsters just outside the clearances
		assertNull(go(true, true, true, 300, true, false, 8, 12, 432, 1));
	}

	@Test
	void theSwitchTheOverworldAndTheGoods() {
		assertEquals("fly_home off", go(false, true, true, 400, true, false, FAR, FAR, 432, 64));
		assertEquals("not in the overworld", go(true, false, true, 400, true, false, FAR, FAR, 432, 64));
		assertEquals("no goods in the bag", go(true, true, false, 400, true, false, FAR, FAR, 432, 64));
		assertFalse(FlyHome.shouldFly(false, true, true, 400, 300, true, false, FAR, FAR, 432, 64));
	}

	@Test
	void theBedNearWalks() {
		assertEquals("the bed is near", go(true, true, true, 299, true, false, FAR, FAR, 432, 64));
		assertEquals("the bed is near", go(true, true, true, 20, true, false, FAR, FAR, 432, 64));
	}

	@Test
	void aWholeElytraAndRockets() {
		assertEquals("no elytra fit to fly", go(true, true, true, 400, true, false, FAR, FAR, 0, 64));
		assertEquals("no elytra fit to fly", go(true, true, true, 400, true, false, FAR, FAR, Glide.LOW_ELYTRA, 64), "at the landing margin");
		assertNull(go(true, true, true, 400, true, false, FAR, FAR, Glide.LOW_ELYTRA + 1, 64));
		assertEquals("no rockets", go(true, true, true, 400, true, false, FAR, FAR, 432, 0));
	}

	@Test
	void notFromWaterNorUnderARoof() {
		assertEquals("in water", go(true, true, true, 400, true, true, FAR, FAR, 432, 64));
		assertEquals("no open sky", go(true, true, true, 400, false, false, FAR, FAR, 432, 64));
	}

	@Test
	void notWithAMonsterOrACreeperNear() {
		assertEquals("a monster near", go(true, true, true, 400, true, false, 7.9, FAR, 432, 64));
		assertEquals("a creeper near", go(true, true, true, 400, true, false, FAR, 11.9, 432, 64));
		assertEquals("a creeper near", go(true, true, true, 400, true, false, 20, 4, 432, 64));
	}

	@Test
	void anOrderOfTheFlightsOwnThingsPacksNone() {
		assertTrue(FlyHome.packs("cobblestone"));
		assertTrue(FlyHome.packs("diamond"));
		assertFalse(FlyHome.packs("elytra"));
		assertFalse(FlyHome.packs("minecraft:firework_rocket"));
	}
}
