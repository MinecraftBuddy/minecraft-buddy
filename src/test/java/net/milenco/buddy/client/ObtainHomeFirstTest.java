package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** An asked order away from its base goes home first, and that ends only by the bed on its level, not under the base. */
class ObtainHomeFirstTest {
	@Test
	void farOffLevelOrInAnotherDimensionGoesHomeFirst() {
		assertTrue(Obtain.homeFirstDue(-1, 0));
		assertTrue(Obtain.homeFirstDue(17, 0));
		assertTrue(Obtain.homeFirstDue(1200, 0));
		// within 16 blocks, but in a shaft under the base or on its roof
		assertTrue(Obtain.homeFirstDue(16, -16));
		assertTrue(Obtain.homeFirstDue(5, 4));
		// close by on the bed's level: the order begins there, as on the rig
		assertFalse(Obtain.homeFirstDue(10, 0));
		assertFalse(Obtain.homeFirstDue(16, -3));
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
