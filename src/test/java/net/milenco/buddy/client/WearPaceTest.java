package net.milenco.buddy.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WearPaceTest {
	@Test
	void atLeisureAsBefore() {
		assertEquals(700, WearPace.between(false, 0));
		assertTrue(WearPace.between(false, 0.999) < 1600);
	}

	@Test
	void inDangerFourPiecesWithinTwoSeconds() {
		assertEquals(200, WearPace.between(true, 0));
		assertTrue(4 * WearPace.between(true, 0.999) < 2000);
	}

	@Test
	void theKitsArmourGoesOnInDangerOnly() {
		// the pass that takes the kit: calm waits, a monster near does not
		assertTrue(WearPace.inBag(false, true, true, false));
		assertFalse(WearPace.inBag(false, true, true, true));
		// putting back what the chests get, and storing the goods: never
		assertTrue(WearPace.inBag(false, true, false, true));
		assertTrue(WearPace.inBag(true, false, false, true));
		assertTrue(WearPace.inBag(true, true, true, true));
		// no order at the chests: as always
		assertFalse(WearPace.inBag(false, false, false, false));
	}
}
