package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * An asked order away from its base goes home first, and that ends only by the bed on its level, not under the base; a way
 * home that gets no nearer is given up, and the order with it.
 */
class ObtainHomeFirstTest {
	@Test
	void farOffLevelOrInAnotherDimensionGoesHomeFirst() {
		assertTrue(Obtain.homeFirstDue(-1, 0));
		assertTrue(Obtain.homeFirstDue(17, 0));
		assertTrue(Obtain.homeFirstDue(1200, 0));
		// within 16 blocks, but in a shaft far under the base
		assertTrue(Obtain.homeFirstDue(16, -16));
		assertTrue(Obtain.homeFirstDue(12, -9));
		assertTrue(Obtain.homeFirstDue(14, 10));
		// close by on the bed's level: the order begins there, as on the rig
		assertFalse(Obtain.homeFirstDue(10, 0));
		assertFalse(Obtain.homeFirstDue(16, -3));
		// in the base: its cellar by the chests, 5 or 6 under the bed, an upper floor, the roof
		assertFalse(Obtain.homeFirstDue(5.5, -5));
		assertFalse(Obtain.homeFirstDue(7.2, -6));
		assertFalse(Obtain.homeFirstDue(5, 4));
		assertFalse(Obtain.homeFirstDue(9, 8));
	}

	// the respawn point set by a bed of the base, or by one of the order's own farther off or in another dimension
	@Test
	void aBedFarFromTheBaseTakesTheSpawnAway() {
		assertTrue(Obtain.spawnAtBase(true, 0));
		assertTrue(Obtain.spawnAtBase(true, 16));
		assertFalse(Obtain.spawnAtBase(true, 17));
		assertFalse(Obtain.spawnAtBase(false, 2));
		assertFalse(Obtain.spawnAtBase(true, -1));
	}

	// the way home first, tick by tick: a wander that gets no nearer the bed ends its try, and home first is given up
	@Test
	void aWanderThatGetsNoNearerEndsTriesAndGivesUp() {
		assertEquals(Obtain.HomeWay.GO_ON, Obtain.homeWay(0, 0, 0));
		assertEquals(Obtain.HomeWay.GO_ON, Obtain.homeWay(Obtain.TRY_STILL_TICKS - 1, Obtain.TRY_STILL_TICKS - 1, 0));
		assertEquals(Obtain.HomeWay.NEW_TRY, Obtain.homeWay(Obtain.TRY_STILL_TICKS, Obtain.TRY_STILL_TICKS, 0));
		assertEquals(Obtain.HomeWay.NEW_TRY, Obtain.homeWay(Obtain.TRY_STILL_TICKS, Obtain.TRY_STILL_TICKS, 1));
		// the third try that ends is the last
		assertEquals(Obtain.HomeWay.GIVE_UP, Obtain.homeWay(Obtain.TRY_STILL_TICKS, Obtain.TRY_STILL_TICKS, 2));
		// three tries that ended by themselves, or four minutes without getting nearer in all of them
		assertEquals(Obtain.HomeWay.GIVE_UP, Obtain.homeWay(0, 0, 3));
		assertEquals(Obtain.HomeWay.GIVE_UP, Obtain.homeWay(Obtain.STILL_TICKS, 10, 1));
	}

	// the round's two cases: a wander at the same level 60 to 94 blocks off, and one under a base 59 to 70 blocks away; each
	// ends within about four minutes of its last step nearer (here the noise of the first seconds), and a walk that keeps
	// getting nearer does not
	@Test
	void theRoundsWandersEndWithinAboutFourMinutes() {
		java.util.Random r = new java.util.Random(7);
		for (double[] band : new double[][] { { 60, 94 }, { 59, 70 } }) {
			int ticks = walk(t -> band[0] + r.nextDouble() * (band[1] - band[0]));
			assertTrue(ticks >= 3 * 60 * 20 && ticks <= 5 * 60 * 20, "given up after " + ticks + " ticks");
		}
		// a long climb that gets a block nearer every two seconds goes on for its 156 blocks
		assertEquals(-1, walk(t -> 156 - t / 40.0));
	}

	/** Ticks until the way home first gives up, -1 when it does not within ten minutes; dist by the tick. */
	private static int walk(java.util.function.IntToDoubleFunction dist) {
		double best = -1, tryBest = -1;
		int still = 0, tryStill = 0, tries = 0;
		for (int t = 0; t < 10 * 60 * 20; t++) {
			double d = dist.applyAsDouble(t);
			if (d <= 3) return -1;
			if (Obtain.nearer(d, best)) { best = d; still = 0; } else still++;
			if (Obtain.nearer(d, tryBest)) { tryBest = d; tryStill = 0; } else tryStill++;
			switch (Obtain.homeWay(still, tryStill, tries)) {
				case GIVE_UP -> { return t; }
				case NEW_TRY -> { tries++; tryBest = -1; tryStill = 0; }
				case GO_ON -> { }
			}
		}
		return -1;
	}

	@Test
	void theReasonSaysWhereTheBaseIs() {
		assertEquals("home first: no way up to the base, 65 blocks up", Obtain.noWayHome(66, 7, 65));
		assertEquals("home first: no way up to the base, 65 blocks up and 142 away", Obtain.noWayHome(156, 142, 65));
		// a climb that is little of a long way: the distance
		assertEquals("home first: no way to the base, 1200 blocks away", Obtain.noWayHome(1200.2, 1200, 20));
		assertEquals("home first: no way down to the base, 20 blocks down", Obtain.noWayHome(21, 5, -20));
		assertEquals("home first: no way to the base, 86 blocks away", Obtain.noWayHome(86.2, 86, 0));
		assertEquals("home first: no way back to the base in the overworld", Obtain.noWayHome(-1, -1, 0));
	}

	@Test
	void underTheBasesFloorIsNotHomeWithTheGoods() {
		assertTrue(Obtain.homeArrived(2.5, 0));
		assertTrue(Obtain.homeArrived(3.2, -3));
		assertTrue(Obtain.homeArrived(5.5, 5));
		// the top of a vine under the floor: 4.5 off, four under the bed
		assertFalse(Obtain.homeArrived(4.5, -4));
		assertFalse(Obtain.homeArrived(7, 0));
		assertFalse(Obtain.homeArrived(-1, 0));
	}

	@Test
	void homeFirstEndsOnlyByTheBed() {
		assertTrue(Obtain.homeFirstOver(2.5, 0));
		assertTrue(Obtain.homeFirstOver(6, 3));
		assertTrue(Obtain.homeFirstOver(4, -3));
		// sixteen blocks under the bed was within reach of the chests and ended it once
		assertFalse(Obtain.homeFirstOver(16, -16));
		assertFalse(Obtain.homeFirstOver(10, 0));
		assertFalse(Obtain.homeFirstOver(5.5, -5));
		assertFalse(Obtain.homeFirstOver(-1, 0));
		// up beside a base in the air: three blocks under the bed is under its floor
		assertFalse(Obtain.homeFirstOver(3, -3, true));
		assertFalse(Obtain.homeFirstOver(3, -2, true));
		assertTrue(Obtain.homeFirstOver(3, -1, true));
		assertTrue(Obtain.homeFirstOver(2.5, 0, true));
	}

	// what the walk home's goal reaches (within 3 blocks of the bed) ends home first, so a walk that arrived never counts a try
	@Test
	void whereTheWalkHomeEndsIsOver() {
		for (int dx = -3; dx <= 3; dx++)
			for (int dy = -3; dy <= 3; dy++)
				for (int dz = -3; dz <= 3; dz++) {
					if (dx * dx + dy * dy + dz * dz > 9) continue;
					// the far corner of the buddy's block from the bed's bottom centre
					double x = Math.abs(dx) + 0.5, y = Math.abs(dy) + 1, z = Math.abs(dz) + 0.5;
					double d = Math.sqrt(x * x + y * y + z * z);
					assertTrue(Obtain.homeFirstOver(d, dy), dx + " " + dy + " " + dz);
					assertFalse(Obtain.homeFirstDue(d, dy), dx + " " + dy + " " + dz);
				}
	}
}
