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

	@Test
	void onlyAnOrderThatTravelsFarIsFar() {
		assertTrue(FlyHome.far("cherry_log", false, 0));
		assertTrue(FlyHome.far("orange_tulip", true, 0));
		assertTrue(FlyHome.far("diamond", false, 300));
		assertFalse(FlyHome.far("diamond", false, 299));
		assertFalse(FlyHome.far("gunpowder", false, 0));
		assertFalse(FlyHome.far("slime_ball", false, 0), "lime_ is in slime_ball too");
		assertTrue(FlyHome.far("minecraft:lime_bed", false, 0));
		assertTrue(FlyHome.far("stripped_jungle_log", false, 0));
		assertTrue(FlyHome.far("golden_apple", false, 0));
		assertTrue(FlyHome.far("snowball", false, 0));
	}

	// ---------- (fly_scout) ----------

	private static String scout(boolean wander, boolean scouted, boolean day, boolean thunder, int rockets, double bed) {
		return FlyHome.scoutNo(true, true, wander, scouted, day, thunder, true, false, FAR, FAR, 400, rockets, FlyHome.reserve(bed));
	}

	@Test
	void scoutsOnceByDayWithRocketsOverTheWayHomes() {
		assertNull(scout(true, false, true, false, 128, 100));
		assertEquals("fly_scout off", FlyHome.scoutNo(false, true, true, false, true, false, true, false, FAR, FAR, 400, 128, 8));
		assertEquals("no wander for a biome-bound block", scout(false, false, true, false, 128, 100));
		assertEquals("scouted already this order", scout(true, true, true, false, 128, 100));
		assertEquals("not by day", scout(true, false, false, false, 128, 100));
		assertEquals("thunder", scout(true, false, true, true, 128, 100));
		// 1000 blocks out the way home keeps 46 (38 a thousand, as a flight home low over hills burnt, and 8); a scout needs
		// 16 more
		assertEquals(46, FlyHome.reserve(1000));
		assertEquals(8, FlyHome.reserve(0));
		assertTrue(FlyHome.reserve(861) > 33, "the hilly flight home of the night of 9 Dec 2026: 33 rockets for 861 blocks");
		assertNull(scout(true, false, true, false, 62, 1000));
		assertEquals("too few rockets over the way home's", scout(true, false, true, false, 61, 1000));
		assertEquals("a monster near", FlyHome.scoutNo(true, true, true, false, true, false, true, false, 5, FAR, 400, 128, 8));
	}

	@Test
	void takesOffByDayAndLandsBeforeDusk() {
		assertTrue(FlyHome.dayToFly(0));
		assertTrue(FlyHome.dayToFly(10_000));
		assertFalse(FlyHome.dayToFly(10_001));
		assertTrue(FlyHome.dayToStay(11_000));
		assertFalse(FlyHome.dayToStay(12_000));
		assertFalse(FlyHome.dayToFly(23_500));
		assertTrue(FlyHome.dayToFly(24_000 * 3 + 500));
	}

	@Test
	void theLegsAreASquareSpiralOnAwayFromTheBed() {
		// the walk went 200 east of the bed: the first leg on east, then south, west, west, north, north
		var l = FlyHome.legs(200, 0, 0, 0, 500, 6000);
		assertEquals(700, l.get(0)[0], 1e-9);
		assertEquals(0, l.get(0)[1], 1e-9);
		assertEquals(700, l.get(1)[0], 1e-9);
		assertEquals(500, l.get(1)[1], 1e-9);
		assertEquals(-300, l.get(2)[0], 1e-9);
		assertEquals(500, l.get(2)[1], 1e-9);
		assertEquals(-300, l.get(3)[0], 1e-9);
		assertEquals(-500, l.get(3)[1], 1e-9);
		double flown = 0, x = 200, z = 0;
		for (double[] q : l) { flown += Math.hypot(q[0] - x, q[1] - z); x = q[0]; z = q[1]; }
		assertEquals(6000, flown, 1e-6);
		// from the bed itself: east first
		assertEquals(500, FlyHome.legs(0, 0, 0, 0, 500, 500).get(0)[0], 1e-9);
	}

	@Test
	void anOrderThatMayScoutPacksMoreRockets() {
		assertEquals(FlyHome.SCOUT_ROCKETS, FlyHome.rocketsFor("smooth_red_sandstone", true));
		assertEquals(FlyHome.SCOUT_ROCKETS, FlyHome.rocketsFor("lime_bed", true));
		assertEquals(FlyHome.SCOUT_ROCKETS, FlyHome.rocketsFor("cocoa_beans", true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("lily_pad", true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("spruce_hanging_sign", true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("birch_hanging_sign", true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("golden_apple", true, true));
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("oak_log", true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("cooked_cod", true, true));
		// a made thing whose making grows in one biome alone
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("cookie", true, true));
		for (String plant : new String[] { "short_dry_grass", "tall_dry_grass", "snow", "snow_block", "snowball", "sweet_berries", "wildflowers",
				"pink_petals", "red_shrub", "cactus_flower", "poplar_planks" })
			assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor(plant, true, true), plant);
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("salmon", true, true));
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("smooth_red_sandstone", false));
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("diamond", true));
		// a tulip only when bound (the autopilot's tulip_line on)
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("orange_tulip", true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("orange_tulip", true, true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("cherry_log", true, true));
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("diamond", true, true));
		// (line_far) the far biomes alone, and only with the line flown
		assertEquals(FlyHome.FAR_ROCKETS, FlyHome.rocketsFor("cherry_boat", true, true, true, true));
		assertEquals(FlyHome.FAR_ROCKETS, FlyHome.rocketsFor("cactus", true, true, true, true));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("cherry_boat", true, true, true, false));
		assertEquals(FlyHome.LINE_ROCKETS, FlyHome.rocketsFor("cooked_cod", true, true, true, true));
		assertEquals(FlyHome.SCOUT_ROCKETS, FlyHome.rocketsFor("cherry_boat", true, false, true, true));
		assertEquals(FlyHome.ROCKETS, FlyHome.rocketsFor("slime_ball", true, true, false, true));
		assertEquals(FlyHome.SCOUT_ROCKETS, FlyHome.rocketsFor("cherry_log", true, false));
	}
}
